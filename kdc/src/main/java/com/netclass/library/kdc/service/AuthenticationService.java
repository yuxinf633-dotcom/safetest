package com.netclass.library.kdc.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.AsEncPartPayload;
import com.netclass.library.common.dto.AsResponsePayload;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.TgtTicketPayload;
import com.netclass.library.common.log.DistributedLogger;
import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.directory.InMemoryKdcDirectory;
import com.netclass.library.kdc.directory.KdcDirectory;
import com.netclass.library.kdc.directory.KdcUserRecord;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * AS 初始认证：校验用户口令并签发 TGT + encPart。
 */
public final class AuthenticationService {

    private static final String TGS_NAME = "TGS_SERVICE";

    private final KdcSettings settings;
    private final KdcDirectory directory;

    // 注入 KDC 配置与用户目录依赖
    public AuthenticationService(KdcSettings settings, KdcDirectory directory) {
        this.settings = settings;
        this.directory = directory;
    }

    // 处理 AS 认证请求：校验口令并签发 TGT 与 encPart
    public KdcServiceResult process(byte[] payload, boolean externalNetwork) {
        // ① 解析请求
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "AS_REQ not JSON");
        }
        if (!req.has("userId") || !req.has("passwordHash")) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "AS_REQ missing userId/passwordHash");
        }
        String userId = req.get("userId").getAsString();
        String passwordHash = req.get("passwordHash").getAsString().trim().toLowerCase();
        String nonce = req.has("nonce") ? req.get("nonce").getAsString() : "";  //随机数，客户端可验包

        // ② 限流 + 查用户 + 验口令
        if (externalNetwork && !settings.externalRateLimiter().tryAcquire(userId)) {
            return err(ErrorPayload.freqLimit());
        }

        String net = externalNetwork ? "EXTERNAL" : "INTERNAL";
        var userOpt = directory.findUser(userId);
        if (userOpt.isEmpty()) {
            directory.recordAuthFailure(userId, "AS_AUTH", net, "user not found or locked");
            return err(StatusCodes.ERR_USER_NOT_FOUND, "ERR_USER_NOT_FOUND", userId);
        }
        KdcUserRecord user = userOpt.get();
        if (!constantTimeHexEquals(passwordHash, user.passwordHashHexLower())) {
            directory.recordAuthFailure(userId, "AS_AUTH", net, "password mismatch");
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_AS_AUTH_FAILED", "password mismatch");
        }
        directory.clearAuthFailures(userId);

        try {
            // ③ 签发 TGT
            byte[] kcTgs = SessionCrypto.randomSessionKey();
            long issuedAt = System.currentTimeMillis();
            long lifetimeSec = InMemoryKdcDirectory.DEFAULT_LIFETIME_SEC;

            String kcTgsBase64 = Base64.getEncoder().encodeToString(kcTgs);
            TgtTicketPayload tgtInner = new TgtTicketPayload(
                    user.userId(),
                    TGS_NAME,
                    issuedAt,   //签发时间 
                    kcTgsBase64,  //会话密钥，Kc_tgs
                    lifetimeSec   //票据生命周期
            );

            byte[] tgtCipher = SessionCrypto.encryptTicket(
                    tgtInner.toJsonBytes(),
                    settings.tgsMasterKey() //TGS主密钥
            );

            // ④ 签发 encPart-给客户端看的加密部分
            AsEncPartPayload encInner = new AsEncPartPayload(
                    kcTgsBase64,
                    nonce,
                    TGS_NAME,
                    lifetimeSec,
                    user.userLevel()
            );

            byte[] userKey = SessionCrypto.userKeyFromPasswordHashHex(passwordHash);
            byte[] encPartCipher = SessionCrypto.seal(
                    encInner.toJsonBytes(),
                    userKey //用户口令派生DES key
            );

            // ⑤ 组装响应
            AsResponsePayload rep = new AsResponsePayload(
                    Base64.getEncoder().encodeToString(tgtCipher),
                    Base64.getEncoder().encodeToString(encPartCipher)
            );

            DistributedLogger.logEvent("KDC-AS刘紫妍", "EXEC", StatusCodes.SUCCESS, 0,
                    ProtocolConstants.MSG_AS_REP, userId, "TGT issued");
            return new KdcServiceResult(rep.toJson().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_AS_REP);
        } catch (Exception e) {
            return err(StatusCodes.ERR_INTERNAL, "ERR_AS_INTERNAL", e.getMessage());
        }
    }

    // 将 ErrorPayload 封装为错误类型的 KdcServiceResult
    private static KdcServiceResult err(ErrorPayload p) {
        return new KdcServiceResult(p.toJsonBytes(), ProtocolConstants.MSG_ERR);
    }

    // 根据状态码、错误码和消息构造错误响应
    private static KdcServiceResult err(int status, String code, String message) {
        return err(ErrorPayload.of(status, code, message));
    }

    // 以恒定时间比较两个密码哈希，防止时序侧信道攻击
    private static boolean constantTimeHexEquals(String a, String b) {
        try {
            byte[] ab = InMemoryKdcDirectory.userHashKeyMaterialFromPasswordHashHex(a);
            byte[] bb = InMemoryKdcDirectory.userHashKeyMaterialFromPasswordHashHex(b);
            return MessageDigest.isEqual(ab, bb);
        } catch (Exception e) {
            return false;
        }
    }
}
