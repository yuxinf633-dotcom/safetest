package com.netclass.library.client.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Client AS / TGS / AP：与 KDC 一致使用 {@link DesCbcPkcs5}；解密 AS/TGS 的 {@code encPart}；
 * TGS/AP 使用真实 Authenticator；业务载荷不含 {@code userLevel}（权限仅来自 ST，由服务端解密）。
 */
public final class KerberosClientService {

    private static final Gson GSON = new Gson();

    private final ClientSettings settings;
    private final TcpExchange tcp;
    private final AtomicInteger seq = new AtomicInteger(1);
    private final AtomicInteger authSequence = new AtomicInteger(1);
    private final Consumer<String> log;

    /** 原始 AS_REP JSON，供 {@link #describeAsRepFailure()}。 */
    private volatile String lastAsRepJson;

    private volatile String sessionUserId;
    private volatile String ticketTgt;
    private volatile byte[] kcTgs;
    private volatile String ticketSt;
    private volatile byte[] kcV;
    private volatile long tgtExpireAtMillis;
    private volatile long stExpireAtMillis;

    public KerberosClientService(ClientSettings settings, Consumer<String> log) {
        this.settings = settings;
        this.tcp = new TcpExchange(settings);
        this.log = log != null ? log : s -> {
        };
    }

    public ClientSettings settings() {
        return settings;
    }

    /** 票据池展示：0 表示未知。 */
    public long tgtExpireAtMillis() {
        return tgtExpireAtMillis;
    }

    public long stExpireAtMillis() {
        return stExpireAtMillis;
    }

    private void resetSession() {
        lastAsRepJson = null;
        sessionUserId = null;
        ticketTgt = null;
        kcTgs = null;
        ticketSt = null;
        kcV = null;
        tgtExpireAtMillis = 0L;
        stExpireAtMillis = 0L;
    }

    /**
     * 与 KDC 内存目录一致：passwordHash（64 位十六进制 SHA-256）解码后取前 8 字节为 DES 用户密钥。
     */
    private static byte[] deriveUserDesKeyFromPasswordHashHex(String passwordHashHex) {
        String compact = passwordHashHex.replaceAll("\\s+", "").toLowerCase();
        if (compact.length() != 64) {
            throw new IllegalArgumentException("passwordHash must be 64 hex chars");
        }
        byte[] full = HexFormat.of().parseHex(compact);
        return Arrays.copyOf(full, DesCbcPkcs5.KEY_LENGTH_BYTES);
    }

