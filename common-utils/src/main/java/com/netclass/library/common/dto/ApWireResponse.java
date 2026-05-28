package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * Wire-level AP response wrapper returned by the library server.
 * Successful AP responses carry only encResponse; plainResponse is reserved for
 * pre-authentication errors where no service session key is available.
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
