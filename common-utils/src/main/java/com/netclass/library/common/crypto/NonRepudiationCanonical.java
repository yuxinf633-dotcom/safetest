package com.netclass.library.common.crypto;

import com.netclass.library.common.packet.HeaderMac;

import java.nio.charset.StandardCharsets;

/**
 * Canonical strings signed for bidirectional non-repudiation on AP exchanges.
 */
public final class NonRepudiationCanonical {

    private NonRepudiationCanonical() {
    }

    /** Client signs this before sending AP_REQ. */
    public static String clientRequest(
            String userId,
            int action,
            int resourceId,
            String resourceHint,
            long requestTimestamp,
            String requestNonce,
            String businessPayloadB64
    ) {
        return String.join("|",
                nullToEmpty(userId),
                Integer.toString(action),
                Integer.toString(resourceId),
                nullToEmpty(resourceHint),
                Long.toString(requestTimestamp),
                nullToEmpty(requestNonce),
                sha256Hex(nullToEmpty(businessPayloadB64))
        );
    }

    /** Server signs this before returning AP_REP. */
    public static String serverResponse(
            String clientId,
            int action,
            int status,
            long responseTimestamp,
            String plainResponseJson
    ) {
        return String.join("|",
                nullToEmpty(clientId),
                Integer.toString(action),
                Integer.toString(status),
                Long.toString(responseTimestamp),
                sha256Hex(nullToEmpty(plainResponseJson))
        );
    }

    private static String sha256Hex(String value) {
        return HeaderMac.sha256HexUtf8(value);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
