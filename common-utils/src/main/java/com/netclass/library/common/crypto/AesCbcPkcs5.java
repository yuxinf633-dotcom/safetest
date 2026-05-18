package com.netclass.library.common.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * AES-256-CBC with PKCS5 padding. Wire format: IV (16 bytes) || ciphertext.
 */
public final class AesCbcPkcs5 {

    public static final int KEY_LENGTH_BYTES = 32;
    public static final int IV_LENGTH_BYTES = 16;

    private static final String CIPHER = "AES/CBC/PKCS5Padding";
    private static final String KEY_ALGORITHM = "AES";
    private static final SecureRandom RNG = new SecureRandom();

    private AesCbcPkcs5() {
    }

    public static byte[] randomKey() {
        byte[] key = new byte[KEY_LENGTH_BYTES];
        RNG.nextBytes(key);
        return key;
    }

    public static byte[] normalizeKey(byte[] keyMaterial) {
        if (keyMaterial == null) {
            throw new IllegalArgumentException("key is null");
        }
        if (keyMaterial.length == KEY_LENGTH_BYTES) {
            return keyMaterial.clone();
        }
        if (keyMaterial.length > KEY_LENGTH_BYTES) {
            return Arrays.copyOf(keyMaterial, KEY_LENGTH_BYTES);
        }
        byte[] out = new byte[KEY_LENGTH_BYTES];
        System.arraycopy(keyMaterial, 0, out, 0, keyMaterial.length);
        return out;
    }

    public static byte[] encrypt(byte[] plaintext, byte[] key32) {
        byte[] key = normalizeKey(key32);
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            RNG.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, KEY_ALGORITHM), new IvParameterSpec(iv));
            byte[] ciphertext = cipher.doFinal(plaintext == null ? new byte[0] : plaintext);
            byte[] out = new byte[IV_LENGTH_BYTES + ciphertext.length];
            System.arraycopy(iv, 0, out, 0, IV_LENGTH_BYTES);
            System.arraycopy(ciphertext, 0, out, IV_LENGTH_BYTES, ciphertext.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] decrypt(byte[] ivAndCiphertext, byte[] key32) throws GeneralSecurityException {
        byte[] key = normalizeKey(key32);
        if (ivAndCiphertext == null || ivAndCiphertext.length <= IV_LENGTH_BYTES) {
            throw new GeneralSecurityException("AES ciphertext too short");
        }
        byte[] iv = Arrays.copyOfRange(ivAndCiphertext, 0, IV_LENGTH_BYTES);
        byte[] ciphertext = Arrays.copyOfRange(ivAndCiphertext, IV_LENGTH_BYTES, ivAndCiphertext.length);
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, KEY_ALGORITHM), new IvParameterSpec(iv));
        return cipher.doFinal(ciphertext);
    }
}
