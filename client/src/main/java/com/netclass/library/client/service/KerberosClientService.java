package com.netclass.library.client.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.client.session.KerberosSession;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ApRequestPayload;
import com.netclass.library.common.dto.ApResponsePayload;
import com.netclass.library.common.dto.ApiJson;
import com.netclass.library.common.dto.AsRequestPayload;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.BusinessResultPayload;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.TgsRequestPayload;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Client AS / TGS / AP flow. Tickets, authenticators and session payloads are encrypted by DES.
 */
public final class KerberosClientService {

    private static final Gson GSON = new Gson();

    private final ClientSettings settings;
    private final TcpExchange tcp;
    private final KerberosSession session = new KerberosSession();
    private final AtomicInteger seq = new AtomicInteger(1);
    private final AtomicInteger authSequence = new AtomicInteger(initialAuthSequence());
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

    public int userLevel() {
        return session.userLevel();
    }

    public void clearSessionState() {
        session.clear();
        bumpAuthSequenceFloor();
    }

    private static int initialAuthSequence() {
        return (int) (System.currentTimeMillis() / 1000);
    }

    private void bumpAuthSequenceFloor() {
        authSequence.updateAndGet(cur -> Math.max(cur, initialAuthSequence()));
    }

    private static JsonObject decryptEncPartToJson(String encPartBase64, byte[] sessionKey)
            throws GeneralSecurityException {
        byte[] plain = SessionCrypto.unsealFromBase64(encPartBase64, sessionKey);
        return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private String buildAuthenticatorBase64(String clientId, byte[] sessionKey, int sequence)
            throws GeneralSecurityException {
        AuthenticatorDto dto = new AuthenticatorDto(
                clientId == null ? "" : clientId,
                System.currentTimeMillis(),
                sequence
        );
        return SessionCrypto.sealToBase64(GSON.toJson(dto).getBytes(StandardCharsets.UTF_8), sessionKey);
    }

    private static String formatError(JsonObject rep) {
        return ApiJson.tryParseError(rep.toString())
                .map(e -> e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message()))
                .orElseGet(() -> rep.has("message") ? rep.get("message").getAsString() : rep.toString());
    }

