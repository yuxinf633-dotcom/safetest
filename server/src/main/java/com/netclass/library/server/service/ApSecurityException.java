package com.netclass.library.server.service;

/**
 * AP 安全处理异常。
 *
 * <p>AP 认证、解密、验签、防重放过程中失败时抛出它，并携带一个可返回/记录的状态码。</p>
 */
public final class ApSecurityException extends Exception {

    private final int status;

    /** 创建带状态码和错误信息的 AP 安全异常。 */
    public ApSecurityException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** 返回 StatusCodes 中定义的错误码。 */
    public int status() {
        return status;
    }
}
