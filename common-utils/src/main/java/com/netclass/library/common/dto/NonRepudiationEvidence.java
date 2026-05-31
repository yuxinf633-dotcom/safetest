package com.netclass.library.common.dto;

/**
 * NonRepudiationEvidence - AP 认证链路上的 RSA 证据（Server 内部传递）
 *
 * 后续会随审计日志一起保存，便于重新验签。
 */
public record NonRepudiationEvidence(
        String clientSignature,
        long requestTimestamp,
        String requestNonce,
        String businessPayloadB64,
        String clientCanonical
) {
}
