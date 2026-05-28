package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * Wire-level AP response wrapper returned by the library server.
 */
public record ApWireResponse(
        String encResponse,
        String plainResponse,
        String serverSignature,
        long responseTimestamp
) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
