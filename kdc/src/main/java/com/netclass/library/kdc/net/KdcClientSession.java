package com.netclass.library.kdc.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.directory.InMemoryKdcDirectory;
import com.netclass.library.kdc.directory.KdcUserRecord;

import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * AS / TGS for group 联调（刘紫妍）：
 * <ul>
 *   <li>校验 Client 发来的 JSON 字段</li>
 *   <li>内存用户库 {@link InMemoryKdcDirectory}</li>
 *   <li>TGT / ST / encPart：{@link DesCbcPkcs5}（8 字节 key，IV||ciphertext）</li>
 *   <li>会话密钥 Kc_tgs、Kc_v 均为 8 字节 DES key</li>
 *   <li>非占位符的 TGS authenticator：用 Kc_tgs 解密并校验 clientId、时间窗</li>
 * </ul>
 */
public final class KdcClientSession implements Runnable {

    private static final String TGS_NAME = "TGS_SERVICE";
    private static final String LIBRARY_SERVICE = "LIBRARY_SERVICE";
    /** Current client still sends this until real authenticator is implemented. */
    private static final String PLACEHOLDER_AUTHENTICATOR = "placeholder_authenticator_base64";
    private static final long AUTH_TIMESTAMP_SKEW_MS = 300_000L;

    private final Socket socket;
    private final KdcSettings settings;

