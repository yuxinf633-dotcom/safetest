package com.netclass.library.client.config;

import com.netclass.library.common.crypto.CryptoMode;
import com.netclass.library.common.net.NetworkChaos;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class ClientSettings {

    private final String kdcHost;
    private final int kdcPort;
    private final String libraryHost;
    private final int libraryPort;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final int retryMax;
    private final List<Long> retryDelaysMs;
    private final int frameMaxBytes;
    private final boolean mockEnabled;
    private final byte[] protocolKey;
    private final CryptoMode cryptoMode;
    private final NetworkChaos networkChaos;
    private final boolean stAutoRenew;

    private ClientSettings(
            String kdcHost,
            int kdcPort,
            String libraryHost,
            int libraryPort,
            int connectTimeoutMs,
            int readTimeoutMs,
            int retryMax,
            List<Long> retryDelaysMs,
            int frameMaxBytes,
            boolean mockEnabled,
            byte[] protocolKey,
            CryptoMode cryptoMode,
            NetworkChaos networkChaos,
            boolean stAutoRenew
    ) {
        this.kdcHost = kdcHost;
        this.kdcPort = kdcPort;
        this.libraryHost = libraryHost;
        this.libraryPort = libraryPort;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.retryMax = retryMax;
        this.retryDelaysMs = retryDelaysMs;
        this.frameMaxBytes = frameMaxBytes;
        this.mockEnabled = mockEnabled;
        this.protocolKey = protocolKey;
        this.cryptoMode = cryptoMode;
        this.networkChaos = networkChaos;
        this.stAutoRenew = stAutoRenew;
    }

    public static ClientSettings load() throws IOException {
        Properties p = new Properties();
        try (InputStream in = ClientSettings.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                p.load(in);
            }
        }
        try (InputStream in = ClientSettings.class.getClassLoader().getResourceAsStream("application-local.properties")) {
            if (in != null) {
                p.load(in);
            }
        }

        int retryMax = Integer.parseInt(p.getProperty("retry.max", "3"));
        double dropProb = Double.parseDouble(p.getProperty("network.drop.probability", "0.10"));
        long delayMs = Long.parseLong(p.getProperty("network.extra.delay.ms", "0"));

        return new ClientSettings(
                p.getProperty("kdc.host", "192.168.1.102"),
                Integer.parseInt(p.getProperty("kdc.port", "8888")),
                p.getProperty("library.host", "192.168.1.103"),
                Integer.parseInt(p.getProperty("library.port", "9999")),
                Integer.parseInt(p.getProperty("connect.timeout.ms", "3000")),
                Integer.parseInt(p.getProperty("read.timeout.ms", "3000")),
                retryMax,
                parseDelays(p.getProperty("retry.delays.ms", "500,1000,2000"), retryMax),
                Integer.parseInt(p.getProperty("frame.max.bytes", "1048576")),
                Boolean.parseBoolean(p.getProperty("client.mock.enabled", "false")),
                HeaderMac.parseProtocolKeyHex(p.getProperty(
                        "protocol.key.hex",
                        "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90")),
                CryptoMode.parse(p.getProperty("crypto.mode", "aes")),
                new NetworkChaos(dropProb, delayMs),
                Boolean.parseBoolean(p.getProperty("client.st.auto.renew", "true"))
        );
    }

    private static List<Long> parseDelays(String csv, int retryMax) {
        List<Long> out = new ArrayList<>();
        if (csv != null && !csv.isBlank()) {
            for (String part : csv.split(",")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    out.add(Long.parseLong(t));
                }
            }
        }
        while (out.size() < retryMax) {
            out.add(out.isEmpty() ? 500L : out.get(out.size() - 1));
        }
        if (out.size() > retryMax) {
            return new ArrayList<>(out.subList(0, retryMax));
        }
        return out;
    }

    public String kdcHost() {
        return kdcHost;
    }

    public int kdcPort() {
        return kdcPort;
    }

    public String libraryHost() {
        return libraryHost;
    }

    public int libraryPort() {
        return libraryPort;
    }

    public int connectTimeoutMs() {
        return connectTimeoutMs;
    }

    public int readTimeoutMs() {
        return readTimeoutMs;
    }

    public int retryMax() {
        return retryMax;
    }

    public List<Long> retryDelaysMs() {
        return retryDelaysMs;
    }

    public int frameMaxBytes() {
        return frameMaxBytes;
    }

    public boolean mockEnabled() {
        return mockEnabled;
    }

    public byte[] protocolKey() {
        return protocolKey;
    }

    public CryptoMode cryptoMode() {
        return cryptoMode;
    }

    public NetworkChaos networkChaos() {
        return networkChaos;
    }

    public boolean stAutoRenew() {
        return stAutoRenew;
    }
}
