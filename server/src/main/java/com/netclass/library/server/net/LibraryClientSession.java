package com.netclass.library.server.net;

import java.net.Socket;
import java.nio.ByteBuffer;
import static java.nio.ByteOrder.BIG_ENDIAN;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.log.DistributedLogger;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.server.config.LibrarySettings;
import com.netclass.library.server.resource.ResourceRepository;
import com.netclass.library.server.security.NonRepudiationService;
import com.netclass.library.server.security.UserPublicKeyRepository;
import com.netclass.library.server.service.ApAuthenticationService;
import com.netclass.library.server.service.ApSecurityException;
import com.netclass.library.server.service.LibraryApService;
import com.netclass.library.server.service.ReplayProtectionService;

/**
 * 图书馆服务端网络会话：读包 → 认证服务 → 业务服务 → 写包。
 */
public final class LibraryClientSession implements Runnable {

    private final Socket socket;
    private final LibrarySettings settings;
    private final ApAuthenticationService authenticationService;
    private final LibraryApService apService;

    public LibraryClientSession(Socket socket, LibrarySettings settings) {
        this.socket = socket;
        this.settings = settings;
        ResourceRepository resources = ResourceRepository.create(settings);
        ReplayProtectionService replay = ReplayProtectionService.global();
        UserPublicKeyRepository userPublicKeys = UserPublicKeyRepository.create(settings);
        NonRepudiationService nonRepudiation = new NonRepudiationService(settings, userPublicKeys);
        this.authenticationService = new ApAuthenticationService(settings, replay, nonRepudiation);
        this.apService = new LibraryApService(settings, resources, nonRepudiation);
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            if (settings.networkChaos().shouldDropInbound()) {
                DistributedLogger.logEvent("LibServer", "RECV", StatusCodes.ERR_NET_TIMEOUT, 0,
                        ProtocolConstants.MSG_AP_REQ, "-", "simulated inbound packet loss");
                return;
            }
            settings.networkChaos().maybeDelay();

            byte[] frame = WireFraming.readFrame(s.getInputStream(), settings.frameMaxBytes());
            byte[] payload = PacketCodec.verifyAndExtractPayload(frame, settings.protocolKey());
            byte msgType = PacketCodec.readMsgType(frame);
            int seq = readSeq(frame);
            System.out.println("fyx");
            boolean externalNetwork = (frame[3] & 0x01) != 0;

            DistributedLogger.logHeaderBytes("LibServer", "RECV", StatusCodes.SUCCESS, seq, frame, "AP frame");

            String responseJson;
            byte outType;
            if (msgType == ProtocolConstants.MSG_AP_REQ) {
                outType = ProtocolConstants.MSG_AP_REP;
                responseJson = dispatchAp(new String(payload, StandardCharsets.UTF_8), externalNetwork);
            } else {
                outType = ProtocolConstants.MSG_ERR;
                responseJson = LibraryApService.buildWireError(StatusCodes.ERR_BAD_REQUEST,
                        "ERR_BAD_REQUEST", "Unsupported msgType=" + (msgType & 0xff));
            }

            byte[] responsePayload = responseJson.getBytes(StandardCharsets.UTF_8);
            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + responsePayload.length,
                    outType,
                    PacketCodec.flags(externalNetwork),
                    PacketCodec.algoDefault(),
                    seq,
                    responsePayload,
                    settings.protocolKey()
            );
            
            WireFraming.writeFrame(s.getOutputStream(), outFrame);
            DistributedLogger.logEvent("LibServer", "SEND", StatusCodes.SUCCESS, seq, outType,
                    String.valueOf(seq), "AP response sent");
        } catch (SecurityException e) {
            DistributedLogger.logEvent("LibServer", "RECV", StatusCodes.ERR_MAC_INVALID, 0,
                    (byte) 0, "-", "silent drop MAC: " + e.getMessage());
        } catch (SilentDropException e) {
            DistributedLogger.logEvent("LibServer", "RECV", e.status(), 0,
                    (byte) 0, "-", "silent drop: " + e.getMessage());
        } catch (Exception e) {
            DistributedLogger.logEvent("LibServer", "EXEC", StatusCodes.ERR_INTERNAL, 0,
                    (byte) 0, "-", "session error: " + e.getMessage());
        }
    }

    private String dispatchAp(String reqJson, boolean externalNetwork) {
        try {
            JsonObject root = JsonParser.parseString(reqJson).getAsJsonObject();
            ApAuthenticationService.ApAuthContext ctx = authenticationService.authenticate(root);
            if (externalNetwork && !settings.externalRateLimiter().tryAcquire(ctx.ticket().clientId())) {
                return apService.buildErrorJson(StatusCodes.ERR_FREQ_LIMIT,
                        "外网请求过于频繁，请稍后重试", ctx.ticket());
            }
            return apService.handle(ctx, externalNetwork);
        } catch (SilentDropException e) {
            throw e;
        } catch (ApSecurityException e) {
            if (e.status() == StatusCodes.ERR_MAC_INVALID || e.status() == StatusCodes.ERR_REPLAY_DETECTED) {
                throw new SilentDropException(e.status(), e.getMessage());
            }
            return LibraryApService.buildWireError(e.status(), statusToCode(e.status()), e.getMessage());
        } catch (Exception e) {
            return LibraryApService.buildWireError(StatusCodes.ERR_INTERNAL, "ERR_INTERNAL", e.getMessage());
        }
    }

    private static String statusToCode(int status) {
        return switch (status) {
            case StatusCodes.ERR_TICKET_EXPIRED -> "ERR_TICKET_EXPIRED";
            case StatusCodes.ERR_LEVEL_DENIED -> "ERR_LEVEL_DENIED";
            case StatusCodes.ERR_OUTNET_LIMIT -> "ERR_OUTNET_LIMIT";
            case StatusCodes.ERR_ACTION_INVALID -> "ERR_ACTION_INVALID";
            case StatusCodes.ERR_RESOURCE_NOT_FOUND -> "ERR_RESOURCE_NOT_FOUND";
            case StatusCodes.ERR_SIGNATURE_INVALID -> "ERR_SIGNATURE_INVALID";
            default -> "ERR_AP_FAILED";
        };
    }

    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }

    private static final class SilentDropException extends RuntimeException {
        private final int status;

        private SilentDropException(int status, String message) {
            super(message);
            this.status = status;
        }

        private int status() {
            return status;
        }
    }
}
