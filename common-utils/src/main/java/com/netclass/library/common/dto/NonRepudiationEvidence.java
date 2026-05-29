package com.netclass.library.common.dto;

/**
 * RSA non-repudiation fields carried through AP authentication.
 * AP 认证阶段提取出的不可否认证据，后续会随审计日志一起保存。
 */
public record NonRepudiationEvidence(
        String clientSignature,
        long requestTimestamp,
        String requestNonce,
        // 原始业务载荷 Base64，参与客户端签名 canonical 的摘要计算
        String businessPayloadB64,
        // 客户端签名原文，保存它可以在审计时重新验签
        String clientCanonical
) {
}
