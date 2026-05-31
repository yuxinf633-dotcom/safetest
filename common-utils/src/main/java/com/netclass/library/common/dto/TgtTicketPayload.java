package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * TgtTicketPayload - TGT 票内明文（KDC 用 TGS 主密钥加密后下发 ticketTgt）
 */
public record TgtTicketPayload(
        String clientId,
        String tgsId,
        long issuedAt,
        String kcTgs,
        long lifetimeSec
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
