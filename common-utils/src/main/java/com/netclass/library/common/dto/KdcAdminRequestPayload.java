package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * KdcAdminRequestPayload - 管理员向 KDC 下发的命令（冻结/解冻/列表等）
 */
public record KdcAdminRequestPayload(
        String ticketTgt,
        String authenticator,
        String command,
        String targetUserId,
        String reason
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }

    public static KdcAdminRequestPayload fromJson(String json) {
        return GSON.fromJson(json, KdcAdminRequestPayload.class);
    }
}
