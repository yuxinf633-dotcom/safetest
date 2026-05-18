package com.netclass.library.server.reservation;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

final class JdbcReservationRepository implements ReservationRepository {

    private final JdbcSupport jdbc;

    JdbcReservationRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long create(String userId, int bookId) {
        String sql = "INSERT INTO lib_reservation (user_id, book_id, status) VALUES (?, ?, 'WAITING')";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, userId);
            ps.setInt(2, bookId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] reservation create: " + e.getMessage());
        }
        return -1;
    }

    @Override
    public List<String> listWaitingSummary() {
        List<String> out = new ArrayList<>();
        String sql = "SELECT r.reservation_id, r.user_id, b.title FROM lib_reservation r "
                + "JOIN lib_book b ON r.book_id=b.book_id WHERE r.status='WAITING' ORDER BY r.reservation_id LIMIT 30";
        try (Connection c = jdbc.open();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add("#" + rs.getLong("reservation_id") + " " + rs.getString("user_id") + " → " + rs.getString("title"));
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] reservation list: " + e.getMessage());
        }
        return out;
    }
}
