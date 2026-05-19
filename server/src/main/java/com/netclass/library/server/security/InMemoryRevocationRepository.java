package com.netclass.library.server.security;

import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryRevocationRepository implements RevocationRepository {

    private static final InMemoryRevocationRepository INSTANCE = new InMemoryRevocationRepository();
    private final ConcurrentHashMap<String, Long> revokedAtByUser = new ConcurrentHashMap<>();

    private InMemoryRevocationRepository() {
    }

    public static InMemoryRevocationRepository instance() {
        return INSTANCE;
    }

    public void revoke(String userId) {
        if (userId != null && !userId.isBlank()) {
            revokedAtByUser.put(userId, System.currentTimeMillis());
        }
    }

    public void clear(String userId) {
        if (userId != null) {
            revokedAtByUser.remove(userId);
        }
    }

    @Override
    public boolean isTicketRevoked(String userId, long ticketIssuedAtMillis) {
        Long revokedAt = revokedAtByUser.get(userId);
        return revokedAt != null && ticketIssuedAtMillis <= revokedAt;
    }
}
