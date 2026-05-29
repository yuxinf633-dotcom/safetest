/**
 * NonRepudiationCanonical - AP 双向不可否认的待签明文格式
 *
 * Client 签 clientRequest → clientSignature；Server 签 serverResponse → serverSignature。
 * 密文 businessPayload 只参与 SHA256，不把 DES 密文原文直接拼接进串。
 */
package com.netclass.library.common.crypto;

import com.netclass.library.common.packet.HeaderMac;

import java.nio.charset.StandardCharsets;

public final class NonRepudiationCanonical {

    private NonRepudiationCanonical() {
    }

    /**
     * AP_REQ 客户端待签串：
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
     * AP_REP 服务端待签串：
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

    private static String sha256Hex(String value) {
        return HeaderMac.sha256HexUtf8(value);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
