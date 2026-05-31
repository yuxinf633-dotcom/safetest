package com.netclass.library.server.authz;

import com.netclass.library.common.ActionCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.server.resource.ResourceEntity;

/**
 * 权限判断服务。
 *
 * <p>它不负责查数据库，也不负责发包，只回答一个问题：
 * 当前用户等级、当前动作、当前网络环境，能不能访问这个资源。</p>
 */
public final class AuthorizationService {

    /** 保留的简写入口，内部直接走完整权限判断。 */
    public AuthorizationResult authorize(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        return authorizeAccess(userLevel, requestedAction, externalNetwork, resource);
    }

    /**
     * 完整权限判断入口。
     *
     * <p>顺序是：先判断角色能不能做这个 action，再判断资源是否存在，
     * 再判断 action 是否适配资源，最后判断用户等级和外网限制。</p>
     */
    public AuthorizationResult authorizeAccess(int userLevel, int requestedAction, boolean externalNetwork, ResourceEntity resource) {
        // 先看角色等级是否允许执行这个动作，例如普通读者不能做馆员审核。
        if (!PermissionMatrix.isActionAllowed(userLevel, requestedAction)) {
            return AuthorizationResult.deny(StatusCodes.ERR_LEVEL_DENIED,
                    "Role cannot perform action: " + ActionCodes.label(requestedAction));
        }
        // 借阅、预约、审核、用户管理等业务动作不依赖单个电子资源对象，直接放行到业务层继续处理。
        if (requestedAction > ActionCodes.DOWNLOAD) {
            return AuthorizationResult.allow();
        }
        // 查询/下载类动作必须先找到资源，否则返回“资源不存在”。
        if (resource == null) {
            return AuthorizationResult.deny(StatusCodes.ERR_RESOURCE_NOT_FOUND, "Resource not found");
        }
        // 资源本身会标记默认动作，下载资源不能被错误地当成其他动作访问。
        if (requestedAction > 0 && requestedAction != resource.actionCode() && requestedAction != ActionCodes.QUERY) {
            return AuthorizationResult.deny(StatusCodes.ERR_ACTION_INVALID,
                    "Action is not allowed for this resource");
        }
        // 核心安全规则：用户等级必须大于等于资源密级，外网不能访问最高密级资源。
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
