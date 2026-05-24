package com.netclass.library.server.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared HikariCP pool per jdbc URL — avoids opening a new TCP connection to remote MySQL on every query.
 */
public final class JdbcSupport {

    private static final ConcurrentHashMap<String, JdbcSupport> POOLS = new ConcurrentHashMap<>();

    private final HikariDataSource dataSource;

    private JdbcSupport(HikariDataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static JdbcSupport getOrCreate(String jdbcUrl, String user, String password) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new IllegalArgumentException("jdbc.url is required for JDBC mode");
        }
        String safeUser = user == null ? "" : user;
        String safePassword = password == null ? "" : password;
        String key = jdbcUrl + "|" + safeUser;
        return POOLS.computeIfAbsent(key, ignored -> new JdbcSupport(createDataSource(jdbcUrl, safeUser, safePassword)));
    }

    private static HikariDataSource createDataSource(String jdbcUrl, String user, String password) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(10);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(10_000);
        config.setIdleTimeout(600_000);
        config.setMaxLifetime(1_800_000);
        config.setPoolName("library-" + Integer.toHexString(jdbcUrl.hashCode()));
        return new HikariDataSource(config);
    }

    public Connection open() throws SQLException {
        return dataSource.getConnection();
    }
}
