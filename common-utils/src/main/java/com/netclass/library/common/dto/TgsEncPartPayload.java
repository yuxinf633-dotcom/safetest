package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * TgsEncPartPayload - TGS_REP encPart 解密后的明文（Kc_tgs 解密）
 */
public record TgsEncPartPayload(String kcV, String serviceName, long lifetimeSec) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
