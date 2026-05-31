package com.netclass.library.server.business;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.BusinessResultPayload;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.server.audit.AuditRepository;
import com.netclass.library.server.authz.PermissionMatrix;
import com.netclass.library.server.book.BookEntity;
import com.netclass.library.server.book.BookRepository;
import com.netclass.library.server.borrow.BorrowOrderEntity;
import com.netclass.library.server.borrow.BorrowRepository;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.reservation.ReservationEntity;
import com.netclass.library.server.reservation.ReservationRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 图书馆核心业务服务。
 *
 * <p>这一层处理“图书馆业务本身”：借阅申请、预约、续借、馆员审核、上下架、审计日志查看等。
 * 它不负责收包发包，也不负责 AP 票据认证；那些事情由 net/service 包完成。</p>
 */
public final class LibraryBusinessService {

    private static final int DEFAULT_BORROW_DAYS = 14;

    /** 业务处理结果，最后会被 LibraryApService 包装成 AP_REP 发给客户端。 */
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
    private final com.netclass.library.server.security.NonRepudiationService nonRepudiation;

    public LibraryBusinessService(
            LibrarySettings settings,
            AuditRepository audit,
            com.netclass.library.server.security.NonRepudiationService nonRepudiation
    ) {
        this.books = BookRepository.create(settings);
        this.borrows = BorrowRepository.create(settings);
        this.reservations = ReservationRepository.create(settings);
        this.audit = audit;
        this.nonRepudiation = nonRepudiation;
    }

