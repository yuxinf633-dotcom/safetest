package com.netclass.library.kdc.config;

import com.netclass.library.common.crypto.CryptoMode;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.net.ExternalRateLimiter;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public final class KdcSettings {

    private final String bindHost;
    private final int bindPort;
    private final int frameMaxBytes;
    private final byte[] protocolKey;
    private final byte[] tgsMasterKeyMaterial;
    private final byte[] libraryMasterKeyMaterial;
    private final CryptoMode cryptoMode;
    private final String jdbcUrl;
    private final String jdbcUser;
    private final String jdbcPassword;
    private final ExternalRateLimiter externalRateLimiter;

    private KdcSettings(
            String bindHost,
            int bindPort,
            int frameMaxBytes,
            byte[] protocolKey,
            byte[] tgsMasterKeyMaterial,
            byte[] libraryMasterKeyMaterial,
            CryptoMode cryptoMode,
            String jdbcUrl,
            String jdbcUser,
            String jdbcPassword,
            ExternalRateLimiter externalRateLimiter
    ) {
        this.bindHost = bindHost;
        this.bindPort = bindPort;
        this.frameMaxBytes = frameMaxBytes;
        this.protocolKey = protocolKey;
        this.tgsMasterKeyMaterial = tgsMasterKeyMaterial;
        this.libraryMasterKeyMaterial = libraryMasterKeyMaterial;
        this.cryptoMode = cryptoMode;
        this.jdbcUrl = jdbcUrl;
        this.jdbcUser = jdbcUser;
        this.jdbcPassword = jdbcPassword;
        this.externalRateLimiter = externalRateLimiter;
    }

    public static KdcSettings load() throws IOException {
        Properties p = loadProperties();
        String bindHost = p.getProperty("kdc.bind.host", "0.0.0.0");
        int bindPort = Integer.parseInt(p.getProperty("kdc.bind.port", "8888"));
        int frameMax = Integer.parseInt(p.getProperty("frame.max.bytes", "1048576"));
        CryptoMode cryptoMode = CryptoMode.parse(p.getProperty("crypto.mode", "aes"));
        String keyHex = p.getProperty(
                "protocol.key.hex",
                "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");
        String tgsHex = p.getProperty(
                "kdc.tgs.master.key.hex",
                "c1c2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");
        String libHex = p.getProperty(
                "kdc.library.master.key.hex",
                "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");
        int extMax = Integer.parseInt(p.getProperty("external.rate.max", "30"));
        long extWindowMs = Long.parseLong(p.getProperty("external.rate.window.ms", "60000"));
        return new KdcSettings(
                bindHost,
                bindPort,
                frameMax,
                HeaderMac.parseProtocolKeyHex(keyHex),
                HeaderMac.parseProtocolKeyHex(tgsHex),
                HeaderMac.parseProtocolKeyHex(libHex),
                cryptoMode,
                p.getProperty("jdbc.url", "").trim(),
                p.getProperty("jdbc.user", "root"),
                p.getProperty("jdbc.password", ""),
                new ExternalRateLimiter(extMax, extWindowMs)
        );
    }

    private static Properties loadProperties() throws IOException {
        Properties p = new Properties();
        try (InputStream in = KdcSettings.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                p.load(in);
            }
        }
        try (InputStream in = KdcSettings.class.getClassLoader().getResourceAsStream("application-local.properties")) {
            if (in != null) {
                p.load(in);
            }
        }
        return p;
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

    public byte[] tgsMasterKey() {
        return SessionCrypto.masterKeyForMode(tgsMasterKeyMaterial, cryptoMode);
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
}
