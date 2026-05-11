package com.netclass.library.kdc.net;

import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.kdc.config.KdcSettings;

import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * Stub AS/TGS: verifies header MAC, branches on {@link ProtocolConstants#MSG_AS_REQ} / {@link ProtocolConstants#MSG_TGS_REQ},
 * returns minimal JSON so the Swing client can pass {@code sendAsRequest}/{@code sendTgsRequest} checks.
 * <p>
 * 刘紫妍后续替换为：查库、签发真实 TGT/ST、加密 encPart 等。
 */
public final class KdcClientSession implements Runnable {

    private static final byte[] STUB_TGT = utf8Json(
            "{\"ticketTgt\":\"U1RVRi1HVFMtc3R1Yi1zdWI=\",\"encPart\":\"ZW5jUGFydC1BUy1zdHVi\"}");
    private static final byte[] STUB_ST = utf8Json(
            "{\"ticketSt\":\"U1QtTDliLXN0dWI=\",\"encPart\":\"ZW5jUGFydC1UR1Mtc3Vi\"}");

    private final Socket socket;
    private final KdcSettings settings;

    public KdcClientSession(Socket socket, KdcSettings settings) {
        this.socket = socket;
        this.settings = settings;
    }

    private static byte[] utf8Json(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            byte[] frame = WireFraming.readFrame(s.getInputStream(), settings.frameMaxBytes());
            byte[] payload = PacketCodec.verifyAndExtractPayload(frame, settings.protocolKey());
            byte msgType = PacketCodec.readMsgType(frame);
            int seq = readSeq(frame);
            logPayloadPreview(msgType, payload);

            byte[] responsePayload;
            byte responseMsgType;
            switch (msgType) {
                case ProtocolConstants.MSG_AS_REQ -> {
                    responsePayload = STUB_TGT;
                    responseMsgType = ProtocolConstants.MSG_AS_REP;
                }
                case ProtocolConstants.MSG_TGS_REQ -> {
                    responsePayload = STUB_ST;
                    responseMsgType = ProtocolConstants.MSG_TGS_REP;
                }
                default -> {
                    responsePayload = utf8Json("{\"errorCode\":\"ERR_UNKNOWN_MSG\",\"message\":\"unsupported msgType="
                            + (msgType & 0xff) + "\"}");
                    responseMsgType = ProtocolConstants.MSG_ERR;
                }
            }

            boolean extNet = (frame[3] & 0x01) != 0;
            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + responsePayload.length,
                    responseMsgType,
                    PacketCodec.flags(extNet),
                    PacketCodec.algoDefault(),
                    seq,
                    responsePayload,
                    settings.protocolKey()
            );
            WireFraming.writeFrame(s.getOutputStream(), outFrame);
            System.out.println("[KDC] handled msgType=0x" + Integer.toHexString(msgType & 0xff)
                    + " -> 0x" + Integer.toHexString(responseMsgType & 0xff) + " seq=" + seq);
        } catch (SecurityException e) {
            System.err.println("[KDC] MAC/reject: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("[KDC] session error: " + e.getMessage());
        }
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
