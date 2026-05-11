package com.netclass.library.client.net;

import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.common.net.WireFraming;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;

/**
 * One-shot request/response over TCP with length prefix framing.
 * Retries reuse the same {@code frameBody} (including sequence inside the header).
 */
public final class TcpExchange {

    private final ClientSettings settings;

    public TcpExchange(ClientSettings settings) {
        this.settings = settings;
    }

    /**
     * Performs up to {@code 1 + retryMax} attempts (initial send plus {@code retryMax} retries).
     */
    public byte[] sendAndReceive(String host, int port, byte[] frameBody, int sequenceForLog)
            throws IOException {
        int retryMax = settings.retryMax();
        List<Long> delays = settings.retryDelaysMs();
        IOException last = null;
        for (int attempt = 0; attempt <= retryMax; attempt++) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, port), settings.connectTimeoutMs());
                socket.setSoTimeout(settings.readTimeoutMs());
                WireFraming.writeFrame(socket.getOutputStream(), frameBody);
                return WireFraming.readFrame(socket.getInputStream(), settings.frameMaxBytes());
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
