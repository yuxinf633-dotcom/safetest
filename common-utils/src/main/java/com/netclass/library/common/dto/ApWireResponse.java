package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * Wire-level AP response wrapper returned by the library server.
 * Successful AP responses carry only encResponse; plainResponse is reserved for
 * pre-authentication errors where no service session key is available.
 * AP 响应外层包装：成功响应通常加密，认证前错误才明文返回；服务端签名始终附在外层。
 */
public record ApWireResponse(
        String encResponse,
        String plainResponse,
        // 服务端对明文 AP 响应 canonical 字符串的 RSA 签名
        String serverSignature,
        // 服务端签名时间戳，客户端可用于展示或审计
        long responseTimestamp
) {
    private static final Gson GSON = new Gson();

    // 转为网络传输用 JSON
    public String toJson() {
        return GSON.toJson(this);
    }
}
