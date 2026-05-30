package com.netclass.library.server.resource;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

/**
 * 电子资源仓库接口。
 *
 * <p>负责根据资源 ID 或搜索提示查找电子资源，供 AP 查询/下载动作使用。</p>
 */
public interface ResourceRepository {

    /** 按资源 ID 查询。 */
    ResourceEntity findById(int resourceId);

    /** 按提示词和可选等级筛选查询。 */
    ResourceEntity findByHint(String hint, Integer levelFilter);

    /** 根据配置创建 JDBC 或内存版资源仓库。 */
    static ResourceRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcResourceRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryResourceRepository();
    }
}
