package com.netclass.library.server.security;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

public interface RevocationRepository {

    boolean isTicketRevoked(String userId, long ticketIssuedAtMillis);

    static RevocationRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcRevocationRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return InMemoryRevocationRepository.instance();
    }
}
