package com.netclass.library.server.reservation;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
    public Optional<ReservationEntity> findById(long reservationId) {
        String sql = "SELECT reservation_id, user_id, book_id, status, allocated_by "
                + "FROM lib_reservation WHERE reservation_id=? LIMIT 1";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new ReservationEntity(
                        rs.getLong("reservation_id"),
                        rs.getString("user_id"),
                        rs.getInt("book_id"),
                        rs.getString("status"),
                        rs.getString("allocated_by")
                ));
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] reservation findById: " + e.getMessage());
        }
        return Optional.empty();
    }

    @Override
    public List<String> listWaitingSummary() {
        return listWaitingSummary(null);
    }

    @Override
    public List<String> listWaitingSummary(Integer bookId) {
        List<String> out = new ArrayList<>();
        String sql = "SELECT r.reservation_id, r.user_id, r.book_id, b.title FROM lib_reservation r "
                + "JOIN lib_book b ON r.book_id=b.book_id WHERE r.status='WAITING' "
                + (bookId == null || bookId <= 0 ? "" : "AND r.book_id=? ")
                + "ORDER BY r.reservation_id LIMIT 30";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (bookId != null && bookId > 0) {
                ps.setInt(1, bookId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add("reservationId=" + rs.getLong("reservation_id")
                            + " user=" + rs.getString("user_id")
                            + " book=" + rs.getInt("book_id")
                            + " title=" + rs.getString("title"));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] reservation list: " + e.getMessage());
        }
        return out;
    }

    @Override
    public boolean allocate(long reservationId, String librarianId) {
        String sql = "UPDATE lib_reservation SET status='ALLOCATED', allocated_by=? "
                + "WHERE reservation_id=? AND status='WAITING'";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, librarianId);
            ps.setLong(2, reservationId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] reservation allocate: " + e.getMessage());
            return false;
        }
    }
}
