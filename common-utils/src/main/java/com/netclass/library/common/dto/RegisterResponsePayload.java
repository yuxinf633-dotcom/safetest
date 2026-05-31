package com.netclass.library.common.dto;

import com.google.gson.Gson;

/** RegisterResponsePayload - KDC 注册成功响应 */
public record RegisterResponsePayload(int status, String message, String userId, String roleCode) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
