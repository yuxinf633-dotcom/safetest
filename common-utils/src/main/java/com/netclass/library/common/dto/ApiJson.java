package com.netclass.library.common.dto;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Optional;

/** 客户端解析统一错误/业务 JSON 的轻量工具（依赖 gson，供 client/kdc/server 使用处自行引入）。 */
public final class ApiJson {

    private ApiJson() {
    }

    public static Optional<ErrorPayload> tryParseError(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (!o.has("errorCode") && !o.has("status")) {
                return Optional.empty();
            }
            int status = o.has("status") ? o.get("status").getAsInt() : 400;
            String code = o.has("errorCode") ? o.get("errorCode").getAsString() : "ERR_UNKNOWN";
            String msg = o.has("message") ? o.get("message").getAsString() : "";
            return Optional.of(new ErrorPayload(status, code, msg));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
