package com.netclass.library.server.reservation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 内存版预约仓库。
 *
 * <p>没有数据库时用于演示预约流程，所有预约记录只保存在当前进程内。</p>
 */
final class InMemoryReservationRepository implements ReservationRepository {

    /** 内存内部使用的预约记录结构。 */
    private record Reservation(long id, String userId, int bookId, String status, String allocatedBy) {
    }

    private final AtomicLong seq = new AtomicLong(0);
    private final Map<Long, Reservation> reservations = new ConcurrentHashMap<>();

    /** 创建 WAITING 状态预约。 */
    @Override
    public long create(String userId, int bookId) {
        long id = seq.incrementAndGet();
        reservations.put(id, new Reservation(id, userId, bookId, "WAITING", null));
        return id;
    }

    /** 按预约 ID 查询并转换成对外实体。 */
    @Override
    public Optional<ReservationEntity> findById(long reservationId) {
        Reservation r = reservations.get(reservationId);
        if (r == null) {
            return Optional.empty();
        }
        return Optional.of(toEntity(r));
    }

    /** 查询所有等待处理的预约。 */
    @Override
    public List<String> listWaitingSummary() {
        return listWaitingSummary(null);
    }

    /** 按图书 ID 查询等待处理的预约。 */
    @Override
    public List<String> listWaitingSummary(Integer bookId) {
        List<String> out = new ArrayList<>();
        for (Reservation r : reservations.values()) {
            if (!"WAITING".equals(r.status())) {
                continue;
            }
            if (bookId != null && bookId > 0 && r.bookId() != bookId) {
                continue;
            }
            out.add("reservationId=" + r.id()
                    + " user=" + r.userId()
                    + " book=" + r.bookId());
        }
        return out;
    }

    /** 馆员分配预约，把状态从 WAITING 改成 ALLOCATED。 */
    @Override
    public boolean allocate(long reservationId, String librarianId) {
        Reservation r = reservations.get(reservationId);
        if (r == null || !"WAITING".equals(r.status())) {
            return false;
        }
        reservations.put(reservationId, new Reservation(r.id(), r.userId(), r.bookId(), "ALLOCATED", librarianId));
        return true;
    }

    /** 把内部记录转换成业务层使用的实体。 */
    private static ReservationEntity toEntity(Reservation r) {
        return new ReservationEntity(r.id(), r.userId(), r.bookId(), r.status(), r.allocatedBy());
    }
}
