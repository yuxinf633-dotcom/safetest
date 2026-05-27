package com.netclass.library.common.dto;

/**
 * RSA non-repudiation fields carried through AP authentication.
 */
public record NonRepudiationEvidence(
        String clientSignature,
        long requestTimestamp,
        String requestNonce,
        String businessPayloadB64,
        String clientCanonical
) {
}
