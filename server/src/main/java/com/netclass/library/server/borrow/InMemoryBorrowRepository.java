package com.netclass.library.server.borrow;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

final class InMemoryBorrowRepository implements BorrowRepository {

    private final AtomicLong seq = new AtomicLong(100);
    private final Map<Long, BorrowOrderEntity> orders = new ConcurrentHashMap<>();

    InMemoryBorrowRepository() {
        long id = seq.incrementAndGet();
        orders.put(id, new BorrowOrderEntity(id, "20260001", 1002, "BORROWED",
                LocalDateTime.now().minusDays(10), LocalDateTime.now().minusDays(3), null, 0, "20260002"));
    }

    @Override
    public long createPending(String userId, int bookId) {
        long id = seq.incrementAndGet();
        orders.put(id, new BorrowOrderEntity(id, userId, bookId, "PENDING", null, null, null, 0, null));
        return id;
    }

    @Override
    public boolean approve(long orderId, String librarianId, int borrowDays) {
        BorrowOrderEntity o = orders.get(orderId);
        if (o == null || !"PENDING".equals(o.status())) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        orders.put(orderId, new BorrowOrderEntity(orderId, o.userId(), o.bookId(), "BORROWED",
                now, now.plusDays(borrowDays), null, 0, librarianId));
        return true;
    }

    @Override
    public boolean reject(long orderId, String librarianId) {
        BorrowOrderEntity o = orders.get(orderId);
        if (o == null || !"PENDING".equals(o.status())) {
            return false;
        }
        orders.put(orderId, new BorrowOrderEntity(orderId, o.userId(), o.bookId(), "REJECTED",
                null, null, null, 0, librarianId));
        return true;
    }

    @Override
    public boolean renew(String userId, int bookId, int extraDays) {
        for (BorrowOrderEntity o : orders.values()) {
            if (userId.equals(o.userId()) && o.bookId() == bookId && "BORROWED".equals(o.status())) {
                orders.put(o.orderId(), new BorrowOrderEntity(o.orderId(), o.userId(), o.bookId(), "BORROWED",
                        o.borrowAt(), o.dueAt().plusDays(extraDays), o.returnAt(), o.fineAmount(), o.approvedBy()));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean markReturned(long orderId) {
        BorrowOrderEntity o = orders.get(orderId);
        if (o == null) {
            return false;
        }
        orders.put(orderId, new BorrowOrderEntity(orderId, o.userId(), o.bookId(), "RETURNED",
                o.borrowAt(), o.dueAt(), LocalDateTime.now(), o.fineAmount(), o.approvedBy()));
        return true;
    }

    @Override
    public List<BorrowOrderEntity> listByUser(String userId) {
        List<BorrowOrderEntity> out = new ArrayList<>();
        for (BorrowOrderEntity o : orders.values()) {
            if (userId.equals(o.userId())) {
                out.add(o);
            }
        }
        return out;
    }

    @Override
    public List<BorrowOrderEntity> listPending() {
        List<BorrowOrderEntity> out = new ArrayList<>();
        for (BorrowOrderEntity o : orders.values()) {
            if ("PENDING".equals(o.status())) {
                out.add(o);
            }
        }
        return out;
    }

    @Override
    public List<BorrowOrderEntity> listBorrowed() {
        List<BorrowOrderEntity> out = new ArrayList<>();
        for (BorrowOrderEntity o : orders.values()) {
            if ("BORROWED".equals(o.status()) || "OVERDUE".equals(o.status())) {
                out.add(o);
            }
        }
        return out;
    }

    @Override
    public Optional<BorrowOrderEntity> findById(long orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }

    @Override
    public boolean markReturnedForBook(int bookId) {
        for (BorrowOrderEntity o : orders.values()) {
            if (o.bookId() == bookId && ("BORROWED".equals(o.status()) || "OVERDUE".equals(o.status()))) {
                markReturned(o.orderId());
                return true;
            }
        }
        return false;
    }

    @Override
    public Optional<BorrowOrderEntity> findActiveBorrow(String userId, int bookId) {
        return orders.values().stream()
                .filter(o -> userId.equals(o.userId()) && o.bookId() == bookId
                        && ("PENDING".equals(o.status()) || "BORROWED".equals(o.status())))
                .findFirst();
    }
}
