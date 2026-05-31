package com.netclass.library.common.crypto;

import com.netclass.library.common.crypto.edu.RsaSignatureEducational;
import com.netclass.library.common.crypto.edu.RsaEducationalKeyCodec;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Base64;

/**
 * RSA 数字签名统一入口。
 *
 * <p>这是业务代码真正调用的 RSA 门面类。Server 的双向不可否认、Client 的请求签名、
 * 审计日志复验，都会通过这里的 signBase64 / verifyBase64 方法完成。</p>
 *
 * <p>注意：这个类保留原来的方法名和参数，避免改动 Client、KDC、Server 的业务代码。
 * 但签名/验签底层已经切换到 edu.RsaSignatureEducational，也就是项目内自写的 RSA 模幂逻辑，
 * 不再调用 Java 的 Signature.getInstance("SHA256withRSA") 成品签名器。</p>
 */
public final class RsaDigitalSignature {

    private RsaDigitalSignature() {
    }

    /**
     * 生成 RSA 密钥对。
     *
     * <p>这里不调用 JDK 的 KeyPairGenerator，而是走 RsaEducationalKeyCodec：
     * 自己生成 p、q，计算 n、phi，并通过扩展欧几里得算法求私钥指数 d。</p>
     */
    public static KeyPair generateKeyPair() throws GeneralSecurityException {
        return RsaEducationalKeyCodec.generateKeyPair(2048);
    }

    /**
     * 对 canonical 字符串签名并返回 Base64。
     *
     * <p>canonical 是双方约定好的签名原文。流程是：
     * 1. 对 canonical 做 SHA-256 摘要；
     * 2. 把摘要转成大整数 m；
     * 3. 用私钥指数 d 计算 s = m^d mod n；
     * 4. 把签名 s 编码成 Base64 返回。</p>
     */
    public static String signBase64(String canonical, PrivateKey privateKey) throws GeneralSecurityException {
        byte[] signature = RsaSignatureEducational.signUtf8(canonical, privateKey);
        return Base64.getEncoder().encodeToString(signature);
    }

    /**
     * 验证 Base64 签名。
     *
     * <p>流程是：
     * 1. 把 Base64 签名解码成大整数 s；
     * 2. 用公钥指数 e 计算 m' = s^e mod n；
     * 3. 重新计算 SHA-256(canonical)；
     * 4. 比较 m' 和摘要是否一致，一致就说明签名可信。</p>
     */
    public static boolean verifyBase64(String canonical, String signatureBase64, PublicKey publicKey) {
        if (canonical == null || signatureBase64 == null || signatureBase64.isBlank() || publicKey == null) {
            return false;
        }
        try {
            byte[] signature = Base64.getDecoder().decode(signatureBase64);
            return RsaSignatureEducational.verifyUtf8(canonical, signature, publicKey);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /** 把 RSA 私钥编码成 PKCS#8 PEM 文本。 */
    public static String toPemPrivate(PrivateKey privateKey) {
        return RsaEducationalKeyCodec.toPemPrivate(privateKey);
    }

    /** 把 RSA 公钥编码成 X.509 PEM 文本。 */
    public static String toPemPublic(PublicKey publicKey) {
        return RsaEducationalKeyCodec.toPemPublic(publicKey);
    }

    /** 从 PEM 文本加载 PKCS#8 RSA 私钥，供签名使用。 */
    public static PrivateKey loadPrivateKeyPem(String pem) throws GeneralSecurityException {
        try {
            return RsaEducationalKeyCodec.loadPrivateKeyPem(pem);
        } catch (RuntimeException ex) {
            throw new GeneralSecurityException("RSA private key PEM invalid", ex);
        }
    }

    /** 从 PEM 文本加载 X.509 RSA 公钥，供验签使用。 */
    public static PublicKey loadPublicKeyPem(String pem) throws GeneralSecurityException {
        try {
            return RsaEducationalKeyCodec.loadPublicKeyPem(pem);
        } catch (RuntimeException ex) {
            throw new GeneralSecurityException("RSA public key PEM invalid", ex);
        }
    }
}
