package com.netclass.library.kdc.directory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Optional;

public final class JdbcKdcDirectory implements KdcDirectory {

    private final String jdbcUrl;
    private final String user;
    private final String password;

    public JdbcKdcDirectory(String jdbcUrl, String user, String password) {
        this.jdbcUrl = jdbcUrl;
        this.user = user == null ? "" : user;
        this.password = password == null ? "" : password;
    }

    @Override
    public Optional<KdcUserRecord> findUser(String userId) {
        String sql = "SELECT user_id, password_hash, user_level, account_status FROM kdc_user_credentials WHERE user_id = ?";
        try (Connection c = DriverManager.getConnection(jdbcUrl, user, password);
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                if (rs.getInt("account_status") != 1) {
                    return Optional.empty();
                }
                return Optional.of(new KdcUserRecord(
                        rs.getString("user_id"),
                        rs.getString("password_hash").trim().toLowerCase(),
                        rs.getInt("user_level")
                ));
            }
        } catch (Exception e) {
            System.err.println("[KDC-DB] findUser failed: " + e.getMessage());
            return Optional.empty();
        }
    }
}
