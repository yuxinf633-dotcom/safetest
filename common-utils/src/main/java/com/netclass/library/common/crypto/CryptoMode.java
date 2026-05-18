package com.netclass.library.common.crypto;

/**
 * Session/ticket symmetric algorithm. {@link #AES} uses {@link PacketSeal} (AES-CBC + HMAC-SHA256 EtM).
 */
public enum CryptoMode {
    DES,
    AES;

    public static CryptoMode parse(String value) {
        if (value == null || value.isBlank()) {
            return AES;
        }
        return switch (value.trim().toLowerCase()) {
            case "des" -> DES;
            case "aes" -> AES;
            default -> throw new IllegalArgumentException("crypto.mode must be des or aes: " + value);
        };
    }
}
