package com.netclass.library.server.audit;

import com.netclass.library.common.dto.AuditSignatureRecord;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;

public interface AuditRepository {

    void append(
            String userId,
            int actionCode,
            int statusCode,
            String networkType,
            Integer resourceId,
            String detail,
            AuditSignatureRecord signatures
    );

    List<String> recent(int limit);

    List<String> recentWithVerification(int limit, com.netclass.library.server.security.NonRepudiationService nonRepudiation);

    static AuditRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcAuditRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryAuditRepository();
    }
}
