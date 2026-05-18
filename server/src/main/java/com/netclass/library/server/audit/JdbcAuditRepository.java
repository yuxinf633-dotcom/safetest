package com.netclass.library.server.audit;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

final class JdbcAuditRepository implements AuditRepository {

    private final JdbcSupport jdbc;

    JdbcAuditRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(String userId, int actionCode, int statusCode, String networkType, Integer resourceId, String detail) {
        String sql = "INSERT INTO lib_audit_log (user_id, action_code, status_code, network_type, resource_id, detail) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setInt(2, actionCode);
            ps.setInt(3, statusCode);
            ps.setString(4, networkType);
            if (resourceId == null) {
                ps.setNull(5, java.sql.Types.INTEGER);
            } else {
                ps.setInt(5, resourceId);
            }
            ps.setString(6, detail == null ? "" : detail.substring(0, Math.min(1000, detail.length())));
            ps.executeUpdate();
        } catch (Exception e) {
            System.err.println("[Lib-DB] audit append: " + e.getMessage());
        }
    }

    @Override
    public List<String> recent(int limit) {
        List<String> out = new ArrayList<>();
        String sql = "SELECT user_id, action_code, status_code, network_type, detail, created_at "
                + "FROM lib_audit_log ORDER BY log_id DESC LIMIT ?";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getTimestamp("created_at") + " user=" + rs.getString("user_id")
                            + " action=" + rs.getInt("action_code") + " status=" + rs.getInt("status_code")
                            + " net=" + rs.getString("network_type") + " " + rs.getString("detail"));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] audit recent: " + e.getMessage());
        }
        return out;
    }
}
