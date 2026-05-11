package com.netclass.library.server.net;

import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.server.authz.AuthorizationResult;
import com.netclass.library.server.authz.AuthorizationService;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.resource.ResourceEntity;
import com.netclass.library.server.resource.ResourceService;

import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * Library Server AP handler.
 *
 * <p>Current collaboration version keeps ST/authenticator as placeholders, but already supports:
 * AP_REQ parsing, businessPayload decoding, resource lookup, Level authorization, external-network
 * Level-3 blocking, and AP_REP response packaging.</p>
 */
public final class LibraryClientSession implements Runnable {

    private final Socket socket;
    private final LibrarySettings settings;
    private final ResourceService resourceService = new ResourceService();
    private final AuthorizationService authorizationService = new AuthorizationService();

    public LibraryClientSession(Socket socket, LibrarySettings settings) {
        this.socket = socket;
        this.settings = settings;
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            byte[] frame = WireFraming.readFrame(s.getInputStream(), settings.frameMaxBytes());
            byte[] payload = PacketCodec.verifyAndExtractPayload(frame, settings.protocolKey());
            byte msgType = PacketCodec.readMsgType(frame);
            int seq = readSeq(frame);
            boolean externalNetwork = (frame[3] & 0x01) != 0;

            String reqJson = new String(payload, StandardCharsets.UTF_8);
            logReceive(msgType, seq, reqJson);

            byte outType;
            byte[] responsePayload;
            if (msgType == ProtocolConstants.MSG_AP_REQ) {
                outType = ProtocolConstants.MSG_AP_REP;
                responsePayload = handleApRequest(reqJson, externalNetwork).getBytes(StandardCharsets.UTF_8);
            } else {
                outType = ProtocolConstants.MSG_ERR;
                responsePayload = jsonError("ERR_UNKNOWN", "Unsupported msgType=" + (msgType & 0xff))
                        .getBytes(StandardCharsets.UTF_8);
            }

            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + responsePayload.length,
                    outType,
                    PacketCodec.flags(externalNetwork),
                    PacketCodec.algoDefault(),
                    seq,
                    responsePayload,
                    settings.protocolKey()
            );
            WireFraming.writeFrame(s.getOutputStream(), outFrame);
            System.out.println("[Lib] SEND type=0x" + Integer.toHexString(outType & 0xff) + " seq=" + seq);
        } catch (SecurityException e) {
            System.err.println("[Lib] MAC/reject: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("[Lib] session error: " + e.getMessage());
        }
    }

    private String handleApRequest(String reqJson, boolean externalNetwork) {
        String businessPayload = extractString(reqJson, "businessPayload");
        String businessJson = decodeBase64Utf8(businessPayload);
        if (businessJson == null || businessJson.isBlank()) {
            businessJson = reqJson;
        }

        int resourceId = extractInt(businessJson, "resourceId", -1);
        String resourceHint = extractString(businessJson, "resourceHint");
        int action = extractInt(businessJson, "action", 1);
        int userLevel = extractInt(businessJson, "userLevel", 1);
        Integer levelFilter = extractOptionalInt(businessJson, "levelFilter");

        ResourceEntity resource = resourceId > 0
                ? resourceService.findById(resourceId)
                : resourceService.findByHint(resourceHint, levelFilter);

        AuthorizationResult authorization = authorizationService.authorize(userLevel, action, externalNetwork, resource);
        if (!authorization.allowed()) {
            return buildResponse(authorization.status(), authorization.message(), resource, externalNetwork, userLevel);
        }
        return buildResponse(200, "Library Server received AP_REQ", resource, externalNetwork, userLevel);
    }

    private String buildResponse(int status, String message, ResourceEntity resource, boolean externalNetwork, int userLevel) {
        String resourcePart = resource == null
                ? "\"resourceId\":null,\"resourceName\":null,\"requiredLevel\":null,\"data\":null"
                : "\"resourceId\":" + resource.resourceId()
                + ",\"resourceName\":\"" + escapeJson(resource.resourceName()) + "\""
                + ",\"requiredLevel\":" + resource.requiredLevel()
                + ",\"data\":\"" + escapeJson(status == 200 ? resource.data() : "") + "\"";
        String inner = "{\"status\":" + status
                + ",\"message\":\"" + escapeJson(message) + "\""
                + ",\"userLevel\":" + userLevel
                + ",\"network\":\"" + (externalNetwork ? "EXTERNAL" : "INTERNAL") + "\""
                + "," + resourcePart
                + "}";
        String encResponse = Base64.getEncoder().encodeToString(inner.getBytes(StandardCharsets.UTF_8));
        return "{\"encResponse\":\"" + encResponse + "\",\"plainResponse\":\"" + inner + "\"}";
    }

    private static String jsonError(String errorCode, String message) {
        return "{\"errorCode\":\"" + escapeJson(errorCode) + "\",\"message\":\"" + escapeJson(message) + "\"}";
    }

    private static void logReceive(byte msgType, int seq, String reqJson) {
        int preview = Math.min(180, reqJson.length());
        System.out.println("[Lib] RECV type=0x" + Integer.toHexString(msgType & 0xff)
                + " seq=" + seq + " json.preview=" + reqJson.substring(0, preview)
                + (reqJson.length() > preview ? "..." : ""));
    }

    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }

    private static String decodeBase64Utf8(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String extractString(String json, String field) {
        if (json == null || field == null) {
            return null;
        }
        String token = "\"" + field + "\"";
        int fieldIndex = json.indexOf(token);
        if (fieldIndex < 0) {
            return null;
        }
        int colonIndex = json.indexOf(':', fieldIndex + token.length());
        if (colonIndex < 0) {
            return null;
        }
        int startQuote = json.indexOf('"', colonIndex + 1);
        if (startQuote < 0) {
            return null;
        }
        StringBuilder result = new StringBuilder();
        boolean escaped = false;
        for (int i = startQuote + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                result.append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                return result.toString();
            } else {
                result.append(c);
            }
        }
        return null;
    }

    private static Integer extractOptionalInt(String json, String field) {
        String number = extractNumber(json, field);
        if (number == null) {
            return null;
        }
        try {
            return Integer.parseInt(number);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int extractInt(String json, String field, int defaultValue) {
        Integer value = extractOptionalInt(json, field);
        return value == null ? defaultValue : value;
    }

    private static String extractNumber(String json, String field) {
        if (json == null || field == null) {
            return null;
        }
        String token = "\"" + field + "\"";
        int fieldIndex = json.indexOf(token);
        if (fieldIndex < 0) {
            return null;
        }
        int colonIndex = json.indexOf(':', fieldIndex + token.length());
        if (colonIndex < 0) {
            return null;
        }
        int start = colonIndex + 1;
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) {
            start++;
        }
        int end = start;
        while (end < json.length()) {
            char c = json.charAt(end);
            if ((c >= '0' && c <= '9') || c == '-') {
                end++;
            } else {
                break;
            }
        }
        return end > start ? json.substring(start, end) : null;
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
