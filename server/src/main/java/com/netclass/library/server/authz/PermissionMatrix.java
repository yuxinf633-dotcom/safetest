package com.netclass.library.server.authz;

import com.netclass.library.common.ActionCodes;

/**
 * 用户等级和业务动作的权限矩阵。
 *
 * <p>可以把它理解成一张规则表：读者、馆员、管理员分别能点哪些按钮；
 * 资源密级又决定用户能不能看到对应图书或电子资源。</p>
 */
public final class PermissionMatrix {

    private PermissionMatrix() {
    }

    /**
     * 判断某个用户等级是否允许执行指定 action。
     *
     * <p>这里只看角色是否有这个功能入口，不判断具体图书是否能访问。</p>
     */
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

    /**
     * 判断用户等级是否能访问某个资源密级。
     *
     * <p>规则是用户等级必须大于等于资源密级；另外外网访问时禁止访问 3 级涉密资源。</p>
     */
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
