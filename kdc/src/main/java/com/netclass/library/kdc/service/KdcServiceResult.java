package com.netclass.library.kdc.service;

// KDC 服务处理结果的不可变载体，包含响应载荷与消息类型
public record KdcServiceResult(byte[] payload, byte msgType) {
}
