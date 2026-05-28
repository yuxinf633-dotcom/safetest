package com.netclass.library.kdc.directory;

import com.netclass.library.common.RoleCodes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

final class InMemoryKdcDirectoryAdapter implements KdcDirectory {

    private static final int MAX_FAILURES = 5;
    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private final Map<String, Long> revokedAtMillis = new ConcurrentHashMap<>();
    private final Map<String, Integer> accountStatus = new ConcurrentHashMap<>();

    @Override
    public Optional<KdcUserRecord> findUser(String userId) {
        if (accountStatus.getOrDefault(userId, 1) != 1) {
            return Optional.empty();
        }
        if (failures.getOrDefault(userId, 0) >= MAX_FAILURES) {
            return Optional.empty();
        }
        return InMemoryKdcDirectory.findUser(userId);
    }

    @Override
    public boolean registerUser(String userId, String passwordHashHex, int userLevel, String displayName,
                                String rsaPublicKeyPem) {
        return InMemoryKdcDirectory.registerUser(userId, passwordHashHex, userLevel, rsaPublicKeyPem);
    }

    @Override
    public Optional<String> findUserPublicKeyPem(String userId) {
        return InMemoryKdcDirectory.findUserPublicKeyPem(userId);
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

    @Override
    public List<String> listUsers() {
        return InMemoryKdcDirectory.listUsers().stream()
                .map(u -> u.userId() + " L" + u.userLevel()
                        + " " + RoleCodes.fromUserLevel(u.userLevel())
                        + " " + u.userId()
                        + (accountStatus.getOrDefault(u.userId(), 1) == 1 ? " [正常]" : " [冻结]"))
                .toList();
    }

    @Override
    public boolean setAccountStatus(String userId, int status) {
        if (userId == null || userId.isBlank() || InMemoryKdcDirectory.findUser(userId).isEmpty()) {
            return false;
        }
        accountStatus.put(userId, status == 1 ? 1 : 0);
        return true;
    }

    @Override
    public boolean revokeTickets(String userId, String adminId, String reason) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        revokedAtMillis.put(userId, System.currentTimeMillis());
        return true;
    }

    @Override
    public boolean clearTicketRevocation(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        revokedAtMillis.remove(userId);
        return true;
    }
}
