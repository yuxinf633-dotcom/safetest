package com.netclass.library.server.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JDBC 连接池支持类。
 *
 * <p>每个 jdbcUrl + user 共用一个 HikariCP 连接池，避免每条 SQL 都重新建立远程 MySQL TCP 连接。</p>
 */
public final class JdbcSupport {

    private static final ConcurrentHashMap<String, JdbcSupport> POOLS = new ConcurrentHashMap<>();

    private final HikariDataSource dataSource;

    private JdbcSupport(HikariDataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 获取或创建某个数据库连接配置对应的共享连接池。 */
    public static JdbcSupport getOrCreate(String jdbcUrl, String user, String password) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new IllegalArgumentException("jdbc.url is required for JDBC mode");
        }
        String safeUser = user == null ? "" : user;
        String safePassword = password == null ? "" : password;
        String key = jdbcUrl + "|" + safeUser;
        return POOLS.computeIfAbsent(key, ignored -> new JdbcSupport(createDataSource(jdbcUrl, safeUser, safePassword)));
    }

    /** 创建 HikariCP 数据源，并配置连接池大小、超时和生命周期。 */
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

    /** 从连接池借出一个数据库连接，try-with-resources 关闭后会归还到连接池。 */
    public Connection open() throws SQLException {
        return dataSource.getConnection();
    }
}
