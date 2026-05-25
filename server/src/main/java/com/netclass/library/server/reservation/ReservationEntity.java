package com.netclass.library.server.reservation;

public record ReservationEntity(
        long reservationId,
        String userId,
        int bookId,
        String status,
        String allocatedBy
) {
}
