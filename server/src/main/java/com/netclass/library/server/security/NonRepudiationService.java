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

public final class NonRepudiationService {

    private final UserPublicKeyRepository userPublicKeys;
    private final PrivateKey serverPrivateKey;
    private final PublicKey serverPublicKey;

    public NonRepudiationService(LibrarySettings settings, UserPublicKeyRepository userPublicKeys) {
        this.userPublicKeys = userPublicKeys;
        this.serverPrivateKey = settings.serverPrivateKey();
        this.serverPublicKey = settings.serverPublicKey();
    }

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

    public boolean verifyStoredServerSignature(
            String clientId,
            int action,
            int status,
            long responseTimestamp,
            String plainResponseJson,
            String serverSignature
    ) {
        String canonical = NonRepudiationCanonical.serverResponse(
                clientId, action, status, responseTimestamp, plainResponseJson);
        return RsaDigitalSignature.verifyBase64(canonical, serverSignature, serverPublicKey);
    }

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

    public PublicKey serverPublicKeyForAudit() {
        return serverPublicKey;
    }

    public record SignedResponse(String serverSignature, long responseTimestamp, String serverCanonical) {
    }
}
