package com.netclass.library.server.config;

import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.crypto.RsaKeyResources;
import com.netclass.library.common.net.ExternalRateLimiter;
import com.netclass.library.common.net.NetworkChaos;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Properties;

public final class LibrarySettings {

    private final String bindHost;
    private final int bindPort;
    private final int frameMaxBytes;
    private final byte[] protocolKey;
    private final byte[] libraryMasterKeyMaterial;
    private final String jdbcUrl;
    private final String jdbcUser;
    private final String jdbcPassword;
    private final ExternalRateLimiter externalRateLimiter;
    private final NetworkChaos networkChaos;
    private final PrivateKey serverPrivateKey;
    private final PublicKey serverPublicKey;

    private LibrarySettings(
            String bindHost,
            int bindPort,
            int frameMaxBytes,
            byte[] protocolKey,
            byte[] libraryMasterKeyMaterial,
            String jdbcUrl,
            String jdbcUser,
            String jdbcPassword,
            ExternalRateLimiter externalRateLimiter,
            NetworkChaos networkChaos,
            PrivateKey serverPrivateKey,
            PublicKey serverPublicKey
    ) {
        this.bindHost = bindHost;
        this.bindPort = bindPort;
        this.frameMaxBytes = frameMaxBytes;
        this.protocolKey = protocolKey;
        this.libraryMasterKeyMaterial = libraryMasterKeyMaterial;
        this.jdbcUrl = jdbcUrl;
        this.jdbcUser = jdbcUser;
        this.jdbcPassword = jdbcPassword;
        this.externalRateLimiter = externalRateLimiter;
        this.networkChaos = networkChaos;
        this.serverPrivateKey = serverPrivateKey;
        this.serverPublicKey = serverPublicKey;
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
        applyRuntimeOverrides(p);
        int extMax = Integer.parseInt(p.getProperty("external.rate.max", "30"));
        long extWindowMs = Long.parseLong(p.getProperty("external.rate.window.ms", "60000"));
        double dropProb = Double.parseDouble(p.getProperty("network.drop.probability", "0"));
        long delayMs = Long.parseLong(p.getProperty("network.extra.delay.ms", "0"));
        String privatePem = readPem(p, "library.rsa.private.pem.path", "rsa-seed/server-private.pem");
        String publicPem = readPem(p, "library.rsa.public.pem.path", "rsa-seed/server-public.pem");
        PrivateKey privateKey;
        PublicKey publicKey;
        try {
            privateKey = RsaDigitalSignature.loadPrivateKeyPem(privatePem);
            publicKey = RsaDigitalSignature.loadPublicKeyPem(publicPem);
        } catch (GeneralSecurityException e) {
            throw new IOException("Invalid library RSA key material", e);
        }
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
                p.getProperty("jdbc.url", "").trim(),
                p.getProperty("jdbc.user", "root"),
                p.getProperty("jdbc.password", ""),
                new ExternalRateLimiter(extMax, extWindowMs),
                new NetworkChaos(dropProb, delayMs),
                privateKey,
                publicKey
        );
    }

    private static String readPem(Properties p, String propertyKey, String defaultResource) throws IOException {
        String configured = p.getProperty(propertyKey, "").trim();
        if (!configured.isBlank()) {
            if (configured.startsWith("classpath:")) {
                return readClasspath(LibrarySettings.class.getClassLoader(), configured.substring("classpath:".length()));
            }
            return java.nio.file.Files.readString(Path.of(configured), StandardCharsets.UTF_8);
        }
        return readClasspath(LibrarySettings.class.getClassLoader(), defaultResource);
    }

    private static void applyRuntimeOverrides(Properties p) {
        overrideFromRuntime(p, "library.bind.host", "LIBRARY_BIND_HOST");
        overrideFromRuntime(p, "library.bind.port", "LIBRARY_BIND_PORT");
        overrideFromRuntime(p, "jdbc.url", "LIBRARY_JDBC_URL");
        overrideFromRuntime(p, "jdbc.user", "LIBRARY_JDBC_USER");
        overrideFromRuntime(p, "jdbc.password", "LIBRARY_JDBC_PASSWORD");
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

    private static String readClasspath(ClassLoader loader, String resourcePath) throws IOException {
        try (InputStream in = loader.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return RsaKeyResources.readClasspathPem(resourcePath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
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

    public NetworkChaos networkChaos() {
        return networkChaos;
    }

    public PrivateKey serverPrivateKey() {
        return serverPrivateKey;
    }

    public PublicKey serverPublicKey() {
        return serverPublicKey;
    }
}
