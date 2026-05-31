package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * TgsRequestPayload - TGS_REQ 明文 JSON
 *
 * @param targetService  目标服务（library）
 * @param ticketTgt      AS 获得的 TGT
 * @param authenticator  Kc_tgs 加密的 AuthenticatorDto Base64
 */
public record TgsRequestPayload(String targetService, String ticketTgt, String authenticator) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
