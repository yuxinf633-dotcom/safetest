package com.netclass.library.kdc.directory;

import com.netclass.library.kdc.config.KdcSettings;

import java.util.List;
import java.util.Optional;

public interface KdcDirectory {

    Optional<KdcUserRecord> findUser(String userId);

    /** 读者自助注册；馆员/管理员由管理员创建。 */
    boolean registerUser(String userId, String passwordHashHex, int userLevel, String displayName, String rsaPublicKeyPem);

    Optional<String> findUserPublicKeyPem(String userId);

    void recordAuthFailure(String userId, String failureType, String networkType, String detail);

    void clearAuthFailures(String userId);

    boolean isTicketRevoked(String userId, long ticketIssuedAtMillis);

    List<String> listUsers();

    boolean setAccountStatus(String userId, int status);

    boolean revokeTickets(String userId, String adminId, String reason);

    boolean clearTicketRevocation(String userId);

    static KdcDirectory create(KdcSettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcKdcDirectory(settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword());
        }
        return new InMemoryKdcDirectoryAdapter();
    }
}
