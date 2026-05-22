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

    public KdcAdminService(KdcSettings settings, KdcDirectory directory) {
        this.settings = settings;
        this.directory = directory;
    }

    public KdcServiceResult process(byte[] payload, boolean externalNetwork) {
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
        }

        AdminContext ctx;
        try {
            ctx = authenticate(req);
        } catch (AdminAuthException e) {
            return reply(e.status(), e.getMessage(), BusinessResultPayload.empty("error", e.getMessage()));
        }

        String command = req.command().trim().toUpperCase();
        return switch (command) {
            case "LIST_USERS" -> listUsers();
            case "FREEZE" -> freezeUser(ctx.adminId(), req.targetUserId());
            case "UNFREEZE" -> unfreezeUser(req.targetUserId());
            default -> reply(StatusCodes.ERR_BAD_REQUEST, "不支持的 KDC 管理命令: " + req.command(),
                    BusinessResultPayload.empty("error", "不支持的 KDC 管理命令"));
        };
    }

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

    private KdcServiceResult listUsers() {
        List<String> users = directory.listUsers();
        return reply(StatusCodes.SUCCESS, "KDC 用户列表",
                BusinessResultPayload.lines("kdcUserList", "KDC 用户列表", users));
    }

    private KdcServiceResult freezeUser(String adminId, String targetUserId) {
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

    private KdcServiceResult unfreezeUser(String targetUserId) {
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

    private static void require(JsonObject object, String field) throws AdminAuthException {
        if (!object.has(field) || object.get(field).isJsonNull()) {
            throw new AdminAuthException(StatusCodes.ERR_BAD_REQUEST, "Missing field: " + field);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static KdcServiceResult reply(int status, String message, BusinessResultPayload result) {
        KdcAdminResponsePayload payload = new KdcAdminResponsePayload(status, message, result);
        return new KdcServiceResult(payload.toJson().getBytes(StandardCharsets.UTF_8),
                ProtocolConstants.MSG_KDC_ADMIN_REP);
    }

    private static KdcServiceResult err(int status, String code, String message) {
        return new KdcServiceResult(
                ErrorPayload.of(status, code, message).toJsonBytes(),
                ProtocolConstants.MSG_ERR
        );
    }

    private record AdminContext(String adminId) {
    }

    private static final class AdminAuthException extends Exception {
        private final int status;

        private AdminAuthException(int status, String message) {
            super(message);
            this.status = status;
        }

        private int status() {
            return status;
        }
    }
}
