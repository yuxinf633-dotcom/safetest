package com.netclass.library.server.reservation;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * MySQL 版预约仓库。
 *
 * <p>预约数据写入 lib_reservation，列表展示时会关联 lib_book 拿到书名。</p>
 */
final class JdbcReservationRepository implements ReservationRepository {

    private final JdbcSupport jdbc;

    JdbcReservationRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    /** 创建 WAITING 状态预约记录。 */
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

    /** 按 reservation_id 查询预约详情。 */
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

    /** 查询所有待处理预约摘要。 */
    @Override
    public List<String> listWaitingSummary() {
        return listWaitingSummary(null);
    }

    /** 查询待处理预约摘要，可按 bookId 筛选。 */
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

    /** 馆员分配预约，把状态改成 ALLOCATED 并记录处理人。 */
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
