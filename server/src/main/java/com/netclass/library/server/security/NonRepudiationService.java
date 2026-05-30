package com.netclass.library.server.security;

import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.NonRepudiationCanonical;
import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.NonRepudiationEvidence;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.service.ApSecurityException;

import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RSA 双向不可否认服务。
 *
 * <p>客户端请求要用客户端私钥签名，服务端用客户端公钥验签；
 * 服务端响应要用服务端私钥签名，客户端或审计模块可以用服务端公钥验签。
 * 这样双方都不能轻易否认自己发过对应请求或响应。</p>
 */
public final class NonRepudiationService {

    private static final long REQUEST_TIMESTAMP_SKEW_MS = 300_000L;
    private static final ConcurrentHashMap<String, Long> USED_REQUEST_NONCES = new ConcurrentHashMap<>();

    private final UserPublicKeyRepository userPublicKeys;
    private final PrivateKey serverPrivateKey;
    private final PublicKey serverPublicKey;

    /** 从服务端配置加载服务端 RSA 密钥对，并注入用户公钥仓库用于验证客户端签名。 */
    public NonRepudiationService(LibrarySettings settings, UserPublicKeyRepository userPublicKeys) {
        this.userPublicKeys = userPublicKeys;
        this.serverPrivateKey = settings.serverPrivateKey();
        this.serverPublicKey = settings.serverPublicKey();
    }

    /**
     * 验证客户端 AP 请求签名、请求时间戳和 requestNonce。
     *
     * <p>验签通过后会返回可写入审计表的证据：签名值、签名原文、时间戳和 nonce。</p>
     */
    public NonRepudiationEvidence verifyClientRequest(
            String clientId,
            BusinessRequest business,
            String businessPayloadB64,
            String clientSignature,
            long requestTimestamp,
            String requestNonce
    ) throws ApSecurityException {
        if (clientSignature == null || clientSignature.isBlank()) {
            throw new ApSecurityException(StatusCodes.ERR_SIGNATURE_INVALID, "Missing clientSignature");
        }
        if (requestNonce == null || requestNonce.isBlank()) {
            throw new ApSecurityException(StatusCodes.ERR_SIGNATURE_INVALID, "Missing requestNonce");
        }
        if (requestTimestamp <= 0) {
            throw new ApSecurityException(StatusCodes.ERR_SIGNATURE_INVALID, "Invalid requestTimestamp");
        }
        long now = System.currentTimeMillis();
        if (Math.abs(now - requestTimestamp) > REQUEST_TIMESTAMP_SKEW_MS) {
            throw new ApSecurityException(StatusCodes.ERR_REPLAY_DETECTED, "requestTimestamp out of window");
        }

        // 先过时间窗口，再登记 nonce，避免超时旧请求污染 nonce 缓存。
        rememberRequestNonce(clientId, requestNonce, now);

        // 双方必须使用完全相同的 canonical 字符串，否则 RSA 签名无法验过。
        String canonical = NonRepudiationCanonical.clientRequest(
                clientId,
                business.action(),
                business.resourceId(),
                business.resourceHint(),
                requestTimestamp,
                requestNonce,
                businessPayloadB64
        );

        String pem = userPublicKeys.findPublicKeyPem(clientId)
                .orElseThrow(() -> new ApSecurityException(StatusCodes.ERR_SIGNATURE_INVALID,
                        "No RSA public key registered for user: " + clientId));
        try {
            PublicKey publicKey = RsaDigitalSignature.loadPublicKeyPem(pem);
            if (!RsaDigitalSignature.verifyBase64(canonical, clientSignature, publicKey)) {
                throw new ApSecurityException(StatusCodes.ERR_SIGNATURE_INVALID, "clientSignature verification failed");
            }
        } catch (GeneralSecurityException e) {
            throw new ApSecurityException(StatusCodes.ERR_SIGNATURE_INVALID, "client public key invalid");
        }

        return new NonRepudiationEvidence(clientSignature, requestTimestamp, requestNonce, businessPayloadB64, canonical);
    }

    /** 用 clientId + nonce 做唯一键，重复提交同一个 nonce 就判定为重放。 */
    private static void rememberRequestNonce(String clientId, String requestNonce, long now) throws ApSecurityException {
        cleanupExpiredNonces(now);
        String key = clientId + "|" + requestNonce;
        Long previous = USED_REQUEST_NONCES.putIfAbsent(key, now + REQUEST_TIMESTAMP_SKEW_MS);
        if (previous != null && previous >= now) {
            throw new ApSecurityException(StatusCodes.ERR_REPLAY_DETECTED, "requestNonce replayed");
        }
        if (previous != null) {
            USED_REQUEST_NONCES.put(key, now + REQUEST_TIMESTAMP_SKEW_MS);
        }
    }

    /** nonce 缓存超过阈值时清理过期项。 */
    private static void cleanupExpiredNonces(long now) {
        if (USED_REQUEST_NONCES.size() < 1024) {
            return;
        }
        USED_REQUEST_NONCES.entrySet().removeIf(entry -> entry.getValue() < now);
    }

    /** 服务端对 AP 响应签名，证明响应确实来自 Library Server。 */
    public SignedResponse signServerResponse(String clientId, int action, int status, String plainResponseJson) {
        long responseTimestamp = System.currentTimeMillis();
        String canonical = NonRepudiationCanonical.serverResponse(
                clientId, action, status, responseTimestamp, plainResponseJson);
        try {
            String signature = RsaDigitalSignature.signBase64(canonical, serverPrivateKey);
            return new SignedResponse(signature, responseTimestamp, canonical);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Server RSA signing failed", e);
        }
    }

    /** 复核已经入库的服务端签名，用于管理员查看审计日志。 */
    public boolean verifyStoredServerSignature(String serverCanonical, String serverSignature) {
        return RsaDigitalSignature.verifyBase64(serverCanonical, serverSignature, serverPublicKey);
    }

    /** 复核已经入库的客户端签名，证明当时请求确实由该用户私钥发出。 */
    public boolean verifyStoredClientSignature(String userId, String clientCanonical, String clientSignature) {
        return userPublicKeys.findPublicKeyPem(userId).map(pem -> {
            try {
                PublicKey key = RsaDigitalSignature.loadPublicKeyPem(pem);
                return RsaDigitalSignature.verifyBase64(clientCanonical, clientSignature, key);
            } catch (GeneralSecurityException e) {
                return false;
            }
        }).orElse(false);
    }

    /** 服务端签名结果：签名值、签名时间戳、签名原文。 */
    public record SignedResponse(String serverSignature, long responseTimestamp, String serverCanonical) {
    }
}
