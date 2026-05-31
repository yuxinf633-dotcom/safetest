package com.netclass.library.common.dto;

/**
 * AuditSignatureRecord - 审计表保存的双向签名与验签结果（Server 侧）
 *
 * 每条审计记录保存客户端/服务端签名和验签结果，用于事后追责。
 */
public record AuditSignatureRecord(
        String clientSignature,
        String serverSignature,
        String clientCanonical,
        String serverCanonical,
        boolean clientVerified,
        boolean serverVerified
) {
    /** 未进入 AP 签名流程时使用空占位 */
    public static AuditSignatureRecord unsigned() {
        return new AuditSignatureRecord(null, null, null, null, false, false);
    }
}
