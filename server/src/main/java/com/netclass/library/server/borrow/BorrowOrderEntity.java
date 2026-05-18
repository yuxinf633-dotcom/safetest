package com.netclass.library.server.borrow;

import java.time.LocalDateTime;

public record BorrowOrderEntity(
        long orderId,
        String userId,
        int bookId,
        String status,
        LocalDateTime borrowAt,
        LocalDateTime dueAt,
        LocalDateTime returnAt,
        double fineAmount,
        String approvedBy
) {
}
