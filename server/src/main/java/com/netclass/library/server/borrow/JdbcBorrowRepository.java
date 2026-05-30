package com.netclass.library.server.borrow;

import com.netclass.library.server.db.JdbcSupport;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * MySQL 版借阅仓库。
 *
 * <p>所有借阅单读写都落到 lib_borrow_order 表；涉及库存变化的操作会同时更新 lib_book。</p>
 */
final class JdbcBorrowRepository implements BorrowRepository {

    private final JdbcSupport jdbc;

    JdbcBorrowRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    /** 创建 PENDING 借阅申请，并返回数据库生成的 order_id。 */
    @Override
    public long createPending(String userId, int bookId) {
        String sql = "INSERT INTO lib_borrow_order (user_id, book_id, status) VALUES (?, ?, 'PENDING')";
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
            System.err.println("[Lib-DB] borrow create: " + e.getMessage());
        }
        return -1;
    }

    /** 单纯批准借阅单，不处理库存；保留给内存实现和兼容流程。 */
    @Override
    public boolean approve(long orderId, String librarianId, int borrowDays) {
        String sql = "UPDATE lib_borrow_order SET status='BORROWED', approved_by=?, borrow_at=NOW(), "
                + "due_at=DATE_ADD(NOW(), INTERVAL ? DAY) WHERE order_id=? AND status='PENDING'";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, librarianId);
            ps.setInt(2, borrowDays);
            ps.setLong(3, orderId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow approve: " + e.getMessage());
            return false;
        }
    }

    /** 事务式批准借阅：锁定借阅单，扣减库存，再更新借阅单状态。 */
    @Override
    public boolean approveWithInventory(long orderId, String librarianId, int borrowDays) {
        String orderSql = "SELECT book_id, status FROM lib_borrow_order WHERE order_id=? FOR UPDATE";
        String stockSql = "UPDATE lib_book SET available_count = available_count - 1 "
                + "WHERE book_id=? AND shelf_status=1 AND available_count > 0";
        String approveSql = "UPDATE lib_borrow_order SET status='BORROWED', approved_by=?, borrow_at=NOW(), "
                + "due_at=DATE_ADD(NOW(), INTERVAL ? DAY) WHERE order_id=? AND status='PENDING'";
        try (Connection c = jdbc.open()) {
            c.setAutoCommit(false);
            try {
                int bookId;
                try (PreparedStatement ps = c.prepareStatement(orderSql)) {
                    ps.setLong(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next() || !"PENDING".equals(rs.getString("status"))) {
                            c.rollback();
                            return false;
                        }
                        bookId = rs.getInt("book_id");
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(stockSql)) {
                    ps.setInt(1, bookId);
                    if (ps.executeUpdate() == 0) {
                        c.rollback();
                        return false;
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(approveSql)) {
                    ps.setString(1, librarianId);
                    ps.setInt(2, borrowDays);
                    ps.setLong(3, orderId);
                    if (ps.executeUpdate() == 0) {
                        c.rollback();
                        return false;
                    }
                }
                c.commit();
                return true;
            } catch (Exception e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow approveWithInventory: " + e.getMessage());
            return false;
        }
    }

    /** 拒绝 PENDING 借阅申请。 */
    @Override
    public boolean reject(long orderId, String librarianId) {
        String sql = "UPDATE lib_borrow_order SET status='REJECTED', approved_by=? WHERE order_id=? AND status='PENDING'";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, librarianId);
            ps.setLong(2, orderId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow reject: " + e.getMessage());
            return false;
        }
    }

    /** 给当前用户的 BORROWED 借阅单延长到期时间。 */
    @Override
    public boolean renew(String userId, int bookId, int extraDays) {
        String sql = "UPDATE lib_borrow_order SET due_at=DATE_ADD(due_at, INTERVAL ? DAY) "
                + "WHERE user_id=? AND book_id=? AND status='BORROWED'";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, extraDays);
            ps.setString(2, userId);
            ps.setInt(3, bookId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow renew: " + e.getMessage());
            return false;
        }
    }

    /** 标记借阅单归还，不处理库存；保留给兼容流程。 */
    @Override
    public boolean markReturned(long orderId) {
        String sql = "UPDATE lib_borrow_order SET status='RETURNED', return_at=NOW() WHERE order_id=? AND status IN ('BORROWED','OVERDUE')";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, orderId);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow return: " + e.getMessage());
            return false;
        }
    }

    /** 事务式归还：锁定借阅单，改状态，再恢复图书库存。 */
    @Override
    public boolean markReturnedWithInventory(long orderId) {
        String orderSql = "SELECT book_id, status FROM lib_borrow_order WHERE order_id=? FOR UPDATE";
        String returnSql = "UPDATE lib_borrow_order SET status='RETURNED', return_at=NOW() "
                + "WHERE order_id=? AND status IN ('BORROWED','OVERDUE')";
        String stockSql = "UPDATE lib_book SET available_count = LEAST(total_count, available_count + 1) WHERE book_id=?";
        try (Connection c = jdbc.open()) {
            c.setAutoCommit(false);
            try {
                int bookId;
                try (PreparedStatement ps = c.prepareStatement(orderSql)) {
                    ps.setLong(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            c.rollback();
                            return false;
                        }
                        String status = rs.getString("status");
                        if (!"BORROWED".equals(status) && !"OVERDUE".equals(status)) {
                            c.rollback();
                            return false;
                        }
                        bookId = rs.getInt("book_id");
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(returnSql)) {
                    ps.setLong(1, orderId);
                    if (ps.executeUpdate() == 0) {
                        c.rollback();
                        return false;
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(stockSql)) {
                    ps.setInt(1, bookId);
                    ps.executeUpdate();
                }
                c.commit();
                return true;
            } catch (Exception e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow returnWithInventory: " + e.getMessage());
            return false;
        }
    }

    /** 查询某个用户最近的借阅记录。 */
    @Override
    public List<BorrowOrderEntity> listByUser(String userId) {
        return queryList("SELECT * FROM lib_borrow_order WHERE user_id=? ORDER BY order_id DESC LIMIT 20", userId);
    }

    /** 查询所有待馆员审核的借阅申请。 */
    @Override
    public List<BorrowOrderEntity> listPending() {
        return queryList("SELECT * FROM lib_borrow_order WHERE status='PENDING' ORDER BY order_id", null);
    }

    /** 查询所有已借出或逾期未还的借阅单。 */
    @Override
    public List<BorrowOrderEntity> listBorrowed() {
        return queryList("SELECT * FROM lib_borrow_order WHERE status IN ('BORROWED','OVERDUE') ORDER BY order_id", null);
    }

    /** 按 order_id 查询借阅单。 */
    @Override
    public Optional<BorrowOrderEntity> findById(long orderId) {
        String sql = "SELECT * FROM lib_borrow_order WHERE order_id=? LIMIT 1";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(map(rs));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow findById: " + e.getMessage());
        }
        return Optional.empty();
    }

    /** 按图书 ID 标记一条借出记录归还，并恢复库存。 */
    @Override
    public boolean markReturnedForBook(int bookId) {
        String sql = "UPDATE lib_borrow_order SET status='RETURNED', return_at=NOW() "
                + "WHERE book_id=? AND status IN ('BORROWED','OVERDUE') LIMIT 1";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, bookId);
            boolean ok = ps.executeUpdate() > 0;
            if (ok) {
                String inc = "UPDATE lib_book SET available_count = LEAST(total_count, available_count + 1) WHERE book_id=?";
                try (PreparedStatement ps2 = c.prepareStatement(inc)) {
                    ps2.setInt(1, bookId);
                    ps2.executeUpdate();
                }
            }
            return ok;
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow returnForBook: " + e.getMessage());
            return false;
        }
    }

    /** 查询某个用户对某本书是否已有待审核、借出或逾期记录。 */
    @Override
    public Optional<BorrowOrderEntity> findActiveBorrow(String userId, int bookId) {
        String sql = "SELECT * FROM lib_borrow_order WHERE user_id=? AND book_id=? AND status IN ('PENDING','BORROWED','OVERDUE') LIMIT 1";
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setInt(2, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(map(rs));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow findActive: " + e.getMessage());
        }
        return Optional.empty();
    }

    /** 通用列表查询方法，减少 listByUser/listPending/listBorrowed 的重复代码。 */
    private List<BorrowOrderEntity> queryList(String sql, String userId) {
        List<BorrowOrderEntity> out = new ArrayList<>();
        try (Connection c = jdbc.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (userId != null) {
                ps.setString(1, userId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(map(rs));
                }
            }
        } catch (Exception e) {
            System.err.println("[Lib-DB] borrow list: " + e.getMessage());
        }
        return out;
    }

    /** 把 ResultSet 当前行转换成 BorrowOrderEntity。 */
    private static BorrowOrderEntity map(ResultSet rs) throws SQLException {
        Timestamp b = rs.getTimestamp("borrow_at");
        Timestamp d = rs.getTimestamp("due_at");
        Timestamp r = rs.getTimestamp("return_at");
        return new BorrowOrderEntity(
                rs.getLong("order_id"),
                rs.getString("user_id"),
                rs.getInt("book_id"),
                rs.getString("status"),
                b == null ? null : b.toLocalDateTime(),
                d == null ? null : d.toLocalDateTime(),
                r == null ? null : r.toLocalDateTime(),
                rs.getDouble("fine_amount"),
                rs.getString("approved_by")
        );
    }
}