    public boolean sendAsRequest(String userId, String passwordPlain, boolean internalNetwork)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AS_REQ skipped (client.mock.enabled=true)");
            session.clear();
            session.setLastAsRepJson("{\"mock\":true}");
            return true;
        }
        session.clear();

        String pwdHash = HeaderMac.sha256HexUtf8(passwordPlain);
        AsRequestPayload body = new AsRequestPayload(
                userId,
                pwdHash,
                "TGS_SERVICE",
                System.currentTimeMillis(),
                Long.toHexString(System.nanoTime())
        );
        byte[] payload = body.toJsonBytes();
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
                + " crypto=DES");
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
            byte[] userKey = SessionCrypto.userKeyFromPasswordHashHex(pwdHash);
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), userKey);
            if (!encInner.has("kcTgs")) {
                log.accept("AS encPart 缺少 kcTgs");
                session.clear();
                return false;
            }
            byte[] kt = java.util.Base64.getDecoder().decode(encInner.get("kcTgs").getAsString());
            if (!SessionCrypto.isValidSessionKey(kt)) {
                log.accept("AS encPart kcTgs 长度无效，DES len=" + kt.length);
                session.clear();
                return false;
            }
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            int userLevel = encInner.has("userLevel") ? encInner.get("userLevel").getAsInt() : 1;
            session.setKcTgs(kt);
            session.setUserLevel(userLevel);
            session.setTgtExpireAtMillis(System.currentTimeMillis() + lifetimeSec * 1000L);
            log.accept("AS_REP OK，已解密 encPart，Kc_tgs 已缓存");
            bumpAuthSequenceFloor();
            return true;
        } catch (GeneralSecurityException e) {
            log.accept("AS encPart 解密失败: " + e.getMessage());
            session.clear();
            return false;
        } catch (Exception e) {
            log.accept("AS encPart 解析失败: " + e.getMessage());
            session.clear();
            return false;
        }
    }

    public String describeAsRepFailure() {
        String json = session.lastAsRepJson();
        if (json == null || json.isBlank()) {
            return "无有效 AS 响应（可能是超时、断连或 MAC 校验失败，请查看联调日志）";
        }
        Optional<ErrorPayload> err = ApiJson.tryParseError(json);
        if (err.isPresent()) {
            ErrorPayload e = err.get();
            return e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message());
        }
        if (session.ticketTgt() != null && session.kcTgs() == null) {
            return "AS_REP 含 ticketTgt，但 encPart 解密失败（密码或 DES 密钥不一致）";
        }
        return "AS_REP 缺少 ticketTgt/encPart（请查看联调日志）";
    }

    public boolean sendTgsRequest(boolean internalNetwork) throws IOException {
        if (settings.mockEnabled()) {
            log.accept("TGS_REQ skipped (client.mock.enabled=true)");
            session.setTicketSt("mock");
            session.setKcV(SessionCrypto.randomSessionKey());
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

        TgsRequestPayload body = new TgsRequestPayload("LIBRARY_SERVICE", session.ticketTgt(), authB64);
        byte[] payload = body.toJsonBytes();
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
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), session.kcTgs());
            if (!encInner.has("kcV")) {
                log.accept("TGS encPart 缺少 kcV");
                session.setTicketSt(null);
                session.setKcV(null);
                session.setStExpireAtMillis(0L);
                return false;
            }
            byte[] kv = java.util.Base64.getDecoder().decode(encInner.get("kcV").getAsString());
            if (!SessionCrypto.isValidSessionKey(kv)) {
                log.accept("TGS encPart kcV 长度无效，DES len=" + kv.length);
                session.setTicketSt(null);
                session.setKcV(null);
                session.setStExpireAtMillis(0L);
                return false;
            }
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            session.setTicketSt(rep.get("ticketSt").getAsString());
            session.setKcV(kv);
            session.setStExpireAtMillis(System.currentTimeMillis() + lifetimeSec * 1000L);
            log.accept("TGS_REP OK，已解密 encPart，Kc_v 与 ST 已缓存");
            bumpAuthSequenceFloor();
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

    public ApExchangeResult sendApRequest(String keyword, Integer levelFilter, boolean internalNetwork, int action)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            ApResponsePayload payload = new ApResponsePayload(
                    StatusCodes.SUCCESS,
                    "（mock）未发送 AP_REQ",
                    session.sessionUserId(),
                    session.userLevel(),
                    "INTERNAL",
                    action,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    BusinessResultPayload.empty("mock", "Mock 模式")
            );
            return new ApExchangeResult(true, payload, formatPayloadForUi(payload), StatusCodes.SUCCESS);
        }
        if (session.ticketSt() == null || session.kcV() == null) {
            throw new IOException("无有效 TGS 会话（请先成功获取 ST）");
        }

        ApExchangeResult first = executeApOnce(keyword, levelFilter, internalNetwork, action);
        if (first.success() || first.statusCode() != StatusCodes.ERR_TICKET_EXPIRED || !settings.stAutoRenew()) {
            return first;
        }
        log.accept("ST 已过期(status=202)，尝试自动续期 TGS");
        if (!sendTgsRequest(internalNetwork)) {
            return first;
        }
        log.accept("ST 续期成功，重试 AP_REQ");
        return executeApOnce(keyword, levelFilter, internalNetwork, action);
    }

    public ApExchangeResult sendApRequestWithResource(int resourceId, String resourceHint,
            boolean internalNetwork, int action) throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            ApResponsePayload payload = new ApResponsePayload(
                    StatusCodes.SUCCESS,
                    "（mock）未发送 AP_REQ",
                    session.sessionUserId(),
                    session.userLevel(),
                    "INTERNAL",
                    action,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    BusinessResultPayload.empty("mock", "Mock 模式")
            );
            return new ApExchangeResult(true, payload, formatPayloadForUi(payload), StatusCodes.SUCCESS);
        }
        if (session.ticketSt() == null || session.kcV() == null) {
            throw new IOException("无有效 TGS 会话（请先成功获取 ST）");
        }
        BusinessRequest business = new BusinessRequest(resourceId, action, resourceHint, null);
        ApExchangeResult first = executeApOnce(business, internalNetwork);
        if (first.success() || first.statusCode() != StatusCodes.ERR_TICKET_EXPIRED || !settings.stAutoRenew()) {
            return first;
        }
        log.accept("ST 已过期(status=202)，尝试自动续期 TGS");
        if (!sendTgsRequest(internalNetwork)) {
            return first;
        }
        log.accept("ST 续期成功，重试 AP_REQ");
        return executeApOnce(business, internalNetwork);
    }

    private ApExchangeResult executeApOnce(String keyword, Integer levelFilter, boolean internalNetwork, int action)
            throws IOException {
        String k = keyword == null ? "" : keyword.trim();
        int resourceId = 1001;
        if ("1001".equals(k) || "1002".equals(k) || "2001".equals(k) || "2002".equals(k)
                || "3001".equals(k) || "3002".equals(k)) {
            resourceId = Integer.parseInt(k);
        }
        String hint = (!k.isEmpty()
                && !"1001".equals(k)
                && !"1002".equals(k)
                && !"2001".equals(k)
                && !"2002".equals(k)
                && !"3001".equals(k)
                && !"3002".equals(k)) ? k : null;
        int actionCode = action > 0 ? action : 1;
        return executeApOnce(new BusinessRequest(resourceId, actionCode, hint, levelFilter), internalNetwork);
    }

    private ApExchangeResult executeApOnce(BusinessRequest business, boolean internalNetwork) throws IOException {
        int s = seq.getAndIncrement();
        log.accept("AP_REQ -> Library " + settings.libraryHost() + ":" + settings.libraryPort() + " seq=" + s
                + " business=" + business);

        int retryMax = settings.retryMax();
        List<Long> delays = settings.retryDelaysMs();
        IOException last = null;
        for (int attempt = 0; attempt <= retryMax; attempt++) {
            try {
                byte[] frame = buildApRequestFrame(business, internalNetwork, s);
                byte[] raw = tcp.sendOnce(settings.libraryHost(), settings.libraryPort(), frame, s);
                byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
                String json = new String(jsonBytes, StandardCharsets.UTF_8);
                log.accept("AP_REP raw JSON length=" + json.length());
                return parseApRep(json);
            } catch (IOException e) {
                last = e;
                if (attempt < retryMax) {
                    long sleepMs = delays.get(Math.min(attempt, delays.size() - 1));
                    log.accept("AP_REQ 网络重试 " + (attempt + 1) + "/" + retryMax + "（新 Authenticator 序号）");
                    try {
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("AP 重试被中断 seq=" + s, ie);
                    }
                }
            }
        }
        if (last != null) {
            throw last;
        }
        throw new IOException("AP 未发送 seq=" + s);
    }

    private byte[] buildApRequestFrame(BusinessRequest business, boolean internalNetwork, int wireSeq)
            throws IOException {
        int authSeq = authSequence.getAndIncrement();
        try {
            String authEncB64 = buildAuthenticatorBase64(session.sessionUserId(), session.kcV(), authSeq);
            String businessEncB64 = SessionCrypto.sealToBase64(
                    GSON.toJson(business).getBytes(StandardCharsets.UTF_8), session.kcV());
            session.setWireApAuthenticatorB64(authEncB64);
            session.setWireApBusinessPayloadB64(businessEncB64);
            ApRequestPayload body = new ApRequestPayload(session.ticketSt(), authEncB64, businessEncB64);
            byte[] payload = body.toJsonBytes();
            return PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + payload.length,
                    ProtocolConstants.MSG_AP_REQ,
                    PacketCodec.flags(!internalNetwork),
                    PacketCodec.algoDefault(),
                    wireSeq,
                    payload,
                    settings.protocolKey()
            );
        } catch (GeneralSecurityException e) {
            throw new IOException("AP 加密失败", e);
        }
    }

    private ApExchangeResult parseApRep(String json) {
        if (json == null || json.isBlank()) {
            return new ApExchangeResult(false, null, "空 AP 响应", StatusCodes.ERR_BAD_REQUEST);
        }
        Optional<ErrorPayload> topErr = ApiJson.tryParseError(json);
        if (topErr.isPresent() && !json.contains("encResponse")) {
            ErrorPayload e = topErr.get();
            String text = e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message());
            return new ApExchangeResult(false, null, text, e.status());
        }

        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("errorCode")) {
                return new ApExchangeResult(false, null, formatError(root), StatusCodes.ERR_BAD_REQUEST);
            }

            String payloadJson;
            if (root.has("encResponse") && !root.get("encResponse").isJsonNull() && session.kcV() != null) {
                session.setWireApRepEncResponseB64(root.get("encResponse").getAsString());
                byte[] inner = SessionCrypto.unsealFromBase64(root.get("encResponse").getAsString(), session.kcV());
                payloadJson = new String(inner, StandardCharsets.UTF_8);
            } else if (root.has("plainResponse") && !root.get("plainResponse").isJsonNull()) {
                payloadJson = root.get("plainResponse").getAsString();
            } else {
                payloadJson = json;
            }

            ApResponsePayload payload = ApResponsePayload.fromJson(payloadJson);
            if (payload == null) {
                return new ApExchangeResult(false, null, payloadJson, StatusCodes.ERR_BAD_REQUEST);
            }
            boolean ok = payload.status() == StatusCodes.SUCCESS;
            return new ApExchangeResult(ok, payload, formatPayloadForUi(payload), payload.status());
        } catch (Exception e) {
            return new ApExchangeResult(false, null, "解析 AP_REP: " + e.getMessage(), StatusCodes.ERR_BAD_REQUEST);
        }
    }

    public static String formatPayloadForUi(ApResponsePayload payload) {
        if (payload == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendLine(sb, payload.message());
        if (payload.resourceName() != null) {
            appendLine(sb, "资源: " + payload.resourceName() + " (L" + payload.requiredLevel() + ")");
        }
        if (payload.data() != null && !payload.data().isBlank()) {
            appendLine(sb, payload.data());
        }
        if (payload.downloadBase64() != null && !payload.downloadBase64().isBlank()) {
            appendLine(sb, "[downloadBase64 长度=" + payload.downloadBase64().length() + " 字符]");
        }
        BusinessResultPayload result = payload.businessResult();
        if (result != null) {
            if (result.title() != null && !result.title().isBlank()) {
                appendLine(sb, result.title());
            }
            if (result.attributes() != null) {
                for (Map.Entry<String, String> entry : result.attributes().entrySet()) {
                    appendLine(sb, entry.getKey() + ": " + entry.getValue());
                }
            }
            if (result.lines() != null) {
                for (String line : result.lines()) {
                    appendLine(sb, line);
                }
            }
        }
        if (payload.businessData() != null && !payload.businessData().isBlank()) {
            appendLine(sb, payload.businessData().replace("\\n", "\n"));
        }
        return sb.length() > 0 ? sb.toString() : payload.toJson();
    }

    private static void appendLine(StringBuilder sb, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(text);
    }

    public String formatCipherTextSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("crypto.algorithm=DES").append('\n');
        appendWire(sb, "AS encPart", session.wireAsEncPartB64());
        appendWire(sb, "TGS authenticator", session.wireTgsAuthenticatorB64());
        appendWire(sb, "TGS encPart", session.wireTgsEncPartB64());
        appendWire(sb, "AP authenticator", session.wireApAuthenticatorB64());
        appendWire(sb, "AP businessPayload", session.wireApBusinessPayloadB64());
        appendWire(sb, "AP_REP encResponse", session.wireApRepEncResponseB64());
        if (sb.length() == "crypto.algorithm=DES\n".length()) {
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
                sb.append("...(").append(b64.length()).append(" chars)");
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
                return formatPayloadForUi(ApResponsePayload.fromJson(o.get("plainResponse").getAsString()));
            }
        } catch (Exception ignored) {
            return json;
        }
        return json;
    }

    public record ApExchangeResult(
            boolean success,
            ApResponsePayload payload,
            String displayText,
            int statusCode
    ) {
    }
}
