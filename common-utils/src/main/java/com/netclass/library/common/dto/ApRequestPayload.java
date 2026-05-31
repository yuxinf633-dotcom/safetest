package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * ApRequestPayload - AP_REQ 明文 JSON（发往 Library Server）
 *
 * 除 ST、Authenticator 外，还携带客户端 RSA 签名、防重放时间戳和 nonce。
 *
 * @param ticketSt          ST 服务票据（密文票根）
 * @param authenticator     Kc_v 加密的 Authenticator Base64
 * @param businessPayload   Kc_v 加密的 BusinessRequest JSON Base64
 * @param clientSignature   对 canonical 的 RSA 签名
 * @param requestTimestamp  签名时间戳（服务端判过期）
 * @param requestNonce      防重放随机数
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

    /** 序列化为协议载荷中的 UTF-8 JSON 字节 */
    public byte[] toJsonBytes() {
        return GSON.toJson(this).getBytes(StandardCharsets.UTF_8);
    }
}
