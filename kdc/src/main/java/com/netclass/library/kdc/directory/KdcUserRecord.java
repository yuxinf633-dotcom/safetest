package com.netclass.library.kdc.directory;

/** One row of {@code kdc_user_credentials} (design doc 4.7.2), kept in memory for lab联调. */
public record KdcUserRecord(String userId, String passwordHashHexLower, int userLevel, String rsaPublicKeyPem) {
}
