package com.netclass.library.server.security;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * MySQL 版票据吊销仓库。
 *
 * <p>Library Server 通过它读取 KDC 写入的 kdc_ticket_revocation 表，实现强制下线。</p>
 */
final class JdbcRevocationRepository implements RevocationRepository {

    private final JdbcSupport jdbc;

    JdbcRevocationRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    /** 查询吊销时间，如果票据签发时间早于吊销时间，就认为票据不可继续使用。 */
    @Override
    public boolean isTicketRevoked(String userId, long ticketIssuedAtMillis) {
        String sql = "SELECT revoked_at FROM kdc_ticket_revocation WHERE user_id = ? LIMIT 1";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                return ticketIssuedAtMillis <= rs.getTimestamp("revoked_at").getTime();
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] revocation timestamp: " + e.getMessage());
            return false;
        }
    }
}
