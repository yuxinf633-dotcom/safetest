/**
 * KerberosSession - Kerberos会话状态管理
 * 
 * 功能：
 * 1. 存储TGT（票据授权票据）和ST（服务票据）
 * 2. 存储会话密钥（kcTgs用于TGS通信，kcV用于服务通信）
 * 3. 存储用户信息和权限级别
 * 4. 存储票据过期时间
 * 5. 存储协议交互的密文（用于调试和展示）
 * 
 * 设计特点：
 * - 使用volatile关键字保证多线程可见性
 * - 所有字段可读写（不像配置类那样不可变）
 * - 提供clear()方法重置会话
 */
package com.netclass.library.client.session;

/**
 * 客户端Kerberos会话状态
 * 包含：票据、会话密钥和协议密文缓存
 * 
 * 线程安全：使用volatile保证可见性
 */
public final class KerberosSession {

    // ========== 认证信息 ==========
    private volatile String lastAsRepJson;      // AS响应原始JSON（用于调试）
    private volatile String sessionUserId;       // 当前登录的用户ID
    
    // ========== TGT相关（AS阶段获取） ==========
    private volatile String ticketTgt;           // TGT票据（Ticket Granting Ticket）
    private volatile byte[] kcTgs;               // TGS会话密钥（用于与KDC通信）
    
    // ========== ST相关（TGS阶段获取） ==========
    private volatile String ticketSt;            // ST票据（Service Ticket）
    private volatile byte[] kcV;                // 服务会话密钥（用于与Library Server通信）
    
    // ========== 用户信息 ==========
    private volatile int userLevel;              // 用户权限级别（1-普通读者，2-馆员，3-管理员）
    
    // ========== 票据过期时间 ==========
    private volatile long tgtExpireAtMillis;     // TGT过期时间戳（毫秒）
    private volatile long stExpireAtMillis;      // ST过期时间戳（毫秒）
    
    // ========== 协议密文缓存（用于调试面板展示） ==========
    private volatile String wireAsEncPartB64;           // AS阶段：加密部分（Base64）
    private volatile String wireTgsAuthenticatorB64;    // TGS阶段：认证器（Base64）
    private volatile String wireTgsEncPartB64;          // TGS阶段：加密部分（Base64）
    private volatile String wireApAuthenticatorB64;     // AP阶段：认证器（Base64）
    private volatile String wireApBusinessPayloadB64;   // AP阶段：业务负载（Base64）
    private volatile String wireApRepEncResponseB64;    // AP阶段：加密响应（Base64）

    // ========== AP 阶段 RSA 不可否认（用于密文弹窗展示） ==========
    private volatile String apClientCanonical;          // 客户端待签规范化串
    private volatile String apClientSignature;          // clientSignature（Base64）
    private volatile String apServerCanonical;          // 服务端待签规范化串
    private volatile String apServerSignature;          // serverSignature（Base64）
    private volatile String apServerVerifyStatus;       // 客户端验签结果说明

    /**
     * 清空所有会话数据
     * 用于：用户登出、切换账号、会话失效时
     */
    public void clear() {
        // 认证信息
        lastAsRepJson = null;
        sessionUserId = null;
        
        // TGT相关
        ticketTgt = null;
        kcTgs = null;
        
        // ST相关
        ticketSt = null;
        kcV = null;
        
        // 用户信息
        userLevel = 0;
        
        // 过期时间
        tgtExpireAtMillis = 0L;
        stExpireAtMillis = 0L;
        
        // 密文缓存
        wireAsEncPartB64 = null;
        wireTgsAuthenticatorB64 = null;
        wireTgsEncPartB64 = null;
        wireApAuthenticatorB64 = null;
        wireApBusinessPayloadB64 = null;
        wireApRepEncResponseB64 = null;

        apClientCanonical = null;
        apClientSignature = null;
        apServerCanonical = null;
        apServerSignature = null;
        apServerVerifyStatus = null;
    }
    
    /**
     * 获取最后一次AS响应的JSON字符串
     * 用于调试：查看KDC返回的原始数据
     */
    public String lastAsRepJson() {
        return lastAsRepJson;
    }

    public void setLastAsRepJson(String lastAsRepJson) {
        this.lastAsRepJson = lastAsRepJson;
    }

    /**
     * 获取当前会话的用户ID
     */
    public String sessionUserId() {
        return sessionUserId;
    }

    /** 设置当前登录用户 ID */
    public void setSessionUserId(String sessionUserId) {
        this.sessionUserId = sessionUserId;
    }

    /**
     * 获取TGT票据（Ticket Granting Ticket）
     * TGT用于向KDC申请服务票据（ST）
     */
    public String ticketTgt() {
        return ticketTgt;
    }

    /** 保存 TGT 票据 */
    public void setTicketTgt(String ticketTgt) {
        this.ticketTgt = ticketTgt;
    }

    /**
     * 获取TGS会话密钥（kcTgs）
     * 用于加密/解密与KDC的TGS通信
     * 名称含义：kc = key client, Tgs = Ticket Granting Service
     */
    public byte[] kcTgs() {
        return kcTgs;
    }

    /** 保存 TGS 会话密钥 Kc_tgs */
    public void setKcTgs(byte[] kcTgs) {
        this.kcTgs = kcTgs;
    }

    /**
     * 获取ST票据（Service Ticket）
     * ST用于向具体的应用服务（Library Server）发起请求
     */
    public String ticketSt() {
        return ticketSt;
    }

    /** 保存 ST 服务票据 */
    public void setTicketSt(String ticketSt) {
        this.ticketSt = ticketSt;
    }

