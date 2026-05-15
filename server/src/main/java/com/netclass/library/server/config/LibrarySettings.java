package com.netclass.library.server.config;

import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Properties;

public final class LibrarySettings {

    private final String bindHost;
    private final int bindPort;
    private final int frameMaxBytes;
    private final byte[] protocolKey;
    private final byte[] libraryMasterKey;

    private LibrarySettings(
            String bindHost,
            int bindPort,
            int frameMaxBytes,
            byte[] protocolKey,
            byte[] libraryMasterKey
    ) {
        this.bindHost = bindHost;
        this.bindPort = bindPort;
        this.frameMaxBytes = frameMaxBytes;
        this.protocolKey = protocolKey;
        this.libraryMasterKey = libraryMasterKey;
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
        String bindHost = p.getProperty("library.bind.host", "0.0.0.0");
        int bindPort = Integer.parseInt(p.getProperty("library.bind.port", "9999"));
        int frameMax = Integer.parseInt(p.getProperty("frame.max.bytes", "1048576"));
        String keyHex = p.getProperty(
                "protocol.key.hex",
                "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");
        String libraryMasterHex = p.getProperty(
                "library.master.key.hex",
                "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");
        return new LibrarySettings(
                bindHost,
                bindPort,
                frameMax,
                HeaderMac.parseProtocolKeyHex(keyHex),
                firstDesKey8(HeaderMac.parseProtocolKeyHex(libraryMasterHex), "library.master.key.hex")
        );
    }

    private static byte[] firstDesKey8(byte[] parsed, String propertyName) {
        if (parsed.length == DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return parsed;
        }
        if (parsed.length > DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(parsed, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException(propertyName + " must decode to at least 8 bytes for DES");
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
        return libraryMasterKey;
    }
}
