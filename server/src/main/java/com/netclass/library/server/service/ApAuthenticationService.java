package com.netclass.library.server.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.common.dto.NonRepudiationEvidence;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.security.NonRepudiationService;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

/**
 * AP 安全层：解密 ST、校验 Authenticator、解密 businessPayload、验证客户端 RSA 数字签名。
 */
public final class ApAuthenticationService {

    private static final String LIBRARY_SERVICE = "LIBRARY_SERVICE";
    private static final long AUTH_TIMESTAMP_SKEW_MS = 300_000L;

    private final LibrarySettings settings;
    private final ReplayProtectionService replayProtection;
    private final NonRepudiationService nonRepudiation;

    public ApAuthenticationService(
            LibrarySettings settings,
            ReplayProtectionService replayProtection,
            NonRepudiationService nonRepudiation
    ) {
        this.settings = settings;
        this.replayProtection = replayProtection;
        this.nonRepudiation = nonRepudiation;
    }

    public record ApAuthContext(
            DecryptedTicket ticket,
            BusinessRequest businessRequest,
            NonRepudiationEvidence nonRepudiation
    ) {
    }

    public ApAuthContext authenticate(JsonObject root) throws ApSecurityException {
        requireField(root, "ticketSt");
        requireField(root, "authenticator");
        requireField(root, "businessPayload");
        requireField(root, "clientSignature");
        requireField(root, "requestTimestamp");
        requireField(root, "requestNonce");

        DecryptedTicket ticket = parseTicket(root.get("ticketSt").getAsString());
        AuthenticatorDto auth = parseAuthenticator(root.get("authenticator").getAsString(), ticket);
        replayProtection.verify(auth, ticket.issuedAt());
        BusinessRequest business = parseBusiness(root.get("businessPayload").getAsString(), ticket.sessionKey());

        NonRepudiationEvidence evidence = nonRepudiation.verifyClientRequest(
                ticket.clientId(),
                business,
                root.get("businessPayload").getAsString(),
                root.get("clientSignature").getAsString(),
                root.get("requestTimestamp").getAsLong(),
                root.get("requestNonce").getAsString()
        );
        return new ApAuthContext(ticket, business, evidence);
    }

    private DecryptedTicket parseTicket(String ticketStBase64) throws ApSecurityException {
        JsonObject st = decryptTicketJson(ticketStBase64, settings.libraryMasterKey(), "ST");
        try {
            requireField(st, "clientId");
            requireField(st, "serviceId");
            requireField(st, "userLevel");
            requireField(st, "issuedAt");
            requireField(st, "lifetimeSec");
            requireField(st, "kcV");

            if (!LIBRARY_SERVICE.equals(st.get("serviceId").getAsString())) {
                throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, "ST serviceId mismatch");
            }
            long issuedAt = st.get("issuedAt").getAsLong();
            long lifetimeSec = st.get("lifetimeSec").getAsLong();
            if (System.currentTimeMillis() > issuedAt + lifetimeSec * 1000L) {
                throw new ApSecurityException(StatusCodes.ERR_TICKET_EXPIRED, "ST expired");
            }
            byte[] kcV = Base64.getDecoder().decode(st.get("kcV").getAsString());
            if (!SessionCrypto.isValidSessionKey(kcV)) {
                throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, "kcV key length invalid");
            }
            return new DecryptedTicket(
                    st.get("clientId").getAsString(),
                    st.get("serviceId").getAsString(),
                    st.get("userLevel").getAsInt(),
                    issuedAt,
                    lifetimeSec,
                    kcV
            );
        } catch (ApSecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, "Invalid ST: " + e.getMessage());
        }
    }

    private AuthenticatorDto parseAuthenticator(String authenticatorBase64, DecryptedTicket ticket)
            throws ApSecurityException {
        JsonObject authJson = decryptSessionJson(authenticatorBase64, ticket.sessionKey(), "authenticator");
        try {
            requireField(authJson, "clientId");
            requireField(authJson, "timestamp");
            requireField(authJson, "sequence");
            AuthenticatorDto dto = new AuthenticatorDto(
                    authJson.get("clientId").getAsString(),
                    authJson.get("timestamp").getAsLong(),
                    authJson.get("sequence").getAsInt()
            );
            if (!ticket.clientId().equals(dto.clientId())) {
                throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, "Authenticator clientId mismatch");
            }
            if (Math.abs(System.currentTimeMillis() - dto.timestamp()) > AUTH_TIMESTAMP_SKEW_MS) {
                throw new ApSecurityException(StatusCodes.ERR_REPLAY_DETECTED, "Authenticator timestamp out of window");
            }
            return dto;
        } catch (ApSecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, "Invalid authenticator");
        }
    }

    private BusinessRequest parseBusiness(String businessPayloadBase64, byte[] kcV) throws ApSecurityException {
        JsonObject businessJson = decryptSessionJson(businessPayloadBase64, kcV, "businessPayload");
        try {
            int resourceId = businessJson.has("resourceId") && !businessJson.get("resourceId").isJsonNull()
                    ? businessJson.get("resourceId").getAsInt() : -1;
            int action = businessJson.has("action") && !businessJson.get("action").isJsonNull()
                    ? businessJson.get("action").getAsInt() : 1;
            String resourceHint = businessJson.has("resourceHint") && !businessJson.get("resourceHint").isJsonNull()
                    ? businessJson.get("resourceHint").getAsString() : null;
            Integer levelFilter = businessJson.has("levelFilter") && !businessJson.get("levelFilter").isJsonNull()
                    ? businessJson.get("levelFilter").getAsInt() : null;
            return new BusinessRequest(resourceId, action, resourceHint, levelFilter);
        } catch (Exception e) {
            throw new ApSecurityException(StatusCodes.ERR_BAD_REQUEST, "Invalid business payload");
        }
    }

    private JsonObject decryptTicketJson(String base64, byte[] masterKey, String label) throws ApSecurityException {
        try {
            byte[] cipher = Base64.getDecoder().decode(base64);
            byte[] plain = SessionCrypto.decryptTicket(cipher, masterKey);
            return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (GeneralSecurityException e) {
            throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, label + " decrypt failed");
        } catch (Exception e) {
            throw new ApSecurityException(StatusCodes.ERR_BAD_REQUEST, label + " invalid");
        }
    }

    private JsonObject decryptSessionJson(String base64, byte[] key, String label) throws ApSecurityException {
        try {
            byte[] cipher = Base64.getDecoder().decode(base64);
            byte[] plain = SessionCrypto.unseal(cipher, key);
            return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (SecurityException e) {
            throw new ApSecurityException(StatusCodes.ERR_MAC_INVALID, label + " MAC failed");
        } catch (GeneralSecurityException e) {
            throw new ApSecurityException(StatusCodes.ERR_AUTH_FAILED, label + " decrypt failed");
        } catch (Exception e) {
            throw new ApSecurityException(StatusCodes.ERR_BAD_REQUEST, label + " invalid");
        }
    }

    private static void requireField(JsonObject object, String field) throws ApSecurityException {
        if (!object.has(field) || object.get(field).isJsonNull()) {
            throw new ApSecurityException(StatusCodes.ERR_BAD_REQUEST, "Missing field: " + field);
        }
    }
}
