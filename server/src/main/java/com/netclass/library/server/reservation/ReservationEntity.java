package com.netclass.library.server.reservation;

/**
 * 预约记录实体，对应 lib_reservation 表。
 *
 * <p>记录预约 ID、预约用户、预约图书、当前状态和处理馆员。</p>
 */
public record ReservationEntity(
        long reservationId,
        String userId,
        int bookId,
        String status,
        String allocatedBy
) {
}