    /**
     * 获取服务会话密钥（kcV）
     * 用于加密/解密与Library Server的AP通信
     * 名称含义：kc = key client, V = service (application server)
     */
    public byte[] kcV() {
        return kcV;
    }

    /** 保存服务会话密钥 Kc_v */
    public void setKcV(byte[] kcV) {
        this.kcV = kcV;
    }

    /**
     * 获取用户权限级别
     * 1-普通读者，2-图书馆馆员，3-超级管理员
     */
    public int userLevel() {
        return userLevel;
    }

    /** 保存用户权限级别 */
    public void setUserLevel(int userLevel) {
        this.userLevel = userLevel;
    }

    /**
     * 获取TGT过期时间（毫秒时间戳）
     * 过期后需要重新执行AS认证
     */
    public long tgtExpireAtMillis() {
        return tgtExpireAtMillis;
    }

    /** 保存 TGT 过期时间 */
    public void setTgtExpireAtMillis(long tgtExpireAtMillis) {
        this.tgtExpireAtMillis = tgtExpireAtMillis;
    }

    /**
     * 获取ST过期时间（毫秒时间戳）
     * 过期后需要重新执行TGS认证
     * 如果启用了stAutoRenew，会自动续租
     */
    public long stExpireAtMillis() {
        return stExpireAtMillis;
    }

    /** 保存 ST 过期时间 */
    public void setStExpireAtMillis(long stExpireAtMillis) {
        this.stExpireAtMillis = stExpireAtMillis;
    }

    // ========== 协议密文缓存（用于调试面板） ==========
    
    /**
     * AS阶段加密部分（Base64编码）
     * AS_REP消息中的加密数据
     */
    public String wireAsEncPartB64() {
        return wireAsEncPartB64;
    }

    /** 缓存 AS encPart 密文（调试面板） */
    public void setWireAsEncPartB64(String wireAsEncPartB64) {
        this.wireAsEncPartB64 = wireAsEncPartB64;
    }

    /**
     * TGS阶段认证器（Base64编码）
     * TGS_REQ消息中的认证器，使用kcTgs加密
     */
    public String wireTgsAuthenticatorB64() {
        return wireTgsAuthenticatorB64;
    }

    /** 缓存 TGS Authenticator 密文 */
    public void setWireTgsAuthenticatorB64(String wireTgsAuthenticatorB64) {
        this.wireTgsAuthenticatorB64 = wireTgsAuthenticatorB64;
    }

    /**
     * TGS阶段加密部分（Base64编码）
     * TGS_REP消息中的加密数据
     */
    public String wireTgsEncPartB64() {
        return wireTgsEncPartB64;
    }

    /** 缓存 TGS encPart 密文 */
    public void setWireTgsEncPartB64(String wireTgsEncPartB64) {
        this.wireTgsEncPartB64 = wireTgsEncPartB64;
    }

    /**
     * AP阶段认证器（Base64编码）
     * AP_REQ消息中的认证器，使用kcV加密
     */
    public String wireApAuthenticatorB64() {
        return wireApAuthenticatorB64;
    }

    /** 缓存 AP Authenticator 密文 */
    public void setWireApAuthenticatorB64(String wireApAuthenticatorB64) {
        this.wireApAuthenticatorB64 = wireApAuthenticatorB64;
    }

    /**
     * AP阶段业务负载（Base64编码）
     * 实际发送的业务请求数据
     */
    public String wireApBusinessPayloadB64() {
        return wireApBusinessPayloadB64;
    }

    /** 缓存 AP businessPayload 密文 */
    public void setWireApBusinessPayloadB64(String wireApBusinessPayloadB64) {
        this.wireApBusinessPayloadB64 = wireApBusinessPayloadB64;
    }

    /**
     * AP阶段加密响应（Base64编码）
     * AP_REP消息中的加密响应数据
     */
    public String wireApRepEncResponseB64() {
        return wireApRepEncResponseB64;
    }

    /** 缓存 AP_REP encResponse 密文 */
    public void setWireApRepEncResponseB64(String wireApRepEncResponseB64) {
        this.wireApRepEncResponseB64 = wireApRepEncResponseB64;
    }

    /** 最近一次 AP_REQ 的 RSA 待签规范化串 */
    public String apClientCanonical() {
        return apClientCanonical;
    }

    public void setApClientCanonical(String apClientCanonical) {
        this.apClientCanonical = apClientCanonical;
    }

    /** 最近一次 AP_REQ 的 clientSignature（线路明文 Base64） */
    public String apClientSignature() {
        return apClientSignature;
    }

    public void setApClientSignature(String apClientSignature) {
        this.apClientSignature = apClientSignature;
    }

    /** 最近一次 AP_REP 的 RSA 待签规范化串 */
    public String apServerCanonical() {
        return apServerCanonical;
    }

    public void setApServerCanonical(String apServerCanonical) {
        this.apServerCanonical = apServerCanonical;
    }

    /** 最近一次 AP_REP 的 serverSignature（线路明文 Base64） */
    public String apServerSignature() {
        return apServerSignature;
    }

    public void setApServerSignature(String apServerSignature) {
        this.apServerSignature = apServerSignature;
    }

    /** 客户端对 serverSignature 的验签结果（如「通过」或失败原因） */
    public String apServerVerifyStatus() {
        return apServerVerifyStatus;
    }

    public void setApServerVerifyStatus(String apServerVerifyStatus) {
        this.apServerVerifyStatus = apServerVerifyStatus;
    }
}