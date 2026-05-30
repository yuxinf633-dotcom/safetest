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
 * 单个客户端连接的服务端会话。
 *
 * <p>这一层是 Library Server 的“收包/发包入口”：先从 socket 读 AP_REQ，
 * 校验报文头和 MAC，再交给 AP 认证层和业务层处理，最后把 AP_REP 写回客户端。</p>
 */
public final class LibraryClientSession implements Runnable {

    private final Socket socket;
    private final LibrarySettings settings;
    private final ApAuthenticationService authenticationService;
    private final LibraryApService apService;

    /**
     * 为本次客户端连接准备服务端需要的组件。
     *
     * <p>这里会创建资源仓库、防重放服务、用户公钥仓库、不可否认服务、
     * AP 认证服务和 AP 业务服务。真正的业务处理不写在网络层里，网络层只负责调度。</p>
     */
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
            // 模拟网络丢包，用于课程设计里展示异常网络环境下的处理能力。
            if (settings.networkChaos().shouldDropInbound()) {
                DistributedLogger.logEvent("LibServer", "RECV", StatusCodes.ERR_NET_TIMEOUT, 0,
                        ProtocolConstants.MSG_AP_REQ, "-", "simulated inbound packet loss");
                return;
            }
            settings.networkChaos().maybeDelay();

            // 1. 从 TCP 流里读取一帧完整报文。
            byte[] frame = WireFraming.readFrame(s.getInputStream(), settings.frameMaxBytes());
            // 2. 校验报文 MAC，通过后取出真正的 JSON 载荷。
            byte[] payload = PacketCodec.verifyAndExtractPayload(frame, settings.protocolKey());
            byte msgType = PacketCodec.readMsgType(frame);
            int seq = readSeq(frame);
            boolean externalNetwork = (frame[3] & 0x01) != 0;

            DistributedLogger.logHeaderBytes("LibServer", "RECV", StatusCodes.SUCCESS, seq, frame, "AP frame");

            String responseJson;
            byte outType;
            if (msgType == ProtocolConstants.MSG_AP_REQ) {
                outType = ProtocolConstants.MSG_AP_REP;
                // AP_REQ 是客户端访问图书馆服务的正式请求，交给 AP 链路继续处理。
                responseJson = dispatchAp(new String(payload, StandardCharsets.UTF_8), externalNetwork);
            } else {
                outType = ProtocolConstants.MSG_ERR;
                responseJson = LibraryApService.buildWireError(StatusCodes.ERR_BAD_REQUEST,
                        "ERR_BAD_REQUEST", "Unsupported msgType=" + (msgType & 0xff));
            }

            // 3. 把处理结果重新组装成协议帧，并写回客户端。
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
            // MAC 校验失败说明报文可能被篡改，服务端只记录日志，不继续业务处理。
            DistributedLogger.logEvent("LibServer", "RECV", StatusCodes.ERR_MAC_INVALID, 0,
                    (byte) 0, "-", "silent drop MAC: " + e.getMessage());
        } catch (SilentDropException e) {
            // 重放包等安全错误选择静默丢弃，避免给攻击者过多反馈。
            DistributedLogger.logEvent("LibServer", "RECV", e.status(), 0,
                    (byte) 0, "-", "silent drop: " + e.getMessage());
        } catch (Exception e) {
            DistributedLogger.logEvent("LibServer", "EXEC", StatusCodes.ERR_INTERNAL, 0,
                    (byte) 0, "-", "session error: " + e.getMessage());
        }
    }

    /**
     * 处理 AP_REQ 的 JSON 内容。
     *
     * <p>顺序是：解析 JSON -> AP 认证和验签 -> 外网限流 -> 进入图书馆业务服务。
     * 这里也是老师问“UI 上的结果是谁发包”时最关键的中转位置。</p>
     */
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

    /** 把数字状态码转换成客户端更容易展示和排查的错误码字符串。 */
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

    /** 从协议头中读取本次请求序号，用来对应日志里的 Seq。 */
    private static int readSeq(byte[] frameBody) {
        return ByteBuffer.wrap(Arrays.copyOfRange(frameBody, 8, 12)).order(BIG_ENDIAN).getInt();
    }

    /**
     * 表示需要“记录但不回正常业务结果”的安全异常。
     *
     * <p>例如 MAC 错误、重放攻击这类情况，继续返回详细内容反而会帮助攻击者调试。</p>
     */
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
