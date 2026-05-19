package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * TGS_REP encrypted part visible only to the client/TGS session key.
 */
public record TgsEncPartPayload(String kcV, String serviceName, long lifetimeSec) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
