package com.netclass.library.server.authz;

import com.netclass.library.common.ActionCodes;

/**
 * 用户等级 × 动作 权限矩阵（课设三级用户）。
 */
public final class PermissionMatrix {

    private PermissionMatrix() {
    }

    /** 是否允许执行该 action（与资源无关）。 */
    public static boolean isActionAllowed(int userLevel, int action) {
        if (userLevel < 1 || userLevel > 3 || action < 1 || action > 9) {
            return false;
        }
        return switch (action) {
            case ActionCodes.QUERY, ActionCodes.DOWNLOAD,
                 ActionCodes.BORROW_APPLY, ActionCodes.RESERVE, ActionCodes.RENEW -> userLevel >= 1;
            case ActionCodes.RETURN_AUDIT, ActionCodes.SHELF_MANAGE -> userLevel >= 2;
            case ActionCodes.AUDIT_LOG -> userLevel >= 2;
            case ActionCodes.USER_ADMIN -> userLevel >= 3;
            default -> false;
        };
    }

    /** 涉密资源仅管理员可访问。 */
    public static boolean canAccessSecurityLevel(int userLevel, int securityLevel, boolean externalNetwork) {
        if (securityLevel <= 0) {
            return true;
        }
        if (externalNetwork && securityLevel >= 3) {
            return false;
        }
        return userLevel >= securityLevel;
    }
}
