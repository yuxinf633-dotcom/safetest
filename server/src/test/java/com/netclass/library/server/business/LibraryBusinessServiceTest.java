package com.netclass.library.server.business;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.DecryptedTicket;
import com.netclass.library.server.audit.AuditRepository;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.security.NonRepudiationService;
import com.netclass.library.server.security.UserPublicKeyRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LibraryBusinessService 的核心业务链路测试。
 *
 * <p>这些测试不经过 TCP 和 AP 认证层，而是直接构造 DecryptedTicket 调业务层，
 * 用来验证借阅、馆员审核、预约分配，以及“用户管理已迁移到 KDC”的服务端行为。</p>
 */
class LibraryBusinessServiceTest {

    /** 创建一套服务端业务依赖；无 jdbc.url 时会自动走内存仓库，方便单元测试。 */
    private static LibraryBusinessService newService() throws Exception {
        LibrarySettings settings = LibrarySettings.load();
        AuditRepository audit = AuditRepository.create(settings);
        NonRepudiationService nonRepudiation = new NonRepudiationService(
                settings, UserPublicKeyRepository.create(settings));
        return new LibraryBusinessService(settings, audit, nonRepudiation);
    }

    @Test
    void readerBorrowLibrarianAuditAndServerUserAdminIsMigratedToKdc() throws Exception {
        LibraryBusinessService service = newService();

        // 读者先提交借阅申请，业务层应创建 PENDING 借阅单并返回 orderId。
        DecryptedTicket readerTicket = ticket("READER_CHAIN_" + System.nanoTime(), 1, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome borrow = service.dispatch(
                readerTicket,
                new BusinessRequest(1001, ActionCodes.BORROW_APPLY, null, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, borrow.status());
        assertTrue(borrow.result().attributes().containsKey("orderId"));
        long orderId = Long.parseLong(borrow.result().attributes().get("orderId"));

        // 馆员查看待审核列表，刚才的 orderId 应该出现在列表里。
        DecryptedTicket librarianTicket = ticket("LIBRARIAN_CHAIN", 2, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome pending = service.dispatch(
                librarianTicket,
                new BusinessRequest(1001, ActionCodes.RETURN_AUDIT, "list", null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, pending.status());
        assertTrue(pending.result().lines().stream().anyMatch(line -> line.contains("orderId=" + orderId)));

        // 馆员批准借阅，业务结果类型应进入 staffBorrowAudit。
        LibraryBusinessService.BusinessOutcome audit = service.dispatch(
                librarianTicket,
                new BusinessRequest(0, ActionCodes.RETURN_AUDIT, "approve:" + orderId, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, audit.status());
        assertEquals("staffBorrowAudit", audit.result().kind());

        // 批准后再登记归还，覆盖借阅完整闭环。
        LibraryBusinessService.BusinessOutcome returned = service.dispatch(
                librarianTicket,
                new BusinessRequest(0, ActionCodes.RETURN_AUDIT, "return:" + orderId, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, returned.status());

        // 用户冻结/解冻已经迁移到 KDC，Library Server 不再直接处理账号管理。
        DecryptedTicket adminTicket = ticket("ADMIN_CHAIN", 3, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome migrated = service.dispatch(
                adminTicket,
                new BusinessRequest(0, ActionCodes.USER_ADMIN, "freeze:" + readerTicket.clientId(), null),
                false
        );
        assertEquals(StatusCodes.ERR_ACTION_INVALID, migrated.status());
        assertTrue(migrated.message().contains("KDC"));
    }

    @Test
    void librarianCanListAndAllocateReservations() throws Exception {
        LibraryBusinessService service = newService();

        // 读者预约图书，服务端返回 reservationId。
        DecryptedTicket readerTicket = ticket("RESERVE_READER_" + System.nanoTime(), 1, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome reserve = service.dispatch(
                readerTicket,
                new BusinessRequest(1002, ActionCodes.RESERVE, null, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, reserve.status());
        long reservationId = Long.parseLong(reserve.result().attributes().get("reservationId"));

        // 馆员按图书查看待处理预约列表，应能看到刚创建的预约。
        DecryptedTicket librarianTicket = ticket("RESERVE_LIBRARIAN", 2, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome list = service.dispatch(
                librarianTicket,
                new BusinessRequest(1002, ActionCodes.RETURN_AUDIT, "reservations", null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, list.status());
        assertTrue(list.result().lines().stream().anyMatch(line -> line.contains("reservationId=" + reservationId)));

        // 馆员分配预约后，业务层会自动生成并批准借阅单，状态应为 BORROWED。
        LibraryBusinessService.BusinessOutcome allocate = service.dispatch(
                librarianTicket,
                new BusinessRequest(0, ActionCodes.RETURN_AUDIT, "allocate:" + reservationId, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, allocate.status());
        assertEquals("staffReservations", allocate.result().kind());
        assertTrue(allocate.result().attributes().containsKey("orderId"));
        assertEquals("BORROWED", allocate.result().attributes().get("state"));
    }

    /** 构造已经通过 AP 认证后业务层能看到的票据上下文。 */
    private static DecryptedTicket ticket(String userId, int userLevel, long issuedAt) {
        return new DecryptedTicket(
                userId,
                "LIBRARY_SERVICE",
                userLevel,
                issuedAt,
                1800L,
                DesCbcPkcs5.randomKey()
        );
    }
}
