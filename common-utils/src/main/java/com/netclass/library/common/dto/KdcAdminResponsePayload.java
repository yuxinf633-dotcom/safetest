package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * KDC administrator response. Kept structurally close to AP business responses for UI reuse.
 */
public record KdcAdminResponsePayload(
        int status,
        String message,
        BusinessResultPayload businessResult
) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }

    public static KdcAdminResponsePayload fromJson(String json) {
        return GSON.fromJson(json, KdcAdminResponsePayload.class);
    }
}
