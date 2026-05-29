package com.netclass.library.kdc.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessResultPayload;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.KdcAdminRequestPayload;
import com.netclass.library.common.dto.KdcAdminResponsePayload;
import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.directory.KdcDirectory;
import com.netclass.library.kdc.directory.KdcUserRecord;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * KDC-owned administrator operations for identity data and ticket revocation.
 */
public final class KdcAdminService {

    private static final String TGS_NAME = "TGS_SERVICE";
    private static final long AUTH_TIMESTAMP_SKEW_MS = 300_000L;

    private final KdcSettings settings;
    private final KdcDirectory directory;

    // 注入 KDC 配置与用户目录依赖
    public KdcAdminService(KdcSettings settings, KdcDirectory directory) {
        this.settings = settings;
        this.directory = directory;
    }

    // 处理 KDC 管理请求：认证管理员身份并按命令分发执行
    public KdcServiceResult process(byte[] payload, boolean externalNetwork) {
        // ① 解析请求
        KdcAdminRequestPayload req;
        try {
            req = KdcAdminRequestPayload.fromJson(new String(payload, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "KDC admin body not JSON");
        }
        if (req == null) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "KDC admin body empty");
        }
        if (isBlank(req.ticketTgt()) || isBlank(req.authenticator()) || isBlank(req.command())) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "missing ticketTgt/authenticator/command");
        }   //缺少TGT、Authenticator、命令

        // ② 管理员认证
        AdminContext ctx;
        try {
            ctx = authenticate(req);    //75行处
        } catch (AdminAuthException e) {
            return reply(e.status(), e.getMessage(), BusinessResultPayload.empty("error", e.getMessage()));
        }

        // ③ 命令分发
        String command = req.command().trim().toUpperCase();
        return switch (command) {
            case "LIST_USERS" -> listUsers();
            case "FREEZE" -> freezeUser(ctx.adminId(), req.targetUserId());
            case "UNFREEZE" -> unfreezeUser(req.targetUserId());
            default -> reply(StatusCodes.ERR_BAD_REQUEST, "不支持的 KDC 管理命令: " + req.command(),
                    BusinessResultPayload.empty("error", "不支持的 KDC 管理命令"));
        };
    }

    // 校验 TGT 与 Authenticator，确认调用者为管理员并返回上下文
    private AdminContext authenticate(KdcAdminRequestPayload req) throws AdminAuthException {
        JsonObject tgt = decryptTgt(req.ticketTgt());
        require(tgt, "clientId");
        require(tgt, "tgsId");
        require(tgt, "issuedAt");
        require(tgt, "lifetimeSec");
        require(tgt, "kcTgs");

        if (!TGS_NAME.equals(tgt.get("tgsId").getAsString())) {
            throw new AdminAuthException(StatusCodes.ERR_AUTH_FAILED, "TGT service mismatch");
        }
        String clientId = tgt.get("clientId").getAsString();
        long issuedAt = tgt.get("issuedAt").getAsLong();
        long lifetimeSec = tgt.get("lifetimeSec").getAsLong();
        long now = System.currentTimeMillis();
        if (now > issuedAt + lifetimeSec * 1000L) {
            throw new AdminAuthException(StatusCodes.ERR_TICKET_EXPIRED, "TGT expired");
        }
        if (directory.isTicketRevoked(clientId, issuedAt)) {
            throw new AdminAuthException(StatusCodes.ERR_TICKET_EXPIRED, "TGT has been revoked");
        }

        byte[] kcTgs;
        try {
            kcTgs = Base64.getDecoder().decode(tgt.get("kcTgs").getAsString());
        } catch (Exception e) {
            throw new AdminAuthException(StatusCodes.ERR_AUTH_FAILED, "TGT session key invalid");
        }
        if (!SessionCrypto.isValidSessionKey(kcTgs)) {
            throw new AdminAuthException(StatusCodes.ERR_AUTH_FAILED, "TGT session key length invalid");
        }

        AuthenticatorDto auth = decryptAuthenticator(req.authenticator(), kcTgs);
        if (!clientId.equals(auth.clientId())) {
            throw new AdminAuthException(StatusCodes.ERR_AUTH_FAILED, "Authenticator clientId mismatch");
        }
        if (Math.abs(now - auth.timestamp()) > AUTH_TIMESTAMP_SKEW_MS) {
            throw new AdminAuthException(StatusCodes.ERR_REPLAY_DETECTED, "Authenticator timestamp out of window");
        }

        KdcUserRecord admin = directory.findUser(clientId)
                .orElseThrow(() -> new AdminAuthException(StatusCodes.ERR_USER_NOT_FOUND, "admin account not found"));
        if (admin.userLevel() < 3) {
            throw new AdminAuthException(StatusCodes.ERR_LEVEL_DENIED, "需要管理员权限");
        }
        return new AdminContext(admin.userId());
    }

    // 解密 Base64 编码的 TGT 并解析为 JSON 对象
    private JsonObject decryptTgt(String ticketTgt) throws AdminAuthException {
        try {
            byte[] cipher = Base64.getDecoder().decode(ticketTgt);
            byte[] plain = SessionCrypto.decryptTicket(cipher, settings.tgsMasterKey());
            return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (GeneralSecurityException e) {
            throw new AdminAuthException(StatusCodes.ERR_AUTH_FAILED, "TGT decrypt failed");
        } catch (Exception e) {
            throw new AdminAuthException(StatusCodes.ERR_BAD_REQUEST, "TGT invalid");
        }
    }

    // 使用 TGT 会话密钥解密 Authenticator 并解析为 DTO
    private AuthenticatorDto decryptAuthenticator(String authenticator, byte[] kcTgs) throws AdminAuthException {
        try {
            byte[] cipher = Base64.getDecoder().decode(authenticator);
            byte[] plain = SessionCrypto.unseal(cipher, kcTgs);
            JsonObject auth = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
            require(auth, "clientId");
            require(auth, "timestamp");
            require(auth, "sequence");
            return new AuthenticatorDto(
                    auth.get("clientId").getAsString(),
                    auth.get("timestamp").getAsLong(),
                    auth.get("sequence").getAsInt()
            );
        } catch (AdminAuthException e) {
            throw e;
        } catch (SecurityException e) {
            throw new AdminAuthException(StatusCodes.ERR_MAC_INVALID, "Authenticator MAC failed");
        } catch (Exception e) {
            throw new AdminAuthException(StatusCodes.ERR_AUTH_FAILED, "Authenticator invalid");
        }
    }

    // 列出目录中全部用户账号
    private KdcServiceResult listUsers() {
        // ④ 返回响应-返回全部用户
        List<String> users = directory.listUsers();
        return reply(StatusCodes.SUCCESS, "KDC 用户列表",
                BusinessResultPayload.lines("kdcUserList", "KDC 用户列表", users));
    }

    // 冻结目标账号并吊销其全部有效票据以强制下线
    private KdcServiceResult freezeUser(String adminId, String targetUserId) {
        // ④ 返回响应-冻结 + 强制下线
        if (isBlank(targetUserId)) {
            return reply(StatusCodes.ERR_BAD_REQUEST, "请提供目标账号",
                    BusinessResultPayload.empty("error", "请提供目标账号"));
        }
        if (!directory.setAccountStatus(targetUserId, 0)) {
            return reply(StatusCodes.ERR_USER_NOT_FOUND, "目标账号不存在: " + targetUserId,
                    BusinessResultPayload.empty("error", "目标账号不存在"));
        }
        directory.revokeTickets(targetUserId, adminId, "管理员冻结账号");
        return reply(StatusCodes.SUCCESS, "已冻结并强制下线: " + targetUserId,
                BusinessResultPayload.attributes("kdcUserAdmin", "冻结账号", Map.of(
                        "targetUser", targetUserId,
                        "enabled", "false",
                        "ticketsRevoked", "true"
                )));
    }

    // 解冻目标账号并清除其票据吊销记录
    private KdcServiceResult unfreezeUser(String targetUserId) {
        // ④ 返回响应-解冻 + 清除票据吊销记录
        if (isBlank(targetUserId)) {
            return reply(StatusCodes.ERR_BAD_REQUEST, "请提供目标账号",
                    BusinessResultPayload.empty("error", "请提供目标账号"));
        }
        if (!directory.setAccountStatus(targetUserId, 1)) {
            return reply(StatusCodes.ERR_USER_NOT_FOUND, "目标账号不存在: " + targetUserId,
                    BusinessResultPayload.empty("error", "目标账号不存在"));
        }
        directory.clearTicketRevocation(targetUserId);
        return reply(StatusCodes.SUCCESS, "已解冻并清除票据吊销记录: " + targetUserId,
                BusinessResultPayload.attributes("kdcUserAdmin", "解冻账号", Map.of(
                        "targetUser", targetUserId,
                        "enabled", "true",
                        "ticketsRevoked", "false"
                )));
    }

    // 校验 JSON 对象中指定字段是否存在且非 null
    private static void require(JsonObject object, String field) throws AdminAuthException {
        if (!object.has(field) || object.get(field).isJsonNull()) {
            throw new AdminAuthException(StatusCodes.ERR_BAD_REQUEST, "Missing field: " + field);
        }
    }

    // 判断字符串是否为 null 或空白
    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    // 构造 KDC 管理命令的成功或业务响应
    private static KdcServiceResult reply(int status, String message, BusinessResultPayload result) {
        KdcAdminResponsePayload payload = new KdcAdminResponsePayload(status, message, result);
        return new KdcServiceResult(payload.toJson().getBytes(StandardCharsets.UTF_8),
                ProtocolConstants.MSG_KDC_ADMIN_REP);
    }

    // 根据状态码、错误码和消息构造错误响应
    private static KdcServiceResult err(int status, String code, String message) {
        return new KdcServiceResult(
                ErrorPayload.of(status, code, message).toJsonBytes(),
                ProtocolConstants.MSG_ERR
        );
    }

    // 保存已通过认证的管理员用户 ID
    private record AdminContext(String adminId) {
    }

    private static final class AdminAuthException extends Exception {
        private final int status;

        // 创建带业务状态码的管理员认证异常
        private AdminAuthException(int status, String message) {
            super(message);
            this.status = status;
        }

        // 返回异常关联的业务状态码
        private int status() {
            return status;
        }
    }
}
