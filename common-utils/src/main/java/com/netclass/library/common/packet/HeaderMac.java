/**
 * HeaderMac - 帧头完整性 MAC（HMAC-SHA256 截断 12 字节）
 *
 * 另提供 protocol.key 十六进制解析、口令 SHA256（AS 传 passwordHash）。
 */
package com.netclass.library.common.packet;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import static com.netclass.library.common.ProtocolConstants.HEADER_MAC_TAG_LENGTH;

public final class HeaderMac {

    private static final String HMAC_ALG = "HmacSHA256";

    private HeaderMac() {
    }

    /** 对帧头前 12 字节计算 MAC 标签 */
    public static byte[] sign(byte[] headerPrefix12, byte[] protocolKey) {
        if (headerPrefix12.length != 12) {
            throw new IllegalArgumentException("headerPrefix must be 12 bytes");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(protocolKey, HMAC_ALG));
            byte[] full = mac.doFinal(headerPrefix12);
            return Arrays.copyOf(full, HEADER_MAC_TAG_LENGTH);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 将 application.properties 中的 protocol.key.hex 解析为字节数组 */
    public static byte[] parseProtocolKeyHex(String hex) {
        String compact = hex.replaceAll("\\s+", "").toLowerCase();
        if ((compact.length() & 1) != 0) {
            throw new IllegalArgumentException("protocolKey hex length must be even");
        }
        byte[] out = new byte[compact.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(compact.charAt(i * 2), 16);
            int lo = Character.digit(compact.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                throw new IllegalArgumentException("protocolKey hex invalid");
            }
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    /** 口令 SHA-256 十六进制（AS 请求上传 passwordHash，不传明文口令） */
    public static String sha256HexUtf8(String password) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(password.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
