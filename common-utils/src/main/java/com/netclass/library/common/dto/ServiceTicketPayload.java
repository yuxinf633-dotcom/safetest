package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * Decrypted service ticket body encrypted with the library service master key.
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
