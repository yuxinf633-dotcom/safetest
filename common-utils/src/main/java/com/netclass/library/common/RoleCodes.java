/**
 * RoleCodes - 用户角色与 KDC userLevel 映射
 *
 * userLevel: 1=读者, 2=馆员, 3=管理员
 */
package com.netclass.library.common;

public final class RoleCodes {

    public static final String READER = "READER";
    public static final String LIBRARIAN = "LIBRARIAN";
    public static final String ADMIN = "ADMIN";

    public static String fromUserLevel(int userLevel) {
        return switch (userLevel) {
            case 3 -> ADMIN;
            case 2 -> LIBRARIAN;
            default -> READER;
        };
    }

    private RoleCodes() {
    }
}
