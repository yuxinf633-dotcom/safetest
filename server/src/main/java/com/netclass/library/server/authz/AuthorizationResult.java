package com.netclass.library.server.authz;

import com.netclass.library.common.StatusCodes;

/**
 * 权限判断结果。
 *
 * <p>AuthorizationService 不直接抛异常，而是返回这个对象告诉上层：
 * 是否允许访问、失败状态码是什么、提示信息是什么。</p>
 */
public final class AuthorizationResult {

    private final int status;
    private final String message;

    private AuthorizationResult(int status, String message) {
        this.status = status;
        this.message = message;
    }

    /** 构造允许访问的结果。 */
    public static AuthorizationResult allow() {
        return new AuthorizationResult(StatusCodes.SUCCESS, "SUCCESS");
    }

    /** 构造拒绝访问的结果。 */
    public static AuthorizationResult deny(int status, String message) {
        return new AuthorizationResult(status, message);
    }

    /** 返回状态码，成功通常是 200，失败对应 StatusCodes 中的错误码。 */
    public int status() {
        return status;
    }

    /** 返回给客户端或审计日志使用的提示信息。 */
    public String message() {
        return message;
    }

    /** 判断是否允许继续执行业务。 */
    public boolean allowed() {
        return status == StatusCodes.SUCCESS;
    }
}
