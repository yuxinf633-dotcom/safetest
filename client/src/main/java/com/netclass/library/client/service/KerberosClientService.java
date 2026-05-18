package com.netclass.library.client.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.client.session.KerberosSession;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.CryptoMode;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ApiJson;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Client AS / TGS / AP：会话密钥与票据加解密经 {@link SessionCrypto}（DES 或 AES）。
 */
public final class KerberosClientService {

    private static final Gson GSON = new Gson();

    private final ClientSettings settings;
    private final TcpExchange tcp;
    private final KerberosSession session = new KerberosSession();
    private final AtomicInteger seq = new AtomicInteger(1);
    private final AtomicInteger authSequence = new AtomicInteger(1);
    private final Consumer<String> log;

    public KerberosClientService(ClientSettings settings, Consumer<String> log) {
        this.settings = settings;
        this.tcp = new TcpExchange(settings);
        this.log = log != null ? log : s -> {
        };
    }

    public ClientSettings settings() {
        return settings;
    }

    public long tgtExpireAtMillis() {
        return session.tgtExpireAtMillis();
    }

    public long stExpireAtMillis() {
        return session.stExpireAtMillis();
    }

    private CryptoMode mode() {
        return settings.cryptoMode();
    }

    private void resetSession() {
        session.clear();
    }

    /** 登出或重新登录前清空票据与会话密钥。 */
    public void clearSessionState() {
        resetSession();
    }

    private static JsonObject decryptEncPartToJson(String encPartBase64, byte[] sessionKey, CryptoMode mode)
            throws GeneralSecurityException {
        byte[] plain = SessionCrypto.unsealFromBase64(encPartBase64, sessionKey, mode);
        return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private String buildAuthenticatorBase64(String clientId, byte[] sessionKey, int sequence)
            throws GeneralSecurityException {
        AuthenticatorDto dto = new AuthenticatorDto(
                clientId == null ? "" : clientId,
                System.currentTimeMillis(),
                sequence
        );
        byte[] plain = GSON.toJson(dto).getBytes(StandardCharsets.UTF_8);
        return SessionCrypto.sealToBase64(plain, sessionKey, mode());
    }

    private static String formatError(JsonObject rep) {
        return ApiJson.tryParseError(rep.toString())
                .map(e -> e.errorCode() + (e.message().isEmpty() ? "" : " — " + e.message()))
                .orElseGet(() -> rep.has("message") ? rep.get("message").getAsString() : rep.toString());
    }

    public boolean sendAsRequest(String userId, String passwordPlain, boolean internalNetwork)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AS_REQ skipped (client.mock.enabled=true)");
            resetSession();
            session.setLastAsRepJson("{\"mock\":true}");
            return true;
        }
        resetSession();

        String pwdHash = HeaderMac.sha256HexUtf8(passwordPlain);
        JsonObject body = new JsonObject();
        body.addProperty("userId", userId);
        body.addProperty("passwordHash", pwdHash);
        body.addProperty("targetService", "TGS_SERVICE");
        body.addProperty("clientTimestamp", System.currentTimeMillis());
        body.addProperty("nonce", Long.toHexString(System.nanoTime()));

