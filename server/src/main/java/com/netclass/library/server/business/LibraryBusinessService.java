package com.netclass.library.server.business;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.BusinessResultPayload;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Library workflows for borrow, reservation, audit, shelf management, and user administration.
 */
public final class LibraryBusinessService {

    public record BusinessOutcome(int status, String message, BusinessResultPayload result) {
        public String auditText() {
            if (result == null) {
                return message;
            }
            String attrs = result.attributes() == null || result.attributes().isEmpty()
                    ? ""
                    : " " + result.attributes();
            String lines = result.lines() == null || result.lines().isEmpty()
                    ? ""
                    : " " + String.join("; ", result.lines());
            return message + attrs + lines;
        }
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

        if (revocations.isTicketRevoked(userId, ticket.issuedAt())) {
            return finish(userId, action, externalNetwork, req.resourceId(),
                    fail(StatusCodes.ERR_TICKET_EXPIRED, "账号已被强制下线，当前票据已失效"));
        }
        if (!PermissionMatrix.isActionAllowed(level, action)) {
            return finish(userId, action, externalNetwork, req.resourceId(),
                    fail(StatusCodes.ERR_LEVEL_DENIED, "当前角色无权执行: " + ActionCodes.label(action)));
        }

        int bookId = req.resourceId() > 0 ? req.resourceId() : 0;
        Optional<BookEntity> bookOpt = bookId > 0 ? books.findById(bookId) : Optional.empty();
        if (bookId > 0 && bookOpt.isEmpty() && action != ActionCodes.AUDIT_LOG && action != ActionCodes.USER_ADMIN) {
            return finish(userId, action, externalNetwork, bookId,
                    fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书不存在: " + bookId));
        }
        if (bookOpt.isPresent()
                && !PermissionMatrix.canAccessSecurityLevel(level, bookOpt.get().securityLevel(), externalNetwork)) {
            return finish(userId, action, externalNetwork, bookId,
                    fail(StatusCodes.ERR_LEVEL_DENIED, "无权访问该密级图书"));
        }

        BusinessOutcome outcome = switch (action) {
            case ActionCodes.BORROW_APPLY -> borrowApply(userId, bookOpt.get());
            case ActionCodes.RESERVE -> reserve(userId, bookOpt.get());
            case ActionCodes.RENEW -> renew(userId, bookId);
            case ActionCodes.RETURN_AUDIT -> returnAudit(level, userId, bookId, req.resourceHint());
            case ActionCodes.SHELF_MANAGE -> shelfManage(bookId, req.resourceHint());
            case ActionCodes.USER_ADMIN -> userAdmin(level, userId, req);
            case ActionCodes.AUDIT_LOG -> auditLog(level);
            default -> fail(StatusCodes.ERR_ACTION_INVALID, "不支持的业务动作");
        };
        return finish(userId, action, externalNetwork, bookId > 0 ? bookId : null, outcome);
    }

    private static BusinessOutcome fail(int status, String message) {
        return new BusinessOutcome(status, message, BusinessResultPayload.empty("error", message));
    }

