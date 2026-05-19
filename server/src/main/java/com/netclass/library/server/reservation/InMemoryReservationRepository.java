package com.netclass.library.server.reservation;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

final class InMemoryReservationRepository implements ReservationRepository {

    private final AtomicLong seq = new AtomicLong(0);
    private final List<String> waiting = new CopyOnWriteArrayList<>();

    @Override
    public long create(String userId, int bookId) {
        long id = seq.incrementAndGet();
        waiting.add("#" + id + " " + userId + " -> bookId=" + bookId);
        return id;
    }

    @Override
    public List<String> listWaitingSummary() {
        return new ArrayList<>(waiting);
    }
}
