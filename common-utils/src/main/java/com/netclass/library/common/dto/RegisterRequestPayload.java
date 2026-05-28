package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * Reader self-registration request sent to the KDC.
 */
public record RegisterRequestPayload(
        String userId,
        String passwordHash,
        String displayName,
        int userLevel,
        String rsaPublicKeyPem
) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
