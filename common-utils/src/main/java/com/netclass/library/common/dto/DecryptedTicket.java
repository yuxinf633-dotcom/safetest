package com.netclass.library.common.dto;

/**
 * TGT/ST content after the receiving side decrypts a ticket.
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
