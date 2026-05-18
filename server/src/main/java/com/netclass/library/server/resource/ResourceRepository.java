package com.netclass.library.server.resource;

import com.netclass.library.server.config.LibrarySettings;

public interface ResourceRepository {

    ResourceEntity findById(int resourceId);

    ResourceEntity findByHint(String hint, Integer levelFilter);

    static ResourceRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcResourceRepository(settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword());
        }
        return new InMemoryResourceRepository();
    }
}
