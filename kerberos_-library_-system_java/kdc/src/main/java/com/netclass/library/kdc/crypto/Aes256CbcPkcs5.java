package com.netclass.library.kdc.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * AES-256-CBC + PKCS5 padding, IV prepended (16 || ciphertext). Keys must be 16/24/32 bytes; we use 32.
 */
public final class Aes256CbcPkcs5 {

    private static final int IV_LEN = 16;
    private static final String CIPHER = "AES/CBC/PKCS5Padding";
    private static final SecureRandom RNG = new SecureRandom();

    private Aes256CbcPkcs5() {
    }

    public static byte[] encrypt(byte[] plaintext, byte[] key32) {
        if (key32.length != 32) {
            throw new IllegalArgumentException("AES-256 key must be 32 bytes");
        }
        try {
            byte[] iv = new byte[IV_LEN];
            RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance(CIPHER);
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key32, "AES"), new IvParameterSpec(iv));
            byte[] ct = c.doFinal(plaintext);
            byte[] out = new byte[IV_LEN + ct.length];
            System.arraycopy(iv, 0, out, 0, IV_LEN);
            System.arraycopy(ct, 0, out, IV_LEN, ct.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] decrypt(byte[] ivAndCiphertext, byte[] key32) throws GeneralSecurityException {
        if (key32.length != 32) {
            throw new IllegalArgumentException("AES-256 key must be 32 bytes");
        }
        if (ivAndCiphertext == null || ivAndCiphertext.length < IV_LEN + 16) {
            throw new GeneralSecurityException("ciphertext too short");
        }
        byte[] iv = Arrays.copyOfRange(ivAndCiphertext, 0, IV_LEN);
        byte[] ct = Arrays.copyOfRange(ivAndCiphertext, IV_LEN, ivAndCiphertext.length);
        Cipher c = Cipher.getInstance(CIPHER);
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key32, "AES"), new IvParameterSpec(iv));
        return c.doFinal(ct);
    }
}
