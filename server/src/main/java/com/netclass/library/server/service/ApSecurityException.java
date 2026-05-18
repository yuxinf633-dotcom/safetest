package com.netclass.library.server.service;

public final class ApSecurityException extends Exception {

    private final int status;

    public ApSecurityException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