        byte[] payload = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        int s = seq.getAndIncrement();
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_AS_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                s,
                payload,
                settings.protocolKey()
        );

        log.accept("AS_REQ -> KDC " + settings.kdcHost() + ":" + settings.kdcPort() + " seq=" + s
                + " crypto=" + mode());
        byte[] raw = tcp.sendAndReceive(settings.kdcHost(), settings.kdcPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonObject rep = JsonParser.parseString(json).getAsJsonObject();
        session.setLastAsRepJson(json);

        if (!rep.has("ticketTgt") || !rep.has("encPart")) {
            log.accept("KDC 拒绝 AS: " + formatError(rep));
            return false;
        }

        session.setTicketTgt(rep.get("ticketTgt").getAsString());
        session.setWireAsEncPartB64(rep.get("encPart").getAsString());
        session.setSessionUserId(userId);

        try {
            byte[] userKey = SessionCrypto.userKeyFromPasswordHashHex(pwdHash, mode());
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), userKey, mode());
            if (!encInner.has("kcTgs")) {
                log.accept("AS encPart 缺少 kcTgs");
                resetSession();
                return false;
            }
            byte[] kt = java.util.Base64.getDecoder().decode(encInner.get("kcTgs").getAsString());
            if (!SessionCrypto.isValidSessionKey(kt, mode())) {
                log.accept("AS encPart kcTgs 长度无效，mode=" + mode() + " len=" + kt.length);
                resetSession();
                return false;
            }
            session.setKcTgs(kt);
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            session.setTgtExpireAtMillis(System.currentTimeMillis() + lifetimeSec * 1000L);
            log.accept("AS_REP OK，已解密 encPart，Kc_tgs 已缓存");
            return true;
        } catch (GeneralSecurityException e) {
            log.accept("AS encPart 解密失败: " + e.getMessage());
            resetSession();
            return false;
        } catch (Exception e) {
            log.accept("AS encPart 解析失败: " + e.getMessage());
            resetSession();
            return false;
        }
    }

    public String describeAsRepFailure() {
        String json = session.lastAsRepJson();
        if (json == null || json.isBlank()) {
            return "无有效 AS 响应（超时/断连/MAC 失败，见联调日志）";
        }
        Optional<ErrorPayload> err = ApiJson.tryParseError(json);
        if (err.isPresent()) {
            ErrorPayload e = err.get();
            return e.errorCode() + (e.message().isEmpty() ? "" : " — " + e.message());
        }
        if (session.ticketTgt() != null && session.kcTgs() == null) {
            return "AS_REP 含 ticketTgt 但 encPart 解密失败（密钥或算法与 KDC 不一致？）";
        }
        return "AS_REP 缺少 ticketTgt/encPart（见联调日志）";
    }

    public boolean sendTgsRequest(boolean internalNetwork) throws IOException {
        if (settings.mockEnabled()) {
            log.accept("TGS_REQ skipped (client.mock.enabled=true)");
            session.setTicketSt("mock");
            session.setKcV(SessionCrypto.randomSessionKey(mode()));
            session.setStExpireAtMillis(System.currentTimeMillis() + 30L * 60_000L);
            return true;
        }
        if (session.ticketTgt() == null || session.kcTgs() == null) {
            log.accept("TGS_REQ aborted: 无有效 AS 会话");
            return false;
        }

        final int authSeq = authSequence.getAndIncrement();
        final String authB64;
        try {
            authB64 = buildAuthenticatorBase64(session.sessionUserId(), session.kcTgs(), authSeq);
        } catch (GeneralSecurityException e) {
            log.accept("TGS Authenticator 加密失败: " + e.getMessage());
            return false;
        }
        session.setWireTgsAuthenticatorB64(authB64);

        JsonObject body = new JsonObject();
        body.addProperty("targetService", "LIBRARY_SERVICE");
        body.addProperty("ticketTgt", session.ticketTgt());
        body.addProperty("authenticator", authB64);

        byte[] payload = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        int s = seq.getAndIncrement();
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_TGS_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                s,
                payload,
                settings.protocolKey()
        );

        log.accept("TGS_REQ -> KDC seq=" + s);
        byte[] raw = tcp.sendAndReceive(settings.kdcHost(), settings.kdcPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonObject rep = JsonParser.parseString(json).getAsJsonObject();

        if (!rep.has("ticketSt") || !rep.has("encPart")) {
            session.setTicketSt(null);
            session.setKcV(null);
            session.setStExpireAtMillis(0L);
            log.accept("KDC 拒绝 TGS: " + formatError(rep));
            return false;
        }

        session.setWireTgsEncPartB64(rep.get("encPart").getAsString());

        try {
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), session.kcTgs(), mode());
            if (!encInner.has("kcV")) {
                log.accept("TGS encPart 缺少 kcV");
                session.setTicketSt(null);
                session.setKcV(null);
                session.setStExpireAtMillis(0L);
                return false;
            }
            byte[] kv = java.util.Base64.getDecoder().decode(encInner.get("kcV").getAsString());
            if (!SessionCrypto.isValidSessionKey(kv, mode())) {
                log.accept("TGS encPart kcV 长度无效，mode=" + mode() + " len=" + kv.length);
                session.setTicketSt(null);
                session.setKcV(null);
                session.setStExpireAtMillis(0L);
                return false;
            }
            session.setTicketSt(rep.get("ticketSt").getAsString());
            session.setKcV(kv);
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            session.setStExpireAtMillis(System.currentTimeMillis() + lifetimeSec * 1000L);
            log.accept("TGS_REP OK，已解密 encPart，Kc_v 与 ST 已缓存");
            return true;
        } catch (GeneralSecurityException e) {
            log.accept("TGS encPart 解密失败: " + e.getMessage());
            session.setTicketSt(null);
            session.setKcV(null);
            session.setStExpireAtMillis(0L);
            return false;
        } catch (Exception e) {
            log.accept("TGS encPart 解析失败: " + e.getMessage());
            session.setTicketSt(null);
            session.setKcV(null);
            session.setStExpireAtMillis(0L);
            return false;
        }
    }

    /**
     * AP：{@code authenticator}、{@code businessPayload} 经 SessionCrypto 密封，会话密钥为 Kc_v。
     */
    public ApExchangeResult sendApRequest(String keyword, Integer levelFilter, boolean internalNetwork, int action)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            return new ApExchangeResult(true, "（mock）未发送 AP_REQ", StatusCodes.SUCCESS);
        }
        if (session.ticketSt() == null || session.kcV() == null) {
            throw new IOException("无有效 TGS 会话（请先成功获取 ST）");
        }

        ApExchangeResult first = executeApOnce(keyword, levelFilter, internalNetwork, action);
        if (first.success() || first.statusCode() != StatusCodes.ERR_TICKET_EXPIRED || !settings.stAutoRenew()) {
            return first;
        }
        log.accept("ST 已过期 (status=202)，尝试自动续期 TGS…");
        if (!sendTgsRequest(internalNetwork)) {
            return first;
        }
        log.accept("ST 续期成功，重试 AP_REQ");
        return executeApOnce(keyword, levelFilter, internalNetwork, action);
    }

    private ApExchangeResult executeApOnce(String keyword, Integer levelFilter, boolean internalNetwork, int action)
            throws IOException {
        String k = keyword == null ? "" : keyword.trim();
        int resourceId = 1001;
        if ("1001".equals(k) || "2001".equals(k) || "3001".equals(k)) {
            resourceId = Integer.parseInt(k);
        }
        String hint = (!k.isEmpty() && !"1001".equals(k) && !"2001".equals(k) && !"3001".equals(k)) ? k : null;
        int actionCode = action > 0 ? action : 1;
        BusinessRequest business = new BusinessRequest(resourceId, actionCode, hint, levelFilter);

        final int authSeq = authSequence.getAndIncrement();
        final String authEncB64;
        final String businessEncB64;
        try {
            authEncB64 = buildAuthenticatorBase64(session.sessionUserId(), session.kcV(), authSeq);
            byte[] bizPlain = GSON.toJson(business).getBytes(StandardCharsets.UTF_8);
            businessEncB64 = SessionCrypto.sealToBase64(bizPlain, session.kcV(), mode());
        } catch (GeneralSecurityException e) {
            throw new IOException("AP 加密失败", e);
        }
        session.setWireApAuthenticatorB64(authEncB64);
        session.setWireApBusinessPayloadB64(businessEncB64);

        JsonObject body = new JsonObject();
        body.addProperty("ticketSt", session.ticketSt());
        body.addProperty("authenticator", authEncB64);
        body.addProperty("businessPayload", businessEncB64);

        byte[] payload = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        int s = seq.getAndIncrement();
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_AP_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                s,
                payload,
                settings.protocolKey()
        );

        log.accept("AP_REQ -> Library " + settings.libraryHost() + ":" + settings.libraryPort() + " seq=" + s
                + " business=" + business);
        byte[] raw = tcp.sendAndReceive(settings.libraryHost(), settings.libraryPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        log.accept("AP_REP raw JSON length=" + json.length());
        if (json.contains("encResponse")) {
            try {
                JsonObject root = JsonParser.parseString(json).getAsJsonObject();
                if (root.has("encResponse") && !root.get("encResponse").isJsonNull()) {
                    session.setWireApRepEncResponseB64(root.get("encResponse").getAsString());
                }
            } catch (Exception ignored) {
            }
        }
        return parseApRep(json);
    }

    private ApExchangeResult parseApRep(String json) {
        if (json == null || json.isBlank()) {
            return new ApExchangeResult(false, "空 AP 响应", StatusCodes.ERR_BAD_REQUEST);
        }
        Optional<ErrorPayload> topErr = ApiJson.tryParseError(json);
        if (topErr.isPresent() && !json.contains("encResponse")) {
            ErrorPayload e = topErr.get();
            return new ApExchangeResult(false, e.errorCode() + (e.message().isEmpty() ? "" : " — " + e.message()),
                    e.status());
        }

        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("errorCode")) {
                return new ApExchangeResult(false, formatError(root), StatusCodes.ERR_BAD_REQUEST);
            }

            JsonObject statusObj = root;
            if (root.has("encResponse") && !root.get("encResponse").isJsonNull() && session.kcV() != null) {
                byte[] inner = SessionCrypto.unsealFromBase64(
                        root.get("encResponse").getAsString(), session.kcV(), mode());
                statusObj = JsonParser.parseString(new String(inner, StandardCharsets.UTF_8)).getAsJsonObject();
            }

            if (statusObj.has("status")) {
                int st = statusObj.get("status").getAsInt();
                String text = formatPayloadForUi(statusObj);
                if (st == StatusCodes.SUCCESS) {
                    return new ApExchangeResult(true, text, st);
                }
                String msg = statusObj.has("message") ? statusObj.get("message").getAsString() : ("status=" + st);
                return new ApExchangeResult(false, msg + (text.isBlank() ? "" : "\n" + text), st);
            }

            return new ApExchangeResult(true, formatApRepForUi(json), StatusCodes.SUCCESS);
        } catch (Exception e) {
            return new ApExchangeResult(false, "解析 AP_REP: " + e.getMessage(), StatusCodes.ERR_BAD_REQUEST);
        }
    }

    private static String formatPayloadForUi(JsonObject o) {
        StringBuilder sb = new StringBuilder();
        if (o.has("message")) {
            sb.append(o.get("message").getAsString());
        }
        if (o.has("resourceName")) {
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append("资源: ").append(o.get("resourceName").getAsString());
        }
        if (o.has("data") && !o.get("data").isJsonNull()) {
            sb.append("\ndata: ").append(o.get("data").getAsString());
        }
        if (o.has("downloadBase64") && !o.get("downloadBase64").isJsonNull()) {
            String b64 = o.get("downloadBase64").getAsString();
            sb.append("\n[downloadBase64 长度=").append(b64.length()).append(" 字符]");
        }
        if (o.has("businessData") && !o.get("businessData").isJsonNull()) {
            String biz = o.get("businessData").getAsString();
            if (!biz.isEmpty()) {
                sb.append("\n").append(biz.replace("\\n", "\n"));
            }
        }
        return sb.length() > 0 ? sb.toString() : o.toString();
    }

    public String formatCipherTextSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("crypto.mode=").append(mode()).append('\n');
        appendWire(sb, "AS encPart", session.wireAsEncPartB64());
        appendWire(sb, "TGS authenticator", session.wireTgsAuthenticatorB64());
        appendWire(sb, "TGS encPart", session.wireTgsEncPartB64());
        appendWire(sb, "AP authenticator", session.wireApAuthenticatorB64());
        appendWire(sb, "AP businessPayload", session.wireApBusinessPayloadB64());
        appendWire(sb, "AP_REP encResponse", session.wireApRepEncResponseB64());
        if (sb.length() == mode().name().length() + 14) {
            sb.append("（尚无密文，请先完成 AS/TGS/AP）");
        }
        return sb.toString();
    }

    private static void appendWire(StringBuilder sb, String label, String b64) {
        sb.append('\n').append(label).append(": ");
        if (b64 == null || b64.isEmpty()) {
            sb.append('-');
        } else {
            int show = Math.min(48, b64.length());
            sb.append(b64, 0, show);
            if (b64.length() > show) {
                sb.append("…(").append(b64.length()).append(" chars)");
            }
        }
    }

    public static String formatApRepForUi(String json) {
        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.has("plainResponse") && !o.get("plainResponse").isJsonNull()) {
                return o.get("plainResponse").getAsString();
            }
            if (o.has("status")) {
                int st = o.get("status").getAsInt();
                String msg = o.has("message") ? o.get("message").getAsString() : "";
                return (st == StatusCodes.SUCCESS ? "" : ("[" + st + "] ")) + msg;
            }
        } catch (Exception ignored) {
            return json;
        }
        return json;
    }

    public record ApExchangeResult(boolean success, String displayText, int statusCode) {
    }
}
