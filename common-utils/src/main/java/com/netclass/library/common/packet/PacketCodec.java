/**
 * PacketCodec - 24 字节固定帧头组帧与校验
 *
 * 帧结构：[12 字节前缀（含长度/msgType/flags/algo/seq）][12 字节 HMAC 标签][JSON payload]
 * 三端 protocol.key.hex 必须一致，否则对端 ERR_MAC_INVALID 或静默丢包。
 */
package com.netclass.library.common.packet;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;

import static com.netclass.library.common.ProtocolConstants.ALGO_DES;
import static com.netclass.library.common.ProtocolConstants.HEADER_LENGTH;
import static com.netclass.library.common.ProtocolConstants.HEADER_MAC_PREFIX_LENGTH;
import static java.nio.ByteOrder.BIG_ENDIAN;

public final class PacketCodec {

    private PacketCodec() {
    }

    /**
     * 组包函数：组装完整帧（帧头 prefix+mac + payload）
     *
     * @param totalBodyLength 须等于 HEADER_LENGTH + payload.length
     * @param flagsByte       bit0=1 表示外网（影响限流等）
     * @param protocolKey     与三端配置 protocol.key.hex 解析结果一致
     */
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

    /** 解包函数：校验帧头 MAC 并返回 JSON payload 字节 */
    public static byte[] verifyAndExtractPayload(byte[] frameBody, byte[] protocolKey) {
        if (frameBody.length < HEADER_LENGTH) {
            throw new IllegalArgumentException("frame too short");
        }
        // 取协议头，参与 MAC 计算的帧头前半部分（前 12 字节）
        byte[] prefix = Arrays.copyOfRange(frameBody, 0, HEADER_MAC_PREFIX_LENGTH);
        // 从帧头里取出对方发来的 MAC（12 到 24 字节）
        byte[] macOnWire = Arrays.copyOfRange(frameBody, HEADER_MAC_PREFIX_LENGTH, HEADER_LENGTH);
        // 用收到的协议头 prefix 和本地 protocolKey 再算一遍 MAC
        byte[] macCalc = HeaderMac.sign(prefix, protocolKey);
        if (!MessageDigest.isEqual(macOnWire, macCalc)) {
            throw new SecurityException("ERR_MAC_INVALID: header integrity check failed");
        }
        // 返回第 24 字节之后的 payload
        return Arrays.copyOfRange(frameBody, HEADER_LENGTH, frameBody.length);
    }

    /** 读取帧头中的 totalBodyLength 字段（大端 uint16） */
    public static int readTotalBodyLengthField(byte[] frameBody) {
        if (frameBody.length < 2) {
            throw new IllegalArgumentException("frame too short");
        }
        return Short.toUnsignedInt(ByteBuffer.wrap(frameBody).order(BIG_ENDIAN).getShort(0));
    }

    /** 读取消息类型字节（偏移 2） */
    public static byte readMsgType(byte[] frameBody) {
        return frameBody[2];
    }

    /** flags 字节：bit0=1 表示外网 */
    public static byte flags(boolean externalNetwork) {
        return externalNetwork ? (byte) 0x01 : (byte) 0x00;
    }

    /** 课设固定 DES */
    public static byte algoDefault() {
        return ALGO_DES;
    }
}
