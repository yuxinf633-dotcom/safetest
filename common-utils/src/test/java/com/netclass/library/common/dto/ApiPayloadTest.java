package com.netclass.library.common.dto;

import com.google.gson.JsonParser;
import com.netclass.library.common.StatusCodes;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiPayloadTest {

    @Test
    void errorPayloadEscapesWithJsonSerializer() {
        String json = ErrorPayload.of(StatusCodes.ERR_BAD_REQUEST, "ERR_QUOTE", "bad \"value\"\nnext").toJson();
        var root = JsonParser.parseString(json).getAsJsonObject();
        assertEquals(StatusCodes.ERR_BAD_REQUEST, root.get("status").getAsInt());
        assertEquals("ERR_QUOTE", root.get("errorCode").getAsString());
        assertEquals("bad \"value\"\nnext", root.get("message").getAsString());
    }

    @Test
    void apWireResponseKeepsPlainJsonReadable() {
        ApResponsePayload payload = new ApResponsePayload(
                StatusCodes.SUCCESS,
                "ok",
                "20260001",
                1,
                "INTERNAL",
                1,
                1001,
                "Book",
                1,
                "line1\nline2",
                null,
                null,
                BusinessResultPayload.of("bookSearch", "books", List.of("1001 | Book"), Map.of())
        );
        String json = new ApWireResponse(null, payload.toJson(), "serverSig", 1L).toJson();
        var root = JsonParser.parseString(json).getAsJsonObject();
        assertEquals("serverSig", root.get("serverSignature").getAsString());
        var plain = JsonParser.parseString(root.get("plainResponse").getAsString()).getAsJsonObject();
        assertEquals("line1\nline2", plain.get("data").getAsString());
        assertEquals("bookSearch", plain.get("businessResult").getAsJsonObject().get("kind").getAsString());
    }

    @Test
    void kdcSuccessResponsesKeepProtocolFieldNames() {
        var asJson = JsonParser.parseString(new AsResponsePayload("tgt", "enc").toJson()).getAsJsonObject();
        assertEquals("tgt", asJson.get("ticketTgt").getAsString());
        assertEquals("enc", asJson.get("encPart").getAsString());

        var tgsJson = JsonParser.parseString(new TgsResponsePayload("st", "enc").toJson()).getAsJsonObject();
        assertEquals("st", tgsJson.get("ticketSt").getAsString());
        assertEquals("enc", tgsJson.get("encPart").getAsString());

        var regJson = JsonParser.parseString(
                new RegisterResponsePayload(StatusCodes.SUCCESS, "ok", "u", "READER").toJson()
        ).getAsJsonObject();
        assertEquals("u", regJson.get("userId").getAsString());
        assertEquals("READER", regJson.get("roleCode").getAsString());
    }

    @Test
    void requestPayloadsKeepProtocolFieldNames() {
        var asJson = JsonParser.parseString(
                new String(new AsRequestPayload("u", "hash", "TGS_SERVICE", 1L, "n").toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("u", asJson.get("userId").getAsString());
        assertEquals("hash", asJson.get("passwordHash").getAsString());
        assertEquals("TGS_SERVICE", asJson.get("targetService").getAsString());

        var tgsJson = JsonParser.parseString(
                new String(new TgsRequestPayload("LIBRARY_SERVICE", "tgt", "auth").toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("tgt", tgsJson.get("ticketTgt").getAsString());
        assertEquals("auth", tgsJson.get("authenticator").getAsString());

        var apJson = JsonParser.parseString(
                new String(new ApRequestPayload("st", "auth", "biz", "clientSig", 1L, "nonce").toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("st", apJson.get("ticketSt").getAsString());
        assertEquals("biz", apJson.get("businessPayload").getAsString());
        assertEquals("clientSig", apJson.get("clientSignature").getAsString());

        var regJson = JsonParser.parseString(
                new String(new RegisterRequestPayload("u", "hash", "name", 1, "PUBLIC-KEY").toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("name", regJson.get("displayName").getAsString());
        assertEquals(1, regJson.get("userLevel").getAsInt());
        assertEquals("PUBLIC-KEY", regJson.get("rsaPublicKeyPem").getAsString());
    }

    @Test
    void encryptedTicketPayloadsKeepProtocolFieldNames() {
        var tgtJson = JsonParser.parseString(
                new String(new TgtTicketPayload("u", "TGS_SERVICE", 10L, "key", 20L).toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("u", tgtJson.get("clientId").getAsString());
        assertEquals("TGS_SERVICE", tgtJson.get("tgsId").getAsString());
        assertEquals("key", tgtJson.get("kcTgs").getAsString());

        var stJson = JsonParser.parseString(
                new String(new ServiceTicketPayload("u", "LIBRARY_SERVICE", 2, 10L, "key", 20L).toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("LIBRARY_SERVICE", stJson.get("serviceId").getAsString());
        assertEquals(2, stJson.get("userLevel").getAsInt());
        assertEquals("key", stJson.get("kcV").getAsString());

        var asEncJson = JsonParser.parseString(
                new String(new AsEncPartPayload("key", "nonce", "TGS_SERVICE", 20L, 2).toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("nonce", asEncJson.get("nonce").getAsString());
        assertEquals(2, asEncJson.get("userLevel").getAsInt());

        var tgsEncJson = JsonParser.parseString(
                new String(new TgsEncPartPayload("key", "LIBRARY_SERVICE", 20L).toJsonBytes(),
                        java.nio.charset.StandardCharsets.UTF_8)
        ).getAsJsonObject();
        assertEquals("LIBRARY_SERVICE", tgsEncJson.get("serviceName").getAsString());
    }
}
