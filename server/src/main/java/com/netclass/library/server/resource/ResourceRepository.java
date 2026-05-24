package com.netclass.library.server.resource;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

public interface ResourceRepository {

    ResourceEntity findById(int resourceId);

    ResourceEntity findByHint(String hint, Integer levelFilter);

    static ResourceRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcResourceRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryResourceRepository();
    }
}
