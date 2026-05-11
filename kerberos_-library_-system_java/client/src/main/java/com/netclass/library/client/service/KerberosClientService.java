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
        log.accept(ok ? "AS_REP OK (ticketTgt + encPart present)" : "AS_REP unexpected JSON: " + json);
        return ok;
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
     * AP skeleton: sends resource keyword / level as plain JSON inside businessPayload is future work;
     * currently sends minimal placeholders. Returns UI text on success or throws on transport/security errors.
     */
    public String sendApRequest(String keyword, Integer levelFilter, boolean internalNetwork)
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

        JsonObject inner = new JsonObject();
        inner.addProperty("resourceHint", keyword == null ? "" : keyword);
        if (levelFilter != null) {
            inner.addProperty("levelFilter", levelFilter);
        }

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

        log.accept("AP_REQ -> Library " + settings.libraryHost() + ":" + settings.libraryPort() + " seq=" + s);
        byte[] raw = tcp.sendAndReceive(settings.libraryHost(), settings.libraryPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        log.accept("AP_REP raw JSON length=" + json.length());
        return json;
    }
}
