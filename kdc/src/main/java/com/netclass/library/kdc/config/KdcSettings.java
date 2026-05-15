package com.netclass.library.kdc.config;

import com.netclass.library.common.crypto.DesCbcPkcs5;
import com.netclass.library.common.packet.HeaderMac;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Properties;

public final class KdcSettings {

    private final String bindHost;
    private final int bindPort;
    private final int frameMaxBytes;
    private final byte[] protocolKey;
    private final byte[] tgsMasterKey;
    private final byte[] libraryMasterKey;

    private KdcSettings(
            String bindHost,
            int bindPort,
            int frameMaxBytes,
            byte[] protocolKey,
            byte[] tgsMasterKey,
            byte[] libraryMasterKey
    ) {
        this.bindHost = bindHost;
        this.bindPort = bindPort;
        this.frameMaxBytes = frameMaxBytes;
        this.protocolKey = protocolKey;
        this.tgsMasterKey = tgsMasterKey;
        this.libraryMasterKey = libraryMasterKey;
    }

    public static KdcSettings load() throws IOException {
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

        String bindHost = p.getProperty("kdc.bind.host", "0.0.0.0");
        int bindPort = Integer.parseInt(p.getProperty("kdc.bind.port", "8888"));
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
        return new KdcSettings(
                bindHost,
                bindPort,
                frameMax,
                HeaderMac.parseProtocolKeyHex(keyHex),
                firstDesKey8(HeaderMac.parseProtocolKeyHex(tgsHex), "kdc.tgs.master.key.hex"),
                firstDesKey8(HeaderMac.parseProtocolKeyHex(libHex), "kdc.library.master.key.hex")
        );
    }

    /** DES requires 8-byte keys; if hex expands to more bytes, use the first 8 (align with 16-hex DES keys). */
    private static byte[] firstDesKey8(byte[] parsed, String propertyName) {
        if (parsed.length == DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return parsed;
        }
        if (parsed.length > DesCbcPkcs5.KEY_LENGTH_BYTES) {
            return Arrays.copyOf(parsed, DesCbcPkcs5.KEY_LENGTH_BYTES);
        }
        throw new IllegalArgumentException(propertyName + " must decode to at least 8 bytes (16 hex chars) for DES");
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

    /** 8-byte DES key used to encrypt TGT blobs. */
    public byte[] tgsMasterKey() {
        return tgsMasterKey;
    }

    /** 8-byte DES key shared with Library Server for ST encryption. */
    public byte[] libraryMasterKey() {
        return libraryMasterKey;
    }
}
