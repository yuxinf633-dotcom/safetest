package com.netclass.library.common.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * DES/CBC/PKCS5Padding 对称加密封装。
 *
 * <p>线路上传输格式为：IV(8 字节) || 密文。密钥固定为 8 字节，符合 DES 要求。</p>
 *
 * <p>课堂演示版的 DES 轮函数、S 盒、16 轮 Feistel 过程在
 * {@link com.netclass.library.common.crypto.edu.DesCoreEducational}。
 * 本类是 AS/TGS/AP 业务链路实际使用的 DES 封装，底层调用 JDK Cipher。</p>
 */
public final class DesCbcPkcs5 {

    /** DES 密钥长度：8 字节。 */
    public static final int KEY_LENGTH_BYTES = 8;

    /** CBC 模式 IV 长度：8 字节。 */
    public static final int IV_LENGTH_BYTES = 8;

    private static final String CIPHER = "DES/CBC/PKCS5Padding";
    private static final String KEY_ALGORITHM = "DES";
    private static final SecureRandom RNG = new SecureRandom();

    private DesCbcPkcs5() {
    }

    /** 生成 8 字节随机 DES 会话密钥。 */
    public static byte[] randomKey() {
        byte[] key = new byte[KEY_LENGTH_BYTES];
        RNG.nextBytes(key);
        return key;
    }

    /** 使用 DES-CBC-PKCS5Padding 加密明文，返回 IV || 密文。 */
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

    /** 从 IV || 密文中拆出 IV 和密文，再用同一把 DES key 解密。 */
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

    /** 确保 DES key 正好是 8 字节。 */
    private static void validateKey(byte[] key8) {
        if (key8 == null || key8.length != KEY_LENGTH_BYTES) {
            throw new IllegalArgumentException("DES key must be 8 bytes");
        }
    }
}
