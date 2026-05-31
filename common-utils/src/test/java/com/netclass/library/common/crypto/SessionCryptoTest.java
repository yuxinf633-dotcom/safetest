package com.netclass.library.common.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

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

    @Test
    void manualDesEcbRoundTripsArbitraryPlaintextLengths() throws Exception {
        byte[] key = DesCbcPkcs5.randomKey();
        byte[][] samples = {
                new byte[0],
                "12345678".getBytes(StandardCharsets.UTF_8),
                "{\"clientId\":\"20260002\",\"timestamp\":123456789}".getBytes(StandardCharsets.UTF_8)
        };

        for (byte[] plain : samples) {
            byte[] ciphertext = DesCbcPkcs5.encrypt(plain, key);
            assertEquals(0, ciphertext.length % DesCbcPkcs5.BLOCK_LENGTH_BYTES);
            assertArrayEquals(plain, DesCbcPkcs5.decrypt(ciphertext, key));
        }
    }

    @Test
    void manualDesCoreMatchesStandardKnownVector() {
        byte[] key = HexFormat.of().parseHex("133457799bbcdff1");
        byte[] plain = HexFormat.of().parseHex("0123456789abcdef");
        byte[] expectedCiphertext = HexFormat.of().parseHex("85e813540f0ab405");

        assertArrayEquals(expectedCiphertext,
                com.netclass.library.common.crypto.edu.DesCoreEducational.encryptBlock(plain, key));
        assertArrayEquals(plain,
                com.netclass.library.common.crypto.edu.DesCoreEducational.decryptBlock(expectedCiphertext, key));
    }
}
