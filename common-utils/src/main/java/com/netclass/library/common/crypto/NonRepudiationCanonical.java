/**
 * NonRepudiationCanonical - AP 双向不可否认的待签明文格式
 *
 * Client 签 clientRequest → clientSignature；Server 签 serverResponse → serverSignature。
 * 密文 businessPayload 只参与 SHA256，不把 DES 密文原文直接拼接进串。
 * 客户端和服务端必须按同一字段顺序拼接。
 */
package com.netclass.library.common.crypto;

import com.netclass.library.common.packet.HeaderMac;

public final class NonRepudiationCanonical {

    // 工具类禁止实例化
    private NonRepudiationCanonical() {
    }

    /**
     * AP_REQ 客户端待签串（Client 发送 AP_REQ 前签名）：
     * userId|action|resourceId|resourceHint|requestTimestamp|requestNonce|SHA256(businessPayloadB64)
     */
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

    /**
     * AP_REP 服务端待签串（Server 返回 AP_REP 前签名）：
     * clientId|action|status|responseTimestamp|SHA256(plainResponseJson)
     */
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
