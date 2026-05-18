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
import com.netclass.library.kdc.directory.KdcDirectory;
import com.netclass.library.kdc.directory.KdcUserRecord;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

/**
 * TGS 票据授权：校验 TGT + Authenticator，签发 ST。
 */
public final class TicketGrantingService {

    private static final String LIBRARY_SERVICE = "LIBRARY_SERVICE";
    private static final long AUTH_TIMESTAMP_SKEW_MS = 300_000L;
    private static final long ST_LIFETIME_SEC = 30L * 60L;

    private final KdcSettings settings;
    private final KdcDirectory directory;

    public TicketGrantingService(KdcSettings settings, KdcDirectory directory) {
        this.settings = settings;
        this.directory = directory;
    }

    public KdcServiceResult process(byte[] payload, boolean externalNetwork) {
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "TGS_REQ not JSON");
        }
        if (!req.has("ticketTgt")) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "TGS_REQ missing ticketTgt");
        }
        String target = req.has("targetService") ? req.get("targetService").getAsString() : "";
        if (!LIBRARY_SERVICE.equals(target)) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_BAD_TARGET", "targetService must be LIBRARY_SERVICE");
        }

        byte[] tgtBytes;
        try {
            tgtBytes = Base64.getDecoder().decode(req.get("ticketTgt").getAsString());
        } catch (IllegalArgumentException e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "ticketTgt base64");
        }

        CryptoMode mode = settings.cryptoMode();
        byte[] tgtPlain;
        try {
            tgtPlain = SessionCrypto.decryptTicket(tgtBytes, settings.tgsMasterKey(), mode);
        } catch (GeneralSecurityException e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "TGT decrypt");
        }

        JsonObject tgt;
        try {
            tgt = JsonParser.parseString(new String(tgtPlain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "TGT JSON");
        }
        if (!tgt.has("clientId") || !tgt.has("issuedAt") || !tgt.has("lifetimeSec") || !tgt.has("kcTgs")) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "TGT fields");
        }

        String clientId = tgt.get("clientId").getAsString();
        long issuedAt = tgt.get("issuedAt").getAsLong();
        long lifetimeSec = tgt.get("lifetimeSec").getAsLong();
        long now = System.currentTimeMillis();
        if (now > issuedAt + lifetimeSec * 1000L) {
            return err(StatusCodes.ERR_TICKET_EXPIRED, "ERR_TGT_EXPIRED", "TGT lifetime");
        }

        if (externalNetwork && !settings.externalRateLimiter().tryAcquire(clientId)) {
            return err(ErrorPayload.freqLimit());
        }

        byte[] kcTgs;
        try {
            kcTgs = Base64.getDecoder().decode(tgt.get("kcTgs").getAsString());
        } catch (Exception e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "kcTgs in TGT");
        }
        if (!SessionCrypto.isValidSessionKey(kcTgs, mode)) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "kcTgs key length invalid");
        }

        String authErr = verifyAuthenticator(req, clientId, kcTgs, now);
        if (authErr != null) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGS_AUTH_FAILED", authErr);
        }

        if (directory.isRevoked(clientId)) {
            return err(StatusCodes.ERR_TICKET_EXPIRED, "ERR_TICKET_REVOKED", "account tickets revoked");
        }
        var userOpt = directory.findUser(clientId);
        if (userOpt.isEmpty()) {
            return err(StatusCodes.ERR_USER_NOT_FOUND, "ERR_USER_NOT_FOUND", clientId);
        }
        KdcUserRecord user = userOpt.get();

        try {
            byte[] kcV = SessionCrypto.randomSessionKey(mode);
            long stIssued = System.currentTimeMillis();
            long stLifetime = Math.min(lifetimeSec, ST_LIFETIME_SEC);

            JsonObject stInner = new JsonObject();
            stInner.addProperty("clientId", user.userId());
            stInner.addProperty("serviceId", LIBRARY_SERVICE);
            stInner.addProperty("userLevel", user.userLevel());
            stInner.addProperty("issuedAt", stIssued);
            stInner.addProperty("kcV", Base64.getEncoder().encodeToString(kcV));
            stInner.addProperty("lifetimeSec", stLifetime);

            byte[] stCipher = SessionCrypto.encryptTicket(
                    stInner.toString().getBytes(StandardCharsets.UTF_8),
                    settings.libraryMasterKey(),
                    mode
            );

            JsonObject encInner = new JsonObject();
            encInner.addProperty("kcV", Base64.getEncoder().encodeToString(kcV));
            encInner.addProperty("serviceName", LIBRARY_SERVICE);
            encInner.addProperty("lifetimeSec", stLifetime);

            byte[] encPartCipher = SessionCrypto.seal(
                    encInner.toString().getBytes(StandardCharsets.UTF_8),
                    kcTgs,
                    mode
            );

            JsonObject rep = new JsonObject();
            rep.addProperty("ticketSt", Base64.getEncoder().encodeToString(stCipher));
            rep.addProperty("encPart", Base64.getEncoder().encodeToString(encPartCipher));

            DistributedLogger.logEvent("KDC-TGS", "EXEC", StatusCodes.SUCCESS, 0,
                    ProtocolConstants.MSG_TGS_REP, clientId, "ST issued");
            return new KdcServiceResult(rep.toString().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_TGS_REP);
        } catch (Exception e) {
            return err(StatusCodes.ERR_INTERNAL, "ERR_TGS_INTERNAL", e.getMessage());
        }
    }

    private String verifyAuthenticator(JsonObject req, String clientIdFromTgt, byte[] kcTgs, long now) {
        if (!req.has("authenticator")) {
            return "missing authenticator";
        }
        String authB64 = req.get("authenticator").getAsString();
        if (authB64 == null || authB64.isBlank()) {
            return "empty authenticator";
        }
        try {
            byte[] authCipher = Base64.getDecoder().decode(authB64);
            byte[] plain = SessionCrypto.unseal(authCipher, kcTgs, settings.cryptoMode());
            JsonObject auth = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!auth.has("clientId") || !auth.has("timestamp")) {
                return "authenticator JSON missing clientId/timestamp";
            }
            if (!clientIdFromTgt.equals(auth.get("clientId").getAsString())) {
                return "authenticator clientId does not match TGT";
            }
            long ts = auth.get("timestamp").getAsLong();
            if (Math.abs(now - ts) > AUTH_TIMESTAMP_SKEW_MS) {
                return "authenticator timestamp out of skew window";
            }
            return null;
        } catch (Exception e) {
            return "authenticator invalid: " + e.getMessage();
        }
    }

    private static KdcServiceResult err(ErrorPayload p) {
        return new KdcServiceResult(p.toJsonBytes(), ProtocolConstants.MSG_ERR);
    }

    private static KdcServiceResult err(int status, String code, String message) {
        return err(ErrorPayload.of(status, code, message));
    }
}
