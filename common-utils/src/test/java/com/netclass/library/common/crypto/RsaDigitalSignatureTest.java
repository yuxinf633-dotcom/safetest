package com.netclass.library.common.crypto;

import org.junit.jupiter.api.Test;

import java.security.PrivateKey;
import java.security.PublicKey;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RsaDigitalSignatureTest {

    @Test
    void educationalRsaSignatureRoundTrips() throws Exception {
        PrivateKey privateKey = RsaDigitalSignature.loadPrivateKeyPem(
                RsaKeyResources.readClasspathPem("rsa-seed/server-private.pem"));
        PublicKey publicKey = RsaDigitalSignature.loadPublicKeyPem(
                RsaKeyResources.readClasspathPem("rsa-seed/server-public.pem"));

        String canonical = "client=20260001|action=1|status=200|payload=hello";
        String signature = RsaDigitalSignature.signBase64(canonical, privateKey);

        assertTrue(RsaDigitalSignature.verifyBase64(canonical, signature, publicKey));
        assertFalse(RsaDigitalSignature.verifyBase64(canonical + "|tampered", signature, publicKey));
    }
}
