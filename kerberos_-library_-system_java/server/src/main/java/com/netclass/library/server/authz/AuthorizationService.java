package com.netclass.library.server.authz;

import com.netclass.library.server.resource.ResourceEntity;

public final class AuthorizationService {

    public AuthorizationResult authorize(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        if (resource == null) {
            return AuthorizationResult.deny(304, "资源不存在");
        }
        if (requestedAction > 0 && requestedAction != resource.actionCode()) {
            return AuthorizationResult.deny(303, "操作类型不匹配");
        }
        if (externalNetwork && resource.requiredLevel() == 3) {
            return AuthorizationResult.deny(302, "外网禁止访问 Level 3 机密资源");
        }
        if (userLevel < resource.requiredLevel()) {
            return AuthorizationResult.deny(301, "权限不足：用户等级低于资源要求等级");
        }
        return AuthorizationResult.allow();
    }
}
