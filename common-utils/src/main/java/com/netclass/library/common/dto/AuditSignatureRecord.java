package com.netclass.library.common.dto;

/**
 * Non-repudiation evidence stored with each audit row.
 * 每条审计记录保存一组客户端/服务端签名和验签结果，用于事后追责。
 */
public record AuditSignatureRecord(
        String clientSignature,
        String serverSignature,
        String clientCanonical,
        String serverCanonical,
        boolean clientVerified,
        boolean serverVerified
) {
    // 对没有进入 AP 签名流程的记录使用空签名占位，避免审计写入时判空分散到各处
    public static AuditSignatureRecord unsigned() {
        return new AuditSignatureRecord(null, null, null, null, false, false);
    }
}
