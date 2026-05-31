package com.netclass.library.server.borrow;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 内存版借阅仓库。
 *
 * <p>用于无数据库的本地演示和测试，服务重启后借阅单会丢失。</p>
 */
final class InMemoryBorrowRepository implements BorrowRepository {

    private final AtomicLong seq = new AtomicLong(100);
    private final Map<Long, BorrowOrderEntity> orders = new ConcurrentHashMap<>();

    /** 初始化一条已借出的记录，方便馆员归还流程演示。 */
    InMemoryBorrowRepository() {
        long id = seq.incrementAndGet();
        orders.put(id, new BorrowOrderEntity(id, "20260001", 1002, "BORROWED",
                LocalDateTime.now().minusDays(10), LocalDateTime.now().minusDays(3), null, 0, "20260002"));
    }

    /** 创建待审核借阅单。 */
    @Override
    public long createPending(String userId, int bookId) {
        long id = seq.incrementAndGet();
        orders.put(id, new BorrowOrderEntity(id, userId, bookId, "PENDING", null, null, null, 0, null));
        return id;
    }

    /** 批准待审核借阅单，把状态改成 BORROWED 并写入借出/到期时间。 */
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

    /** 拒绝待审核借阅单，把状态改成 REJECTED。 */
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

    /** 续借当前用户正在借阅的图书。 */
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

    /** 标记某张借阅单已经归还。 */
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

    /** 列出某个用户的全部借阅记录。 */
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

    /** 列出所有 PENDING 状态的借阅申请。 */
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

    /** 列出所有已借出或逾期未还的借阅单。 */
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

    /** 按借阅单 ID 查询。 */
    @Override
    public Optional<BorrowOrderEntity> findById(long orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }

    /** 按图书 ID 找到借出记录并归还。 */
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

    /** 判断同一用户同一本书是否已经有待审核或已借出记录。 */
    @Override
    public Optional<BorrowOrderEntity> findActiveBorrow(String userId, int bookId) {
        return orders.values().stream()
                .filter(o -> userId.equals(o.userId()) && o.bookId() == bookId
                        && ("PENDING".equals(o.status()) || "BORROWED".equals(o.status())))
                .findFirst();
    }
}
