package com.netclass.library.server.net;

import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.server.config.LibrarySettings;

import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * 占位 AP：验 MAC 后回 {@link ProtocolConstants#MSG_AP_REP}。冯宇欣可在此做 ST 解密、鉴权与资源读取。
 */
public final class LibraryClientSession implements Runnable {

    private final Socket socket;
    private final LibrarySettings settings;

    public LibraryClientSession(Socket socket, LibrarySettings settings) {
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

            String reqJson = new String(payload, StandardCharsets.UTF_8);
            int preview = Math.min(180, reqJson.length());
            System.out.println("[Lib] AP_REQ msgType=0x" + Integer.toHexString(msgType & 0xff)
                    + " seq=" + seq + " json.preview=" + reqJson.substring(0, preview)
                    + (reqJson.length() > preview ? "..." : ""));

            byte[] responsePayload;
            if (msgType == ProtocolConstants.MSG_AP_REQ) {
                String inner = "{\"status\":200,\"resourceName\":\"联调占位书目\",\"data\":\"收到关键字请求，冯宇欣可替换为真实资源。\"}";
                String encResponse = Base64.getEncoder().encodeToString(inner.getBytes(StandardCharsets.UTF_8));
                String body = "{\"encResponse\":\"" + encResponse + "\"}";
                responsePayload = body.getBytes(StandardCharsets.UTF_8);
            } else {
                responsePayload = ("{\"errorCode\":\"ERR_UNKNOWN\",\"message\":\"msgType="
                        + (msgType & 0xff) + "\"}").getBytes(StandardCharsets.UTF_8);
            }

            byte outType = msgType == ProtocolConstants.MSG_AP_REQ
                    ? ProtocolConstants.MSG_AP_REP
                    : ProtocolConstants.MSG_ERR;

            boolean extNet = (frame[3] & 0x01) != 0;
            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + responsePayload.length,
                    outType,
                    PacketCodec.flags(extNet),
                    PacketCodec.algoDefault(),
                    seq,
                    responsePayload,
                    settings.protocolKey()
            );
            WireFraming.writeFrame(s.getOutputStream(), outFrame);
            System.out.println("[Lib] -> AP_REP seq=" + seq);
        } catch (SecurityException e) {
            System.err.println("[Lib] MAC/reject: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("[Lib] session error: " + e.getMessage());
        }
    }

    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }
}
