package com.netclass.library.server.authz;

import com.netclass.library.common.StatusCodes;
import com.netclass.library.server.resource.ResourceEntity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthorizationServiceTest {

    private final AuthorizationService authz = new AuthorizationService();

    @Test
    void allowsWhenLevelAndActionMatch() {
        ResourceEntity book = new ResourceEntity(1001, "Book", 1, 1, "data", "path");
        AuthorizationResult r = authz.authorizeAccess(2, 1, false, book);
        assertTrue(r.allowed());
    }

    @Test
    void deniesExternalLevel3() {
        ResourceEntity secret = new ResourceEntity(3001, "Secret", 3, 2, "x", "secret.bin");
        AuthorizationResult r = authz.authorizeAccess(3, 2, true, secret);
        assertEquals(StatusCodes.ERR_OUTNET_LIMIT, r.status());
    }

    @Test
    void deniesWrongAction() {
        ResourceEntity book = new ResourceEntity(1001, "Book", 1, 1, "data", "path");
        AuthorizationResult r = authz.authorizeAccess(2, 2, false, book);
        assertEquals(StatusCodes.ERR_ACTION_INVALID, r.status());
    }
}
