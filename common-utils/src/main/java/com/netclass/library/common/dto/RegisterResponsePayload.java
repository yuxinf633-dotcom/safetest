package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * Successful reader self-registration response.
 */
public record RegisterResponsePayload(int status, String message, String userId, String roleCode) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
