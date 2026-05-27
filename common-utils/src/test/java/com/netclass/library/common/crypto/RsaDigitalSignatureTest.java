package com.netclass.library.common.crypto;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RsaDigitalSignatureTest {

    @Test
    void signAndVerifyRoundTrip() throws Exception {
        KeyPair pair = RsaDigitalSignature.generateKeyPair();
        String canonical = NonRepudiationCanonical.clientRequest(
                "20260001", 1, 1001, null, 1_700_000_000_000L, "nonce-1", "business-b64");
        String signature = RsaDigitalSignature.signBase64(canonical, pair.getPrivate());
        assertTrue(RsaDigitalSignature.verifyBase64(canonical, signature, pair.getPublic()));
        assertFalse(RsaDigitalSignature.verifyBase64(canonical + "x", signature, pair.getPublic()));
    }
}
