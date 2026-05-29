package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * Reader self-registration request sent to the KDC.
 * 读者自助注册请求，同时提交 RSA 公钥，供后续 AP 请求不可否认验签使用。
 */
public record RegisterRequestPayload(
        String userId,
        String passwordHash,
        String displayName,
        int userLevel,
        // 用户客户端 RSA 公钥 PEM，KDC 持久化后服务端可据此验证客户端签名
        String rsaPublicKeyPem
) {
    private static final Gson GSON = new Gson();

    // 序列化为注册协议载荷中的 UTF-8 JSON 字节
    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
