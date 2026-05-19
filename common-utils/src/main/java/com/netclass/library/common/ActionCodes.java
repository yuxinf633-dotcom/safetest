package com.netclass.library.common;

/**
 * AP business action codes used by the library service.
 */
public final class ActionCodes {

    public static final int QUERY = 1;
    public static final int DOWNLOAD = 2;
    public static final int BORROW_APPLY = 3;
    public static final int RESERVE = 4;
    public static final int RENEW = 5;
    public static final int RETURN_AUDIT = 6;
    public static final int SHELF_MANAGE = 7;
    public static final int USER_ADMIN = 8;
    public static final int AUDIT_LOG = 9;

    private ActionCodes() {
    }

    public static String label(int action) {
        return switch (action) {
            case QUERY -> "查询图书";
            case DOWNLOAD -> "电子资源下载";
            case BORROW_APPLY -> "借阅申请";
            case RESERVE -> "预约图书";
            case RENEW -> "续借";
            case RETURN_AUDIT -> "借还审核";
            case SHELF_MANAGE -> "上下架管理";
            case USER_ADMIN -> "用户管理";
            case AUDIT_LOG -> "安全日志";
            default -> "action=" + action;
        };
    }
}
