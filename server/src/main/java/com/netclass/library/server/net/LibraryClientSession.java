package com.netclass.library.server.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.DecryptedTicket;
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
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * Library Server AP handler.
 *
 * <p>AP_REQ now follows the real ticket boundary: user level is trusted only after ST decryption,
 * while authenticator and business payload are DES-encrypted with Kc_v.</p>
 */
public final class LibraryClientSession implements Runnable {

    private static final String LIBRARY_SERVICE = "LIBRARY_SERVICE";
    private static final long AUTH_TIMESTAMP_SKEW_MS = 300_000L;
    private static final ConcurrentHashMap<String, Integer> MAX_AUTH_SEQ_BY_CLIENT = new ConcurrentHashMap<>();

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
                responsePayload = handleApRequest(reqJson, externalNetwork, seq).getBytes(StandardCharsets.UTF_8);
            } else {
                outType = ProtocolConstants.MSG_ERR;
                responsePayload = jsonError(StatusCodes.ERR_BAD_REQUEST, "Unsupported msgType=" + (msgType & 0xff))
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

    private String handleApRequest(String reqJson, boolean externalNetwork, int frameSeq) {
        System.out.println("[Lib] AP_REQ frameSeq=" + frameSeq);
        try {
            JsonObject root = parseJsonObject(reqJson);
            requireField(root, "ticketSt");
            requireField(root, "authenticator");
            requireField(root, "businessPayload");

            DecryptedTicket ticket = parseAndVerifyTicket(root.get("ticketSt").getAsString());
            AuthenticatorDto authenticator = parseAndVerifyAuthenticator(
                    root.get("authenticator").getAsString(),
                    ticket
            );
            BusinessRequest request = parseBusinessRequest(
                    root.get("businessPayload").getAsString(),
                    ticket.sessionKey()
            );

            ResourceEntity resource = resolveResource(request);
            AuthorizationResult authorization = authorizeAccess(ticket, request, externalNetwork, resource);
            if (!authorization.allowed()) {
                return buildApResponse(authorization.status(), authorization.message(), resource, ticket, externalNetwork);
            }
            return buildApResponse(
                    StatusCodes.SUCCESS,
                    "Library Server AP_REQ accepted",
                    resource,
                    ticket,
                    externalNetwork
            );
        } catch (ApException e) {
            return buildErrorResponse(e.status(), e.getMessage());
        } catch (Exception e) {
            return buildErrorResponse(StatusCodes.ERR_INTERNAL, e.getMessage());
        }
    }

    private DecryptedTicket parseAndVerifyTicket(String ticketStBase64) throws ApException {
        JsonObject st = decryptBase64Json(ticketStBase64, settings.libraryMasterKey(), "ST");
        try {
            requireField(st, "clientId");
            requireField(st, "serviceId");
            requireField(st, "userLevel");
            requireField(st, "issuedAt");
            requireField(st, "lifetimeSec");
            requireField(st, "kcV");

            String serviceId = st.get("serviceId").getAsString();
            if (!LIBRARY_SERVICE.equals(serviceId)) {
                throw new ApException(StatusCodes.ERR_AUTH_FAILED, "ST serviceId mismatch");
            }

            long issuedAt = st.get("issuedAt").getAsLong();
            long lifetimeSec = st.get("lifetimeSec").getAsLong();
            if (System.currentTimeMillis() > issuedAt + lifetimeSec * 1000L) {
                throw new ApException(StatusCodes.ERR_TICKET_EXPIRED, "ST expired");
            }

            byte[] kcV = Base64.getDecoder().decode(st.get("kcV").getAsString());
            if (kcV.length != DesCbcPkcs5.KEY_LENGTH_BYTES) {
                throw new ApException(StatusCodes.ERR_AUTH_FAILED, "kcV must be 8-byte DES key");
            }

            return new DecryptedTicket(
                    st.get("clientId").getAsString(),
                    serviceId,
                    st.get("userLevel").getAsInt(),
                    issuedAt,
                    lifetimeSec,
                    kcV
            );
        } catch (ApException e) {
            throw e;
        } catch (Exception e) {
            throw new ApException(StatusCodes.ERR_AUTH_FAILED, "Invalid ST fields: " + e.getMessage());
        }
    }

    private AuthenticatorDto parseAndVerifyAuthenticator(String authenticatorBase64, DecryptedTicket ticket) throws ApException {
        JsonObject authJson = decryptBase64Json(authenticatorBase64, ticket.sessionKey(), "authenticator");
        try {
            requireField(authJson, "clientId");
            requireField(authJson, "timestamp");
            requireField(authJson, "sequence");

            AuthenticatorDto authenticator = new AuthenticatorDto(
                    authJson.get("clientId").getAsString(),
                    authJson.get("timestamp").getAsLong(),
                    authJson.get("sequence").getAsInt()
            );
            if (!ticket.clientId().equals(authenticator.clientId())) {
                throw new ApException(StatusCodes.ERR_AUTH_FAILED, "Authenticator clientId does not match ST");
            }
            if (Math.abs(System.currentTimeMillis() - authenticator.timestamp()) > AUTH_TIMESTAMP_SKEW_MS) {
                throw new ApException(StatusCodes.ERR_REPLAY_DETECTED, "Authenticator timestamp out of window");
            }
            verifyReplay(authenticator);
            return authenticator;
        } catch (ApException e) {
            throw e;
        } catch (Exception e) {
            throw new ApException(StatusCodes.ERR_AUTH_FAILED, "Invalid authenticator fields: " + e.getMessage());
        }
    }

    private BusinessRequest parseBusinessRequest(String businessPayloadBase64, byte[] kcV) throws ApException {
        JsonObject businessJson = decryptBase64Json(businessPayloadBase64, kcV, "businessPayload");
        try {
            int resourceId = businessJson.has("resourceId") && !businessJson.get("resourceId").isJsonNull()
                    ? businessJson.get("resourceId").getAsInt()
                    : -1;
            int action = businessJson.has("action") && !businessJson.get("action").isJsonNull()
                    ? businessJson.get("action").getAsInt()
                    : 1;
            String resourceHint = businessJson.has("resourceHint") && !businessJson.get("resourceHint").isJsonNull()
                    ? businessJson.get("resourceHint").getAsString()
                    : null;
            Integer levelFilter = businessJson.has("levelFilter") && !businessJson.get("levelFilter").isJsonNull()
                    ? businessJson.get("levelFilter").getAsInt()
                    : null;
            return new BusinessRequest(resourceId, action, resourceHint, levelFilter);
        } catch (Exception e) {
            throw new ApException(StatusCodes.ERR_BAD_REQUEST, "Invalid business payload: " + e.getMessage());
        }
    }

    private ResourceEntity resolveResource(BusinessRequest request) {
        if (request.resourceHint() != null && !request.resourceHint().isBlank()) {
            return resourceService.findByHint(request.resourceHint(), request.levelFilter());
        }
        return request.resourceId() > 0 ? resourceService.findById(request.resourceId()) : null;
    }

    private AuthorizationResult authorizeAccess(
            DecryptedTicket ticket,
            BusinessRequest request,
            boolean externalNetwork,
            ResourceEntity resource
    ) {
        return authorizationService.authorizeAccess(ticket.userLevel(), request.action(), externalNetwork, resource);
    }

    private String buildApResponse(
            int status,
            String message,
            ResourceEntity resource,
            DecryptedTicket ticket,
            boolean externalNetwork
    ) {
        System.out.println("[Lib] AP_REP status=" + status
                + " clientId=" + ticket.clientId()
                + " userLevel=" + ticket.userLevel()
                + " resourceId=" + (resource == null ? "null" : resource.resourceId())
                + " message=" + message);
        String resourcePart = resource == null
                ? "\"resourceId\":null,\"resourceName\":null,\"requiredLevel\":null,\"data\":null"
                : "\"resourceId\":" + resource.resourceId()
                + ",\"resourceName\":\"" + escapeJson(resource.resourceName()) + "\""
                + ",\"requiredLevel\":" + resource.requiredLevel()
                + ",\"data\":\"" + escapeJson(status == StatusCodes.SUCCESS ? resource.data() : "") + "\"";
        String inner = "{\"status\":" + status
                + ",\"message\":\"" + escapeJson(message) + "\""
                + ",\"clientId\":\"" + escapeJson(ticket.clientId()) + "\""
                + ",\"userLevel\":" + ticket.userLevel()
                + ",\"network\":\"" + (externalNetwork ? "EXTERNAL" : "INTERNAL") + "\""
                + "," + resourcePart
                + "}";
        String encResponse = Base64.getEncoder().encodeToString(inner.getBytes(StandardCharsets.UTF_8));
        return "{\"encResponse\":\"" + encResponse + "\",\"plainResponse\":\"" + escapeJson(inner) + "\"}";
    }

    private String buildErrorResponse(int status, String message) {
        System.out.println("[Lib] AP_REP status=" + status + " message=" + message);
        String inner = "{\"status\":" + status
                + ",\"message\":\"" + escapeJson(message) + "\""
                + ",\"resourceId\":null,\"resourceName\":null,\"requiredLevel\":null,\"data\":null}";
        String encResponse = Base64.getEncoder().encodeToString(inner.getBytes(StandardCharsets.UTF_8));
        return "{\"encResponse\":\"" + encResponse + "\",\"plainResponse\":\"" + escapeJson(inner) + "\"}";
    }

    private static JsonObject decryptBase64Json(String base64Ciphertext, byte[] key, String label) throws ApException {
        try {
            byte[] cipher = Base64.getDecoder().decode(base64Ciphertext);
            byte[] plain = DesCbcPkcs5.decrypt(cipher, key);
            return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IllegalArgumentException e) {
            throw new ApException(StatusCodes.ERR_BAD_REQUEST, label + " base64 invalid");
        } catch (GeneralSecurityException e) {
            throw new ApException(StatusCodes.ERR_AUTH_FAILED, label + " decrypt failed");
        } catch (Exception e) {
            throw new ApException(StatusCodes.ERR_BAD_REQUEST, label + " JSON invalid");
        }
    }

    private static synchronized void verifyReplay(AuthenticatorDto authenticator) throws ApException {
        Integer previous = MAX_AUTH_SEQ_BY_CLIENT.get(authenticator.clientId());
        if (previous != null && authenticator.sequence() <= previous) {
            throw new ApException(StatusCodes.ERR_REPLAY_DETECTED, "Authenticator sequence replay detected");
        }
        MAX_AUTH_SEQ_BY_CLIENT.merge(authenticator.clientId(), authenticator.sequence(), Math::max);
    }

    private static JsonObject parseJsonObject(String json) throws ApException {
        try {
            return JsonParser.parseString(json).getAsJsonObject();
        } catch (Exception e) {
            throw new ApException(StatusCodes.ERR_BAD_REQUEST, "AP_REQ is not JSON");
        }
    }

    private static void requireField(JsonObject object, String field) throws ApException {
        if (!object.has(field) || object.get(field).isJsonNull()) {
            throw new ApException(StatusCodes.ERR_BAD_REQUEST, "Missing field: " + field);
        }
    }

    private static String jsonError(int status, String message) {
        return "{\"status\":" + status + ",\"message\":\"" + escapeJson(message) + "\"}";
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

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static final class ApException extends Exception {
        private final int status;

        private ApException(int status, String message) {
            super(message);
            this.status = status;
        }

        private int status() {
            return status;
        }
    }
}
