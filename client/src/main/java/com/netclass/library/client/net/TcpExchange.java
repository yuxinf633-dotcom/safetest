package com.netclass.library.client.net;

import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.log.DistributedLogger;
import com.netclass.library.common.net.WireFraming;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;

/**
 * TCP request/response with retries and optional packet-loss simulation.
 */
public final class TcpExchange {

    private final ClientSettings settings;

    public TcpExchange(ClientSettings settings) {
        this.settings = settings;
    }

    /** 单次收发（不重试），避免 AP 重试时复用同一 Authenticator 序号。 */
    public byte[] sendOnce(String host, int port, byte[] frameBody, int sequenceForLog) throws IOException {
        if (settings.networkChaos().shouldDropOutbound()) {
            DistributedLogger.logEvent("Client", "SEND", StatusCodes.ERR_NET_TIMEOUT, sequenceForLog,
                    (byte) 0, String.valueOf(sequenceForLog), "simulated outbound packet drop");
            throw new IOException("simulated packet loss (outbound) seq=" + sequenceForLog);
        }
        try {
            settings.networkChaos().maybeDelay();
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), settings.connectTimeoutMs());
                socket.setSoTimeout(settings.readTimeoutMs());
                WireFraming.writeFrame(socket.getOutputStream(), frameBody);
                byte[] response = WireFraming.readFrame(socket.getInputStream(), settings.frameMaxBytes());
                if (settings.networkChaos().shouldDropInbound()) {
                    DistributedLogger.logEvent("Client", "RECV", StatusCodes.ERR_NET_TIMEOUT, sequenceForLog,
                            (byte) 0, String.valueOf(sequenceForLog), "simulated inbound packet drop");
                    throw new IOException("simulated packet loss (inbound) seq=" + sequenceForLog);
                }
                return response;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted seq=" + sequenceForLog, e);
        }
    }

    public byte[] sendAndReceive(String host, int port, byte[] frameBody, int sequenceForLog)
            throws IOException {
        if (settings.networkChaos().shouldDropOutbound()) {
            DistributedLogger.logEvent("Client", "SEND", StatusCodes.ERR_NET_TIMEOUT, sequenceForLog,
                    (byte) 0, String.valueOf(sequenceForLog), "simulated outbound packet drop");
            throw new IOException("simulated packet loss (outbound) seq=" + sequenceForLog);
        }

        int retryMax = settings.retryMax();
        List<Long> delays = settings.retryDelaysMs();
        IOException last = null;
        for (int attempt = 0; attempt <= retryMax; attempt++) {
            try {
                return sendOnce(host, port, frameBody, sequenceForLog);
            } catch (IOException e) {
                last = e;
                if (attempt < retryMax) {
                    long sleepMs = delays.get(Math.min(attempt, delays.size() - 1));
                    try {
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted during retry seq=" + sequenceForLog, ie);
                    }
                }
            }
        }
        if (last != null) {
            throw last;
        }
        throw new IOException("no attempts made seq=" + sequenceForLog);
    }
}
