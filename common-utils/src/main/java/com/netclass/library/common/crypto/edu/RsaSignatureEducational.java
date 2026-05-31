package com.netclass.library.common.crypto.edu;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;

/**
 * 教学版 RSA 数字签名核心。
 *
 * <p>这是现在业务链路真正会走到的 RSA 底层实现。它不调用 Java 的 Signature 成品签名器，
 * 而是直接做 RSA 最核心的数学运算：</p>
 *
 * <p>签名：SHA-256(原文) -> 摘要整数 m -> 私钥运算 s = m^d mod n。</p>
 * <p>验签：签名整数 s -> 公钥运算 m' = s^e mod n -> 与 SHA-256(原文) 比较。</p>
 *
 * <p>说明：这是课程设计使用的“教材版 RSA 签名”，目的是展示 RSA 底层模幂运算。
 * 工业标准签名还会加入 PSS/PKCS#1 v1.5 等填充格式。</p>
 */
public final class RsaSignatureEducational {

    private RsaSignatureEducational() {
    }

    /**
     * 使用 RSA 私钥对字节原文做教材版签名。
     *
     * <p>这里会从私钥对象中取出 n 和 d，然后计算 s = m^d mod n。</p>
     */
    public static byte[] sign(byte[] message, PrivateKey privateKey) throws GeneralSecurityException {
        if (!(privateKey instanceof RSAPrivateKey rsaPrivateKey)) {
            throw new GeneralSecurityException("RSA private key required");
        }
        // 签名不直接拿原文做 RSA 运算，而是先做 SHA-256 摘要，避免原文过长。
        byte[] digest = sha256(message);
        BigInteger m = new BigInteger(1, digest);
        BigInteger n = rsaPrivateKey.getModulus();
        BigInteger d = rsaPrivateKey.getPrivateExponent();
        if (m.compareTo(n) >= 0) {
            throw new GeneralSecurityException("message representative too large for RSA modulus");
        }
        // 核心签名公式：s = m^d mod n。这里的 modPow 是我们自己实现的快速模幂。
        BigInteger s = RsaEducationalKeyCodec.modPow(m, d, n);
        return toFixedLength(s, modulusLengthBytes(n));
    }

    /**
     * 使用 RSA 公钥验证教材版签名。
     *
     * <p>这里会从公钥对象中取出 n 和 e，然后计算 m' = s^e mod n。</p>
     */
    public static boolean verify(byte[] message, byte[] signature, PublicKey publicKey) {
        if (!(publicKey instanceof RSAPublicKey rsaPublicKey)) {
            return false;
        }
        try {
            BigInteger n = rsaPublicKey.getModulus();
            BigInteger e = rsaPublicKey.getPublicExponent();
            BigInteger s = new BigInteger(1, signature);
            if (s.compareTo(n) >= 0) {
                return false;
            }
            // 核心验签公式：m' = s^e mod n，再和重新计算出来的摘要比较。
            BigInteger recovered = RsaEducationalKeyCodec.modPow(s, e, n);
            byte[] expected = sha256(message);
            byte[] actual = toFixedLength(recovered, expected.length);
            return MessageDigest.isEqual(expected, actual);
        } catch (RuntimeException | GeneralSecurityException ex) {
            return false;
        }
    }

    /** 便捷入口：按 UTF-8 把字符串转成字节后签名。 */
    public static byte[] signUtf8(String message, PrivateKey privateKey) throws GeneralSecurityException {
        return sign(message.getBytes(StandardCharsets.UTF_8), privateKey);
    }

    /** 便捷入口：按 UTF-8 把字符串转成字节后验签。 */
    public static boolean verifyUtf8(String message, byte[] signature, PublicKey publicKey) {
        return verify(message.getBytes(StandardCharsets.UTF_8), signature, publicKey);
    }

    /** 计算 SHA-256 摘要，签名的不是原文全文，而是原文摘要。 */
    private static byte[] sha256(byte[] message) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(message);
    }

    /** 计算 RSA 模数 n 占多少字节，用来把签名补齐到固定长度。 */
    private static int modulusLengthBytes(BigInteger modulus) {
        return (modulus.bitLength() + 7) / 8;
    }

    /** 把 BigInteger 转成固定长度字节数组，避免前导 0 导致签名长度不稳定。 */
    private static byte[] toFixedLength(BigInteger value, int length) {
        byte[] raw = value.toByteArray();
        if (raw.length == length) {
            return raw;
        }
        if (raw.length == length + 1 && raw[0] == 0) {
            return Arrays.copyOfRange(raw, 1, raw.length);
        }
        byte[] out = new byte[length];
        int copyLen = Math.min(raw.length, length);
        System.arraycopy(raw, raw.length - copyLen, out, length - copyLen, copyLen);
        return out;
    }
}
