package com.netclass.library.common.dto;

/**
 * AuthenticatorDto - Kerberos 认证器明文（TGS/AP 发送前用会话密钥 DES 加密）
 *
 * @param clientId  用户 ID
 * @param timestamp 毫秒时间戳（Server 校验时间窗）
 * @param sequence  递增序号（防重放，AP 重试须换新序号）
 */
public record AuthenticatorDto(
        String clientId,
        long timestamp,
        int sequence
) {
}
