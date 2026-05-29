package com.netclass.library.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA-SHA256 数字签名工具，用于 AP 阶段双向不可否认。
 *
 * <p>客户端使用自己的私钥对 AP_REQ 签名，服务端用 KDC 用户表登记的公钥验签；
 * 服务端返回 AP_REP 时使用服务端私钥签名，客户端使用服务端公钥验签。</p>
 *
 * <p>业务链路使用 JDK 的 Signature/KeyPairGenerator，保证 PEM 密钥和
 * SHA256withRSA 签名格式兼容。课堂演示用的 p/q/n/e/d、求 d、模幂运算在
 * {@link com.netclass.library.common.crypto.edu.RsaCoreEducational}。</p>
 */
public final class RsaDigitalSignature {

    /** 默认 RSA 密钥长度：2048 位。 */
    public static final int DEFAULT_KEY_SIZE = 2048;

    private static final String SIGN_ALG = "SHA256withRSA";
    private static final String KEY_ALG = "RSA";

    private RsaDigitalSignature() {
    }

    /** 生成默认 2048 位 RSA 密钥对。 */
    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(KEY_ALG);
            generator.initialize(DEFAULT_KEY_SIZE);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 将私钥编码为 PKCS#8 PEM 文本，便于写入配置或资源文件。 */
    public static String toPemPrivate(PrivateKey privateKey) {
        return wrapPem("PRIVATE KEY", Base64.getEncoder().encodeToString(privateKey.getEncoded()));
    }

    /** 将公钥编码为 X.509 PEM 文本，便于登记到 KDC 或由客户端读取。 */
    public static String toPemPublic(PublicKey publicKey) {
        return wrapPem("PUBLIC KEY", Base64.getEncoder().encodeToString(publicKey.getEncoded()));
    }

    /** 从 PEM 文本加载 PKCS#8 私钥。 */
    public static PrivateKey loadPrivateKeyPem(String pem) throws GeneralSecurityException {
        byte[] der = decodePem(pem, "PRIVATE KEY");
        return KeyFactory.getInstance(KEY_ALG).generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    /** 从 PEM 文本加载 X.509 公钥。 */
    public static PublicKey loadPublicKeyPem(String pem) throws GeneralSecurityException {
        byte[] der = decodePem(pem, "PUBLIC KEY");
        return KeyFactory.getInstance(KEY_ALG).generatePublic(new X509EncodedKeySpec(der));
    }

    /** 对 canonical UTF-8 字符串签名，返回 Base64 格式签名。 */
    public static String signBase64(String canonical, PrivateKey privateKey) throws GeneralSecurityException {
        Signature signature = Signature.getInstance(SIGN_ALG);
        signature.initSign(privateKey);
        signature.update(canonical.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signature.sign());
    }

    /** 验证 Base64 签名，验签失败、格式错误或密钥为空都统一返回 false。 */
    public static boolean verifyBase64(String canonical, String signatureBase64, PublicKey publicKey) {
        if (canonical == null || signatureBase64 == null || signatureBase64.isBlank() || publicKey == null) {
            return false;
        }
        try {
            Signature signature = Signature.getInstance(SIGN_ALG);
            signature.initVerify(publicKey);
            signature.update(canonical.getBytes(StandardCharsets.UTF_8));
            return signature.verify(Base64.getDecoder().decode(signatureBase64.trim()));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    /** 去掉 PEM 头尾和空白字符，解出底层 DER 字节。 */
    private static byte[] decodePem(String pem, String label) throws GeneralSecurityException {
        if (pem == null || pem.isBlank()) {
            throw new GeneralSecurityException("PEM empty");
        }
        String begin = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        int start = pem.indexOf(begin);
        int finish = pem.indexOf(end);
        if (start < 0 || finish <= start) {
            throw new GeneralSecurityException("Invalid PEM: " + label);
        }
        String body = pem.substring(start + begin.length(), finish).replaceAll("\\s+", "");
        try {
            return Base64.getDecoder().decode(body);
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("Invalid PEM base64", e);
        }
    }

    /** 按 64 字符换行包装 PEM，保持常见密钥文件格式。 */
    private static String wrapPem(String label, String base64Body) {
        StringBuilder sb = new StringBuilder();
        sb.append("-----BEGIN ").append(label).append("-----\n");
        for (int i = 0; i < base64Body.length(); i += 64) {
            sb.append(base64Body, i, Math.min(i + 64, base64Body.length())).append('\n');
        }
        sb.append("-----END ").append(label).append("-----\n");
        return sb.toString();
    }
}
