package com.netclass.library.common.dto;

/**
 * NonRepudiationEvidence - AP 认证链路上的 RSA 证据（Server 内部传递）
 */
public record NonRepudiationEvidence(
        String clientSignature,
        long requestTimestamp,
        String requestNonce,
        String businessPayloadB64,
        String clientCanonical
) {
}
