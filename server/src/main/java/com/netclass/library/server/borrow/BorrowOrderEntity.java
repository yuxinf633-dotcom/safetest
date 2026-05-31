package com.netclass.library.server.borrow;

import java.time.LocalDateTime;

/**
 * 借阅订单实体，对应 lib_borrow_order 表。
 *
 * <p>记录谁借了哪本书、当前状态、借出时间、应还时间、归还时间和审核馆员。</p>
 */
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
