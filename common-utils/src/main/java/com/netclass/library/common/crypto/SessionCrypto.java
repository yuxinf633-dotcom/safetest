package com.netclass.library.common.crypto;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;

/**
 * Unified session encrypt/decrypt for DES (legacy) and AES {@link PacketSeal}.
 */
public final class SessionCrypto {

    private SessionCrypto() {
    }

    public static byte[] randomSessionKey(CryptoMode mode) {
        return mode == CryptoMode.AES ? AesCbcPkcs5.randomKey() : DesCbcPkcs5.randomKey();
    }

    public static int sessionKeyLength(CryptoMode mode) {
        return mode == CryptoMode.AES ? AesCbcPkcs5.KEY_LENGTH_BYTES : DesCbcPkcs5.KEY_LENGTH_BYTES;
    }

    public static boolean isValidSessionKey(byte[] key, CryptoMode mode) {
        if (key == null) {
            return false;
        }
        return key.length == sessionKeyLength(mode);
    }

    public static byte[] seal(byte[] plaintext, byte[] sessionKey, CryptoMode mode) {
        if (mode == CryptoMode.AES) {
            return PacketSeal.sealPayload(plaintext, AesCbcPkcs5.normalizeKey(sessionKey));
        }
        return DesCbcPkcs5.encrypt(plaintext, sessionKey);
    }

    public static byte[] unseal(byte[] sealed, byte[] sessionKey, CryptoMode mode) throws GeneralSecurityException {
        if (mode == CryptoMode.AES) {
            return PacketSeal.unsealPayload(sealed, AesCbcPkcs5.normalizeKey(sessionKey));
        }
        return DesCbcPkcs5.decrypt(sealed, sessionKey);
    }

    public static String sealToBase64(byte[] plaintext, byte[] sessionKey, CryptoMode mode) {
        return Base64.getEncoder().encodeToString(seal(plaintext, sessionKey, mode));
    }

    public static byte[] unsealFromBase64(String base64, byte[] sessionKey, CryptoMode mode)
            throws GeneralSecurityException {
        return unseal(Base64.getDecoder().decode(base64), sessionKey, mode);
    }

    /** Master key for ticket encryption (TGT/ST). */
    public static byte[] masterKeyForMode(byte[] configuredMaterial, CryptoMode mode) {
        if (mode == CryptoMode.AES) {
            return AesCbcPkcs5.normalizeKey(configuredMaterial);
        }
        if (configuredMaterial.length >= DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(configuredMaterial, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException("DES master key needs at least 8 bytes");
    }

    /** TGT/ST wire format: IV || CBC ciphertext (no PacketSeal MAC). */
    public static byte[] encryptTicket(byte[] plaintext, byte[] masterKey, CryptoMode mode) {
        if (mode == CryptoMode.AES) {
            return AesCbcPkcs5.encrypt(plaintext, masterKey);
        }
        return DesCbcPkcs5.encrypt(plaintext, masterKey);
    }

    public static byte[] decryptTicket(byte[] wire, byte[] masterKey, CryptoMode mode) throws GeneralSecurityException {
        if (mode == CryptoMode.AES) {
            return AesCbcPkcs5.decrypt(wire, masterKey);
        }
        return DesCbcPkcs5.decrypt(wire, masterKey);
    }

    public static byte[] userKeyFromPasswordHashHex(String passwordHashHex, CryptoMode mode) {
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        byte[] full = java.util.HexFormat.of().parseHex(compact);
        return masterKeyForMode(full, mode);
    }
}
