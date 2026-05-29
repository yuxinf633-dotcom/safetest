/**
 * WireFraming - TCP 长度前缀分帧
 *
 * 线上格式：[2 字节大端长度 N][N 字节 frameBody]
 * frameBody = PacketCodec 组好的「24 字节头 + JSON」。
 */
package com.netclass.library.common.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class WireFraming {

    private WireFraming() {
    }

    /** 发送一帧：先写 uint16 长度，再写 body（发包函数） */
    public static void writeFrame(OutputStream out, byte[] frameBody) throws IOException {
        if (frameBody.length > 0xffff) {    // 如果这一包超过 65535 字节，就不允许发送
            throw new IllegalArgumentException("frame exceeds uint16 length");
        }
        DataOutputStream data = new DataOutputStream(out);// 把普通 OutputStream 包一层 DataOutputStream
        data.writeShort((short) (frameBody.length & 0xffff));// 写 2 字节长度，告诉对方这一包有多长
        data.write(frameBody);  // 写 frameBody 内容（协议头＋mac＋payload）
        data.flush();   // 强制把缓冲区里的数据推出去
    }

    /** 读取一帧；超过 maxFrameBytes 抛异常防大包攻击（收包函数） */
    public static byte[] readFrame(InputStream in, int maxFrameBytes) throws IOException {
        DataInputStream data = new DataInputStream(in);// 包装成 DataInputStream，方便读取二进制基本类型
        int length = data.readUnsignedShort();// 读 frameBody 长度，就是那两字节的信息
        if (length > maxFrameBytes) {
            throw new IOException("frame length too large: " + length);
        }
        byte[] body = new byte[length];     // 根据刚才读到的长度，创建一个数组
        readFully(data, body, 0, length);   // 循环读满 length 字节（TCP 是流式传输）
        return body;
    }

    private static void readFully(InputStream in, byte[] buf, int off, int len) throws IOException {
        int got = 0;
        while (got < len) {
            int n = in.read(buf, off + got, len - got);
            if (n < 0) {
                throw new IOException("unexpected end of stream");
            }
            got += n;
        }
    }
}
