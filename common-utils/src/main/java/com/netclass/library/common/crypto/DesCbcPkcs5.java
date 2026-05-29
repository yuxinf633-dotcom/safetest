/**
 * DesCbcPkcs5 - 课设固定对称算法 DES/CBC/PKCS5Padding
 *
 * 线路上格式：IV(8 字节) || 密文。密钥固定 8 字节。
 */
package com.netclass.library.common.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

public final class DesCbcPkcs5 {

    //DES key 长度是 8 字节
    public static final int KEY_LENGTH_BYTES = 8;
    public static final int IV_LENGTH_BYTES = 8;

    private static final String CIPHER = "DES/CBC/PKCS5Padding";
    private static final String KEY_ALGORITHM = "DES";
    private static final SecureRandom RNG = new SecureRandom();

    private DesCbcPkcs5() {
    }

    /** 生成 8 字节随机会话密钥 */
    public static byte[] randomKey() {
        byte[] key = new byte[KEY_LENGTH_BYTES];
        RNG.nextBytes(key);
        return key;
    }

    public static byte[] encrypt(byte[] plaintext, byte[] key8) {
        validateKey(key8);
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            RNG.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key8, KEY_ALGORITHM), new IvParameterSpec(iv));
            byte[] ciphertext = cipher.doFinal(plaintext == null ? new byte[0] : plaintext);

            byte[] out = new byte[IV_LENGTH_BYTES + ciphertext.length];
            System.arraycopy(iv, 0, out, 0, IV_LENGTH_BYTES);
            System.arraycopy(ciphertext, 0, out, IV_LENGTH_BYTES, ciphertext.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] decrypt(byte[] ivAndCiphertext, byte[] key8) throws GeneralSecurityException {
        validateKey(key8);
        if (ivAndCiphertext == null || ivAndCiphertext.length <= IV_LENGTH_BYTES) {
            throw new GeneralSecurityException("DES ciphertext too short");
        }
        byte[] iv = Arrays.copyOfRange(ivAndCiphertext, 0, IV_LENGTH_BYTES);
        byte[] ciphertext = Arrays.copyOfRange(ivAndCiphertext, IV_LENGTH_BYTES, ivAndCiphertext.length);

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key8, KEY_ALGORITHM), new IvParameterSpec(iv));
        return cipher.doFinal(ciphertext);
    }

    private static void validateKey(byte[] key8) {
        if (key8 == null || key8.length != KEY_LENGTH_BYTES) {
            throw new IllegalArgumentException("DES key must be 8 bytes");
        }
    }
}
