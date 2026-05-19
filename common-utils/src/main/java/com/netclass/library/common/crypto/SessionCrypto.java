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

    public static byte[] randomSessionKey() {
        return DesCbcPkcs5.randomKey();
    }

    public static int sessionKeyLength() {
        return DesCbcPkcs5.KEY_LENGTH_BYTES;
    }

    public static boolean isValidSessionKey(byte[] key) {
        return key != null && key.length == sessionKeyLength();
    }

    public static byte[] seal(byte[] plaintext, byte[] sessionKey) {
        return DesCbcPkcs5.encrypt(plaintext, sessionKey);
    }

    public static byte[] unseal(byte[] sealed, byte[] sessionKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(sealed, sessionKey);
    }

    public static String sealToBase64(byte[] plaintext, byte[] sessionKey) {
        return Base64.getEncoder().encodeToString(seal(plaintext, sessionKey));
    }

    public static byte[] unsealFromBase64(String base64, byte[] sessionKey) throws GeneralSecurityException {
        return unseal(Base64.getDecoder().decode(base64), sessionKey);
    }

    public static byte[] masterKey(byte[] configuredMaterial) {
        if (configuredMaterial.length >= DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(configuredMaterial, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException("DES master key needs at least 8 bytes");
    }

    /** TGT/ST wire format: IV || DES-CBC ciphertext. */
    public static byte[] encryptTicket(byte[] plaintext, byte[] masterKey) {
        return DesCbcPkcs5.encrypt(plaintext, masterKey);
    }

    public static byte[] decryptTicket(byte[] wire, byte[] masterKey) throws GeneralSecurityException {
        return DesCbcPkcs5.decrypt(wire, masterKey);
    }

    public static byte[] userKeyFromPasswordHashHex(String passwordHashHex) {
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        byte[] full = java.util.HexFormat.of().parseHex(compact);
        return masterKey(full);
    }
}
