package com.netclass.library.common.dto;

/**
 * Non-repudiation evidence stored with each audit row.
 */
public record AuditSignatureRecord(
        String clientSignature,
        String serverSignature,
        String clientCanonical,
        String serverCanonical,
        boolean clientVerified,
        boolean serverVerified
) {
    public static AuditSignatureRecord unsigned() {
        return new AuditSignatureRecord(null, null, null, null, false, false);
    }
}
