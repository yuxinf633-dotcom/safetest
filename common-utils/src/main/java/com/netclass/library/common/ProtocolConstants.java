package com.netclass.library.common;

/**
 * Cross-node constants. Align additions with the design document enum figures.
 */
public final class ProtocolConstants {

    public static final int HEADER_LENGTH = 24;
    public static final int HEADER_MAC_PREFIX_LENGTH = 12;
    public static final int HEADER_MAC_TAG_LENGTH = 12;

    /** DES for Reserved algorithm byte. */
    public static final byte ALGO_DES = 0x01;

    public static final byte MSG_AS_REQ = 0x01;
    public static final byte MSG_AS_REP = 0x02;
    public static final byte MSG_TGS_REQ = 0x03;
    public static final byte MSG_TGS_REP = 0x04;
    public static final byte MSG_AP_REQ = 0x05;
    public static final byte MSG_AP_REP = 0x06;
    public static final byte MSG_ERR = 0x07;
    public static final byte MSG_REGISTER_REQ = 0x08;
    public static final byte MSG_REGISTER_REP = 0x09;
    public static final byte MSG_KDC_ADMIN_REQ = 0x0A;
    public static final byte MSG_KDC_ADMIN_REP = 0x0B;

    private ProtocolConstants() {
    }
}
