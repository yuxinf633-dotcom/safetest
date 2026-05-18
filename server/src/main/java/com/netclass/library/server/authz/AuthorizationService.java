package com.netclass.library.server.authz;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.server.resource.ResourceEntity;

public final class AuthorizationService {

    public AuthorizationResult authorize(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        return authorizeAccess(userLevel, requestedAction, externalNetwork, resource);
    }

    public AuthorizationResult authorizeAccess(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        if (!PermissionMatrix.isActionAllowed(userLevel, requestedAction)) {
            return AuthorizationResult.deny(StatusCodes.ERR_LEVEL_DENIED,
                    "Role cannot perform action: " + ActionCodes.label(requestedAction));
        }
        if (requestedAction > ActionCodes.DOWNLOAD) {
            return AuthorizationResult.allow();
        }
        if (resource == null) {
            return AuthorizationResult.deny(StatusCodes.ERR_RESOURCE_NOT_FOUND, "Resource not found");
        }
        if (requestedAction > 0 && requestedAction != resource.actionCode() && requestedAction != ActionCodes.QUERY) {
            return AuthorizationResult.deny(StatusCodes.ERR_ACTION_INVALID,
                    "Action is not allowed for this resource");
        }
        if (!PermissionMatrix.canAccessSecurityLevel(userLevel, resource.requiredLevel(), externalNetwork)) {
            if (externalNetwork && resource.requiredLevel() >= 3) {
                return AuthorizationResult.deny(StatusCodes.ERR_OUTNET_LIMIT,
                        "External network cannot access Level 3 resource");
            }
            return AuthorizationResult.deny(StatusCodes.ERR_LEVEL_DENIED,
                    "User level is lower than required level");
        }
        if (requestedAction == ActionCodes.DOWNLOAD && userLevel < 1) {
            return AuthorizationResult.deny(StatusCodes.ERR_LEVEL_DENIED, "Download denied");
        }
        return AuthorizationResult.allow();
    }
}
