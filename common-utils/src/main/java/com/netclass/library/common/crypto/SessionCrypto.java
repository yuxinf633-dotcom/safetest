package com.netclass.library.common.crypto;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;

/**
 * 会话层加密工具类
 * 封装DES-CBC加解密，提供Base64编码、密钥派生等便捷方法
 * 
 * 密钥类型：
 * - sessionKey（会话密钥）：8字节，用于加密认证器和业务数据
 * - masterKey（主密钥）：8字节，用于加密TGT和ST票根
 * - userKey（用户密钥）：8字节，从密码派生，用于解密AS_RESP的encPart
 */
public final class SessionCrypto {

    // 私有构造函数，防止实例化（纯工具类）
    private SessionCrypto() {
    }

    // ==================== 密钥管理 ====================

    /**
     * 生成随机会话密钥（8字节）
     * 
     * 用于：
     * - TGS会话密钥(kcTgs)
     * - 服务会话密钥(kcV)
     * 
     * @return 8字节随机密钥
     */
    public static byte[] randomSessionKey() {
        return DesCbcPkcs5.randomKey();
    }

    /**
     * 获取会话密钥长度（8字节）
     * 
     * @return DES密钥长度（字节）
     */
    public static int sessionKeyLength() {
        return DesCbcPkcs5.KEY_LENGTH_BYTES;
    }

    /**
     * 验证会话密钥是否有效
     * 
     * @param key 待验证的密钥
     * @return true=有效（非空且长度为8字节）
     */
    public static boolean isValidSessionKey(byte[] key) {
        return key != null && key.length == sessionKeyLength();
    }

    // ==================== 基础加解密 ====================

    /**
     * 加密明文（返回 IV||密文 格式）
     * 
     * 加密流程：
     * 1. 生成随机8字节IV（初始化向量）
     * 2. 使用DES-CBC模式加密
     * 3. 返回 IV + 密文
     * 
     * @param plaintext 明文数据
     * @param sessionKey 会话密钥（8字节）
     * @return IV||密文（IV在前，密文在后）
     */
    public static byte[] seal(byte[] plaintext, byte[] sessionKey) {
        return DesCbcPkcs5.encrypt(plaintext, sessionKey);
    }

    /**
     * 解密密文（IV||密文 格式）
     * 
     * 解密流程：
     * 1. 从密文前8字节提取IV
     * 2. 使用DES-CBC模式解密剩余部分
     * 3. 返回明文
     * 
     * @param sealed IV||密文 格式的加密数据
     * @param sessionKey 会话密钥（8字节）
     * @return 解密后的明文
     * @throws GeneralSecurityException 解密失败（密钥错误或数据损坏）
     */
    public static byte[] unseal(byte[] sealed, byte[] sessionKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(sealed, sessionKey);
    }

    // ==================== Base64编码加解密 ====================

    /**
     * 加密并编码为Base64字符串
     * 
     * 用途：
     * - 认证器(Authenticator)在JSON中传输
     * - 业务负载(businessPayload)在JSON中传输
     * - AS_RESP/TGS_RESP的encPart字段
     * 
     * 流程：明文 → DES加密 → Base64编码
     * 
     * @param plaintext 明文数据
     * @param sessionKey 会话密钥（8字节）
     * @return Base64编码的密文
     */
    public static String sealToBase64(byte[] plaintext, byte[] sessionKey) {
        return Base64.getEncoder().encodeToString(seal(plaintext, sessionKey));
    }

    /**
     * 从Base64解码并解密
     * 
     * 流程：Base64解码 → DES解密 → 明文
     * 
     * @param base64 Base64编码的密文
     * @param sessionKey 会话密钥（8字节）
     * @return 解密后的明文
     * @throws GeneralSecurityException 解密失败
     */
    public static byte[] unsealFromBase64(String base64, byte[] sessionKey) throws GeneralSecurityException {
        return unseal(Base64.getDecoder().decode(base64), sessionKey);
    }

    // ==================== 主密钥管理 ====================

    /**
     * 从配置材料派生主密钥（取前8字节）
     * 
     * 用于：
     * - KDC: TGT/ST票根加密的主密钥
     * - Server: TGT/ST票根解密的主密钥
     * 
     * @param configuredMaterial 配置的密钥材料（如32字节协议密钥）
     * @return 8字节DES主密钥
     */
    public static byte[] masterKey(byte[] configuredMaterial) {
        if (configuredMaterial.length >= DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(configuredMaterial, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException("DES master key needs at least 8 bytes");
    }

    // ==================== TGT/ST票根加密 ====================

    /**
     * 加密TGT或ST票根
     * 
     * 票根格式：IV || DES-CBC密文
     * 
     * 用途：
     * - KDC签发TGT时加密
     * - KDC签发ST时加密
     * 
     * @param plaintext 票根明文（包含用户信息、权限等）
     * @param masterKey 主密钥（8字节）
     * @return IV||密文 格式的加密票根
     */
    public static byte[] encryptTicket(byte[] plaintext, byte[] masterKey) {
        return DesCbcPkcs5.encrypt(plaintext, masterKey);
    }

    /**
     * 解密TGT或ST票根
     * 
     * 用途：
     * - KDC验证TGT时解密
     * - Server验证ST时解密
     * 
     * @param wire IV||密文 格式的加密票根
     * @param masterKey 主密钥（8字节）
     * @return 票根明文
     * @throws GeneralSecurityException 解密失败（票根无效或被篡改）
     */
    public static byte[] decryptTicket(byte[] wire, byte[] masterKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(wire, masterKey);
    }

    // ==================== 用户密钥派生 ====================

    /**
     * 从密码哈希派生用户密钥（8字节DES密钥）
     * 
     * 用途：AS阶段解密AS_REP中的encPart
     * 
     * 流程：
     * 1. 密码 → SHA256 → 64位十六进制字符串
     * 2. 64位十六进制 → 32字节
     * 3. 取前8字节作为DES密钥
     * 
     * 为什么这样做？
     * - 服务端不存明文密码，只存密码哈希
     * - 客户端用相同方法派生密钥
     * - 双方用此密钥加密/解密AS_RESP的encPart
     * 
     * @param passwordHashHex 64位十六进制密码哈希（如SHA256结果）
     * @return 8字节DES用户密钥
     */
    public static byte[] userKeyFromPasswordHashHex(String passwordHashHex) {
        // 1. 去除空白字符并转为小写
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        
        // 2. 验证长度（SHA256产生64个十六进制字符）
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        
        // 3. 十六进制字符串 → 字节数组（32字节）
        byte[] full = java.util.HexFormat.of().parseHex(compact);
        
        // 4. 取前8字节作为DES密钥
        return masterKey(full);
    }
}