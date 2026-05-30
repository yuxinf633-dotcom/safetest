package com.netclass.library.client.net;

import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.packet.PacketCodec;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

/**
 * 将协议帧格式化为可在 Swing 文本区展示的报文字符串（供联调/答辩演示）。
 */
public final class WirePacketUiFormatter {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final int PAYLOAD_PREVIEW_MAX = 480;

    private WirePacketUiFormatter() {
    }

    public static String formatSend(String host, int port, byte[] frameBody, int seq) {
        return format("SEND", host, port, frameBody, seq, null);
    }

    public static String formatRecv(String host, int port, byte[] frameBody, int seq) {
        return format("RECV", host, port, frameBody, seq, null);
    }

    public static String formatError(String host, int port, byte[] frameBody, int seq, String error) {
        return format("SEND", host, port, frameBody, seq, error);
    }

    private static String format(String direction, String host, int port, byte[] frameBody, int seq, String error) {
        StringBuilder sb = new StringBuilder(512);
        sb.append('[').append(LocalDateTime.now().format(TS)).append("] ");
        sb.append(direction).append(" -> ").append(host).append(':').append(port);
        sb.append("  seq=").append(seq);
        if (frameBody != null && frameBody.length >= ProtocolConstants.HEADER_LENGTH) {
            byte msgType = PacketCodec.readMsgType(frameBody);
            sb.append("  msgType=").append(msgTypeName(msgType)).append(String.format("(0x%02X)", msgType & 0xff));
            sb.append("  frameLen=").append(frameBody.length);
            byte[] header = frameBody.length >= 24
                    ? java.util.Arrays.copyOfRange(frameBody, 0, 24)
                    : frameBody;
            sb.append("\n  Header(24): ")
                    .append(HexFormat.of().withDelimiter(" ").formatHex(header));
            sb.append("\n  Payload: ").append(payloadPreview(frameBody));
        } else if (frameBody != null) {
            sb.append("  rawLen=").append(frameBody.length);
            sb.append("\n  Raw: ").append(HexFormat.of().withDelimiter(" ").formatHex(
                    frameBody.length > 64 ? java.util.Arrays.copyOf(frameBody, 64) : frameBody));
            if (frameBody.length > 64) {
                sb.append(" ...");
            }
        }
        if (error != null && !error.isBlank()) {
            sb.append("\n  !! ").append(error);
        }
        sb.append("\n────────────────────────────────────────\n");
        return sb.toString();
    }

    private static String msgTypeName(byte msgType) {
        return switch (msgType) {
            case ProtocolConstants.MSG_AS_REQ -> "AS_REQ";
            case ProtocolConstants.MSG_AS_REP -> "AS_REP";
            case ProtocolConstants.MSG_TGS_REQ -> "TGS_REQ";
            case ProtocolConstants.MSG_TGS_REP -> "TGS_REP";
            case ProtocolConstants.MSG_AP_REQ -> "AP_REQ";
            case ProtocolConstants.MSG_AP_REP -> "AP_REP";
            case ProtocolConstants.MSG_REGISTER_REQ -> "REGISTER_REQ";
            case ProtocolConstants.MSG_REGISTER_REP -> "REGISTER_REP";
            case ProtocolConstants.MSG_KDC_ADMIN_REQ -> "KDC_ADMIN_REQ";
            case ProtocolConstants.MSG_KDC_ADMIN_REP -> "KDC_ADMIN_REP";
            case ProtocolConstants.MSG_ERR -> "ERR";
            default -> "UNKNOWN";
        };
    }

    private static String payloadPreview(byte[] frameBody) {
        if (frameBody.length <= ProtocolConstants.HEADER_LENGTH) {
            return "(empty)";
        }
        byte[] payload = java.util.Arrays.copyOfRange(frameBody, ProtocolConstants.HEADER_LENGTH, frameBody.length);
        String text = new String(payload, StandardCharsets.UTF_8);
        boolean printable = !text.isEmpty() && text.chars().filter(c -> c < 32 && c != '\n' && c != '\r' && c != '\t').count() < 8;
        String body = printable ? text : HexFormat.of().withDelimiter(" ").formatHex(
                payload.length > 96 ? java.util.Arrays.copyOf(payload, 96) : payload)
                + (payload.length > 96 ? " ..." : "");
        if (body.length() > PAYLOAD_PREVIEW_MAX) {
            return body.substring(0, PAYLOAD_PREVIEW_MAX) + "...";
        }
        return body;
    }
}