    private BusinessOutcome borrowApply(String userId, BookEntity book) {
        if (!book.onShelf() || book.availableCount() <= 0) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书当前不可借");
        }
        if (borrows.findActiveBorrow(userId, book.bookId()).isPresent()) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "已有进行中的借阅或申请");
        }
        long orderId = borrows.createPending(userId, book.bookId());
        if (orderId < 0) {
            return fail(StatusCodes.ERR_INTERNAL, "创建借阅单失败");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "借阅申请已提交，等待馆员审核",
                BusinessResultPayload.attributes("borrow", "借阅申请", Map.of(
                        "orderId", Long.toString(orderId),
                        "bookId", Integer.toString(book.bookId()),
                        "title", book.title(),
                        "state", "PENDING"
                ))
        );
    }

    private BusinessOutcome reserve(String userId, BookEntity book) {
        long id = reservations.create(userId, book.bookId());
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "预约成功",
                BusinessResultPayload.attributes("reservation", "预约图书", Map.of(
                        "reservationId", Long.toString(id),
                        "bookId", Integer.toString(book.bookId()),
                        "title", book.title()
                ))
        );
    }

    private BusinessOutcome renew(String userId, int bookId) {
        if (borrows.renew(userId, bookId, 7)) {
            return new BusinessOutcome(
                    StatusCodes.SUCCESS,
                    "续借成功，延长 7 天",
                    BusinessResultPayload.attributes("renew", "续借", Map.of(
                            "bookId", Integer.toString(bookId),
                            "extendDays", "7"
                    ))
            );
        }
        return fail(StatusCodes.ERR_BAD_REQUEST, "没有可续借的在借记录");
    }

    private BusinessOutcome returnAudit(int userLevel, String librarianId, int bookId, String hint) {
        if (userLevel < 2) {
            return fail(StatusCodes.ERR_LEVEL_DENIED, "需要馆员权限");
        }
        String h = hint == null ? "" : hint.trim().toLowerCase();
        boolean listOnly = "list".equals(h) || "pending".equals(h);
        boolean doReturn = h.contains("return");

        List<String> lines = new ArrayList<>();
        List<BorrowOrderEntity> pending = borrows.listPending();
        if (!listOnly) {
            for (BorrowOrderEntity o : pending) {
                if (bookId > 0 && o.bookId() != bookId) {
                    continue;
                }
                if (borrows.approve(o.orderId(), librarianId, 14)) {
                    books.updateShelf(o.bookId(), 1, -1);
                    lines.add("已批准 #" + o.orderId() + " user=" + o.userId() + " book=" + o.bookId());
                }
            }
            if (doReturn && bookId > 0 && borrows.markReturnedForBook(bookId)) {
                books.updateShelf(bookId, 1, 1);
                lines.add("已登记归还 book=" + bookId);
            }
        }
        if (listOnly || lines.isEmpty()) {
            for (BorrowOrderEntity o : pending) {
                if (bookId > 0 && o.bookId() != bookId) {
                    continue;
                }
                lines.add("待审核 #" + o.orderId() + " user=" + o.userId() + " book=" + o.bookId());
            }
            if (lines.isEmpty()) {
                lines.add("（当前无待审核借阅单）");
            }
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "借还审核处理完成",
                BusinessResultPayload.lines("returnAudit", "借还审核", lines)
        );
    }

    private BusinessOutcome shelfManage(int bookId, String hint) {
        if (bookId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请指定 bookId");
        }
        boolean off = hint != null && hint.contains("off");
        books.updateShelf(bookId, off ? 0 : 1, 0);
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                off ? "已下架" : "已上架",
                BusinessResultPayload.attributes("shelf", "上下架管理", Map.of(
                        "bookId", Integer.toString(bookId),
                        "onShelf", Boolean.toString(!off)
                ))
        );
    }

    private BusinessOutcome userAdmin(int userLevel, String adminId, BusinessRequest req) {
        if (userLevel < 3) {
            return fail(StatusCodes.ERR_LEVEL_DENIED, "需要管理员权限");
        }
        String hint = req.resourceHint() == null ? "" : req.resourceHint();
        if (hint.startsWith("freeze:")) {
            String target = hint.substring(7);
            userAdmin.setAccountStatus(target, 0);
            userAdmin.revokeTickets(target, adminId, "管理员冻结账号");
            return new BusinessOutcome(
                    StatusCodes.SUCCESS,
                    "已冻结并强制下线: " + target,
                    BusinessResultPayload.attributes("userAdmin", "冻结账号", Map.of(
                            "targetUser", target,
                            "enabled", "false",
                            "ticketsRevoked", "true"
                    ))
            );
        }
        if (hint.startsWith("unfreeze:")) {
            String target = hint.substring(9);
            userAdmin.setAccountStatus(target, 1);
            userAdmin.clearTicketRevocation(target);
            return new BusinessOutcome(
                    StatusCodes.SUCCESS,
                    "已解冻并清除票据吊销记录: " + target,
                    BusinessResultPayload.attributes("userAdmin", "解冻账号", Map.of(
                            "targetUser", target,
                            "enabled", "true",
                            "ticketsRevoked", "false"
                    ))
            );
        }
        List<String> users = userAdmin.listUsers();
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "用户列表",
                BusinessResultPayload.lines("userList", "用户列表", users)
        );
    }

    private BusinessOutcome auditLog(int userLevel) {
        List<String> lines = audit.recent(userLevel >= 3 ? 50 : 20);
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "安全审计日志",
                BusinessResultPayload.lines("auditLog", "安全审计日志", lines)
        );
    }

    private BusinessOutcome finish(String userId, int action, boolean external, Integer resId, BusinessOutcome o) {
        audit.append(userId, action, o.status(), external ? "EXTERNAL" : "INTERNAL", resId, o.auditText());
        return o;
    }

    public List<BookEntity> searchBooks(String keyword, Integer levelFilter) {
        return books.search(keyword, levelFilter);
    }
}
