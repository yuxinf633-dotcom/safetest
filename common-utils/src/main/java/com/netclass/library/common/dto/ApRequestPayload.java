package com.netclass.library.common.dto;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * ApRequestPayload - AP_REQ 明文 JSON（发往 Library Server）
 *
 * @param ticketSt          ST 服务票据（密文票根）
 * @param authenticator     Kc_v 加密的 Authenticator Base64
 * @param businessPayload   Kc_v 加密的 BusinessRequest JSON Base64
 * @param clientSignature   RSA 对 NonRepudiationCanonical.clientRequest 的签名
 * @param requestTimestamp  签名时间戳
 * @param requestNonce      防重放 nonce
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
