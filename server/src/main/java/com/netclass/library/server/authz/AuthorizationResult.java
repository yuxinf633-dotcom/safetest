package com.netclass.library.server.authz;

public final class AuthorizationResult {

    private final int status;
    private final String message;

    private AuthorizationResult(int status, String message) {
        this.status = status;
        this.message = message;
    }

    public static AuthorizationResult allow() {
        return new AuthorizationResult(200, "SUCCESS");
    }

    public static AuthorizationResult deny(int status, String message) {
        return new AuthorizationResult(status, message);
    }

    public int status() {
        return status;
    }

    public String message() {
        return message;
    }

    public boolean allowed() {
        return status == 200;
    }
}
