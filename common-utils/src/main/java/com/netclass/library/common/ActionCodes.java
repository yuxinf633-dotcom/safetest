/**
 * ActionCodes - 图书馆 AP 业务动作码（与 PERMISSION_MATRIX 对应）
 */
package com.netclass.library.common;

public final class ActionCodes {

    public static final int QUERY = 1;           // 查询图书
    public static final int DOWNLOAD = 2;        // 电子资源下载
    public static final int BORROW_APPLY = 3;    // 借阅申请
    public static final int RESERVE = 4;         // 预约
    public static final int RENEW = 5;           // 续借
    public static final int RETURN_AUDIT = 6;    // 借还审核
    public static final int SHELF_MANAGE = 7;    // 上下架
    public static final int USER_ADMIN = 8;      // 用户管理
    public static final int AUDIT_LOG = 9;       // 安全审计日志

    private ActionCodes() {
    }

    /** UI 展示用中文标签 */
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
