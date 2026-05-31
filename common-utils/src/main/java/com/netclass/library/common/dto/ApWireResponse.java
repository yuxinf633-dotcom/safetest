package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * ApWireResponse - Server 线路上 AP_REP 外层 JSON
 *
 * 成功：encResponse + serverSignature + responseTimestamp；
 * 认证前错误：可能仅 plainResponse（无 Kc_v 时不加密）。
 */
public record ApWireResponse(
        String encResponse,
        String plainResponse,
        String serverSignature,
        long responseTimestamp
) {
    private static final Gson GSON = new Gson();

    /** 转为网络传输用 JSON */
    public String toJson() {
        return GSON.toJson(this);
    }
}
