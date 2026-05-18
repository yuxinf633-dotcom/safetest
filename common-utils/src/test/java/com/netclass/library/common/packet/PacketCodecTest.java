package com.netclass.library.common.packet;

import com.netclass.library.common.ProtocolConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PacketCodecTest {

    @Test
    void buildAndVerifyRoundTrip() throws Exception {
        byte[] key = HeaderMac.parseProtocolKeyHex(
                "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90");
        byte[] payload = "{\"userId\":\"alice\"}".getBytes();
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_AS_REQ,
                PacketCodec.flags(false),
                PacketCodec.algoDefault(),
                42,
                payload,
                key
        );
        byte[] extracted = PacketCodec.verifyAndExtractPayload(frame, key);
        assertArrayEquals(payload, extracted);
        assertEquals(ProtocolConstants.MSG_AS_REQ, PacketCodec.readMsgType(frame));
    }
}
