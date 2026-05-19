package com.netclass.library.common.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionCryptoTest {

    @Test
    void desSealRoundTrip() throws Exception {
        byte[] key = DesCbcPkcs5.randomKey();
        byte[] plain = "legacy".getBytes();
        byte[] sealed = SessionCrypto.seal(plain, key);
        byte[] back = SessionCrypto.unseal(sealed, key);
        assertArrayEquals(plain, back);
    }

    @Test
    void userKeyFromPasswordHashHexUsesDesKeyLength() {
        String hash = "a".repeat(64);
        byte[] key = SessionCrypto.userKeyFromPasswordHashHex(hash);
        assertTrue(SessionCrypto.isValidSessionKey(key));
        assertEquals(DesCbcPkcs5.KEY_LENGTH_BYTES, key.length);
    }
}
