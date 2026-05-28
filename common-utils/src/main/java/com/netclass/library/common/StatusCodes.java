package com.netclass.library.common;

/**
 * Shared status codes used by Client, KDC, and Library Server.
 */
public final class StatusCodes {

    public static final int SUCCESS = 200;

    public static final int ERR_NET_TIMEOUT = 101;
    public static final int ERR_CONN_REFUSED = 102;

    public static final int ERR_MAC_INVALID = 201;
    public static final int ERR_TICKET_EXPIRED = 202;
    public static final int ERR_REPLAY_DETECTED = 203;
    public static final int ERR_SIGNATURE_INVALID = 204;

    public static final int ERR_LEVEL_DENIED = 301;
    public static final int ERR_OUTNET_LIMIT = 302;
    public static final int ERR_ACTION_INVALID = 303;
    public static final int ERR_RESOURCE_NOT_FOUND = 304;
    public static final int ERR_FREQ_LIMIT = 305;

    public static final int ERR_BAD_REQUEST = 400;
    public static final int ERR_AUTH_FAILED = 401;
    public static final int ERR_USER_NOT_FOUND = 404;
    public static final int ERR_INTERNAL = 500;

    private StatusCodes() {
    }
}
