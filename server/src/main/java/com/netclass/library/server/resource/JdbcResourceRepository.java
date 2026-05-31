package com.netclass.library.server.resource;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * MySQL 版电子资源仓库。
 *
 * <p>从 lib_resource_catalog 表读取电子资源信息，供查询和下载动作使用。</p>
 */
public final class JdbcResourceRepository implements ResourceRepository {

    private final JdbcSupport jdbc;

    public JdbcResourceRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    /** 按 res_id 查询电子资源。 */
    @Override
    public ResourceEntity findById(int resourceId) {
        String sql = "SELECT res_id, res_name, req_level, biz_action_code, storage_path, summary_text "
                + "FROM lib_resource_catalog WHERE res_id = ?";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, resourceId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return mapRow(rs);
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] findById failed: " + e.getMessage());
            return null;
        }
    }

    /** 查询全部资源并在 Java 层按关键词和等级筛选。 */
    @Override
    public ResourceEntity findByHint(String hint, Integer levelFilter) {
        String sql = "SELECT res_id, res_name, req_level, biz_action_code, storage_path, summary_text "
                + "FROM lib_resource_catalog";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            String normalized = hint == null ? "" : hint.trim().toLowerCase();
            while (rs.next()) {
                ResourceEntity r = mapRow(rs);
                if (levelFilter != null && r.requiredLevel() != levelFilter) {
                    continue;
                }
                if (normalized.isEmpty()
                        || r.resourceName().toLowerCase().contains(normalized)
                        || String.valueOf(r.resourceId()).contains(normalized)) {
                    return r;
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] findByHint failed: " + e.getMessage());
        }
        return null;
    }

    /** 把 ResultSet 当前行转换成 ResourceEntity。 */
    private static ResourceEntity mapRow(ResultSet rs) throws Exception {
        return new ResourceEntity(
                rs.getInt("res_id"),
                rs.getString("res_name"),
                rs.getInt("req_level"),
                rs.getInt("biz_action_code"),
                rs.getString("summary_text"),
                rs.getString("storage_path")
        );
    }
}
