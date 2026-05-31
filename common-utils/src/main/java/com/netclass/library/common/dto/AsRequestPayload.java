package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * AsRequestPayload - AS_REQ 明文 JSON（帧 payload，再经 PacketCodec 加 MAC）
 *
 * @param userId         学号/账号
 * @param passwordHash   口令 SHA-256 十六进制（非明文口令）
 * @param targetService  目标服务名（如 library）
 * @param clientTimestamp 客户端时间戳
 * @param nonce          防重放随机串
 */
public record AsRequestPayload(
        String userId,
        String passwordHash,
        String targetService,
        long clientTimestamp,
        String nonce
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
