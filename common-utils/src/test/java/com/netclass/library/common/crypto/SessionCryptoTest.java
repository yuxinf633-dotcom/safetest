package com.netclass.library.common.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionCryptoTest {

    @Test
    void aesSealRoundTrip() throws Exception {
        byte[] key = AesCbcPkcs5.randomKey();
        byte[] plain = "session-payload".getBytes();
        byte[] sealed = SessionCrypto.seal(plain, key, CryptoMode.AES);
        byte[] back = SessionCrypto.unseal(sealed, key, CryptoMode.AES);
        assertArrayEquals(plain, back);
    }

    @Test
    void desSealRoundTrip() throws Exception {
        byte[] key = DesCbcPkcs5.randomKey();
        byte[] plain = "legacy".getBytes();
        byte[] sealed = SessionCrypto.seal(plain, key, CryptoMode.DES);
        byte[] back = SessionCrypto.unseal(sealed, key, CryptoMode.DES);
        assertArrayEquals(plain, back);
    }

    @Test
    void userKeyFromPasswordHashHex() {
        String hash = "a".repeat(64);
        byte[] aesKey = SessionCrypto.userKeyFromPasswordHashHex(hash, CryptoMode.AES);
        assertTrue(SessionCrypto.isValidSessionKey(aesKey, CryptoMode.AES));
    }
}
