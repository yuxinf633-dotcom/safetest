package com.netclass.library.common.dto;

/**
 * DecryptedTicket - KDC/Server 解密票根后的统一视图（供认证服务使用）
 */
public record DecryptedTicket(
        String clientId,
        String serviceId,
        int userLevel,
        long issuedAt,
        long lifetimeSec,
        byte[] sessionKey
) {
}
