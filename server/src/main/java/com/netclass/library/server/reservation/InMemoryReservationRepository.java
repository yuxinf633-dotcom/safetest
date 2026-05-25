package com.netclass.library.server.reservation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

final class InMemoryReservationRepository implements ReservationRepository {

    private record Reservation(long id, String userId, int bookId, String status, String allocatedBy) {
    }

    private final AtomicLong seq = new AtomicLong(0);
    private final Map<Long, Reservation> reservations = new ConcurrentHashMap<>();

    @Override
    public long create(String userId, int bookId) {
        long id = seq.incrementAndGet();
        reservations.put(id, new Reservation(id, userId, bookId, "WAITING", null));
        return id;
    }

    @Override
    public Optional<ReservationEntity> findById(long reservationId) {
        Reservation r = reservations.get(reservationId);
        if (r == null) {
            return Optional.empty();
        }
        return Optional.of(toEntity(r));
    }

    @Override
    public List<String> listWaitingSummary() {
        return listWaitingSummary(null);
    }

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

    @Override
    public boolean allocate(long reservationId, String librarianId) {
        Reservation r = reservations.get(reservationId);
        if (r == null || !"WAITING".equals(r.status())) {
            return false;
        }
        reservations.put(reservationId, new Reservation(r.id(), r.userId(), r.bookId(), "ALLOCATED", librarianId));
        return true;
    }

    private static ReservationEntity toEntity(Reservation r) {
        return new ReservationEntity(r.id(), r.userId(), r.bookId(), r.status(), r.allocatedBy());
    }
}
