package com.netclass.library.server.authz;

import com.netclass.library.common.StatusCodes;
import com.netclass.library.server.resource.ResourceEntity;

public final class AuthorizationService {

    public AuthorizationResult authorize(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        return authorizeAccess(userLevel, requestedAction, externalNetwork, resource);
    }

    public AuthorizationResult authorizeAccess(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        if (resource == null) {
            return AuthorizationResult.deny(StatusCodes.ERR_RESOURCE_NOT_FOUND, "Resource not found");
        }
        if (requestedAction > 0 && requestedAction != resource.actionCode()) {
            return AuthorizationResult.deny(StatusCodes.ERR_ACTION_INVALID, "Action is not allowed for this resource");
        }
        if (externalNetwork && resource.requiredLevel() == 3) {
            return AuthorizationResult.deny(StatusCodes.ERR_OUTNET_LIMIT, "External network cannot access Level 3 resource");
        }
        if (userLevel < resource.requiredLevel()) {
            return AuthorizationResult.deny(StatusCodes.ERR_LEVEL_DENIED, "User level is lower than required level");
        }
        return AuthorizationResult.allow();
    }
}
