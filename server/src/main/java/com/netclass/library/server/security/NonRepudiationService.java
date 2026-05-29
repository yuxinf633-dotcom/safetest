package com.netclass.library.server.security;

import com.netclass.library.common.crypto.NonRepudiationCanonical;
import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.NonRepudiationEvidence;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.service.ApSecurityException;
import com.netclass.library.common.StatusCodes;

import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.concurrent.ConcurrentHashMap;

public final class NonRepudiationService {

    // AP 请求时间戳允许 5 分钟偏差，超出窗口按重放处理
    private static final long REQUEST_TIMESTAMP_SKEW_MS = 300_000L;
    // 记录近期已使用的 requestNonce，防止同一签名请求被重复提交
    private static final ConcurrentHashMap<String, Long> USED_REQUEST_NONCES = new ConcurrentHashMap<>();

    private final UserPublicKeyRepository userPublicKeys;
    private final PrivateKey serverPrivateKey;
    private final PublicKey serverPublicKey;

    // 从服务配置加载服务端密钥，并注入用户公钥仓库用于客户端验签
    public NonRepudiationService(LibrarySettings settings, UserPublicKeyRepository userPublicKeys) {
        this.userPublicKeys = userPublicKeys;
        this.serverPrivateKey = settings.serverPrivateKey();
        this.serverPublicKey = settings.serverPublicKey();
    }

    // 校验客户端 AP 请求签名、时间窗口和 nonce，成功后返回可入库的不可否认证据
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
        // 时间戳先过窗口校验，再登记 nonce，避免旧请求污染缓存
        rememberRequestNonce(clientId, requestNonce, now);

        // 双方必须使用同一份 canonical 字符串，否则签名验证无法通过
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

    // 用 clientId + nonce 做唯一键，缓存值为过期时间戳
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

    // 缓存规模较小时不主动清理，超过阈值后清掉已过期 nonce
    private static void cleanupExpiredNonces(long now) {
        if (USED_REQUEST_NONCES.size() < 1024) {
            return;
        }
        USED_REQUEST_NONCES.entrySet().removeIf(entry -> entry.getValue() < now);
    }

    // 服务端对 AP 响应签名，客户端可用服务端公钥验证响应确实来自服务器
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

    // 校验已入库的服务端签名，用于审计或管理端回看
    public boolean verifyStoredServerSignature(String serverCanonical, String serverSignature) {
        return RsaDigitalSignature.verifyBase64(serverCanonical, serverSignature, serverPublicKey);
    }

    // 校验已入库的客户端签名，用于证明当时业务请求确实由该用户私钥发出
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

    // 服务端签名结果：签名值、签名时间戳、签名原文
    public record SignedResponse(String serverSignature, long responseTimestamp, String serverCanonical) {
    }
}
