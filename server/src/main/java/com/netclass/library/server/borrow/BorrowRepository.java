package com.netclass.library.server.borrow;

import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.db.JdbcSupport;

import java.util.List;
import java.util.Optional;

public interface BorrowRepository {

    long createPending(String userId, int bookId);

    boolean approve(long orderId, String librarianId, int borrowDays);

    default boolean approveWithInventory(long orderId, String librarianId, int borrowDays) {
        return approve(orderId, librarianId, borrowDays);
    }

    boolean reject(long orderId, String librarianId);

    boolean renew(String userId, int bookId, int extraDays);

    boolean markReturned(long orderId);

    default boolean markReturnedWithInventory(long orderId) {
        return markReturned(orderId);
    }

    List<BorrowOrderEntity> listByUser(String userId);

    List<BorrowOrderEntity> listPending();

    List<BorrowOrderEntity> listBorrowed();

    Optional<BorrowOrderEntity> findById(long orderId);

    Optional<BorrowOrderEntity> findActiveBorrow(String userId, int bookId);

    boolean markReturnedForBook(int bookId);

    static BorrowRepository create(LibrarySettings settings) {
        if (settings.jdbcUrl() != null && !settings.jdbcUrl().isBlank()) {
            return new JdbcBorrowRepository(JdbcSupport.getOrCreate(
                    settings.jdbcUrl(), settings.jdbcUser(), settings.jdbcPassword()));
        }
        return new InMemoryBorrowRepository();
    }
}
