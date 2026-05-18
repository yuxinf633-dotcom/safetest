package com.netclass.library.kdc.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.CryptoMode;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ErrorPayload;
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

    public AuthenticationService(KdcSettings settings, KdcDirectory directory) {
        this.settings = settings;
        this.directory = directory;
    }

    public KdcServiceResult process(byte[] payload, boolean externalNetwork) {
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
        String nonce = req.has("nonce") ? req.get("nonce").getAsString() : "";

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
            CryptoMode mode = settings.cryptoMode();
            byte[] kcTgs = SessionCrypto.randomSessionKey(mode);
            long issuedAt = System.currentTimeMillis();
            long lifetimeSec = InMemoryKdcDirectory.DEFAULT_LIFETIME_SEC;

            JsonObject tgtInner = new JsonObject();
            tgtInner.addProperty("clientId", user.userId());
            tgtInner.addProperty("tgsId", TGS_NAME);
            tgtInner.addProperty("issuedAt", issuedAt);
            tgtInner.addProperty("kcTgs", Base64.getEncoder().encodeToString(kcTgs));
            tgtInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] tgtCipher = SessionCrypto.encryptTicket(
                    tgtInner.toString().getBytes(StandardCharsets.UTF_8),
                    settings.tgsMasterKey(),
                    mode
            );

            JsonObject encInner = new JsonObject();
            encInner.addProperty("kcTgs", Base64.getEncoder().encodeToString(kcTgs));
            encInner.addProperty("nonce", nonce);
            encInner.addProperty("tgsName", TGS_NAME);
            encInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] userKey = SessionCrypto.userKeyFromPasswordHashHex(passwordHash, mode);
            byte[] encPartCipher = SessionCrypto.seal(
                    encInner.toString().getBytes(StandardCharsets.UTF_8),
                    userKey,
                    mode
            );

            JsonObject rep = new JsonObject();
            rep.addProperty("ticketTgt", Base64.getEncoder().encodeToString(tgtCipher));
            rep.addProperty("encPart", Base64.getEncoder().encodeToString(encPartCipher));

            DistributedLogger.logEvent("KDC-AS", "EXEC", StatusCodes.SUCCESS, 0,
                    ProtocolConstants.MSG_AS_REP, userId, "TGT issued");
            return new KdcServiceResult(rep.toString().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_AS_REP);
        } catch (Exception e) {
            return err(StatusCodes.ERR_INTERNAL, "ERR_AS_INTERNAL", e.getMessage());
        }
    }

    private static KdcServiceResult err(ErrorPayload p) {
        return new KdcServiceResult(p.toJsonBytes(), ProtocolConstants.MSG_ERR);
    }

    private static KdcServiceResult err(int status, String code, String message) {
        return err(ErrorPayload.of(status, code, message));
    }

    private static boolean constantTimeHexEquals(String a, String b) {
        try {
            byte[] ab = InMemoryKdcDirectory.userAesKeyFromPasswordHashHex(a);
            byte[] bb = InMemoryKdcDirectory.userAesKeyFromPasswordHashHex(b);
            return MessageDigest.isEqual(ab, bb);
        } catch (Exception e) {
            return false;
        }
    }
}
