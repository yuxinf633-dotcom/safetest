package com.netclass.library.kdc.directory;

import com.netclass.library.kdc.config.KdcSettings;

import java.util.Optional;

public interface KdcDirectory {

    Optional<KdcUserRecord> findUser(String userId);

    static KdcDirectory create(KdcSettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcKdcDirectory(settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword());
        }
        return new InMemoryKdcDirectoryAdapter();
    }
}
