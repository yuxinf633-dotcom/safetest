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
