package com.netclass.library.server.security;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存版票据吊销仓库。
 *
 * <p>用于本地演示强制下线。生产/联调模式下应使用 JDBC 读取 kdc_ticket_revocation。</p>
 */
public final class InMemoryRevocationRepository implements RevocationRepository {

    private static final InMemoryRevocationRepository INSTANCE = new InMemoryRevocationRepository();
    private final ConcurrentHashMap<String, Long> revokedAtByUser = new ConcurrentHashMap<>();

    private InMemoryRevocationRepository() {
    }

    /** 获取单例，保证所有连接看到同一份吊销记录。 */
    public static InMemoryRevocationRepository instance() {
        return INSTANCE;
    }

    /** 吊销某用户当前及更早签发的票据。 */
    public void revoke(String userId) {
        if (userId != null && !userId.isBlank()) {
            revokedAtByUser.put(userId, System.currentTimeMillis());
        }
    }

    /** 清除某用户的内存吊销记录。 */
    public void clear(String userId) {
        if (userId != null) {
            revokedAtByUser.remove(userId);
        }
    }

    /** 判断票据签发时间是否早于吊销时间。 */
    @Override
    public boolean isTicketRevoked(String userId, long ticketIssuedAtMillis) {
        Long revokedAt = revokedAtByUser.get(userId);
        return revokedAt != null && ticketIssuedAtMillis <= revokedAt;
    }
}
