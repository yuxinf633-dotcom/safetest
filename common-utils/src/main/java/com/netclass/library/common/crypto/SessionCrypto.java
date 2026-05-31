package com.netclass.library.common.crypto;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;

/**
 * SessionCrypto - 会话层 DES 加密封装
 *
 * 密钥类型：
 * - sessionKey（8 字节）：认证器、业务数据、encPart
 * - masterKey（8 字节）：TGT/ST 票根
 * - userKey（8 字节）：口令哈希派生，解 AS_REP encPart
 */
public final class SessionCrypto {

    private SessionCrypto() {
    }

    // ==================== 密钥管理 ====================

    /**
     * 生成随机会话密钥（8 字节）
     * 调用：AS/TGS 签发 Kc_tgs、Kc_v
     */
    public static byte[] randomSessionKey() {
        return DesCbcPkcs5.randomKey();
    }

    public static int sessionKeyLength() {
        return DesCbcPkcs5.KEY_LENGTH_BYTES;
    }

    /**
     * 验证会话密钥是否有效（非空且 8 字节）
     * 调用：TGS、管理员服务，检查从 TGT 取出的 Kc_tgs
     */
    public static boolean isValidSessionKey(byte[] key) {
        return key != null && key.length == sessionKeyLength();
    }

    // ==================== 基础加解密 ====================

    /**
     * 使用自实现 DES-ECB-NoPadding 加密明文
     * 调用：AS/TGS 加密 encPart
     */
    public static byte[] seal(byte[] plaintext, byte[] sessionKey) {
        return DesCbcPkcs5.encrypt(plaintext, sessionKey);
    }

    /**
     * 使用自实现 DES-ECB-NoPadding 解密密文
     * 调用：AS/TGS 解密 encPart
     */
    public static byte[] unseal(byte[] sealed, byte[] sessionKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(sealed, sessionKey);
    }

    // ==================== Base64 编码加解密 ====================

    /**
     * 加密并 Base64（Authenticator、businessPayload、encPart 等 JSON 字段）
     */
    public static String sealToBase64(byte[] plaintext, byte[] sessionKey) {
        return Base64.getEncoder().encodeToString(seal(plaintext, sessionKey));
    }

    public static byte[] unsealFromBase64(String base64, byte[] sessionKey) throws GeneralSecurityException {
        return unseal(Base64.getDecoder().decode(base64), sessionKey);
    }

    // ==================== 主密钥 ====================

    /**
     * 从配置材料截取前 8 字节作为主密钥
     * 调用：KdcSettings 等，TGT/ST 票根加解密
     */
    public static byte[] masterKey(byte[] configuredMaterial) {
        if (configuredMaterial.length >= DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(configuredMaterial, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException("DES master key needs at least 8 bytes");
    }

    // ==================== TGT/ST 票根 ====================

    /** 加密 TGT/ST 票根；调用：AS/TGS 签发 */
    public static byte[] encryptTicket(byte[] plaintext, byte[] masterKey) {
        return DesCbcPkcs5.encrypt(plaintext, masterKey);
    }

    /** 解密 TGT/ST 票根；调用：TGS、Server 验票 */
    public static byte[] decryptTicket(byte[] wire, byte[] masterKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(wire, masterKey);
    }

    // ==================== 用户密钥派生 ====================

    /**
     * 口令 SHA-256(64 hex) → 8 字节 DES 密钥，解密 AS_REP encPart
     * 调用：Client AS 阶段
     */
    public static byte[] userKeyFromPasswordHashHex(String passwordHashHex) {
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        byte[] full = java.util.HexFormat.of().parseHex(compact);
        return masterKey(full);
    }
}
