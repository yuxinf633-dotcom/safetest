package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * ApResponsePayload - AP 业务响应明文（在 encResponse 内，Kc_v 解密后得到）
 */
public record ApResponsePayload(
        int status,
        String message,
        String clientId,
        int userLevel,
        String network,
        int action,
        Integer resourceId,
        String resourceName,
        Integer requiredLevel,
        String data,
        String downloadBase64,
        String businessData,
        BusinessResultPayload businessResult
) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }

    public static ApResponsePayload fromJson(String json) {
        return GSON.fromJson(json, ApResponsePayload.class);
    }
}
