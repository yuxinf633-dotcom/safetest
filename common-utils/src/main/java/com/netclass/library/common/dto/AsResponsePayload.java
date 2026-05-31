package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * AsResponsePayload - AS_REP 成功体
 *
 * @param ticketTgt TGT 票根（DES 密文，KDC 主密钥）
 * @param encPart   加密部分 Base64，内含 Kc_tgs、userLevel、lifetime 等
 */
public record AsResponsePayload(String ticketTgt, String encPart) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
