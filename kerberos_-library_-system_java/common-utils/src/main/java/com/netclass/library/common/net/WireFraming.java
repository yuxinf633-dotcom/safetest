package com.netclass.library.common.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * TCP framing: 2-byte big-endian unsigned length of the following frame body (header + payload).
 */
public final class WireFraming {

    private WireFraming() {
    }

    public static void writeFrame(OutputStream out, byte[] frameBody) throws IOException {
        if (frameBody.length > 0xffff) {
            throw new IllegalArgumentException("frame exceeds uint16 length");
        }
        DataOutputStream data = new DataOutputStream(out);
        data.writeShort((short) (frameBody.length & 0xffff));
        data.write(frameBody);
        data.flush();
    }

    public static byte[] readFrame(InputStream in, int maxFrameBytes) throws IOException {
        DataInputStream data = new DataInputStream(in);
        int length = data.readUnsignedShort();
        if (length > maxFrameBytes) {
            throw new IOException("frame length too large: " + length);
        }
        byte[] body = new byte[length];
        readFully(data, body, 0, length);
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
