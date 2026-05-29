package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * ServiceTicketPayload - ST 票内明文（KDC 用 Library 主密钥加密后下发 ticketSt）
 */
public record ServiceTicketPayload(
        String clientId,
        String serviceId,
        int userLevel,
        long issuedAt,
        String kcV,
        long lifetimeSec
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
