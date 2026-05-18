package com.netclass.library.server.resource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public final class JdbcResourceRepository implements ResourceRepository {

    private final String jdbcUrl;
    private final String user;
    private final String password;

    public JdbcResourceRepository(String jdbcUrl, String user, String password) {
        this.jdbcUrl = jdbcUrl;
        this.user = user == null ? "" : user;
        this.password = password == null ? "" : password;
    }

    @Override
    public ResourceEntity findById(int resourceId) {
        String sql = "SELECT res_id, res_name, req_level, biz_action_code, storage_path, summary_text "
                + "FROM lib_resource_catalog WHERE res_id = ?";
        try (Connection c = DriverManager.getConnection(jdbcUrl, user, password);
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

    @Override
    public ResourceEntity findByHint(String hint, Integer levelFilter) {
        String sql = "SELECT res_id, res_name, req_level, biz_action_code, storage_path, summary_text "
                + "FROM lib_resource_catalog";
        try (Connection c = DriverManager.getConnection(jdbcUrl, user, password);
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
