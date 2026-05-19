package com.netclass.library.server.security;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

final class JdbcRevocationRepository implements RevocationRepository {

    private final JdbcSupport jdbc;

    JdbcRevocationRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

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
