package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * RegisterRequestPayload - 读者自助注册（发往 KDC，含 RSA 公钥登记）
 */
public record RegisterRequestPayload(
        String userId,
        String passwordHash,
        String displayName,
        int userLevel,
        String rsaPublicKeyPem
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
