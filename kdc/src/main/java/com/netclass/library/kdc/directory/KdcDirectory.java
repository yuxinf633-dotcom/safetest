package com.netclass.library.kdc.directory;

import com.netclass.library.kdc.config.KdcSettings;

import java.util.Optional;

public interface KdcDirectory {

    Optional<KdcUserRecord> findUser(String userId);

    /** 读者自助注册；馆员/管理员由管理员创建。 */
    boolean registerUser(String userId, String passwordHashHex, int userLevel, String displayName);

    void recordAuthFailure(String userId, String failureType, String networkType, String detail);

    void clearAuthFailures(String userId);

    boolean isTicketRevoked(String userId, long ticketIssuedAtMillis);

    static KdcDirectory create(KdcSettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcKdcDirectory(settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword());
        }
        return new InMemoryKdcDirectoryAdapter();
    }
}
