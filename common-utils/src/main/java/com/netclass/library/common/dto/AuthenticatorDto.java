package com.netclass.library.common.dto;

/**
 * Dynamic Kerberos authenticator encrypted with the current session key.
 */
public record AuthenticatorDto(
        String clientId,
        long timestamp,
        int sequence
) {
}
