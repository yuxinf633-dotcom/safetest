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
 * AP 安全认证层。
 *
 * <p>客户端已经从 TGS 拿到 ST 以后，会把 ST、Authenticator、业务载荷和 RSA 签名一起发给 Library Server。
 * 这个类负责把这些东西拆开并验证：ST 是否属于图书馆服务、票据是否过期、Authenticator 是否匹配、
 * 业务载荷能否用会话密钥解密、客户端签名是否可信。</p>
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

    /**
     * AP 认证成功后的上下文。
     *
     * <p>后面的业务层不再重新解密票据，而是直接使用这里得到的用户身份、业务请求和不可否认证据。</p>
     */
    public record ApAuthContext(
            DecryptedTicket ticket,
            BusinessRequest businessRequest,
            NonRepudiationEvidence nonRepudiation
    ) {
    }

    /**
     * AP_REQ 的总认证入口。
     *
     * <p>执行顺序是：检查字段 -> 解密 ST -> 解密 Authenticator -> 防重放 ->
     * 解密业务请求 -> 验证客户端 RSA 签名。任何一步失败都会抛出安全异常。</p>
     */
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

    /** 解密并校验服务票据 ST，确认它确实是发给 LIBRARY_SERVICE 的有效票据。 */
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

    /** 用 ST 里的会话密钥 Kc_v 解密 Authenticator，并校验客户端身份和时间窗口。 */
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

    /** 解密客户端真正想做的业务动作，例如查询、借阅、审核、用户管理等。 */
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

    /** 用图书馆服务主密钥解密 ST。ST 是 TGS 发给 Library Server 的，客户端不能解开。 */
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

    /** 用会话密钥解密 Authenticator 或业务载荷，并顺便校验封装里的 MAC。 */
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

    /** 检查 AP_REQ 必填字段，缺字段就直接拒绝，避免后面空指针或绕过认证。 */
    private static void requireField(JsonObject object, String field) throws ApSecurityException {
        if (!object.has(field) || object.get(field).isJsonNull()) {
            throw new ApSecurityException(StatusCodes.ERR_BAD_REQUEST, "Missing field: " + field);
        }
    }
}
