package com.netclass.library.common.crypto;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;

/**
 * DES-only session and ticket encryption helpers required by the course design.
 */
public final class SessionCrypto {

    private SessionCrypto() {
    }

    //在as、tgs里面调用，用于随机生成DES会话密钥
    public static byte[] randomSessionKey() {
        return DesCbcPkcs5.randomKey();
    }

    public static int sessionKeyLength() {
        return DesCbcPkcs5.KEY_LENGTH_BYTES;
    }

    //在tgs、管理员服务里面调用，用于检查从 TGT 里取出的 Kc,tgs 是不是合法 DES 会话密钥，也就是 8 字节。
    public static boolean isValidSessionKey(byte[] key) {
        return key != null && key.length == sessionKeyLength();
    }

    //在as、tgs里面调用，用于加密AS_REP和TGS_REP的 encPart
    public static byte[] seal(byte[] plaintext, byte[] sessionKey) {
        return DesCbcPkcs5.encrypt(plaintext, sessionKey);
    }

    //在as、tgs里面调用，用于解密AS_REP和TGS_REP的 encPart
    public static byte[] unseal(byte[] sealed, byte[] sessionKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(sealed, sessionKey);
    }

    public static String sealToBase64(byte[] plaintext, byte[] sessionKey) {
        return Base64.getEncoder().encodeToString(seal(plaintext, sessionKey));
    }

    public static byte[] unsealFromBase64(String base64, byte[] sessionKey) throws GeneralSecurityException {
        return unseal(Base64.getDecoder().decode(base64), sessionKey);
    }

    //在KdcSettings.java里面调用，用于将配置的主密钥转换为8字节作为DES key
    public static byte[] masterKey(byte[] configuredMaterial) {
        if (configuredMaterial.length >= DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(configuredMaterial, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException("DES master key needs at least 8 bytes");
    }

    //在as、tgs里面调用，用于加密TGT/ST
    public static byte[] encryptTicket(byte[] plaintext, byte[] masterKey) {//要加密的内容，主密钥
        return DesCbcPkcs5.encrypt(plaintext, masterKey);
    }

    //在tgs、管理员服务里面调用，用于解密TGT/ST
    public static byte[] decryptTicket(byte[] wire, byte[] masterKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(wire, masterKey);
    }

    //在as、tgs里面调用，用于将密码哈希转换为DES key
    public static byte[] userKeyFromPasswordHashHex(String passwordHashHex) {
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        byte[] full = java.util.HexFormat.of().parseHex(compact);
        return masterKey(full);
    }
}
