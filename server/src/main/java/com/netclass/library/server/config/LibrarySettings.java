package com.netclass.library.server.config;

import com.netclass.library.common.crypto.CryptoMode;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.net.ExternalRateLimiter;
import com.netclass.library.common.net.NetworkChaos;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public final class LibrarySettings {

    private final String bindHost;
    private final int bindPort;
    private final int frameMaxBytes;
    private final byte[] protocolKey;
    private final byte[] libraryMasterKeyMaterial;
    private final CryptoMode cryptoMode;
    private final String jdbcUrl;
    private final String jdbcUser;
    private final String jdbcPassword;
    private final ExternalRateLimiter externalRateLimiter;
    private final NetworkChaos networkChaos;

    private LibrarySettings(
            String bindHost,
            int bindPort,
            int frameMaxBytes,
            byte[] protocolKey,
            byte[] libraryMasterKeyMaterial,
            CryptoMode cryptoMode,
            String jdbcUrl,
            String jdbcUser,
            String jdbcPassword,
            ExternalRateLimiter externalRateLimiter,
            NetworkChaos networkChaos
    ) {
        this.bindHost = bindHost;
        this.bindPort = bindPort;
        this.frameMaxBytes = frameMaxBytes;
        this.protocolKey = protocolKey;
        this.libraryMasterKeyMaterial = libraryMasterKeyMaterial;
        this.cryptoMode = cryptoMode;
        this.jdbcUrl = jdbcUrl;
        this.jdbcUser = jdbcUser;
        this.jdbcPassword = jdbcPassword;
        this.externalRateLimiter = externalRateLimiter;
        this.networkChaos = networkChaos;
    }

    public static LibrarySettings load() throws IOException {
        Properties p = new Properties();
        try (InputStream in = LibrarySettings.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                p.load(in);
            }
        }
        try (InputStream in = LibrarySettings.class.getClassLoader().getResourceAsStream("application-local.properties")) {
            if (in != null) {
                p.load(in);
            }
        }
        CryptoMode cryptoMode = CryptoMode.parse(p.getProperty("crypto.mode", "aes"));
        int extMax = Integer.parseInt(p.getProperty("external.rate.max", "30"));
        long extWindowMs = Long.parseLong(p.getProperty("external.rate.window.ms", "60000"));
        double dropProb = Double.parseDouble(p.getProperty("network.drop.probability", "0"));
        long delayMs = Long.parseLong(p.getProperty("network.extra.delay.ms", "0"));
        return new LibrarySettings(
                p.getProperty("library.bind.host", "0.0.0.0"),
                Integer.parseInt(p.getProperty("library.bind.port", "9999")),
                Integer.parseInt(p.getProperty("frame.max.bytes", "1048576")),
                HeaderMac.parseProtocolKeyHex(p.getProperty(
                        "protocol.key.hex",
                        "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90")),
                HeaderMac.parseProtocolKeyHex(p.getProperty(
                        "library.master.key.hex",
                        "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90")),
                cryptoMode,
                p.getProperty("jdbc.url", "").trim(),
                p.getProperty("jdbc.user", "root"),
                p.getProperty("jdbc.password", ""),
                new ExternalRateLimiter(extMax, extWindowMs),
                new NetworkChaos(dropProb, delayMs)
        );
    }

    public String bindHost() {
        return bindHost;
    }

    public int bindPort() {
        return bindPort;
    }

    public int frameMaxBytes() {
        return frameMaxBytes;
    }

    public byte[] protocolKey() {
        return protocolKey;
    }

    public byte[] libraryMasterKey() {
        return SessionCrypto.masterKeyForMode(libraryMasterKeyMaterial, cryptoMode);
    }

    public CryptoMode cryptoMode() {
        return cryptoMode;
    }

    public String jdbcUrl() {
        return jdbcUrl;
    }

    public String jdbcUser() {
        return jdbcUser;
    }

    public String jdbcPassword() {
        return jdbcPassword;
    }

    public ExternalRateLimiter externalRateLimiter() {
        return externalRateLimiter;
    }

    public NetworkChaos networkChaos() {
        return networkChaos;
    }
}
