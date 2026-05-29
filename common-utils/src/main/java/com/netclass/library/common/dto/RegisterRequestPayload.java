package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * RegisterRequestPayload - 读者自助注册（发往 KDC，含 RSA 公钥登记）
 *
 * rsaPublicKeyPem 供后续 AP 客户端签名验签使用。
 */
public record RegisterRequestPayload(
        String userId,
        String passwordHash,
        String displayName,
        int userLevel,
        String rsaPublicKeyPem
) {
    private static final Gson GSON = new Gson();

    /** 序列化为注册协议载荷中的 UTF-8 JSON 字节 */
    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
