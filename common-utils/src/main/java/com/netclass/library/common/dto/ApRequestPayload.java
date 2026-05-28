package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * AP_REQ request body sent to the library server.
 */
public record ApRequestPayload(
        String ticketSt,
        String authenticator,
        String businessPayload,
        String clientSignature,
        long requestTimestamp,
        String requestNonce
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
