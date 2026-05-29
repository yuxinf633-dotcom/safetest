/**
 * RsaDigitalSignature - RSA-SHA256 数字签名（AP 不可否认）
 *
 * 每用户一对密钥（Client 私钥签名，Server 用 KDC 登记的公钥验签）；
 * Server 用 server-private 签回包，Client 用 server-public 验签。
 */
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

public final class RsaDigitalSignature {

    public static final int DEFAULT_KEY_SIZE = 2048;
    private static final String SIGN_ALG = "SHA256withRSA";
    private static final String KEY_ALG = "RSA";

    private RsaDigitalSignature() {
    }

    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(KEY_ALG);
            generator.initialize(DEFAULT_KEY_SIZE);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String toPemPrivate(PrivateKey privateKey) {
        return wrapPem("PRIVATE KEY", Base64.getEncoder().encodeToString(privateKey.getEncoded()));
    }

    public static String toPemPublic(PublicKey publicKey) {
        return wrapPem("PUBLIC KEY", Base64.getEncoder().encodeToString(publicKey.getEncoded()));
    }

    public static PrivateKey loadPrivateKeyPem(String pem) throws GeneralSecurityException {
        byte[] der = decodePem(pem, "PRIVATE KEY");
        return KeyFactory.getInstance(KEY_ALG).generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    public static PublicKey loadPublicKeyPem(String pem) throws GeneralSecurityException {
        byte[] der = decodePem(pem, "PUBLIC KEY");
        return KeyFactory.getInstance(KEY_ALG).generatePublic(new X509EncodedKeySpec(der));
    }

    /** 对 canonical UTF-8 字符串签名，返回 Base64 */
    public static String signBase64(String canonical, PrivateKey privateKey) throws GeneralSecurityException {
        Signature signature = Signature.getInstance(SIGN_ALG);
        signature.initSign(privateKey);
        signature.update(canonical.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signature.sign());
    }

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
