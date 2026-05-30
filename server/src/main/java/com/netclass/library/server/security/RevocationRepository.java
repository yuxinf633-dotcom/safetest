package com.netclass.library.server.security;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

/**
 * 票据吊销仓库接口。
 *
 * <p>强制下线或冻结账号后，会记录吊销时间；Library Server 收到 AP_REQ 时用它判断 ST 是否还有效。</p>
 */
public interface RevocationRepository {

    /** 判断某用户某张签发时间的服务票据是否已经被吊销。 */
    boolean isTicketRevoked(String userId, long ticketIssuedAtMillis);

    /** 根据配置创建 JDBC 或内存版吊销仓库。 */
    static RevocationRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcRevocationRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return InMemoryRevocationRepository.instance();
    }
}