    public KdcClientSession(Socket socket, KdcSettings settings) {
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
            logPayloadPreview(msgType, payload);

            boolean extNet = (frame[3] & 0x01) != 0;
            byte[] responsePayload;
            byte responseMsgType;

            switch (msgType) {
                case ProtocolConstants.MSG_AS_REQ -> {
                    AsOutcome o = handleAsReq(payload);
                    responsePayload = o.payload();
                    responseMsgType = o.msgType();
                }
                case ProtocolConstants.MSG_TGS_REQ -> {
                    TgsOutcome o = handleTgsReq(payload);
                    responsePayload = o.payload();
                    responseMsgType = o.msgType();
                }
                default -> {
                    responsePayload = errorJson("ERR_UNKNOWN_MSG", "unsupported msgType=0x"
                            + Integer.toHexString(msgType & 0xff));
                    responseMsgType = ProtocolConstants.MSG_ERR;
                }
            }

            if (responsePayload == null) {
                System.err.println("[KDC] BUG: responsePayload is null (msgType=0x"
                        + Integer.toHexString(msgType & 0xff) + ")");
                return;
            }
            System.out.println("[KDC] response payload len=" + responsePayload.length + " outMsg=0x"
                    + Integer.toHexString(responseMsgType & 0xff) + " seq=" + seq);

            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + responsePayload.length,
                    responseMsgType,
                    PacketCodec.flags(extNet),
                    PacketCodec.algoDefault(),
                    seq,
                    responsePayload,
                    settings.protocolKey()
            );
            System.out.println("[KDC] outFrame len=" + outFrame.length + " (header+payload), writing...");
            WireFraming.writeFrame(s.getOutputStream(), outFrame);
            System.out.println("[KDC] handled msgType=0x" + Integer.toHexString(msgType & 0xff)
                    + " -> 0x" + Integer.toHexString(responseMsgType & 0xff) + " seq=" + seq);
        } catch (SecurityException e) {
            System.err.println("[KDC] MAC/reject: " + e.getMessage());
        } catch (Throwable t) {
            System.err.println("[KDC] session error: " + t.getClass().getName()
                    + (t.getMessage() != null ? (": " + t.getMessage()) : ""));
            t.printStackTrace(System.err);
        }
    }

    private record AsOutcome(byte[] payload, byte msgType) {
    }

    private record TgsOutcome(byte[] payload, byte msgType) {
    }

    private AsOutcome handleAsReq(byte[] payload) {
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return new AsOutcome(errorJson("ERR_MALFORMED_JSON", "AS_REQ not JSON"), ProtocolConstants.MSG_ERR);
        }
        if (!req.has("userId") || !req.has("passwordHash")) {
            return new AsOutcome(errorJson("ERR_MALFORMED_JSON", "AS_REQ missing userId/passwordHash"),
                    ProtocolConstants.MSG_ERR);
        }
        String userId = req.get("userId").getAsString();
        String passwordHash = req.get("passwordHash").getAsString().trim().toLowerCase();
        String nonce = req.has("nonce") ? req.get("nonce").getAsString() : "";

        var userOpt = InMemoryKdcDirectory.findUser(userId);
        if (userOpt.isEmpty()) {
            return new AsOutcome(errorJson("ERR_USER_NOT_FOUND", userId), ProtocolConstants.MSG_ERR);
        }
        KdcUserRecord user = userOpt.get();
        if (!constantTimeHexEquals(passwordHash, user.passwordHashHexLower())) {
            return new AsOutcome(errorJson("ERR_AS_AUTH_FAILED", "password mismatch"), ProtocolConstants.MSG_ERR);
        }

        try {
            byte[] kcTgs = randomDesKey();
            long issuedAt = System.currentTimeMillis();
            long lifetimeSec = InMemoryKdcDirectory.DEFAULT_LIFETIME_SEC;

            JsonObject tgtInner = new JsonObject();
            tgtInner.addProperty("clientId", user.userId());
            tgtInner.addProperty("tgsId", TGS_NAME);
            tgtInner.addProperty("issuedAt", issuedAt);
            tgtInner.addProperty("kcTgs", Base64.getEncoder().encodeToString(kcTgs));
            tgtInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] tgtCipher = DesCbcPkcs5.encrypt(
                    tgtInner.toString().getBytes(StandardCharsets.UTF_8),
                    settings.tgsMasterKey()
            );

            JsonObject encInner = new JsonObject();
            encInner.addProperty("kcTgs", Base64.getEncoder().encodeToString(kcTgs));
            encInner.addProperty("nonce", nonce);
            encInner.addProperty("tgsName", TGS_NAME);
            encInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] userKey = InMemoryKdcDirectory.userDesKeyFromPasswordHashHex(passwordHash);
            byte[] encPartCipher = DesCbcPkcs5.encrypt(
                    encInner.toString().getBytes(StandardCharsets.UTF_8),
                    userKey
            );

            JsonObject rep = new JsonObject();
            rep.addProperty("ticketTgt", Base64.getEncoder().encodeToString(tgtCipher));
            rep.addProperty("encPart", Base64.getEncoder().encodeToString(encPartCipher));

            logAudit("AS_AUTH", user.userId(), "OK", "TGT issued (DES)");
            return new AsOutcome(rep.toString().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_AS_REP);
        } catch (Exception e) {
            System.err.println("[KDC] AS internal error: " + e.getMessage());
            return new AsOutcome(errorJson("ERR_AS_INTERNAL", e.getMessage()), ProtocolConstants.MSG_ERR);
        }
    }

    private TgsOutcome handleTgsReq(byte[] payload) {
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return new TgsOutcome(errorJson("ERR_MALFORMED_JSON", "TGS_REQ not JSON"), ProtocolConstants.MSG_ERR);
        }
        if (!req.has("ticketTgt")) {
            return new TgsOutcome(errorJson("ERR_MALFORMED_JSON", "TGS_REQ missing ticketTgt"),
                    ProtocolConstants.MSG_ERR);
        }
        String ticketTgtB64 = req.get("ticketTgt").getAsString();
        String target = req.has("targetService") ? req.get("targetService").getAsString() : "";
        if (!LIBRARY_SERVICE.equals(target)) {
            return new TgsOutcome(errorJson("ERR_BAD_TARGET", "targetService must be LIBRARY_SERVICE"),
                    ProtocolConstants.MSG_ERR);
        }

        byte[] tgtBytes;
        try {
            tgtBytes = Base64.getDecoder().decode(ticketTgtB64);
        } catch (IllegalArgumentException e) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "ticketTgt base64"), ProtocolConstants.MSG_ERR);
        }

        byte[] tgtPlain;
        try {
            tgtPlain = DesCbcPkcs5.decrypt(tgtBytes, settings.tgsMasterKey());
        } catch (GeneralSecurityException e) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "TGT decrypt"), ProtocolConstants.MSG_ERR);
        }

        JsonObject tgt;
        try {
            tgt = JsonParser.parseString(new String(tgtPlain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "TGT JSON"), ProtocolConstants.MSG_ERR);
        }
        if (!tgt.has("clientId") || !tgt.has("issuedAt") || !tgt.has("lifetimeSec") || !tgt.has("kcTgs")) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "TGT fields"), ProtocolConstants.MSG_ERR);
        }
        String clientId = tgt.get("clientId").getAsString();
        long issuedAt = tgt.get("issuedAt").getAsLong();
        long lifetimeSec = tgt.get("lifetimeSec").getAsLong();
        long now = System.currentTimeMillis();
        if (now > issuedAt + lifetimeSec * 1000L) {
            return new TgsOutcome(errorJson("ERR_TGT_EXPIRED", "TGT lifetime"), ProtocolConstants.MSG_ERR);
        }

        byte[] kcTgs;
        try {
            kcTgs = Base64.getDecoder().decode(tgt.get("kcTgs").getAsString());
        } catch (Exception e) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "kcTgs in TGT"), ProtocolConstants.MSG_ERR);
        }
        if (kcTgs.length != DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "kcTgs must be 8-byte DES key"), ProtocolConstants.MSG_ERR);
        }

        String authErr = verifyTgsAuthenticator(req, clientId, kcTgs, now);
        if (authErr != null) {
            return new TgsOutcome(errorJson("ERR_TGS_AUTH_FAILED", authErr), ProtocolConstants.MSG_ERR);
        }

        var userOpt = InMemoryKdcDirectory.findUser(clientId);
        if (userOpt.isEmpty()) {
            return new TgsOutcome(errorJson("ERR_USER_NOT_FOUND", clientId), ProtocolConstants.MSG_ERR);
        }
        KdcUserRecord user = userOpt.get();

        try {
            byte[] kcV = randomDesKey();
            long stIssued = System.currentTimeMillis();

            JsonObject stInner = new JsonObject();
            stInner.addProperty("clientId", user.userId());
            stInner.addProperty("serviceId", LIBRARY_SERVICE);
            stInner.addProperty("userLevel", user.userLevel());
            stInner.addProperty("issuedAt", stIssued);
            stInner.addProperty("kcV", Base64.getEncoder().encodeToString(kcV));
            stInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] stCipher = DesCbcPkcs5.encrypt(
                    stInner.toString().getBytes(StandardCharsets.UTF_8),
                    settings.libraryMasterKey()
            );

            JsonObject encInner = new JsonObject();
            encInner.addProperty("kcV", Base64.getEncoder().encodeToString(kcV));
            encInner.addProperty("serviceName", LIBRARY_SERVICE);
            encInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] encPartCipher = DesCbcPkcs5.encrypt(
                    encInner.toString().getBytes(StandardCharsets.UTF_8),
                    kcTgs
            );

            JsonObject rep = new JsonObject();
            rep.addProperty("ticketSt", Base64.getEncoder().encodeToString(stCipher));
            rep.addProperty("encPart", Base64.getEncoder().encodeToString(encPartCipher));

            logAudit("TGS_ISSUE", user.userId(), "OK", "ST for " + LIBRARY_SERVICE + " (DES)");
            return new TgsOutcome(rep.toString().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_TGS_REP);
        } catch (Exception e) {
            System.err.println("[KDC] TGS internal error: " + e.getMessage());
            return new TgsOutcome(errorJson("ERR_TGS_INTERNAL", e.getMessage()), ProtocolConstants.MSG_ERR);
        }
    }

    /**
     * @return null if OK; otherwise human-readable error (TGS_REP must not proceed)
     */
    private static String verifyTgsAuthenticator(JsonObject req, String clientIdFromTgt, byte[] kcTgs, long now) {
        if (!req.has("authenticator")) {
            return null;
        }
        String authB64 = req.get("authenticator").getAsString();
        if (authB64 == null || authB64.isBlank() || PLACEHOLDER_AUTHENTICATOR.equals(authB64)) {
            return null;
        }
        try {
            byte[] authCipher = Base64.getDecoder().decode(authB64);
            byte[] plain = DesCbcPkcs5.decrypt(authCipher, kcTgs);
            JsonObject auth = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!auth.has("clientId") || !auth.has("timestamp")) {
                return "authenticator JSON missing clientId/timestamp";
            }
            if (!clientIdFromTgt.equals(auth.get("clientId").getAsString())) {
                return "authenticator clientId does not match TGT";
            }
            long ts = auth.get("timestamp").getAsLong();
            if (Math.abs(now - ts) > AUTH_TIMESTAMP_SKEW_MS) {
                return "authenticator timestamp out of skew window";
            }
            return null;
        } catch (IllegalArgumentException e) {
            return "authenticator base64 invalid";
        } catch (GeneralSecurityException e) {
            return "authenticator decrypt failed: " + e.getMessage();
        } catch (Exception e) {
            return "authenticator parse failed: " + e.getMessage();
        }
    }

    private static byte[] randomDesKey() {
        return DesCbcPkcs5.randomKey();
    }

    private static boolean constantTimeHexEquals(String a, String b) {
        try {
            byte[] ab = InMemoryKdcDirectory.userAesKeyFromPasswordHashHex(a);
            byte[] bb = InMemoryKdcDirectory.userAesKeyFromPasswordHashHex(b);
            return MessageDigest.isEqual(ab, bb);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] errorJson(String code, String message) {
        JsonObject o = new JsonObject();
        o.addProperty("errorCode", code);
        o.addProperty("message", message == null ? "" : message);
        return o.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void logAudit(String event, String userId, String status, String details) {
        System.out.println("[KDC-AUDIT] event=" + event + " user=" + userId + " status=" + status + " " + details);
    }

    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }

    private static void logPayloadPreview(byte msgType, byte[] payload) {
        String text = new String(payload, StandardCharsets.UTF_8);
        int n = Math.min(200, text.length());
        System.out.println("[KDC] req msgType=0x" + Integer.toHexString(msgType & 0xff)
                + " json.len=" + payload.length + " preview=" + text.substring(0, n)
                + (text.length() > n ? "..." : ""));
    }

}
