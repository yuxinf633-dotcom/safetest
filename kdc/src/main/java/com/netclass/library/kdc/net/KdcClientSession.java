package com.netclass.library.kdc.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.crypto.Aes256CbcPkcs5;
import com.netclass.library.kdc.directory.InMemoryKdcDirectory;
import com.netclass.library.kdc.directory.KdcUserRecord;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * AS / TGS implementation for group联调（刘紫妍）：
 * <ul>
 *   <li>校验 {@link com.netclass.library.client.service.KerberosClientService} 发来的 JSON 字段</li>
 *   <li>内存用户库 {@link InMemoryKdcDirectory}，口令为设计文档种子（123456 的 SHA-256 hex）</li>
 *   <li>TGT：AES-256-CBC（TGS 主密钥）；encPart：AES-256-CBC（用户 passwordHash 解码为 32 字节）</li>
 *   <li>ST：AES-256-CBC（图书馆服务主密钥，与 {@code kdc.library.master.key.hex} 一致）</li>
 * </ul>
 * 保留长度前缀帧、{@link PacketCodec#verifyAndExtractPayload} / {@link PacketCodec#buildFrame} 与响应 msgType（AS_REP=0x02，TGS_REP=0x04）。
 */
public final class KdcClientSession implements Runnable {

    private static final SecureRandom RNG = new SecureRandom();
    private static final String TGS_NAME = "TGS_SERVICE";
    private static final String LIBRARY_SERVICE = "LIBRARY_SERVICE";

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

            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + responsePayload.length,
                    responseMsgType,
                    PacketCodec.flags(extNet),
                    PacketCodec.algoDefault(),
                    seq,
                    responsePayload,
                    settings.protocolKey()
            );
            writeAll(s.getOutputStream(), outFrame);
            System.out.println("[KDC] handled msgType=0x" + Integer.toHexString(msgType & 0xff)
                    + " -> 0x" + Integer.toHexString(responseMsgType & 0xff) + " seq=" + seq);
        } catch (SecurityException e) {
            System.err.println("[KDC] MAC/reject: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("[KDC] session error: " + e.getMessage());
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
            byte[] kcTgs = random32();
            long issuedAt = System.currentTimeMillis();
            long lifetimeSec = InMemoryKdcDirectory.DEFAULT_LIFETIME_SEC;

            JsonObject tgtInner = new JsonObject();
            tgtInner.addProperty("clientId", user.userId());
            tgtInner.addProperty("tgsId", TGS_NAME);
            tgtInner.addProperty("issuedAt", issuedAt);
            tgtInner.addProperty("kcTgs", Base64.getEncoder().encodeToString(kcTgs));
            tgtInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] tgtCipher = Aes256CbcPkcs5.encrypt(
                    tgtInner.toString().getBytes(StandardCharsets.UTF_8),
                    settings.tgsMasterKey()
            );

            JsonObject encInner = new JsonObject();
            encInner.addProperty("kcTgs", Base64.getEncoder().encodeToString(kcTgs));
            encInner.addProperty("nonce", nonce);
            encInner.addProperty("tgsName", TGS_NAME);

            byte[] userKey = InMemoryKdcDirectory.userAesKeyFromPasswordHashHex(passwordHash);
            byte[] encPartCipher = Aes256CbcPkcs5.encrypt(
                    encInner.toString().getBytes(StandardCharsets.UTF_8),
                    userKey
            );

            JsonObject rep = new JsonObject();
            rep.addProperty("ticketTgt", Base64.getEncoder().encodeToString(tgtCipher));
            rep.addProperty("encPart", Base64.getEncoder().encodeToString(encPartCipher));

            logAudit("AS_AUTH", user.userId(), "OK", "TGT issued");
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
            tgtPlain = Aes256CbcPkcs5.decrypt(tgtBytes, settings.tgsMasterKey());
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
        if (kcTgs.length != 32) {
            return new TgsOutcome(errorJson("ERR_TGT_INVALID", "kcTgs length"), ProtocolConstants.MSG_ERR);
        }

        var userOpt = InMemoryKdcDirectory.findUser(clientId);
        if (userOpt.isEmpty()) {
            return new TgsOutcome(errorJson("ERR_USER_NOT_FOUND", clientId), ProtocolConstants.MSG_ERR);
        }
        KdcUserRecord user = userOpt.get();

        try {
            byte[] kcV = random32();
            long stIssued = System.currentTimeMillis();

            JsonObject stInner = new JsonObject();
            stInner.addProperty("clientId", user.userId());
            stInner.addProperty("serviceId", LIBRARY_SERVICE);
            stInner.addProperty("userLevel", user.userLevel());
            stInner.addProperty("issuedAt", stIssued);
            stInner.addProperty("kcV", Base64.getEncoder().encodeToString(kcV));
            stInner.addProperty("lifetimeSec", lifetimeSec);

            byte[] stCipher = Aes256CbcPkcs5.encrypt(
                    stInner.toString().getBytes(StandardCharsets.UTF_8),
                    settings.libraryMasterKey()
            );

            JsonObject encInner = new JsonObject();
            encInner.addProperty("kcV", Base64.getEncoder().encodeToString(kcV));
            encInner.addProperty("serviceName", LIBRARY_SERVICE);

            byte[] encPartCipher = Aes256CbcPkcs5.encrypt(
                    encInner.toString().getBytes(StandardCharsets.UTF_8),
                    kcTgs
            );

            JsonObject rep = new JsonObject();
            rep.addProperty("ticketSt", Base64.getEncoder().encodeToString(stCipher));
            rep.addProperty("encPart", Base64.getEncoder().encodeToString(encPartCipher));

            logAudit("TGS_ISSUE", user.userId(), "OK", "ST for " + LIBRARY_SERVICE);
            return new TgsOutcome(rep.toString().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_TGS_REP);
        } catch (Exception e) {
            System.err.println("[KDC] TGS internal error: " + e.getMessage());
            return new TgsOutcome(errorJson("ERR_TGS_INTERNAL", e.getMessage()), ProtocolConstants.MSG_ERR);
        }
    }

    private static byte[] random32() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return b;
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

    private static void writeAll(OutputStream out, byte[] data) throws java.io.IOException {
        out.write(data);
        out.flush();
    }
}
