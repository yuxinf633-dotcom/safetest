package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * AS_REP encrypted part visible only to the client long-term key.
 */
public record AsEncPartPayload(String kcTgs, String nonce, String tgsName, long lifetimeSec, int userLevel) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
