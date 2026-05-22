package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * KDC-side administrator command carried with a TGT and Kc_tgs authenticator.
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