    private static JsonObject decryptEncPartToJson(String encPartBase64, byte[] key8) throws GeneralSecurityException {
        byte[] wire = Base64.getDecoder().decode(encPartBase64);
        byte[] plain = DesCbcPkcs5.decrypt(wire, key8);
        return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private String buildAuthenticatorBase64(String clientId, byte[] sessionKey, int sequence) throws GeneralSecurityException {
        AuthenticatorDto dto = new AuthenticatorDto(
                clientId == null ? "" : clientId,
                System.currentTimeMillis(),
                sequence
        );
        byte[] plain = GSON.toJson(dto).getBytes(StandardCharsets.UTF_8);
        byte[] cipher = DesCbcPkcs5.encrypt(plain, sessionKey);
        return Base64.getEncoder().encodeToString(cipher);
    }

    public boolean sendAsRequest(String userId, String passwordPlain, boolean internalNetwork)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AS_REQ skipped (client.mock.enabled=true)");
            resetSession();
            lastAsRepJson = "{\"mock\":true}";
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

        log.accept("AS_REQ -> KDC " + settings.kdcHost() + ":" + settings.kdcPort() + " seq=" + s);
        byte[] raw = tcp.sendAndReceive(settings.kdcHost(), settings.kdcPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonObject rep = JsonParser.parseString(json).getAsJsonObject();
        lastAsRepJson = json;

        if (!rep.has("ticketTgt") || !rep.has("encPart")) {
            if (rep.has("errorCode")) {
                log.accept("KDC 拒绝 AS: " + rep.get("errorCode").getAsString()
                        + (rep.has("message") ? " — " + rep.get("message").getAsString() : ""));
            } else {
                log.accept("AS_REP 非预期 JSON: " + json);
            }
            return false;
        }

        ticketTgt = rep.get("ticketTgt").getAsString();
        sessionUserId = userId;

        try {
            byte[] userKey = deriveUserDesKeyFromPasswordHashHex(pwdHash);
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), userKey);
            if (!encInner.has("kcTgs")) {
                log.accept("AS encPart 缺少 kcTgs");
                resetSession();
                return false;
            }
            byte[] kt = Base64.getDecoder().decode(encInner.get("kcTgs").getAsString());
            if (kt.length != DesCbcPkcs5.KEY_LENGTH_BYTES) {
                log.accept("AS encPart kcTgs 长度应为 8 字节，实际=" + kt.length);
                resetSession();
                return false;
            }
            kcTgs = kt;
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            tgtExpireAtMillis = System.currentTimeMillis() + lifetimeSec * 1000L;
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
        String json = lastAsRepJson;
        if (json == null || json.isBlank()) {
            return "无有效 AS 响应（超时/断连/MAC 失败，见联调日志）";
        }
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.has("errorCode")) {
                String code = o.get("errorCode").getAsString();
                String msg = o.has("message") ? o.get("message").getAsString() : "";
                return code + (msg.isEmpty() ? "" : " — " + msg);
            }
        } catch (Exception ignored) {
            return "AS 响应无法解析（见联调日志）";
        }
        if (ticketTgt != null && kcTgs == null) {
            return "AS_REP 含 ticketTgt 但 encPart 解密失败（密钥或算法与 KDC 不一致？）";
        }
        return "AS_REP 缺少 ticketTgt/encPart（见联调日志）";
    }

    public boolean sendTgsRequest(boolean internalNetwork) throws IOException {
        if (settings.mockEnabled()) {
            log.accept("TGS_REQ skipped (client.mock.enabled=true)");
            ticketSt = "mock";
            kcV = DesCbcPkcs5.randomKey();
            stExpireAtMillis = System.currentTimeMillis() + 30L * 60_000L;
            return true;
        }
        if (ticketTgt == null || kcTgs == null) {
            log.accept("TGS_REQ aborted: 无有效 AS 会话");
            return false;
        }

        final int authSeq = authSequence.getAndIncrement();
        final String authB64;
        try {
            authB64 = buildAuthenticatorBase64(sessionUserId, kcTgs, authSeq);
        } catch (GeneralSecurityException e) {
            log.accept("TGS Authenticator 加密失败: " + e.getMessage());
            return false;
        }

        JsonObject body = new JsonObject();
        body.addProperty("targetService", "LIBRARY_SERVICE");
        body.addProperty("ticketTgt", ticketTgt);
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
            ticketSt = null;
            kcV = null;
            stExpireAtMillis = 0L;
            if (rep.has("errorCode")) {
                log.accept("KDC 拒绝 TGS: " + rep.get("errorCode").getAsString()
                        + (rep.has("message") ? " — " + rep.get("message").getAsString() : ""));
            } else {
                log.accept("TGS_REP 非预期 JSON: " + json);
            }
            return false;
        }

        try {
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), kcTgs);
            if (!encInner.has("kcV")) {
                log.accept("TGS encPart 缺少 kcV");
                ticketSt = null;
                kcV = null;
                stExpireAtMillis = 0L;
                return false;
            }
            byte[] kv = Base64.getDecoder().decode(encInner.get("kcV").getAsString());
            if (kv.length != DesCbcPkcs5.KEY_LENGTH_BYTES) {
                log.accept("TGS encPart kcV 长度应为 8 字节，实际=" + kv.length);
                ticketSt = null;
                kcV = null;
                stExpireAtMillis = 0L;
                return false;
            }
            ticketSt = rep.get("ticketSt").getAsString();
            kcV = kv;
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            stExpireAtMillis = System.currentTimeMillis() + lifetimeSec * 1000L;
            log.accept("TGS_REP OK，已解密 encPart，Kc_v 与 ST 已缓存");
            return true;
        } catch (GeneralSecurityException e) {
            log.accept("TGS encPart 解密失败: " + e.getMessage());
            ticketSt = null;
            kcV = null;
            stExpireAtMillis = 0L;
            return false;
        } catch (Exception e) {
            log.accept("TGS encPart 解析失败: " + e.getMessage());
            ticketSt = null;
            kcV = null;
            stExpireAtMillis = 0L;
            return false;
        }
    }

    /**
     * AP：{@code authenticator}、{@code businessPayload} 均为 Base64(DES-CBC(UTF-8 JSON)))，会话密钥为 Kc_v。
     * 业务 JSON 仅含 {@code resourceId}、{@code action}、可选 {@code resourceHint}、{@code levelFilter}，不含 userLevel。
     */
    public ApExchangeResult sendApRequest(String keyword, Integer levelFilter, boolean internalNetwork)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            return new ApExchangeResult(true, "（mock）未发送 AP_REQ");
        }
        if (ticketSt == null || kcV == null) {
            throw new IOException("无有效 TGS 会话（请先成功获取 ST）");
        }

        String k = keyword == null ? "" : keyword.trim();
        int resourceId = 1001;
        if ("1001".equals(k) || "2001".equals(k) || "3001".equals(k)) {
            resourceId = Integer.parseInt(k);
        }
        String hint = (!k.isEmpty() && !"1001".equals(k) && !"2001".equals(k) && !"3001".equals(k)) ? k : null;
        BusinessRequest business = new BusinessRequest(resourceId, 1, hint, levelFilter);

        final int authSeq = authSequence.getAndIncrement();
        final String authEncB64;
        final String businessEncB64;
        try {
            authEncB64 = buildAuthenticatorBase64(sessionUserId, kcV, authSeq);
            byte[] bizPlain = GSON.toJson(business).getBytes(StandardCharsets.UTF_8);
            businessEncB64 = Base64.getEncoder().encodeToString(DesCbcPkcs5.encrypt(bizPlain, kcV));
        } catch (GeneralSecurityException e) {
            throw new IOException("AP 加密失败", e);
        }

        JsonObject body = new JsonObject();
        body.addProperty("ticketSt", ticketSt);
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
        return parseApRep(json);
    }

    private static ApExchangeResult parseApRep(String json) {
        if (json == null || json.isBlank()) {
            return new ApExchangeResult(false, "空 AP 响应");
        }
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("errorCode")) {
                String code = root.get("errorCode").getAsString();
                String msg = root.has("message") ? root.get("message").getAsString() : "";
                return new ApExchangeResult(false, code + (msg.isEmpty() ? "" : " — " + msg));
            }

            JsonObject statusObj = root;
            if (root.has("encResponse") && !root.get("encResponse").isJsonNull()) {
                byte[] inner = Base64.getDecoder().decode(root.get("encResponse").getAsString());
                statusObj = JsonParser.parseString(new String(inner, StandardCharsets.UTF_8)).getAsJsonObject();
            }

            if (statusObj.has("status")) {
                int st = statusObj.get("status").getAsInt();
                String text = formatPayloadForUi(statusObj);
                if (st == 200) {
                    return new ApExchangeResult(true, text);
                }
                String msg = statusObj.has("message") ? statusObj.get("message").getAsString() : ("status=" + st);
                return new ApExchangeResult(false, msg + (text.isBlank() ? "" : "\n" + text));
            }

            return new ApExchangeResult(true, formatApRepForUi(json));
        } catch (Exception e) {
            return new ApExchangeResult(false, "解析 AP_REP: " + e.getMessage());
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
        return sb.length() > 0 ? sb.toString() : o.toString();
    }

    /**
     * 兼容旧版 Library 响应（plainResponse）；若含 {@code status} 且非 200，调用方应使用 {@link #sendApRequest} 返回的
     * {@link ApExchangeResult}。
     */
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
                return (st == 200 ? "" : ("[" + st + "] ")) + msg;
            }
        } catch (Exception ignored) {
            return json;
        }
        return json;
    }

    public record ApExchangeResult(boolean success, String displayText) {
    }
}
