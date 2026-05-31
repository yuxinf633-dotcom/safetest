package com.netclass.library.kdc.directory;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class JdbcKdcDirectory implements KdcDirectory {

    private static final int MAX_FAILURES = 5;

    private final HikariDataSource dataSource;

    public JdbcKdcDirectory(String jdbcUrl, String user, String password) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(user == null ? "" : user);
        config.setPassword(password == null ? "" : password);
        config.setMaximumPoolSize(8);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(10_000);
        config.setPoolName("kdc-" + Integer.toHexString(jdbcUrl.hashCode()));
        this.dataSource = new HikariDataSource(config);
    }

    private Connection open() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public Optional<KdcUserRecord> findUser(String userId) {
        String sql = "SELECT user_id, password_hash, user_level, account_status, failed_login_count, rsa_public_key_pem "
                + "FROM kdc_user_credentials WHERE user_id = ?";
        String legacySql = "SELECT user_id, password_hash, user_level, account_status, failed_login_count "
                + "FROM kdc_user_credentials WHERE user_id = ?";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return readUserRecord(rs, userId, true);
            }
        } catch (Exception e) {
            if (isUnknownColumn(e, "rsa_public_key_pem")) {
                try (Connection c = open();
                     PreparedStatement ps = c.prepareStatement(legacySql)) {
                    ps.setString(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        return readUserRecord(rs, userId, false);
                    }
                } catch (Exception legacy) {
                    System.err.println("[KDC-DB] findUser failed: " + legacy.getMessage());
                    return Optional.empty();
                }
            }
            System.err.println("[KDC-DB] findUser failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    private static Optional<KdcUserRecord> readUserRecord(ResultSet rs, String userId, boolean hasRsaColumn)
            throws SQLException {
        if (!rs.next()) {
            return Optional.empty();
        }
        if (rs.getInt("account_status") != 1) {
            return Optional.empty();
        }
        if (rs.getInt("failed_login_count") >= MAX_FAILURES) {
            System.err.println("[KDC-DB] account locked: " + userId);
            return Optional.empty();
        }
        return Optional.of(new KdcUserRecord(
                rs.getString("user_id"),
                rs.getString("password_hash").trim().toLowerCase(),
                rs.getInt("user_level"),
                hasRsaColumn ? rs.getString("rsa_public_key_pem") : null
        ));
    }

    private static boolean isUnknownColumn(Exception e, String column) {
        String message = e.getMessage();
        return message != null && message.contains("Unknown column") && message.contains(column);
    }

    private boolean hasColumn(String table, String column) {
        String sql = "SELECT COUNT(*) FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean registerUser(String userId, String passwordHashHex, int userLevel, String displayName,
                                String rsaPublicKeyPem) {
        if (rsaPublicKeyPem == null || rsaPublicKeyPem.isBlank()) {
            return false;
        }
        String role = userLevel >= 3 ? "ADMIN" : (userLevel >= 2 ? "LIBRARIAN" : "READER");
        boolean hasRsaColumn = hasColumn("kdc_user_credentials", "rsa_public_key_pem");
        String sql = hasRsaColumn
                ? "INSERT INTO kdc_user_credentials (user_id, password_hash, user_level, role_code, display_name, rsa_public_key_pem) "
                + "VALUES (?, ?, ?, ?, ?, ?)"
                : "INSERT INTO kdc_user_credentials (user_id, password_hash, user_level, role_code, display_name) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setString(2, passwordHashHex.toLowerCase());
            ps.setInt(3, userLevel);
            ps.setString(4, role);
            ps.setString(5, displayName == null ? userId : displayName);
            if (hasRsaColumn) {
                ps.setString(6, rsaPublicKeyPem.trim());
            }
            ps.executeUpdate();
            return true;
        } catch (Exception e) {
            System.err.println("[KDC-DB] registerUser: " + e.getMessage());
            return false;
        }
    }

    @Override
    public Optional<String> findUserPublicKeyPem(String userId) {
        if (!hasColumn("kdc_user_credentials", "rsa_public_key_pem")) {
            return Optional.empty();
        }
        String sql = "SELECT rsa_public_key_pem FROM kdc_user_credentials WHERE user_id = ? AND account_status = 1";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                String pem = rs.getString("rsa_public_key_pem");
                if (pem == null || pem.isBlank()) {
                    return Optional.empty();
                }
                return Optional.of(pem.trim());
            }
        } catch (Exception e) {
            System.err.println("[KDC-DB] findUserPublicKeyPem failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void recordAuthFailure(String userId, String failureType, String networkType, String detail) {
        String logSql = "INSERT INTO kdc_auth_failure_log (user_id, failure_type, network_type, detail) VALUES (?, ?, ?, ?)";
        String incSql = "UPDATE kdc_user_credentials SET failed_login_count = failed_login_count + 1, last_failed_at = NOW() "
                + "WHERE user_id = ?";
        String lockSql = "UPDATE kdc_user_credentials SET account_status = 0 WHERE user_id = ? AND failed_login_count >= ?";
        String revokeSql = "INSERT INTO kdc_ticket_revocation (user_id, revoked_by, reason) VALUES (?, 'KDC', ?) "
                + "ON DUPLICATE KEY UPDATE revoked_by=VALUES(revoked_by), reason=VALUES(reason), revoked_at=NOW()";
        try (Connection c = open()) {
            try (PreparedStatement ps = c.prepareStatement(logSql)) {
                ps.setString(1, userId);
                ps.setString(2, failureType);
                ps.setString(3, networkType);
                ps.setString(4, detail);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(incSql)) {
                ps.setString(1, userId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(lockSql)) {
                ps.setString(1, userId);
                ps.setInt(2, MAX_FAILURES);
                if (ps.executeUpdate() > 0) {
                    try (PreparedStatement revoke = c.prepareStatement(revokeSql)) {
                        revoke.setString(1, userId);
                        revoke.setString(2, "Too many authentication failures");
                        revoke.executeUpdate();
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[KDC-DB] recordAuthFailure: " + e.getMessage());
        }
    }

    @Override
    public void clearAuthFailures(String userId) {
        String sql = "UPDATE kdc_user_credentials SET failed_login_count = 0, last_failed_at = NULL WHERE user_id = ?";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.executeUpdate();
        } catch (Exception e) {
            System.err.println("[KDC-DB] clearAuthFailures: " + e.getMessage());
        }
    }

    @Override
    public boolean isTicketRevoked(String userId, long ticketIssuedAtMillis) {
        String sql = "SELECT revoked_at FROM kdc_ticket_revocation WHERE user_id = ? LIMIT 1";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                return ticketIssuedAtMillis <= rs.getTimestamp("revoked_at").getTime();
            }
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public List<String> listUsers() {
        List<String> out = new ArrayList<>();
        String sql = "SELECT user_id, user_level, role_code, display_name, account_status "
                + "FROM kdc_user_credentials ORDER BY user_id";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString("user_id") + " L" + rs.getInt("user_level")
                        + " " + rs.getString("role_code")
                        + " " + rs.getString("display_name")
                        + (rs.getInt("account_status") == 1 ? " [正常]" : " [冻结]"));
            }
        } catch (Exception e) {
            System.err.println("[KDC-DB] listUsers: " + e.getMessage());
        }
        return out;
    }

    @Override
    public boolean setAccountStatus(String userId, int status) {
        String sql = "UPDATE kdc_user_credentials SET account_status=? WHERE user_id=?";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, status == 1 ? 1 : 0);
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[KDC-DB] setAccountStatus: " + e.getMessage());
            return false;
        }
    }

    @Override
    public boolean revokeTickets(String userId, String adminId, String reason) {
        String sql = "INSERT INTO kdc_ticket_revocation (user_id, revoked_by, reason) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE revoked_by=VALUES(revoked_by), reason=VALUES(reason), revoked_at=NOW()";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setString(2, adminId);
            ps.setString(3, reason);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[KDC-DB] revokeTickets: " + e.getMessage());
            return false;
        }
    }

    @Override
    public boolean clearTicketRevocation(String userId) {
        String sql = "DELETE FROM kdc_ticket_revocation WHERE user_id = ?";
        try (Connection c = open();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.executeUpdate();
            return true;
        } catch (Exception e) {
            System.err.println("[KDC-DB] clearTicketRevocation: " + e.getMessage());
            return false;
        }
    }
}
