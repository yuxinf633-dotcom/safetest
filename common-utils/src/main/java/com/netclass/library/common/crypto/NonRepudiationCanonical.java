package com.netclass.library.common.crypto;

import com.netclass.library.common.packet.HeaderMac;

import java.nio.charset.StandardCharsets;

/**
 * Canonical strings signed for bidirectional non-repudiation on AP exchanges.
 * 双向不可否认使用的规范化签名原文，客户端和服务端必须按同一字段顺序拼接。
 */
public final class NonRepudiationCanonical {

    // 工具类禁止实例化
    private NonRepudiationCanonical() {
    }

    /** Client signs this before sending AP_REQ. */
    // 客户端发送 AP_REQ 前签名：把用户、业务动作、时间戳、随机数和业务载荷摘要绑定在一起
    public static String clientRequest(
            String userId,
            int action,
            int resourceId,
            String resourceHint,
            long requestTimestamp,
            String requestNonce,
            String businessPayloadB64
    ) {
        return String.join("|",
                nullToEmpty(userId),
                Integer.toString(action),
                Integer.toString(resourceId),
                nullToEmpty(resourceHint),
                Long.toString(requestTimestamp),
                nullToEmpty(requestNonce),
                sha256Hex(nullToEmpty(businessPayloadB64))
        );
    }

    /** Server signs this before returning AP_REP. */
    // 服务端返回 AP_REP 前签名：把响应状态、响应时间和明文响应摘要绑定在一起
    public static String serverResponse(
            String clientId,
            int action,
            int status,
            long responseTimestamp,
            String plainResponseJson
    ) {
        return String.join("|",
                nullToEmpty(clientId),
                Integer.toString(action),
                Integer.toString(status),
                Long.toString(responseTimestamp),
                sha256Hex(nullToEmpty(plainResponseJson))
        );
    }

    // 对大字段只签 SHA-256 摘要，避免不同 JSON/载荷长度影响签名结构
    private static String sha256Hex(String value) {
        return HeaderMac.sha256HexUtf8(value);
    }

    // 规范化时把 null 固定为空串，保证双方生成的签名原文一致
    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
