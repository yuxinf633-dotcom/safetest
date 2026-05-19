package com.netclass.library.client.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.RegisterRequestPayload;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class ClientRegistrationService {

    private final ClientSettings settings;
    private final TcpExchange tcp;

    public ClientRegistrationService(ClientSettings settings) {
        this.settings = settings;
        this.tcp = new TcpExchange(settings);
    }

    public String register(String userId, String passwordPlain, String displayName) throws IOException {
        RegisterRequestPayload body = new RegisterRequestPayload(
                userId,
                HeaderMac.sha256HexUtf8(passwordPlain),
                displayName == null ? userId : displayName,
                1
        );
        byte[] payload = body.toJsonBytes();
        int seq = 1;
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_REGISTER_REQ,
                PacketCodec.flags(false),
                PacketCodec.algoDefault(),
                seq,
                payload,
                settings.protocolKey()
        );
        byte[] raw = tcp.sendAndReceive(settings.kdcHost(), settings.kdcPort(), frame, seq);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonObject rep = JsonParser.parseString(json).getAsJsonObject();
        if (rep.has("status") && rep.get("status").getAsInt() == StatusCodes.SUCCESS) {
            return rep.has("message") ? rep.get("message").getAsString() : "注册成功";
        }
        if (rep.has("message")) {
            throw new IOException(rep.get("message").getAsString());
        }
        if (rep.has("errorCode")) {
            throw new IOException(rep.get("errorCode").getAsString());
        }
        throw new IOException("注册失败: " + json);
    }
}
