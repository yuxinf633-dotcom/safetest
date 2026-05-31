package com.netclass.library.kdc.config;

import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.net.ExternalRateLimiter;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Properties;

public final class KdcSettings {

    public enum Role {
        ALL,
        AS,
        TGS;

        static Role parse(String value) {
            if (value == null || value.isBlank()) {
                return autoDetect();
            }
            return switch (value.trim().toLowerCase()) {
                case "all" -> ALL;
                case "as" -> AS;
                case "tgs" -> TGS;
                case "auto" -> autoDetect();
                default -> throw new IllegalArgumentException("Unsupported kdc.role: " + value);
            };
        }

        public boolean acceptsAsMessages() {
            return this == ALL || this == AS;
        }

        public boolean acceptsTgsMessages() {
            return this == ALL || this == TGS;
        }

        private static Role autoDetect() {
            try {
                var interfaces = NetworkInterface.getNetworkInterfaces();
                while (interfaces.hasMoreElements()) {
                    NetworkInterface ni = interfaces.nextElement();
                    var addresses = ni.getInetAddresses();
                    while (addresses.hasMoreElements()) {
                        InetAddress address = addresses.nextElement();
                        String ip = address.getHostAddress();
                        if ("192.168.129.239".equals(ip)) {
                            return AS;
                        }
                        if ("192.168.129.224".equals(ip)) {
                            return TGS;
                        }
                    }
                }
            } catch (Exception ignored) {
                // Unknown machine: keep old single-machine behavior.
            }
            return ALL;
        }
    }

    private final String bindHost;
    private final int bindPort;
    private final Role role;
    private final int frameMaxBytes;
    private final byte[] protocolKey;
    private final byte[] tgsMasterKeyMaterial;
    private final byte[] libraryMasterKeyMaterial;
    private final String jdbcUrl;
    private final String jdbcUser;
    private final String jdbcPassword;
    private final ExternalRateLimiter externalRateLimiter;

    private KdcSettings(
            String bindHost,
            int bindPort,
            Role role,
            int frameMaxBytes,
            byte[] protocolKey,
            byte[] tgsMasterKeyMaterial,
            byte[] libraryMasterKeyMaterial,
            String jdbcUrl,
            String jdbcUser,
            String jdbcPassword,
            ExternalRateLimiter externalRateLimiter
    ) {
        this.bindHost = bindHost;
        this.bindPort = bindPort;
        this.role = role;
        this.frameMaxBytes = frameMaxBytes;
        this.protocolKey = protocolKey;
        this.tgsMasterKeyMaterial = tgsMasterKeyMaterial;
        this.libraryMasterKeyMaterial = libraryMasterKeyMaterial;
        this.jdbcUrl = jdbcUrl;
        this.jdbcUser = jdbcUser;
        this.jdbcPassword = jdbcPassword;
        this.externalRateLimiter = externalRateLimiter;
    }

    public static KdcSettings load() throws IOException {
        Properties p = loadProperties();
        applyRuntimeOverrides(p);
        applyDemoDatabaseFallback(p);
        String bindHost = p.getProperty("kdc.bind.host", "0.0.0.0");
        int bindPort = Integer.parseInt(p.getProperty("kdc.bind.port", "8888"));
        Role role = Role.parse(p.getProperty("kdc.role", "all"));
        int frameMax = Integer.parseInt(p.getProperty("frame.max.bytes", "1048576"));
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
                role,
                frameMax,
                HeaderMac.parseProtocolKeyHex(keyHex),
                HeaderMac.parseProtocolKeyHex(tgsHex),
                HeaderMac.parseProtocolKeyHex(libHex),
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

    private static void applyDemoDatabaseFallback(Properties p) {
        String url = p.getProperty("jdbc.url", "").trim();
        String password = p.getProperty("jdbc.password", "");
        if (url.isBlank() || url.contains("127.0.0.1") || url.contains("localhost") || password.isBlank()) {
            p.setProperty("jdbc.url",
                    "jdbc:mysql://192.168.129.224:3306/kerberos_library"
                            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai");
            p.setProperty("jdbc.user", "root");
            p.setProperty("jdbc.password", "123456");
        }
    }

    private static void applyRuntimeOverrides(Properties p) {
        overrideFromRuntime(p, "kdc.role", "KDC_ROLE");
        overrideFromRuntime(p, "kdc.bind.host", "KDC_BIND_HOST");
        overrideFromRuntime(p, "kdc.bind.port", "KDC_BIND_PORT");
        overrideFromRuntime(p, "jdbc.url", "KDC_JDBC_URL");
        overrideFromRuntime(p, "jdbc.user", "KDC_JDBC_USER");
        overrideFromRuntime(p, "jdbc.password", "KDC_JDBC_PASSWORD");
    }

    private static void overrideFromRuntime(Properties p, String propertyName, String envName) {
        String value = System.getProperty(propertyName);
        if (value == null || value.isBlank()) {
            value = System.getenv(envName);
        }
        if (value != null && !value.isBlank()) {
            p.setProperty(propertyName, value.trim());
        }
    }

    public String bindHost() {
        return bindHost;
    }

    public int bindPort() {
        return bindPort;
    }

    public Role role() {
        return role;
    }

    public int frameMaxBytes() {
        return frameMaxBytes;
    }

    public byte[] protocolKey() {
        return protocolKey;
    }

    public byte[] tgsMasterKey() {
        return SessionCrypto.masterKey(tgsMasterKeyMaterial);
    }

    public byte[] libraryMasterKey() {
        return SessionCrypto.masterKey(libraryMasterKeyMaterial);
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
