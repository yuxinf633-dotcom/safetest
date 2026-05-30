package com.netclass.library.server.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * InMemoryRevocationRepository 的票据吊销测试。
 *
 * <p>服务端收到 AP_REQ 时，会根据 ST 的 issuedAt 判断这张票是否早于吊销时间。
 * 这个测试确保“旧票失效、新票可用、清除后恢复”的语义正确。</p>
 */
class InMemoryRevocationRepositoryTest {

    @Test
    void revokesOnlyTicketsIssuedBeforeRevocation() throws Exception {
        InMemoryRevocationRepository repo = InMemoryRevocationRepository.instance();
        String userId = "TEST_REVOKE_" + System.nanoTime();

        // 吊销之前签发的票据应被判定为失效。
        long oldTicketIssuedAt = System.currentTimeMillis();
        Thread.sleep(2L);
        repo.revoke(userId);
        assertTrue(repo.isTicketRevoked(userId, oldTicketIssuedAt));

        // 吊销之后重新签发的票据不应被误杀，用户重新登录后仍然可以访问。
        long newTicketIssuedAt = System.currentTimeMillis() + 1L;
        assertFalse(repo.isTicketRevoked(userId, newTicketIssuedAt));

        // 清除吊销记录后，旧票检查也不再命中吊销状态。
        repo.clear(userId);
        assertFalse(repo.isTicketRevoked(userId, oldTicketIssuedAt));
    }
}
