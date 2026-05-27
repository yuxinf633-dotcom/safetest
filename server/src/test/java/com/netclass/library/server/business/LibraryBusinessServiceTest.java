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

class LibraryBusinessServiceTest {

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

        DecryptedTicket readerTicket = ticket("READER_CHAIN_" + System.nanoTime(), 1, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome borrow = service.dispatch(
                readerTicket,
                new BusinessRequest(1001, ActionCodes.BORROW_APPLY, null, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, borrow.status());
        assertTrue(borrow.result().attributes().containsKey("orderId"));
        long orderId = Long.parseLong(borrow.result().attributes().get("orderId"));

        DecryptedTicket librarianTicket = ticket("LIBRARIAN_CHAIN", 2, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome pending = service.dispatch(
                librarianTicket,
                new BusinessRequest(1001, ActionCodes.RETURN_AUDIT, "list", null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, pending.status());
        assertTrue(pending.result().lines().stream().anyMatch(line -> line.contains("orderId=" + orderId)));

        LibraryBusinessService.BusinessOutcome audit = service.dispatch(
                librarianTicket,
                new BusinessRequest(0, ActionCodes.RETURN_AUDIT, "approve:" + orderId, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, audit.status());
        assertEquals("staffBorrowAudit", audit.result().kind());

        LibraryBusinessService.BusinessOutcome returned = service.dispatch(
                librarianTicket,
                new BusinessRequest(0, ActionCodes.RETURN_AUDIT, "return:" + orderId, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, returned.status());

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

        DecryptedTicket readerTicket = ticket("RESERVE_READER_" + System.nanoTime(), 1, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome reserve = service.dispatch(
                readerTicket,
                new BusinessRequest(1002, ActionCodes.RESERVE, null, null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, reserve.status());
        long reservationId = Long.parseLong(reserve.result().attributes().get("reservationId"));

        DecryptedTicket librarianTicket = ticket("RESERVE_LIBRARIAN", 2, System.currentTimeMillis());
        LibraryBusinessService.BusinessOutcome list = service.dispatch(
                librarianTicket,
                new BusinessRequest(1002, ActionCodes.RETURN_AUDIT, "reservations", null),
                false
        );
        assertEquals(StatusCodes.SUCCESS, list.status());
        assertTrue(list.result().lines().stream().anyMatch(line -> line.contains("reservationId=" + reservationId)));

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
