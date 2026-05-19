package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * Successful AS_REP body returned by the KDC.
 */
public record AsResponsePayload(String ticketTgt, String encPart) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
