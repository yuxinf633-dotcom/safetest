package com.netclass.library.common.dto;

import com.netclass.library.common.StatusCodes;

import java.nio.charset.StandardCharsets;

/**
 * 三端统一错误 JSON：{@code status} + {@code errorCode} + {@code message}。
 */
public record ErrorPayload(int status, String errorCode, String message) {

    public byte[] toJsonBytes() {
        return toJson().getBytes(StandardCharsets.UTF_8);
    }

    public String toJson() {
        return "{\"status\":" + status
                + ",\"errorCode\":\"" + escape(errorCode)
                + "\",\"message\":\"" + escape(message)
                + "\"}";
    }

    public static ErrorPayload of(int status, String errorCode, String message) {
        return new ErrorPayload(status, statusCodeToDefault(status, errorCode), message == null ? "" : message);
    }

    public static ErrorPayload freqLimit() {
        return of(StatusCodes.ERR_FREQ_LIMIT, "ERR_FREQ_LIMIT", "外网请求过于频繁，请稍后重试");
    }

    private static String statusCodeToDefault(int status, String errorCode) {
        if (errorCode != null && !errorCode.isBlank()) {
            return errorCode;
        }
        return switch (status) {
            case StatusCodes.ERR_USER_NOT_FOUND -> "ERR_USER_NOT_FOUND";
            case StatusCodes.ERR_AUTH_FAILED -> "ERR_AUTH_FAILED";
            case StatusCodes.ERR_TICKET_EXPIRED -> "ERR_TICKET_EXPIRED";
            case StatusCodes.ERR_FREQ_LIMIT -> "ERR_FREQ_LIMIT";
            case StatusCodes.ERR_LEVEL_DENIED -> "ERR_LEVEL_DENIED";
            case StatusCodes.ERR_OUTNET_LIMIT -> "ERR_OUTNET_LIMIT";
            case StatusCodes.ERR_ACTION_INVALID -> "ERR_ACTION_INVALID";
            case StatusCodes.ERR_RESOURCE_NOT_FOUND -> "ERR_RESOURCE_NOT_FOUND";
            case StatusCodes.ERR_MAC_INVALID -> "ERR_MAC_INVALID";
            case StatusCodes.ERR_REPLAY_DETECTED -> "ERR_REPLAY_DETECTED";
            default -> "ERR_UNKNOWN";
        };
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
