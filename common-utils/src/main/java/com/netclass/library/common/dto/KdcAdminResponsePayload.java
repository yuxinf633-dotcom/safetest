package com.netclass.library.common.dto;

import com.google.gson.Gson;

/** KdcAdminResponsePayload - KDC 管理员操作响应（结构接近 AP 便于 UI 复用） */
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
