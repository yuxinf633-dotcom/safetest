package com.netclass.library.server.business;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.server.admin.UserAdminRepository;
import com.netclass.library.server.audit.AuditRepository;
import com.netclass.library.server.authz.PermissionMatrix;
import com.netclass.library.server.book.BookEntity;
import com.netclass.library.server.book.BookRepository;
import com.netclass.library.server.borrow.BorrowOrderEntity;
import com.netclass.library.server.borrow.BorrowRepository;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.reservation.ReservationRepository;
import com.netclass.library.server.security.RevocationRepository;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 图书馆业务：借阅、预约、审核、管理（action 3–9）。
 */
public final class LibraryBusinessService {

    public record BusinessOutcome(int status, String message, String data) {
    }

    private final BookRepository books;
    private final BorrowRepository borrows;
    private final ReservationRepository reservations;
    private final AuditRepository audit;
    private final UserAdminRepository userAdmin;
    private final RevocationRepository revocations;

    public LibraryBusinessService(LibrarySettings settings) {
        this.books = BookRepository.create(settings);
        this.borrows = BorrowRepository.create(settings);
        this.reservations = ReservationRepository.create(settings);
        this.audit = AuditRepository.create(settings);
        this.userAdmin = UserAdminRepository.create(settings);
        this.revocations = RevocationRepository.create(settings);
    }

