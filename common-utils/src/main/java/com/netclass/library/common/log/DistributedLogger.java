package com.netclass.library.common.log;

import com.netclass.library.common.StatusCodes;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

/**
 * Unified log line for three-machine联调 (design doc §6.1).
 */
public final class DistributedLogger {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final Object LOCK = new Object();

    private DistributedLogger() {
    }

    public static void logEvent(
            String module,
            String direction,
            int statusCode,
            int seq,
            byte msgType,
            String traceId,
            String detail
    ) {
        String statusName = statusName(statusCode);
        String headerHex = msgType >= 0 ? String.format("0x%02X", msgType) : "-";
        String line = String.format(
                "[%s] [%s] [%s] [Status: %d %s] [Seq: %d] [MsgType: %s] [trace: %s] -> %s",
                LocalDateTime.now().format(TS),
                module,
                direction,
                statusCode,
                statusName,
                seq,
                headerHex,
                traceId == null ? "-" : traceId,
                detail == null ? "" : detail
        );
        synchronized (LOCK) {
            System.out.println(line);
        }
    }

    public static void logHeaderBytes(String module, String direction, int statusCode, int seq, byte[] header24, String detail) {
        String hex = header24 == null || header24.length == 0
                ? "-"
                : HexFormat.of().withDelimiter(" ").formatHex(header24.length > 24 ? java.util.Arrays.copyOf(header24, 24) : header24);
        logEvent(module, direction, statusCode, seq, header24 != null && header24.length > 2 ? header24[2] : (byte) -1,
                String.valueOf(seq), detail + " [Header: " + hex + "]");
    }

    private static String statusName(int code) {
        return switch (code) {
            case StatusCodes.SUCCESS -> "SUCCESS";
            case StatusCodes.ERR_NET_TIMEOUT -> "NET_TIMEOUT";
            case StatusCodes.ERR_MAC_INVALID -> "MAC_INVALID";
            case StatusCodes.ERR_TICKET_EXPIRED -> "TICKET_EXPIRED";
            case StatusCodes.ERR_REPLAY_DETECTED -> "REPLAY_DETECTED";
            case StatusCodes.ERR_LEVEL_DENIED -> "LEVEL_DENIED";
            case StatusCodes.ERR_OUTNET_LIMIT -> "OUTNET_LIMIT";
            case StatusCodes.ERR_ACTION_INVALID -> "ACTION_INVALID";
            case StatusCodes.ERR_RESOURCE_NOT_FOUND -> "RESOURCE_NOT_FOUND";
            case StatusCodes.ERR_FREQ_LIMIT -> "FREQ_LIMIT";
            default -> "CODE_" + code;
        };
    }
}
