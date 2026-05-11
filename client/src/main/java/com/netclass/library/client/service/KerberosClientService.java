package com.netclass.library.client.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Client-side AS / TGS / AP skeleton: builds JSON payloads and exchanges framed packets with KDC / Library.
 * Heavy crypto (decrypt encPart, ST, authenticators) comes later; this class validates MAC and JSON shape.
 */
public final class KerberosClientService {

    private static final Gson GSON = new Gson();

    private final ClientSettings settings;
    private final TcpExchange tcp;
    private final AtomicInteger seq = new AtomicInteger(1);
    private final Consumer<String> log;

    private volatile String lastAsRepJson;
    private volatile String lastTgsRepJson;

    public KerberosClientService(ClientSettings settings, Consumer<String> log) {
        this.settings = settings;
        this.tcp = new TcpExchange(settings);
        this.log = log != null ? log : s -> {
        };
    }

    public ClientSettings settings() {
        return settings;
    }

    public boolean sendAsRequest(String userId, String passwordPlain, boolean internalNetwork)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AS_REQ skipped (client.mock.enabled=true)");
            lastAsRepJson = "{\"mock\":true}";
            return true;
        }
        lastAsRepJson = null;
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
        boolean ok = rep.has("ticketTgt") && rep.has("encPart");
        if (ok) {
            log.accept("AS_REP OK (ticketTgt + encPart present)");
        } else {
            if (rep.has("errorCode")) {
                log.accept("KDC 拒绝 AS: " + rep.get("errorCode").getAsString()
                        + (rep.has("message") ? " — " + rep.get("message").getAsString() : ""));
            } else {
                log.accept("AS_REP 非预期 JSON: " + json);
            }
        }
        return ok;
    }

    /**
     * 登录失败时在 UI 展示用：区分 KDC 业务错误、MAC、超时等。
     */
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
        return "AS_REP 缺少 ticketTgt/encPart（见联调日志）";
    }

    public boolean sendTgsRequest(boolean internalNetwork) throws IOException {
        if (settings.mockEnabled()) {
            log.accept("TGS_REQ skipped (client.mock.enabled=true)");
            lastTgsRepJson = "{\"mock\":true}";
            return true;
        }
        if (lastAsRepJson == null || lastAsRepJson.contains("\"mock\":true")) {
            log.accept("TGS_REQ aborted: no AS_REP payload cached");
            return false;
        }
        JsonObject as = JsonParser.parseString(lastAsRepJson).getAsJsonObject();
        if (!as.has("ticketTgt")) {
            return false;
        }

        JsonObject body = new JsonObject();
        body.addProperty("targetService", "LIBRARY_SERVICE");
        body.add("ticketTgt", as.get("ticketTgt"));
        body.addProperty("authenticator", "placeholder_authenticator_base64");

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
        lastTgsRepJson = json;
        boolean ok = rep.has("ticketSt") && rep.has("encPart");
        log.accept(ok ? "TGS_REP OK (ticketSt + encPart present)" : "TGS_REP unexpected JSON: " + json);
        return ok;
    }

    /**
     * AP 联调：{@code businessPayload} Base64 内为冯宇欣约定字段（resourceId / action / userLevel，及可选 resourceHint、levelFilter）。
     *
     * @param userId 当前登录用户，用于推导 userLevel（与 KDC 内存种子一致：20260001→1，20260002→2，ADMIN_01→3）
     */
    public String sendApRequest(String keyword, Integer levelFilter, boolean internalNetwork, String userId)
            throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            return null;
        }
        if (lastTgsRepJson == null || lastTgsRepJson.contains("\"mock\":true")) {
            throw new IOException("no TGS_REP cached; run TGS first");
        }
        JsonObject tgs = JsonParser.parseString(lastTgsRepJson).getAsJsonObject();
        if (!tgs.has("ticketSt")) {
            throw new IOException("TGS_REP missing ticketSt");
        }

        JsonObject inner = buildBusinessPayload(keyword, levelFilter, userId);

        JsonObject body = new JsonObject();
        body.add("ticketSt", tgs.get("ticketSt"));
        body.addProperty("authenticator", "placeholder_authenticator_base64");
        body.addProperty("businessPayload", Base64.getEncoder().encodeToString(
                GSON.toJson(inner).getBytes(StandardCharsets.UTF_8)));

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
                + " business=" + inner);
        byte[] raw = tcp.sendAndReceive(settings.libraryHost(), settings.libraryPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        log.accept("AP_REP raw JSON length=" + json.length());
        return json;
    }

    /** 与 KDC {@code InMemoryKdcDirectory} 种子账号一致，供图书馆鉴权联调。 */
    private static int userLevelForUserId(String userId) {
        if (userId == null) {
            return 1;
        }
        return switch (userId.trim()) {
            case "20260002" -> 2;
            case "ADMIN_01" -> 3;
            default -> 1;
        };
    }

    /**
     * resourceId：关键字为 1001/2001/3001 时用该 ID；否则默认 1001，并把关键字放进 resourceHint（模糊查）。
     * action：查询固定为 1（与 UI「查询资源」一致；下载可后续接 action=2）。
     */
    private static JsonObject buildBusinessPayload(String keyword, Integer levelFilter, String userId) {
        JsonObject inner = new JsonObject();
        String k = keyword == null ? "" : keyword.trim();
        int resourceId = 1001;
        if ("1001".equals(k) || "2001".equals(k) || "3001".equals(k)) {
            resourceId = Integer.parseInt(k);
        }
        inner.addProperty("resourceId", resourceId);
        inner.addProperty("action", 1);
        inner.addProperty("userLevel", userLevelForUserId(userId));
        if (!k.isEmpty() && !"1001".equals(k) && !"2001".equals(k) && !"3001".equals(k)) {
            inner.addProperty("resourceHint", k);
        }
        if (levelFilter != null) {
            inner.addProperty("levelFilter", levelFilter);
        }
        return inner;
    }

    /** 图书馆若返回 {@code plainResponse}，UI 优先展示；否则返回整段 JSON 字符串。 */
    public static String formatApRepForUi(String json) {
        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.has("plainResponse") && !o.get("plainResponse").isJsonNull()) {
                return o.get("plainResponse").getAsString();
            }
        } catch (Exception ignored) {
            return json;
        }
        return json;
    }
}
