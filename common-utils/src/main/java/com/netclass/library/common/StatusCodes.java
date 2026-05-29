/**
 * StatusCodes - 三端统一状态码
 *
 * Client 根据 status 判断成功、ST 续期(202)、权限/验签失败等。
 */
package com.netclass.library.common;

public final class StatusCodes {

    /** 成功 */
    public static final int SUCCESS = 200;

    /** 网络：读/写超时 */
    public static final int ERR_NET_TIMEOUT = 101;
    /** 网络：连接被拒绝 */
    public static final int ERR_CONN_REFUSED = 102;

    /** 安全：帧头 MAC 无效（Server 可能静默丢包） */
    public static final int ERR_MAC_INVALID = 201;
    /** 安全：票据过期（Client 可自动 TGS 续 ST） */
    public static final int ERR_TICKET_EXPIRED = 202;
    /** 安全：重放检测（Authenticator 序号/时间窗/nonce；requestNonce 已使用） */
    public static final int ERR_REPLAY_DETECTED = 203;
    /** 安全：RSA 数字签名无效（缺失、格式错误或验签失败） */
    public static final int ERR_SIGNATURE_INVALID = 204;

    /** 业务：权限不足 */
    public static final int ERR_LEVEL_DENIED = 301;
    /** 业务：外网访问受限 */
    public static final int ERR_OUTNET_LIMIT = 302;
    /** 业务：非法 action */
    public static final int ERR_ACTION_INVALID = 303;
    /** 业务：资源不存在 */
    public static final int ERR_RESOURCE_NOT_FOUND = 304;
    /** 业务：外网频率限制 */
    public static final int ERR_FREQ_LIMIT = 305;

    /** 请求格式错误 */
    public static final int ERR_BAD_REQUEST = 400;
    /** 认证失败（口令/ST/Authenticator 等） */
    public static final int ERR_AUTH_FAILED = 401;
    /** 用户不存在 */
    public static final int ERR_USER_NOT_FOUND = 404;
    /** 服务端内部错误 */
    public static final int ERR_INTERNAL = 500;

    private StatusCodes() {
    }
}
