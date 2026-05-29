package com.netclass.library.common.dto;

/**
 * AuditSignatureRecord - 审计表保存的双向签名与验签结果（Server 侧）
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
