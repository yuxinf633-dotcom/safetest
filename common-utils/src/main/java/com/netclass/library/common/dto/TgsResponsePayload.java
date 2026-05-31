package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * TgsResponsePayload - TGS_REP 成功体
 *
 * @param ticketSt ST 服务票据（密文）
 * @param encPart  内含 Kc_v、lifetime 等（Kc_tgs 解密）
 */
public record TgsResponsePayload(String ticketSt, String encPart) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
