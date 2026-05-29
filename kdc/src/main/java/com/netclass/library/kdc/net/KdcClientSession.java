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

    // 初始化客户端会话，创建目录与各业务服务实例
    public KdcClientSession(Socket socket, KdcSettings settings) {
        this.socket = socket;
        this.settings = settings;
        this.directory = KdcDirectory.create(settings);
        this.authenticationService = new AuthenticationService(settings, directory);
        this.ticketGrantingService = new TicketGrantingService(settings, directory);
        this.registrationService = new RegistrationService(directory);
        this.kdcAdminService = new KdcAdminService(settings, directory);
    }

    // 读取请求帧，按消息类型分发到对应服务并写回响应
    @Override
    public void run() {
        try (Socket s = socket) {
            //调用收包函数
            byte[] frame = WireFraming.readFrame(s.getInputStream(), settings.frameMaxBytes());
            //解包，校验header并提取出payload
            byte[] payload = PacketCodec.verifyAndExtractPayload(frame, settings.protocolKey());
            byte msgType = PacketCodec.readMsgType(frame);  //从协议帧头里读取消息类型（四种）
            int seq = readSeq(frame);   //提取列号字段，有定义
            boolean extNet = (frame[3] & 0x01) != 0;//如果 frame[3] 的最低位是 1，说明是外网请求。反之

            DistributedLogger.logHeaderBytes("KDC", "RECV", StatusCodes.SUCCESS, seq, frame,
                    "msgType=0x" + Integer.toHexString(msgType & 0xff));

            //分别进入进程，接收发包内容
            KdcServiceResult outcome = switch (msgType) {
                case ProtocolConstants.MSG_AS_REQ -> settings.role().acceptsAsMessages()
                        ? authenticationService.process(payload, extNet)
                        : roleReject("AS_REQ", "AS");
                case ProtocolConstants.MSG_TGS_REQ -> settings.role().acceptsTgsMessages()
                        ? ticketGrantingService.process(payload, extNet)
                        : roleReject("TGS_REQ", "TGS");
                case ProtocolConstants.MSG_REGISTER_REQ -> settings.role().acceptsAsMessages()
                        ? registrationService.process(payload)
                        : roleReject("REGISTER_REQ", "AS");
                case ProtocolConstants.MSG_KDC_ADMIN_REQ -> settings.role().acceptsAsMessages()
                        ? kdcAdminService.process(payload, extNet)
                        : roleReject("KDC_ADMIN_REQ", "AS");
                default -> new KdcServiceResult(
                        ErrorPayload.of(StatusCodes.ERR_BAD_REQUEST, "ERR_UNKNOWN_MSG",
                                "unsupported msgType=0x" + Integer.toHexString(msgType & 0xff)).toJsonBytes(),
                        ProtocolConstants.MSG_ERR
                );
            };
            
            //组包！ 组了header（协议头prefix＋mac）＋payload
            byte[] outFrame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + outcome.payload().length,
                    outcome.msgType(),
                    PacketCodec.flags(extNet),
                    PacketCodec.algoDefault(),
                    seq,
                    outcome.payload(),
                    settings.protocolKey()
            );
            //发包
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

    // 从协议帧中提取序列号字段
    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }

    private KdcServiceResult roleReject(String requestName, String expectedRole) {
        return new KdcServiceResult(
                ErrorPayload.of(
                        StatusCodes.ERR_BAD_REQUEST,
                        "ERR_WRONG_KDC_ROLE",
                        requestName + " must be sent to " + expectedRole + ", current role=" + settings.role()
                ).toJsonBytes(),
                ProtocolConstants.MSG_ERR
        );
    }
}
