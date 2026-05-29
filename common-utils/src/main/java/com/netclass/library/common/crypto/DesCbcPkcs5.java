package com.netclass.library.common.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * DES-CBC with PKCS5 padding. The wire value is IV || ciphertext.
 *
 * <p>课堂演示 S 盒与 16 轮 Feistel 见 {@link com.netclass.library.common.crypto.edu.DesCoreEducational}；
 * 本类为业务路径，调用 JDK {@link javax.crypto.Cipher}。</p>
 */
public final class DesCbcPkcs5 {

    
    public static final int KEY_LENGTH_BYTES = 8;   //DES key 长度是 8 字节
    public static final int IV_LENGTH_BYTES = 8;    //CBC 模式需要 8 字节 IV

    private static final String CIPHER = "DES/CBC/PKCS5Padding";
    private static final String KEY_ALGORITHM = "DES";
    private static final SecureRandom RNG = new SecureRandom();

    private DesCbcPkcs5() {
    }

    //生成 8 字节 DES key
    public static byte[] randomKey() {
        byte[] key = new byte[KEY_LENGTH_BYTES];
        RNG.nextBytes(key);
        return key;
    }

    //随机生成 8 字节 IV，用 DES-CBC-PKCS5Padding 加密，返回 IV + 密文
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

    //从 IV + 密文里拆出 IV 和密文，再用同一个 key 解密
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

    //确保 key 是 8 字节
    private static void validateKey(byte[] key8) {
        if (key8 == null || key8.length != KEY_LENGTH_BYTES) {
            throw new IllegalArgumentException("DES key must be 8 bytes");
        }
    }
}
