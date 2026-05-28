package com.netclass.library.kdc.directory;

import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.crypto.RsaKeyResources;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory stand-in for MySQL {@code kdc_user_credentials} seed data (password "123456" SHA-256 hex).
 */
public final class InMemoryKdcDirectory {

    /** Default TGT/ST lifetime (seconds), design doc 4.4. */
    public static final long DEFAULT_LIFETIME_SEC = 8L * 3600L;

    private static final Map<String, KdcUserRecord> USERS = new ConcurrentHashMap<>();

    static {
        String h = "8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92";
        put(new KdcUserRecord("20260001", h, 1, seedPublic("20260001")));
        put(new KdcUserRecord("20260002", h, 2, seedPublic("20260002")));
        put(new KdcUserRecord("ADMIN_01", h, 3, seedPublic("ADMIN_01")));
    }

    private static String seedPublic(String userId) {
        return RsaKeyResources.readClasspathPem("rsa-seed/" + userId + "-public.pem");
    }

    private static void put(KdcUserRecord r) {
        USERS.put(r.userId(), r);
    }

    private InMemoryKdcDirectory() {
    }

    public static Optional<KdcUserRecord> findUser(String userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(USERS.get(userId));
    }

    public static Optional<String> findUserPublicKeyPem(String userId) {
        return findUser(userId).map(KdcUserRecord::rsaPublicKeyPem).filter(s -> s != null && !s.isBlank());
    }

    public static boolean registerUser(String userId, String passwordHashHex, int userLevel, String rsaPublicKeyPem) {
        if (userId == null || userId.isBlank() || USERS.containsKey(userId)) {
            return false;
        }
        if (userLevel < 1 || userLevel > 3) {
            return false;
        }
        if (rsaPublicKeyPem == null || rsaPublicKeyPem.isBlank()) {
            return false;
        }
        put(new KdcUserRecord(userId, passwordHashHex.toLowerCase(), userLevel, rsaPublicKeyPem.trim()));
        return true;
    }

    public static List<KdcUserRecord> listUsers() {
        return USERS.values().stream()
                .sorted(java.util.Comparator.comparing(KdcUserRecord::userId))
                .toList();
    }

    /** Full 32-byte key material from SHA-256 hex (used for constant-time password hash comparison). */
    public static byte[] userHashKeyMaterialFromPasswordHashHex(String passwordHashHex) {
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        return HexFormat.of().parseHex(compact);
    }

    /** First 8 bytes of password hash material — DES key for AS_REP encPart (user long-term secret). */
    public static byte[] userDesKeyFromPasswordHashHex(String passwordHashHex) {
        byte[] full = userHashKeyMaterialFromPasswordHashHex(passwordHashHex);
        return Arrays.copyOf(full, DesCbcPkcs5.KEY_LENGTH_BYTES);
    }
}
