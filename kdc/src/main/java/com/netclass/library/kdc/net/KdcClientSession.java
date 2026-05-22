package com.netclass.library.kdc.net;

import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.log.DistributedLogger;
import com.netclass.library.common.net.WireFraming;
import com.netclass.library.common.packet.PacketCodec;
import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.directory.KdcDirectory;
import com.netclass.library.kdc.service.AuthenticationService;
import com.netclass.library.kdc.service.KdcAdminService;
import com.netclass.library.kdc.service.KdcServiceResult;
import com.netclass.library.kdc.service.RegistrationService;
import com.netclass.library.kdc.service.TicketGrantingService;

import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Arrays;

import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * KDC 网络会话：仅负责读包、分发到 AS/TGS 服务、写回响应。
 */
public final class KdcClientSession implements Runnable {

    private final Socket socket;
    private final KdcSettings settings;
    private final KdcDirectory directory;
    private final AuthenticationService authenticationService;
    private final TicketGrantingService ticketGrantingService;
    private final RegistrationService registrationService;
    private final KdcAdminService kdcAdminService;

    public KdcClientSession(Socket socket, KdcSettings settings) {
        this.socket = socket;
        this.settings = settings;
        this.directory = KdcDirectory.create(settings);
        this.authenticationService = new AuthenticationService(settings, directory);
        this.ticketGrantingService = new TicketGrantingService(settings, directory);
        this.registrationService = new RegistrationService(directory);
        this.kdcAdminService = new KdcAdminService(settings, directory);
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            byte[] frame = WireFraming.readFrame(s.getInputStream(), settings.frameMaxBytes());
            byte[] payload = PacketCodec.verifyAndExtractPayload(frame, settings.protocolKey());
            byte msgType = PacketCodec.readMsgType(frame);
            int seq = readSeq(frame);
            boolean extNet = (frame[3] & 0x01) != 0;

            DistributedLogger.logHeaderBytes("KDC", "RECV", StatusCodes.SUCCESS, seq, frame,
                    "msgType=0x" + Integer.toHexString(msgType & 0xff));

            KdcServiceResult outcome = switch (msgType) {
                case ProtocolConstants.MSG_AS_REQ -> authenticationService.process(payload, extNet);
                case ProtocolConstants.MSG_TGS_REQ -> ticketGrantingService.process(payload, extNet);
                case ProtocolConstants.MSG_REGISTER_REQ -> registrationService.process(payload);
                case ProtocolConstants.MSG_KDC_ADMIN_REQ -> kdcAdminService.process(payload, extNet);
                default -> new KdcServiceResult(
                        ErrorPayload.of(StatusCodes.ERR_BAD_REQUEST, "ERR_UNKNOWN_MSG",
                                "unsupported msgType=0x" + Integer.toHexString(msgType & 0xff)).toJsonBytes(),
                        ProtocolConstants.MSG_ERR
                );
            };

            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + outcome.payload().length,
                    outcome.msgType(),
                    PacketCodec.flags(extNet),
                    PacketCodec.algoDefault(),
                    seq,
                    outcome.payload(),
                    settings.protocolKey()
            );
            WireFraming.writeFrame(s.getOutputStream(), outFrame);
            DistributedLogger.logEvent("KDC", "SEND", StatusCodes.SUCCESS, seq, outcome.msgType(),
                    String.valueOf(seq), "response bytes=" + outcome.payload().length);
        } catch (SecurityException e) {
            DistributedLogger.logEvent("KDC", "RECV", StatusCodes.ERR_MAC_INVALID, 0,
                    (byte) 0, "-", "MAC reject: " + e.getMessage());
        } catch (Exception e) {
            DistributedLogger.logEvent("KDC", "EXEC", StatusCodes.ERR_INTERNAL, 0,
                    (byte) 0, "-", "session error: " + e.getMessage());
        }
    }

    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }
}