    public BusinessOutcome dispatch(DecryptedTicket ticket, BusinessRequest req, boolean externalNetwork) {
        int action = req.action();
        String userId = ticket.clientId();
        int level = ticket.userLevel();

        if (revocations.isRevoked(userId)) {
            return finish(userId, action, externalNetwork, req.resourceId(),
                    new BusinessOutcome(StatusCodes.ERR_TICKET_EXPIRED, "账号已被强制下线", null));
        }
        if (!PermissionMatrix.isActionAllowed(level, action)) {
            return finish(userId, action, externalNetwork, req.resourceId(),
                    new BusinessOutcome(StatusCodes.ERR_LEVEL_DENIED, "当前角色无权执行: " + ActionCodes.label(action), null));
        }

        int bookId = req.resourceId() > 0 ? req.resourceId() : 0;
        Optional<BookEntity> bookOpt = bookId > 0 ? books.findById(bookId) : Optional.empty();
        if (bookId > 0 && bookOpt.isEmpty() && action != ActionCodes.AUDIT_LOG && action != ActionCodes.USER_ADMIN) {
            return finish(userId, action, externalNetwork, bookId,
                    new BusinessOutcome(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书不存在: " + bookId, null));
        }
        if (bookOpt.isPresent() && !PermissionMatrix.canAccessSecurityLevel(level, bookOpt.get().securityLevel(), externalNetwork)) {
            return finish(userId, action, externalNetwork, bookId,
                    new BusinessOutcome(StatusCodes.ERR_LEVEL_DENIED, "无权访问该密级图书", null));
        }

        BusinessOutcome outcome = switch (action) {
            case ActionCodes.BORROW_APPLY -> borrowApply(userId, bookOpt.get());
            case ActionCodes.RESERVE -> reserve(userId, bookOpt.get());
            case ActionCodes.RENEW -> renew(userId, bookId);
            case ActionCodes.RETURN_AUDIT -> returnAudit(level, userId, bookId);
            case ActionCodes.SHELF_MANAGE -> shelfManage(bookId, req.resourceHint());
            case ActionCodes.USER_ADMIN -> userAdmin(level, userId, req);
            case ActionCodes.AUDIT_LOG -> auditLog(level);
            default -> new BusinessOutcome(StatusCodes.ERR_ACTION_INVALID, "未支持的业务动作", null);
        };
        return finish(userId, action, externalNetwork, bookId > 0 ? bookId : null, outcome);
    }

    private BusinessOutcome borrowApply(String userId, BookEntity book) {
        if (!book.onShelf() || book.availableCount() <= 0) {
            return new BusinessOutcome(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书不可借", null);
        }
        if (borrows.findActiveBorrow(userId, book.bookId()).isPresent()) {
            return new BusinessOutcome(StatusCodes.ERR_BAD_REQUEST, "已有进行中的借阅/申请", null);
        }
        long orderId = borrows.createPending(userId, book.bookId());
        if (orderId < 0) {
            return new BusinessOutcome(StatusCodes.ERR_INTERNAL, "创建借阅单失败", null);
        }
        return new BusinessOutcome(StatusCodes.SUCCESS, "借阅申请已提交，待馆员审核", "orderId=" + orderId);
    }

    private BusinessOutcome reserve(String userId, BookEntity book) {
        long id = reservations.create(userId, book.bookId());
        return new BusinessOutcome(StatusCodes.SUCCESS, "预约成功", "reservationId=" + id);
    }

    private BusinessOutcome renew(String userId, int bookId) {
        if (borrows.renew(userId, bookId, 7)) {
            return new BusinessOutcome(StatusCodes.SUCCESS, "续借成功，延长 7 天", null);
        }
        return new BusinessOutcome(StatusCodes.ERR_BAD_REQUEST, "无在借记录可续借", null);
    }

    private BusinessOutcome returnAudit(int userLevel, String librarianId, int bookId) {
        if (userLevel < 2) {
            return new BusinessOutcome(StatusCodes.ERR_LEVEL_DENIED, "需馆员权限", null);
        }
        StringBuilder sb = new StringBuilder();
        List<BorrowOrderEntity> pending = borrows.listPending();
        for (BorrowOrderEntity o : pending) {
            if (bookId > 0 && o.bookId() != bookId) {
                continue;
            }
            if (borrows.approve(o.orderId(), librarianId, 14)) {
                books.updateShelf(o.bookId(), 1, -1);
                sb.append("已批准 #").append(o.orderId()).append(" ");
            }
        }
        if (bookId > 0 && borrows.markReturnedForBook(bookId)) {
            sb.append("已登记归还 book=").append(bookId);
        }
        if (sb.length() == 0) {
            sb.append("待审核: ").append(pending.stream()
                    .map(o -> "#" + o.orderId() + " user=" + o.userId() + " book=" + o.bookId())
                    .collect(Collectors.joining("; ")));
        }
        return new BusinessOutcome(StatusCodes.SUCCESS, "借还审核处理完成", sb.toString());
    }

    private BusinessOutcome shelfManage(int bookId, String hint) {
        if (bookId <= 0) {
            return new BusinessOutcome(StatusCodes.ERR_BAD_REQUEST, "请指定 bookId", null);
        }
        boolean off = hint != null && hint.contains("off");
        books.updateShelf(bookId, off ? 0 : 1, 0);
        return new BusinessOutcome(StatusCodes.SUCCESS, off ? "已下架" : "已上架", "bookId=" + bookId);
    }

    private BusinessOutcome userAdmin(int userLevel, String adminId, BusinessRequest req) {
        if (userLevel < 3) {
            return new BusinessOutcome(StatusCodes.ERR_LEVEL_DENIED, "需管理员权限", null);
        }
        String hint = req.resourceHint() == null ? "" : req.resourceHint();
        if (hint.startsWith("freeze:")) {
            String target = hint.substring(7);
            userAdmin.setAccountStatus(target, 0);
            userAdmin.revokeTickets(target, adminId, "管理员冻结");
            return new BusinessOutcome(StatusCodes.SUCCESS, "已冻结并强制下线: " + target, null);
        }
        if (hint.startsWith("unfreeze:")) {
            String target = hint.substring(9);
            userAdmin.setAccountStatus(target, 1);
            return new BusinessOutcome(StatusCodes.SUCCESS, "已解冻: " + target, null);
        }
        List<String> users = userAdmin.listUsers();
        return new BusinessOutcome(StatusCodes.SUCCESS, "用户列表", String.join("\n", users));
    }

    private BusinessOutcome auditLog(int userLevel) {
        List<String> lines = audit.recent(userLevel >= 3 ? 50 : 20);
        return new BusinessOutcome(StatusCodes.SUCCESS, "安全审计日志", String.join("\n", lines));
    }

    private BusinessOutcome finish(String userId, int action, boolean external, Integer resId, BusinessOutcome o) {
        audit.append(userId, action, o.status(), external ? "EXTERNAL" : "INTERNAL", resId,
                o.message() + (o.data() != null ? " | " + o.data() : ""));
        return o;
    }

    public List<BookEntity> searchBooks(String keyword, Integer levelFilter) {
        return books.search(keyword, levelFilter);
    }
}
