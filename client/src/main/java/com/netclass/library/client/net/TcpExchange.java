/**
 * TcpExchange - TCP请求/响应交换器
 * 
 * 功能：
 * 1. 发送TCP请求并接收响应
 * 2. 支持自动重试机制（AS/TGS请求）
 * 3. 支持网络故障模拟（丢包、延迟）
 * 4. 记录通信日志用于调试
 * 
 * 设计特点：
 * - 单次发送方法（不重试）：用于需要精确控制序号的场景
 * - 带重试的发送方法：用于普通业务请求
 * - 集成了NetworkChaos模拟网络故障
 */
package com.netclass.library.client.net;

import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.log.DistributedLogger;
import com.netclass.library.common.net.WireFraming;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.function.Consumer;

/**
 * TCP请求/响应交换器
 * 支持重试和可选的丢包模拟
 */
public final class TcpExchange {

    // 客户端配置（包含超时、重试、网络模拟等参数）
    private final ClientSettings settings;
    private final Consumer<String> wirePacketLog;

    public TcpExchange(ClientSettings settings) {
        this(settings, null);
    }

    /**
     * @param wirePacketLog 非 null 时将 SEND/RECV 报文摘要写入 UI（Kerberos 调试页）
     */
    public TcpExchange(ClientSettings settings, Consumer<String> wirePacketLog) {
        this.settings = settings;
        this.wirePacketLog = wirePacketLog != null ? wirePacketLog : s -> {
        };
    }

    /**
     * 单次发送接收（不重试）
     * 
     * 为什么不重试？
     * 避免AP请求重试时复用相同的Authenticator序号
     * Kerberos协议要求：Authenticator序号必须递增，防止重放攻击
     * 
     * @param host 目标主机
     * @param port 目标端口
     * @param frameBody 要发送的帧数据（已包含长度头）
     * @param sequenceForLog 序列号（用于日志跟踪）
     * @return 服务器响应的帧数据
     * @throws IOException 网络异常
     */
    public byte[] sendOnce(String host, int port, byte[] frameBody, int sequenceForLog) throws IOException {
        wirePacketLog.accept(WirePacketUiFormatter.formatSend(host, port, frameBody, sequenceForLog));
        // ========== 步骤1: 模拟出站丢包 ==========
        if (settings.networkChaos().shouldDropOutbound()) {
            DistributedLogger.logEvent("Client", "SEND", StatusCodes.ERR_NET_TIMEOUT, sequenceForLog,
                    (byte) 0, String.valueOf(sequenceForLog), "simulated outbound packet drop");
            throw new IOException("simulated packet loss (outbound) seq=" + sequenceForLog);
        }
        
        try {
            // ========== 步骤2: 模拟网络延迟 ==========
            settings.networkChaos().maybeDelay();
            
            // ========== 步骤3: 建立TCP连接 ==========
            try (Socket socket = new Socket()) {
                // 设置连接超时
                socket.connect(new InetSocketAddress(host, port), settings.connectTimeoutMs());
                // 设置读取超时
                socket.setSoTimeout(settings.readTimeoutMs());
                
                // ========== 步骤4: 发送请求 ==========
                // WireFraming.writeFrame 会自动添加4字节长度头
                WireFraming.writeFrame(socket.getOutputStream(), frameBody);
                
                // ========== 步骤5: 接收响应 ==========
                // WireFraming.readFrame 会读取长度头，然后读取完整数据
                byte[] response = WireFraming.readFrame(socket.getInputStream(), settings.frameMaxBytes());
                
                // ========== 步骤6: 模拟入站丢包 ==========
                if (settings.networkChaos().shouldDropInbound()) {
                    DistributedLogger.logEvent("Client", "RECV", StatusCodes.ERR_NET_TIMEOUT, sequenceForLog,
                            (byte) 0, String.valueOf(sequenceForLog), "simulated inbound packet drop");
                    throw new IOException("simulated packet loss (inbound) seq=" + sequenceForLog);
                }

                wirePacketLog.accept(WirePacketUiFormatter.formatRecv(host, port, response, sequenceForLog));
                return response;
            }
        } catch (IOException e) {
            wirePacketLog.accept(WirePacketUiFormatter.formatError(host, port, frameBody, sequenceForLog, e.getMessage()));
            throw e;
        } catch (InterruptedException e) {
            // 处理线程中断
            Thread.currentThread().interrupt();
            throw new IOException("interrupted seq=" + sequenceForLog, e);
        }
    }

    /**
     * 带重试的发送接收
     * 
     * 重试策略：
     * 1. 最多重试 retryMax 次
     * 2. 每次重试的延迟时间可配置
     * 3. 支持不同的延迟策略（递增、固定等）
     * 
     * 使用场景：
     * - AS认证请求（可以重试）
     * - TGS请求（可以重试）
     * - 普通业务请求（可以重试）
     * 
     * 不使用场景：
     * - AP请求的特定场景（因为Authenticator序号问题）
     * 
     * @param host 目标主机
     * @param port 目标端口
     * @param frameBody 要发送的帧数据
     * @param sequenceForLog 序列号（用于日志跟踪）
     * @return 服务器响应的帧数据
     * @throws IOException 网络异常（重试耗尽后抛出）
     */
    public byte[] sendAndReceive(String host, int port, byte[] frameBody, int sequenceForLog)
            throws IOException {
        // ========== 步骤1: 模拟出站丢包 ==========
        if (settings.networkChaos().shouldDropOutbound()) {
            DistributedLogger.logEvent("Client", "SEND", StatusCodes.ERR_NET_TIMEOUT, sequenceForLog,
                    (byte) 0, String.valueOf(sequenceForLog), "simulated outbound packet drop");
            throw new IOException("simulated packet loss (outbound) seq=" + sequenceForLog);
        }

        // ========== 步骤2: 重试循环 ==========
        int retryMax = settings.retryMax();           // 最大重试次数
        List<Long> delays = settings.retryDelaysMs(); // 重试延迟列表
        IOException last = null;                      // 最后一次异常
        
        // 注意：attempt从0开始，0表示第一次尝试，1..retryMax表示重试
        for (int attempt = 0; attempt <= retryMax; attempt++) {
            try {
                // 调用单次发送方法（不重试）
                return sendOnce(host, port, frameBody, sequenceForLog);
            } catch (IOException e) {
                last = e;
                
                // 如果还有重试机会
                if (attempt < retryMax) {
                    // 获取本次重试的延迟时间
                    // 如果配置的延迟数少于重试次数，使用最后一个
                    long sleepMs = delays.get(Math.min(attempt, delays.size() - 1));
                    
                    try {
                        // 等待指定时间后重试
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted during retry seq=" + sequenceForLog, ie);
                    }
                }
            }
        }
        
        // ========== 步骤3: 所有重试都失败，抛出最后的异常 ==========
        if (last != null) {
            throw last;
        }
        throw new IOException("no attempts made seq=" + sequenceForLog);
    }
}