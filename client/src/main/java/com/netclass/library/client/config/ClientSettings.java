package com.netclass.library.client.config;

import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Loads {@code application.properties} from the client module classpath, then merges optional
 * {@code application-local.properties} (gitignored) for machine-specific IPs during联调.
 */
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
            byte[] protocolKey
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

        String kdcHost = p.getProperty("kdc.host", "192.168.1.102");
        int kdcPort = Integer.parseInt(p.getProperty("kdc.port", "8888"));
        String libraryHost = p.getProperty("library.host", "192.168.1.103");
        int libraryPort = Integer.parseInt(p.getProperty("library.port", "9999"));
        int connectTimeoutMs = Integer.parseInt(p.getProperty("connect.timeout.ms", "3000"));
        int readTimeoutMs = Integer.parseInt(p.getProperty("read.timeout.ms", "3000"));
        int retryMax = Integer.parseInt(p.getProperty("retry.max", "3"));
        int frameMaxBytes = Integer.parseInt(p.getProperty("frame.max.bytes", "1048576"));
        boolean mock = Boolean.parseBoolean(p.getProperty("client.mock.enabled", "false"));
        String keyHex = p.getProperty(
                "protocol.key.hex",
                "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");

        List<Long> delays = parseDelays(p.getProperty("retry.delays.ms", "500,1000,2000"), retryMax);

        return new ClientSettings(
                kdcHost,
                kdcPort,
                libraryHost,
                libraryPort,
                connectTimeoutMs,
                readTimeoutMs,
                retryMax,
                delays,
                frameMaxBytes,
                mock,
                HeaderMac.parseProtocolKeyHex(keyHex)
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
}
