package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * AP_REQ request body sent to the library server.
 * AP 请求体：除 ST 和 Authenticator 外，还携带客户端签名、防重放时间戳和随机数。
 */
public record ApRequestPayload(
        String ticketSt,
        String authenticator,
        String businessPayload,
        // 客户端对业务请求 canonical 字符串的 RSA 签名
        String clientSignature,
        // 客户端发起请求时的时间戳，服务端用它判断请求是否过期
        long requestTimestamp,
        // 客户端每次请求生成的随机数，服务端缓存后可发现重放请求
        String requestNonce
) {
    private static final Gson GSON = new Gson();

    // 序列化为协议载荷中的 UTF-8 JSON 字节
    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
