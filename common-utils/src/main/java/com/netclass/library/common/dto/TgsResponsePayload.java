package com.netclass.library.common.dto;

import com.google.gson.Gson;

/**
 * Successful TGS_REP body returned by the KDC.
 */
public record TgsResponsePayload(String ticketSt, String encPart) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }
}
