package com.netclass.library.common.packet;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;

import static com.netclass.library.common.ProtocolConstants.ALGO_DES;
import static com.netclass.library.common.ProtocolConstants.HEADER_LENGTH;
import static com.netclass.library.common.ProtocolConstants.HEADER_MAC_PREFIX_LENGTH;
import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * Builds and verifies the 24-byte fixed header (big-endian). Bytes 0–11 are signed; 12–23 hold the MAC tag.
 */
public final class PacketCodec {

    private PacketCodec() {
    }

    /**
     * @param totalBodyLength must equal {@code HEADER_LENGTH + payload.length} (used for sanity checks / logging)
     */
    //组包函数，组合header（协议头prefix＋mac）＋payload
    public static byte[] buildFrame(
            int totalBodyLength,
            byte msgType,
            byte flagsByte,
            byte algoByte,
            int sequence,
            byte[] payload,
            byte[] protocolKey
    ) {
        if (payload == null) {
            payload = new byte[0];
        }
        int expected = HEADER_LENGTH + payload.length;
        if (totalBodyLength != expected) {
            throw new IllegalArgumentException(
                    "totalBodyLength " + totalBodyLength + " != " + expected);
        }
        if (totalBodyLength > 0xffff) {
            throw new IllegalArgumentException("frame too large for uint16 length prefix");
        }

        ByteBuffer prefix = ByteBuffer.allocate(HEADER_MAC_PREFIX_LENGTH).order(BIG_ENDIAN);
        prefix.putShort((short) (totalBodyLength & 0xffff));
        prefix.put(msgType);
        prefix.put(flagsByte);
        prefix.put(algoByte);
        prefix.put((byte) 0);
        prefix.put((byte) 0);
        prefix.put((byte) 0);
        prefix.putInt(sequence);

        byte[] prefixArr = prefix.array();
        byte[] mac = HeaderMac.sign(prefixArr, protocolKey);

        ByteBuffer header = ByteBuffer.allocate(HEADER_LENGTH).order(BIG_ENDIAN);
        header.put(prefixArr);
        header.put(mac);

        byte[] frame = new byte[HEADER_LENGTH + payload.length];
        System.arraycopy(header.array(), 0, frame, 0, HEADER_LENGTH);
        System.arraycopy(payload, 0, frame, HEADER_LENGTH, payload.length);
        return frame;
    }

    //解包函数，验证＋提取payload
    public static byte[] verifyAndExtractPayload(byte[] frameBody, byte[] protocolKey) {
        if (frameBody.length < HEADER_LENGTH) {
            throw new IllegalArgumentException("frame too short");
        }
        //取协议头，参与 MAC 计算的帧头前半部分（前12字节）
        byte[] prefix = Arrays.copyOfRange(frameBody, 0, HEADER_MAC_PREFIX_LENGTH);
        //从帧头里取出对方发来的 MAC（12到24字节）
        byte[] macOnWire = Arrays.copyOfRange(frameBody, HEADER_MAC_PREFIX_LENGTH, HEADER_LENGTH);
        //用收到的协议头prefix和本地 protocolKey 再算一遍 MAC
        byte[] macCalc = HeaderMac.sign(prefix, protocolKey);
        if (!MessageDigest.isEqual(macOnWire, macCalc)) {
            throw new SecurityException("ERR_MAC_INVALID: header integrity check failed");
        }
        //返回第 24 字节之后的 payload
        return Arrays.copyOfRange(frameBody, HEADER_LENGTH, frameBody.length);
    }

    public static int readTotalBodyLengthField(byte[] frameBody) {
        if (frameBody.length < 2) {
            throw new IllegalArgumentException("frame too short");
        }
        return Short.toUnsignedInt(ByteBuffer.wrap(frameBody).order(BIG_ENDIAN).getShort(0));
    }

    public static byte readMsgType(byte[] frameBody) {
        return frameBody[2];
    }

    /** Convenience: network flag bit0 in flags byte — caller maps to 0x00 / 0x01. */
    public static byte flags(boolean externalNetwork) {
        return externalNetwork ? (byte) 0x01 : (byte) 0x00;
    }

    public static byte algoDefault() {
        return ALGO_DES;
    }
}
