package com.netclass.library.server.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryRevocationRepositoryTest {

    @Test
    void revokesOnlyTicketsIssuedBeforeRevocation() throws Exception {
        InMemoryRevocationRepository repo = InMemoryRevocationRepository.instance();
        String userId = "TEST_REVOKE_" + System.nanoTime();

        long oldTicketIssuedAt = System.currentTimeMillis();
        Thread.sleep(2L);
        repo.revoke(userId);
        assertTrue(repo.isTicketRevoked(userId, oldTicketIssuedAt));

        long newTicketIssuedAt = System.currentTimeMillis() + 1L;
        assertFalse(repo.isTicketRevoked(userId, newTicketIssuedAt));

        repo.clear(userId);
        assertFalse(repo.isTicketRevoked(userId, oldTicketIssuedAt));
    }
}
