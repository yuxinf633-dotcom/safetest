package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * Decrypted TGT ticket body encrypted with the KDC TGS master key.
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
