package com.netclass.library.kdc.directory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryKdcDirectoryAdapter implements KdcDirectory {

    private static final int MAX_FAILURES = 5;
    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private final Map<String, Long> revokedAtMillis = new ConcurrentHashMap<>();

    @Override
    public Optional<KdcUserRecord> findUser(String userId) {
        if (failures.getOrDefault(userId, 0) >= MAX_FAILURES) {
            return Optional.empty();
        }
        return InMemoryKdcDirectory.findUser(userId);
    }

    @Override
    public boolean registerUser(String userId, String passwordHashHex, int userLevel, String displayName) {
        return InMemoryKdcDirectory.registerUser(userId, passwordHashHex, userLevel);
    }

    @Override
    public void recordAuthFailure(String userId, String failureType, String networkType, String detail) {
        failures.merge(userId, 1, Integer::sum);
        System.err.println("[KDC] auth failure user=" + userId + " type=" + failureType + " " + detail);
    }

    @Override
    public void clearAuthFailures(String userId) {
        failures.remove(userId);
    }

    @Override
    public boolean isTicketRevoked(String userId, long ticketIssuedAtMillis) {
        Long revokedAt = revokedAtMillis.get(userId);
        return revokedAt != null && ticketIssuedAtMillis <= revokedAt;
    }
}
