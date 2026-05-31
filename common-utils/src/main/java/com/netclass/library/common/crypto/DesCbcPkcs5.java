package com.netclass.library.common.crypto;

import com.netclass.library.common.crypto.edu.DesCoreEducational;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * 自实现 DES/ECB/NoPadding 对称加密封装。
 *
 * <p>类名保留为 {@code DesCbcPkcs5} 是为了兼容现有 AS/TGS/AP 调用代码。内部已经不再使用 CBC、
 * PKCS5Padding 或 JDK {@code Cipher}，而是调用本项目完整实现的 DES 单块算法。</p>
 *
 * <p>线路格式为：明文长度(4 字节) || 明文 || 末尾补零，然后逐个 8 字节块做 DES-ECB。
 * 长度前缀和补零由本类处理，DES 核心本身使用 NoPadding。</p>
 */
public final class DesCbcPkcs5 {

    /** DES 密钥长度：8 字节。 */
    public static final int KEY_LENGTH_BYTES = 8;

    /** DES 分组长度：8 字节。 */
    public static final int BLOCK_LENGTH_BYTES = 8;

    private static final int LENGTH_PREFIX_BYTES = Integer.BYTES;
    private static final SecureRandom RNG = new SecureRandom();

    private DesCbcPkcs5() {
    }

    /** 生成 8 字节随机 DES 会话密钥。 */
    public static byte[] randomKey() {
        byte[] key = new byte[KEY_LENGTH_BYTES];
        RNG.nextBytes(key);
        return key;
    }

    /**
     * 使用自实现 DES-ECB-NoPadding 加密。
     *
     * <p>为了让 JSON 等任意长度数据仍可直接调用，先写入 4 字节明文长度，再在末尾补零到 8 字节整数倍。</p>
     */
    public static byte[] encrypt(byte[] plaintext, byte[] key8) {
        validateKey(key8);
        byte[] framed = framePlaintext(plaintext == null ? new byte[0] : plaintext);
        byte[] ciphertext = new byte[framed.length];
        for (int offset = 0; offset < framed.length; offset += BLOCK_LENGTH_BYTES) {
            byte[] block = Arrays.copyOfRange(framed, offset, offset + BLOCK_LENGTH_BYTES);
            byte[] encrypted = DesCoreEducational.encryptBlock(block, key8);
            System.arraycopy(encrypted, 0, ciphertext, offset, BLOCK_LENGTH_BYTES);
        }
        return ciphertext;
    }

    /** 使用自实现 DES-ECB-NoPadding 解密，并按长度前缀还原原始明文。 */
    public static byte[] decrypt(byte[] ciphertext, byte[] key8) throws GeneralSecurityException {
        validateKey(key8);
        validateCiphertext(ciphertext);

        byte[] framed = new byte[ciphertext.length];
        for (int offset = 0; offset < ciphertext.length; offset += BLOCK_LENGTH_BYTES) {
            byte[] block = Arrays.copyOfRange(ciphertext, offset, offset + BLOCK_LENGTH_BYTES);
            byte[] decrypted = DesCoreEducational.decryptBlock(block, key8);
            System.arraycopy(decrypted, 0, framed, offset, BLOCK_LENGTH_BYTES);
        }
        return unframePlaintext(framed);
    }

    private static byte[] framePlaintext(byte[] plaintext) {
        int requiredBytes = LENGTH_PREFIX_BYTES + plaintext.length;
        int framedBytes = ((requiredBytes + BLOCK_LENGTH_BYTES - 1) / BLOCK_LENGTH_BYTES) * BLOCK_LENGTH_BYTES;
        byte[] framed = new byte[framedBytes];
        ByteBuffer.wrap(framed).order(BIG_ENDIAN).putInt(plaintext.length).put(plaintext);
        return framed;
    }

    private static byte[] unframePlaintext(byte[] framed) throws GeneralSecurityException {
        int plaintextLength = ByteBuffer.wrap(framed).order(BIG_ENDIAN).getInt();
        if (plaintextLength < 0 || plaintextLength > framed.length - LENGTH_PREFIX_BYTES) {
            throw new GeneralSecurityException("DES plaintext length prefix invalid");
        }
        for (int i = LENGTH_PREFIX_BYTES + plaintextLength; i < framed.length; i++) {
            if (framed[i] != 0) {
                throw new GeneralSecurityException("DES zero padding invalid");
            }
        }
        return Arrays.copyOfRange(framed, LENGTH_PREFIX_BYTES, LENGTH_PREFIX_BYTES + plaintextLength);
    }

    private static void validateCiphertext(byte[] ciphertext) throws GeneralSecurityException {
        if (ciphertext == null || ciphertext.length == 0 || ciphertext.length % BLOCK_LENGTH_BYTES != 0) {
            throw new GeneralSecurityException("DES-ECB ciphertext must contain complete 8-byte blocks");
        }
    }

    /** 确保 DES key 正好是 8 字节。 */
    private static void validateKey(byte[] key8) {
        if (key8 == null || key8.length != KEY_LENGTH_BYTES) {
            throw new IllegalArgumentException("DES key must be 8 bytes");
        }
    }
}
