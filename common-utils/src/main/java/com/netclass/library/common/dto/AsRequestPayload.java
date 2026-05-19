package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * AS_REQ request body.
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
