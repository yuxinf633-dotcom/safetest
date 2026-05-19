package com.netclass.library.server.admin;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

final class JdbcUserAdminRepository implements UserAdminRepository {

    private final JdbcSupport jdbc;

    JdbcUserAdminRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> listUsers() {
        List<String> out = new ArrayList<>();
        String sql = "SELECT user_id, user_level, role_code, display_name, account_status FROM kdc_user_credentials ORDER BY user_id";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString("user_id") + " L" + rs.getInt("user_level")
                        + " " + rs.getString("role_code")
                        + " " + rs.getString("display_name")
                        + (rs.getInt("account_status") == 1 ? " [正常]" : " [冻结]"));
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] user list: " + e.getMessage());
        }
        return out;
    }

    @Override
    public boolean setAccountStatus(String userId, int status) {
        String sql = "UPDATE kdc_user_credentials SET account_status=? WHERE user_id=?";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, status);
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] user status: " + e.getMessage());
            return false;
        }
    }

    @Override
    public boolean setUserLevel(String userId, int userLevel) {
        String sql = "UPDATE kdc_user_credentials SET user_level=?, role_code=? WHERE user_id=?";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userLevel);
            ps.setString(2, userLevel >= 3 ? "ADMIN" : (userLevel >= 2 ? "LIBRARIAN" : "READER"));
            ps.setString(3, userId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] user level: " + e.getMessage());
            return false;
        }
    }

    @Override
    public boolean revokeTickets(String userId, String adminId, String reason) {
        String sql = "INSERT INTO kdc_ticket_revocation (user_id, revoked_by, reason) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE revoked_by=VALUES(revoked_by), reason=VALUES(reason), revoked_at=NOW()";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setString(2, adminId);
            ps.setString(3, reason);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] revoke: " + e.getMessage());
            return false;
        }
    }

    @Override
    public boolean clearTicketRevocation(String userId) {
        String sql = "DELETE FROM kdc_ticket_revocation WHERE user_id = ?";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.executeUpdate();
            return true;
        } catch (Exception e) {
            System.err.println("[Lib-DB] clear revoke: " + e.getMessage());
            return false;
        }
    }
}
