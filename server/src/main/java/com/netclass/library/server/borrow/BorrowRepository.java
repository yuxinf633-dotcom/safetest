package com.netclass.library.server.borrow;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;
import java.util.Optional;

/**
 * 借阅仓库接口。
 *
 * <p>封装借阅单的创建、审核、续借、归还和查询，业务层不直接拼 SQL。</p>
 */
public interface BorrowRepository {

    /** 读者提交借阅申请，创建 PENDING 借阅单。 */
    long createPending(String userId, int bookId);

    /** 馆员批准借阅申请，只更新借阅单状态。 */
    boolean approve(long orderId, String librarianId, int borrowDays);

    /** 馆员批准借阅申请，并在 JDBC 实现里同时扣减库存。 */
    default boolean approveWithInventory(long orderId, String librarianId, int borrowDays) {
        return approve(orderId, librarianId, borrowDays);
    }

    /** 馆员拒绝借阅申请。 */
    boolean reject(long orderId, String librarianId);

    /** 读者续借，延长应还日期。 */
    boolean renew(String userId, int bookId, int extraDays);

    /** 标记借阅单已经归还。 */
    boolean markReturned(long orderId);

    /** 标记归还，并在 JDBC 实现里同时恢复库存。 */
    default boolean markReturnedWithInventory(long orderId) {
        return markReturned(orderId);
    }

    /** 查询某个用户的借阅记录。 */
    List<BorrowOrderEntity> listByUser(String userId);

    /** 查询所有待审核借阅单。 */
    List<BorrowOrderEntity> listPending();

    /** 查询所有已借出或逾期、等待归还的借阅单。 */
    List<BorrowOrderEntity> listBorrowed();

    /** 按借阅单 ID 查询详情。 */
    Optional<BorrowOrderEntity> findById(long orderId);

    /** 查找同一用户同一本书是否已经有进行中的借阅或申请。 */
    Optional<BorrowOrderEntity> findActiveBorrow(String userId, int bookId);

    /** 按图书 ID 找到一条借出记录并标记归还。 */
    boolean markReturnedForBook(int bookId);

    /** 根据配置创建 JDBC 或内存版仓库。 */
    static BorrowRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcBorrowRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryBorrowRepository();
    }
}
