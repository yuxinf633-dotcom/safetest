package com.netclass.library.common.packet;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import static com.netclass.library.common.ProtocolConstants.HEADER_MAC_TAG_LENGTH;

/**
 * HMAC-SHA256 over the first 12 header bytes; tag truncated to 12 octets (design doc 4.2.4).
 */
public final class HeaderMac {

    private static final String HMAC_ALG = "HmacSHA256";

    private HeaderMac() {
    }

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

    /** SHA-256 hex (64 chars) for password demonstration payloads (design AS API uses hash). */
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