    /**
     * 业务分发入口。
     *
     * <p>根据 BusinessRequest.action 把请求分到具体函数：
     * 3 借阅申请、4 预约、5 续借、6 馆员审核、7 上下架、8 用户管理、9 安全日志。</p>
     */
    public BusinessOutcome dispatch(DecryptedTicket ticket, BusinessRequest req, boolean externalNetwork) {
        int action = req.action();
        String userId = ticket.clientId();
        int level = ticket.userLevel();

        if (!PermissionMatrix.isActionAllowed(level, action)) {
            return fail(StatusCodes.ERR_LEVEL_DENIED, "当前角色无权执行: " + ActionCodes.label(action));
        }

        int bookId = req.resourceId() > 0 ? req.resourceId() : 0;
        Optional<BookEntity> bookOpt = bookId > 0 ? books.findById(bookId) : Optional.empty();
        if (requiresExistingBook(action) && bookId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请提供有效的图书 ID");
        }
        if (bookId <= 0 && action == ActionCodes.SHELF_MANAGE && !isListHint(action, req.resourceHint())) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请指定 bookId");
        }
        if (bookId > 0 && bookOpt.isEmpty() && shouldValidateBook(action, req.resourceHint())) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书不存在: " + bookId);
        }
        if (bookOpt.isPresent()
                && !PermissionMatrix.canAccessSecurityLevel(level, bookOpt.get().securityLevel(), externalNetwork)) {
            return fail(StatusCodes.ERR_LEVEL_DENIED, "无权访问该密级图书");
        }

        BusinessOutcome outcome = switch (action) {
            case ActionCodes.BORROW_APPLY -> borrowApply(userId, bookOpt.orElseThrow());
            case ActionCodes.RESERVE -> reserve(userId, bookOpt.orElseThrow());
            case ActionCodes.RENEW -> renew(userId, bookId);
            case ActionCodes.RETURN_AUDIT -> staffAudit(level, userId, bookId, req.resourceHint());
            case ActionCodes.SHELF_MANAGE -> shelfManage(bookId, req.resourceHint());
            case ActionCodes.USER_ADMIN -> userAdminMigrated();
            case ActionCodes.AUDIT_LOG -> auditLog(level);
            default -> fail(StatusCodes.ERR_ACTION_INVALID, "不支持的业务动作");
        };
        return outcome;
    }

    /** 判断这个动作是否必须绑定一本已经存在的图书。 */
    private static boolean requiresExistingBook(int action) {
        return action == ActionCodes.BORROW_APPLY
                || action == ActionCodes.RESERVE
                || action == ActionCodes.RENEW;
    }

    /** 判断馆员输入的 hint 是不是“列表查询”类命令。 */
    private static boolean isListHint(int action, String hint) {
        String h = normalize(hint);
        if (action == ActionCodes.RETURN_AUDIT) {
            return h.isEmpty() || h.equals("list") || h.equals("pending")
                    || h.equals("borrowed") || h.equals("return-list")
                    || h.equals("reservations") || h.equals("reservation-list");
        }
        if (action == ActionCodes.SHELF_MANAGE) {
            return h.equals("list");
        }
        return false;
    }

    /** 判断进入业务前是否需要先校验 bookId 对应的图书存在。 */
    private static boolean shouldValidateBook(int action, String hint) {
        if (action != ActionCodes.RETURN_AUDIT) {
            return action != ActionCodes.AUDIT_LOG && action != ActionCodes.USER_ADMIN;
        }
        String h = normalize(hint);
        return h.equals("list") || h.equals("pending") || h.equals("borrowed") || h.equals("return-list")
                || h.equals("reservations") || h.equals("reservation-list") || h.startsWith("query:");
    }

    /** 统一生成失败业务结果，方便上层继续写审计和回包。 */
    private static BusinessOutcome fail(int status, String message) {
        return new BusinessOutcome(status, message, BusinessResultPayload.empty("error", message));
    }

    /** 读者提交借阅申请，生成 PENDING 状态的借阅单，等待馆员审核。 */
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

    /** 读者预约图书，生成 WAITING 状态的预约记录。 */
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

    /** 读者续借图书，把到期时间延长固定天数。 */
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

    /** 馆员审核入口，根据 hint 决定是查列表、批准、拒绝、归还还是处理预约。 */
    private BusinessOutcome staffAudit(int userLevel, String librarianId, int bookId, String hint) {
        if (userLevel < 2) {
            return fail(StatusCodes.ERR_LEVEL_DENIED, "需要馆员权限");
        }

        String h = normalize(hint);
        if (h.isEmpty() || h.equals("list") || h.equals("pending")) {
            return listPendingBorrows(bookId);
        }
        if (h.equals("borrowed") || h.equals("return-list")) {
            return listBorrowedOrders(bookId);
        }
        if (h.equals("reservations") || h.equals("reservation-list")) {
            return listWaitingReservations(bookId);
        }
        if (h.startsWith("approve:")) {
            return approveBorrow(librarianId, parseId(h, "approve:"));
        }
        if (h.startsWith("reject:")) {
            return rejectBorrow(librarianId, parseId(h, "reject:"));
        }
        if (h.startsWith("return:")) {
            return returnBorrow(parseId(h, "return:"));
        }
        if (h.startsWith("allocate:")) {
            return allocateReservation(librarianId, parseId(h, "allocate:"));
        }
        if (h.startsWith("query:")) {
            return queryBorrowOrder(parseId(h, "query:"));
        }
        return fail(StatusCodes.ERR_BAD_REQUEST,
                "不支持的馆员审核指令，请使用 list、return-list、query:<orderId>、reservations、approve:<orderId>、reject:<orderId>、return:<orderId>、allocate:<reservationId>");
    }

    /** 馆员按借阅单 ID 查询某一条借阅详情。 */
    private BusinessOutcome queryBorrowOrder(long orderId) {
        if (orderId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请提供有效的借阅单 ID");
        }
        Optional<BorrowOrderEntity> order = borrows.findById(orderId);
        if (order.isEmpty()) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "借阅单不存在: " + orderId);
        }
        BorrowOrderEntity o = order.get();
        String title = books.findById(o.bookId()).map(BookEntity::title).orElse("-");
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("orderId", Long.toString(o.orderId()));
        attrs.put("userId", o.userId());
        attrs.put("bookId", Integer.toString(o.bookId()));
        attrs.put("title", title);
        attrs.put("status", o.status());
        if (o.borrowAt() != null) {
            attrs.put("borrowAt", o.borrowAt().toString());
        }
        if (o.dueAt() != null) {
            attrs.put("dueAt", o.dueAt().toString());
        }
        if (o.approvedBy() != null) {
            attrs.put("approvedBy", o.approvedBy());
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "借阅单查询成功",
                BusinessResultPayload.attributes("staffOrderQuery", "借阅单详情", attrs)
        );
    }

    /** 馆员查看已经借出、等待归还的借阅单列表。 */
    private BusinessOutcome listBorrowedOrders(int bookId) {
        List<String> lines = new ArrayList<>();
        for (BorrowOrderEntity o : borrows.listBorrowed()) {
            if (bookId > 0 && o.bookId() != bookId) {
                continue;
            }
            lines.add(formatBorrowOrder(o));
        }
        if (lines.isEmpty()) {
            lines.add("(当前无待归还借阅单)");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "待归还借阅单列表",
                BusinessResultPayload.lines("staffReturnAudit", "待归还借阅单", lines)
        );
    }

    /** 馆员查看等待审核的借阅申请列表。 */
    private BusinessOutcome listPendingBorrows(int bookId) {
        List<String> lines = new ArrayList<>();
        for (BorrowOrderEntity o : borrows.listPending()) {
            if (bookId > 0 && o.bookId() != bookId) {
                continue;
            }
            lines.add(formatBorrowOrder(o));
        }
        if (lines.isEmpty()) {
            lines.add("(当前无待审核借阅单)");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "待审核借阅单列表",
                BusinessResultPayload.lines("staffBorrowAudit", "待审核借阅单", lines)
        );
    }

    /** 馆员批准借阅申请，同时扣减图书可借库存。 */
    private BusinessOutcome approveBorrow(String librarianId, long orderId) {
        if (orderId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请提供有效的借阅单 ID");
        }
        Optional<BorrowOrderEntity> order = borrows.findById(orderId);
        if (order.isEmpty()) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "借阅单不存在: " + orderId);
        }
        BorrowOrderEntity o = order.get();
        if (!"PENDING".equals(o.status())) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "借阅单不是待审核状态: " + o.status());
        }
        Optional<BookEntity> book = books.findById(o.bookId());
        if (book.isEmpty() || !book.get().onShelf() || book.get().availableCount() <= 0) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书库存不足或已下架: " + o.bookId());
        }
        if (!borrows.approveWithInventory(orderId, librarianId, DEFAULT_BORROW_DAYS)) {
            return fail(StatusCodes.ERR_INTERNAL, "批准失败，请确认库存与借阅单状态");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "借阅单已批准",
                BusinessResultPayload.attributes("staffBorrowAudit", "批准借阅", Map.of(
                        "orderId", Long.toString(orderId),
                        "bookId", Integer.toString(o.bookId()),
                        "userId", o.userId(),
                        "borrowDays", Integer.toString(DEFAULT_BORROW_DAYS)
                ))
        );
    }

    /** 馆员拒绝借阅申请，把借阅单状态改成 REJECTED。 */
    private BusinessOutcome rejectBorrow(String librarianId, long orderId) {
        if (orderId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请提供有效的借阅单 ID");
        }
        Optional<BorrowOrderEntity> order = borrows.findById(orderId);
        if (order.isEmpty()) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "借阅单不存在: " + orderId);
        }
        if (!"PENDING".equals(order.get().status())) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "借阅单不是待审核状态: " + order.get().status());
        }
        if (!borrows.reject(orderId, librarianId)) {
            return fail(StatusCodes.ERR_INTERNAL, "拒绝借阅单失败");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "借阅单已拒绝",
                BusinessResultPayload.attributes("staffBorrowAudit", "拒绝借阅", Map.of(
                        "orderId", Long.toString(orderId),
                        "bookId", Integer.toString(order.get().bookId()),
                        "userId", order.get().userId()
                ))
        );
    }

    /** 馆员登记归还，同时恢复图书可借库存。 */
    private BusinessOutcome returnBorrow(long orderId) {
        if (orderId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请提供有效的借阅单 ID");
        }
        Optional<BorrowOrderEntity> order = borrows.findById(orderId);
        if (order.isEmpty()) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "借阅单不存在: " + orderId);
        }
        String status = order.get().status();
        if (!"BORROWED".equals(status) && !"OVERDUE".equals(status)) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "借阅单不是可归还状态: " + status);
        }
        if (!borrows.markReturnedWithInventory(orderId)) {
            return fail(StatusCodes.ERR_INTERNAL, "登记归还失败");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "归还已登记",
                BusinessResultPayload.attributes("staffBorrowAudit", "登记归还", Map.of(
                        "orderId", Long.toString(orderId),
                        "bookId", Integer.toString(order.get().bookId()),
                        "userId", order.get().userId()
                ))
        );
    }

    /** 馆员查看等待处理的预约记录。 */
    private BusinessOutcome listWaitingReservations(int bookId) {
        List<String> lines = reservations.listWaitingSummary(bookId > 0 ? bookId : null);
        if (lines.isEmpty()) {
            lines = List.of("(当前无待处理预约)");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "待处理预约列表",
                BusinessResultPayload.lines("staffReservations", "待处理预约", lines)
        );
    }

    /** 馆员分配预约，把预约转成正式借阅并自动批准。 */
    private BusinessOutcome allocateReservation(String librarianId, long reservationId) {
        if (reservationId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请提供有效的预约单 ID");
        }
        Optional<ReservationEntity> resOpt = reservations.findById(reservationId);
        if (resOpt.isEmpty()) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "预约单不存在: " + reservationId);
        }
        ReservationEntity res = resOpt.get();
        if (!"WAITING".equals(res.status())) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "预约单不是待处理状态: " + res.status());
        }
        Optional<BookEntity> book = books.findById(res.bookId());
        if (book.isEmpty() || !book.get().onShelf() || book.get().availableCount() <= 0) {
            return fail(StatusCodes.ERR_RESOURCE_NOT_FOUND, "图书库存不足或已下架: " + res.bookId());
        }
        if (borrows.findActiveBorrow(res.userId(), res.bookId()).isPresent()) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "读者已有进行中的借阅或申请，无法重复借出");
        }
        long orderId = borrows.createPending(res.userId(), res.bookId());
        if (orderId < 0) {
            return fail(StatusCodes.ERR_INTERNAL, "创建借阅单失败");
        }
        if (!borrows.approveWithInventory(orderId, librarianId, DEFAULT_BORROW_DAYS)) {
            borrows.reject(orderId, librarianId);
            return fail(StatusCodes.ERR_INTERNAL, "自动借阅失败，请确认库存与借阅单状态");
        }
        if (!reservations.allocate(reservationId, librarianId)) {
            return fail(StatusCodes.ERR_INTERNAL, "借阅已成功但预约状态更新失败，请联系管理员");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "预约已分配并自动完成借阅",
                BusinessResultPayload.attributes("staffReservations", "分配预约并借出", Map.of(
                        "reservationId", Long.toString(reservationId),
                        "orderId", Long.toString(orderId),
                        "userId", res.userId(),
                        "bookId", Integer.toString(res.bookId()),
                        "title", book.get().title(),
                        "allocatedBy", librarianId,
                        "borrowDays", Integer.toString(DEFAULT_BORROW_DAYS),
                        "state", "BORROWED"
                ))
        );
    }

    /** 馆员上下架管理，hint=list 时返回书目列表，hint 包含 off 时下架，否则上架。 */
    private BusinessOutcome shelfManage(int bookId, String hint) {
        String h = normalize(hint);
        if (h.equals("list")) {
            return listAllBooksForShelf();
        }
        if (bookId <= 0) {
            return fail(StatusCodes.ERR_BAD_REQUEST, "请指定 bookId");
        }
        boolean off = hint != null && hint.toLowerCase().contains("off");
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

    /** 馆员上下架页面使用的全部图书列表。 */
    private BusinessOutcome listAllBooksForShelf() {
        List<String> lines = new ArrayList<>();
        for (BookEntity b : books.listAll()) {
            lines.add(b.bookId() + " | " + b.title()
                    + " | L" + b.securityLevel()
                    + " | " + (b.onShelf() ? "在架" : "下架")
                    + " | 可借 " + b.availableCount() + "/" + b.totalCount());
        }
        if (lines.isEmpty()) {
            lines.add("(暂无图书记录)");
        }
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "全部图书列表",
                BusinessResultPayload.lines("shelfCatalog", "全部图书", lines)
        );
    }

    /** 用户管理已经迁移到 KDC，这里只返回提示，避免 Library Server 越权管理认证账号。 */
    private BusinessOutcome userAdminMigrated() {
        return new BusinessOutcome(
                StatusCodes.ERR_ACTION_INVALID,
                "用户管理已迁移到 KDC，请通过 KDC_ADMIN_REQ 执行",
                BusinessResultPayload.empty("kdcUserAdmin", "用户管理已迁移到 KDC")
        );
    }

    /** 管理/馆员查看审计日志，返回时会带 RSA 验签结果。 */
    private BusinessOutcome auditLog(int userLevel) {
        List<String> lines = audit.recentWithVerification(userLevel >= 3 ? 50 : 20, nonRepudiation);
        return new BusinessOutcome(
                StatusCodes.SUCCESS,
                "安全审计日志（含 RSA 验签）",
                BusinessResultPayload.lines("auditLog", "安全审计日志", lines)
        );
    }
    /** 图书搜索，供查询 action 使用。 */
    public List<BookEntity> searchBooks(String keyword, Integer levelFilter) {
        return books.search(keyword, levelFilter);
    }

    /** 把用户输入的 hint 统一成小写、去空格，方便命令匹配。 */
    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    /** 从 approve:123 这类命令中取出数字 ID。 */
    private static long parseId(String hint, String prefix) {
        try {
            return Long.parseLong(hint.substring(prefix.length()).trim());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** 把借阅单对象整理成 UI 可直接展示的一行文本。 */
    private static String formatBorrowOrder(BorrowOrderEntity o) {
        return "orderId=" + o.orderId()
                + " user=" + o.userId()
                + " book=" + o.bookId()
                + " status=" + o.status();
    }
}
