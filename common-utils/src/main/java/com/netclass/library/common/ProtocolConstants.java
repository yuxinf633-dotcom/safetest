/**
 * ProtocolConstants - 协议常量定义
 * 
 * 作用：
 * 1. 定义消息帧的固定长度（24字节头部）
 * 2. 定义MAC（消息认证码）的长度
 * 3. 定义加密算法标识
 * 4. 定义所有消息类型代码
 * 
 * 这些常量在客户端、KDC、Library Server之间必须完全一致
 */
package com.netclass.library.common;

/**
 * Cross-node constants. Align additions with the design document enum figures.
 */
public final class ProtocolConstants {
    //①协议长度头
    public static final int HEADER_LENGTH = 24;              // 协议帧头部总长度（24字节）
    public static final int HEADER_MAC_PREFIX_LENGTH = 12;   // MAC前缀长度（12字节）
    public static final int HEADER_MAC_TAG_LENGTH = 12;      // MAC标签长度（12字节）

    // ②DES加密算法标识
    public static final byte ALGO_DES = 0x01;

//③定义消息类型
// AS阶段（Authentication Service）
public static final byte MSG_AS_REQ = 0x01;  // AS请求（客户端→KDC）
public static final byte MSG_AS_REP = 0x02;  // AS响应（KDC→客户端）

// TGS阶段（Ticket Granting Service）
public static final byte MSG_TGS_REQ = 0x03; // TGS请求（客户端→KDC）
public static final byte MSG_TGS_REP = 0x04; // TGS响应（KDC→客户端）

// AP阶段（Application Service）
public static final byte MSG_AP_REQ = 0x05;  // AP请求（客户端→Library Server）
public static final byte MSG_AP_REP = 0x06;  // AP响应（Library Server→客户端）

// 通用消息
public static final byte MSG_ERR = 0x07;     // 错误消息

// 注册消息（扩展功能）
public static final byte MSG_REGISTER_REQ = 0x08;  // 注册请求
public static final byte MSG_REGISTER_REP = 0x09;  // 注册响应

// KDC管理员消息（扩展功能）
public static final byte MSG_KDC_ADMIN_REQ = 0x0A; // KDC管理员请求
public static final byte MSG_KDC_ADMIN_REP = 0x0B; // KDC管理员响应

    private ProtocolConstants() {
    }
}
