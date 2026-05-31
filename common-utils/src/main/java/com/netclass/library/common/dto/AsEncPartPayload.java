package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * AsEncPartPayload - AS_REP encPart 解密后的明文（用户口令派生密钥解密）
 *
 * @param kcTgs        TGS 会话密钥 Base64
 * @param userLevel    用户等级 1/2/3
 * @param lifetimeSec  TGT 有效秒数
 */
public record AsEncPartPayload(String kcTgs, String nonce, String tgsName, long lifetimeSec, int userLevel) {
    private static final Gson GSON = new Gson();

    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
