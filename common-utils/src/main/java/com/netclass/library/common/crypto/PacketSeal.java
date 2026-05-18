package com.netclass.library.common.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;

import static com.netclass.library.common.ProtocolConstants.ALGO_AES;
import static com.netclass.library.common.ProtocolConstants.HEADER_LENGTH;
import static com.netclass.library.common.ProtocolConstants.HEADER_MAC_PREFIX_LENGTH;
import static java.nio.ByteOrder.BIG_ENDIAN;

/**
 * Encrypt-then-MAC session payload: {@code IV || AES-CBC ciphertext || HMAC-SHA256(32)}.
 * Full-frame variant matches design doc §3.4.1 (24-byte header + sealed body).
 */
public final class PacketSeal {

    public static final int MAC_LENGTH_BYTES = 32;
    public static final int MIN_SEALED_PAYLOAD_BYTES = AesCbcPkcs5.IV_LENGTH_BYTES + 16 + MAC_LENGTH_BYTES;

    private static final String HMAC_ALG = "HmacSHA256";

    private PacketSeal() {
    }

    /** Seal plaintext with session key (AES EtM blob, no outer header). */
    public static byte[] sealPayload(byte[] plaintext, byte[] sessionKey) {
        byte[] ivCipher = AesCbcPkcs5.encrypt(plaintext, sessionKey);
        byte[] mac = hmacSha256(ivCipher, sessionKey);
        byte[] out = new byte[ivCipher.length + MAC_LENGTH_BYTES];
        System.arraycopy(ivCipher, 0, out, 0, ivCipher.length);
        System.arraycopy(mac, 0, out, ivCipher.length, MAC_LENGTH_BYTES);
        return out;
    }

    public static byte[] unsealPayload(byte[] sealed, byte[] sessionKey) throws GeneralSecurityException {
        if (sealed == null || sealed.length < MIN_SEALED_PAYLOAD_BYTES) {
            throw new GeneralSecurityException("sealed payload too short");
        }
        int macStart = sealed.length - MAC_LENGTH_BYTES;
        byte[] ivCipher = Arrays.copyOfRange(sealed, 0, macStart);
        byte[] macOnWire = Arrays.copyOfRange(sealed, macStart, sealed.length);
        byte[] macCalc = hmacSha256(ivCipher, sessionKey);
        if (!MessageDigest.isEqual(macOnWire, macCalc)) {
            throw new SecurityException("ERR_MAC_INVALID: PacketSeal HMAC mismatch");
        }
        return AesCbcPkcs5.decrypt(ivCipher, sessionKey);
    }

    /**
     * Build a complete on-wire frame: 24-byte header + {@link #sealPayload(byte[], byte[])} body.
     */
    public static byte[] buildFrame(
            byte msgType,
            byte flagsByte,
            int sequence,
            long timestampMillis,
            byte[] plaintextPayload,
            byte[] sessionKey,
            byte[] protocolKeyForHeaderMac
    ) {
        byte[] sealedBody = sealPayload(plaintextPayload == null ? new byte[0] : plaintextPayload, sessionKey);
        int totalLen = HEADER_LENGTH + sealedBody.length;
        if (totalLen > 0xffff) {
            throw new IllegalArgumentException("frame too large");
        }

        ByteBuffer prefix = ByteBuffer.allocate(HEADER_MAC_PREFIX_LENGTH).order(BIG_ENDIAN);
        prefix.putShort((short) (totalLen & 0xffff));
        prefix.put(msgType);
        prefix.put(flagsByte);
        prefix.put(ALGO_AES);
        prefix.put((byte) 0);
        prefix.put((byte) 0);
        prefix.put((byte) 0);
        prefix.putInt(sequence);
        byte[] prefixArr = prefix.array();

        byte[] headerMac = com.netclass.library.common.packet.HeaderMac.sign(prefixArr, protocolKeyForHeaderMac);
        byte[] frame = new byte[totalLen];
        System.arraycopy(prefixArr, 0, frame, 0, HEADER_MAC_PREFIX_LENGTH);
        System.arraycopy(headerMac, 0, frame, HEADER_MAC_PREFIX_LENGTH, headerMac.length);
        System.arraycopy(sealedBody, 0, frame, HEADER_LENGTH, sealedBody.length);
        return frame;
    }

    public static byte[] verifyFrameAndUnseal(byte[] frame, byte[] sessionKey, byte[] protocolKeyForHeaderMac)
            throws GeneralSecurityException {
        if (frame.length < HEADER_LENGTH + MIN_SEALED_PAYLOAD_BYTES) {
            throw new GeneralSecurityException("frame too short for PacketSeal");
        }
        byte[] prefix = Arrays.copyOfRange(frame, 0, HEADER_MAC_PREFIX_LENGTH);
        byte[] macOnWire = Arrays.copyOfRange(frame, HEADER_MAC_PREFIX_LENGTH, HEADER_LENGTH);
        byte[] macCalc = com.netclass.library.common.packet.HeaderMac.sign(prefix, protocolKeyForHeaderMac);
        if (!MessageDigest.isEqual(macOnWire, macCalc)) {
            throw new SecurityException("ERR_MAC_INVALID: header HMAC mismatch");
        }
        byte[] sealedBody = Arrays.copyOfRange(frame, HEADER_LENGTH, frame.length);
        return unsealPayload(sealedBody, sessionKey);
    }

    private static byte[] hmacSha256(byte[] data, byte[] key) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(AesCbcPkcs5.normalizeKey(key), HMAC_ALG));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
