/**
 * KerberosClientService - Kerberos客户端核心服务
 * 
 * 功能：
 * 1. AS认证：用户登录，获取TGT（票据授权票据）
 * 2. TGS认证：使用TGT获取ST（服务票据）
 * 3. AP请求：使用ST向Library Server发起业务请求
 * 4. ST自动续租：过期时自动重新获取
 * 5. 会话状态管理：保存票据、密钥、用户信息
 * 
 * 协议支持：
 * - DES加密
 * - 消息序列号防重放
 * - 认证器时间戳验证
 * - RSA数字签名（AP双向不可否认）
 */
package com.netclass.library.client.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.client.security.UserRsaKeyStore;
import com.netclass.library.client.session.KerberosSession;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.NonRepudiationCanonical;
import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ApRequestPayload;
import com.netclass.library.common.dto.ApResponsePayload;
import com.netclass.library.common.dto.ApiJson;
import com.netclass.library.common.dto.AsRequestPayload;
import com.netclass.library.common.dto.AuthenticatorDto;
import com.netclass.library.common.dto.BusinessRequest;
import com.netclass.library.common.dto.BusinessResultPayload;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.KdcAdminRequestPayload;
import com.netclass.library.common.dto.KdcAdminResponsePayload;
import com.netclass.library.common.dto.TgsRequestPayload;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Kerberos 客户端核心服务
 * 负责 AS / TGS / AP 全流程；票据、认证器、业务负载使用 DES 加密；AP 阶段附加 RSA 数字签名
 */
public final class KerberosClientService {

    // JSON序列化器
    private static final Gson GSON = new Gson();

    // 核心组件
    private final ClientSettings settings;      // 客户端配置
    private final TcpExchange tcp;              // TCP通信组件
    private final UserRsaKeyStore rsaKeyStore;  // 每用户 RSA 私钥（AP 客户端签名）
    private final KerberosSession session = new KerberosSession();  // 会话状态
    private final AtomicInteger seq = new AtomicInteger(1);        // 消息序列号（防重放）
    private final AtomicInteger authSequence = new AtomicInteger(initialAuthSequence());  // 认证器序列号
    private final Consumer<String> log;         // 日志回调

    /**
     * 构造函数
     * @param settings 客户端配置
     * @param log 日志消费者（用于将日志输出到UI）
     */
    public KerberosClientService(ClientSettings settings, Consumer<String> log) {
        this(settings, log, null);
    }

    public KerberosClientService(ClientSettings settings, Consumer<String> log, Consumer<String> wirePacketLog) {
        this.settings = settings;
        this.tcp = new TcpExchange(settings, wirePacketLog);
        this.rsaKeyStore = new UserRsaKeyStore(settings.rsaKeysDirectory());
        this.log = log != null ? log : s -> {
        };
    }

    /** 获取客户端配置 */
    public ClientSettings settings() {
        return settings;
    }

    /** TGT 过期时间（毫秒），供 UI 票据面板显示 */
    public long tgtExpireAtMillis() {
        return session.tgtExpireAtMillis();
    }

    /** ST 过期时间（毫秒） */
    public long stExpireAtMillis() {
        return session.stExpireAtMillis();
    }

    /** 当前用户权限级别（1/2/3） */
    public int userLevel() {
        return session.userLevel();
    }

    /**
     * 清除会话状态（登出时调用）
     */
    public void clearSessionState() {
        session.clear();
        bumpAuthSequenceFloor();
    }

      /**
     * 初始认证器序列号（使用时间戳，避免重启后重复）
     */
    private static int initialAuthSequence() {
        return (int) (System.currentTimeMillis() / 1000);
    }

    /**
     * 提高认证器序列号下限（防止重放攻击）
     */
    private void bumpAuthSequenceFloor() {
        authSequence.updateAndGet(cur -> Math.max(cur, initialAuthSequence()));
    }

        /**
     * 解密加密部分为JSON对象
     * @param encPartBase64 Base64编码的加密数据
     * @param sessionKey 会话密钥
     * @return 解密后的JSON对象
     */
    private static JsonObject decryptEncPartToJson(String encPartBase64, byte[] sessionKey)
            throws GeneralSecurityException {
        byte[] plain = SessionCrypto.unsealFromBase64(encPartBase64, sessionKey);
        return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    /**
     * 构建认证器并加密
     * @param clientId 客户端ID（用户名）
     * @param sessionKey 会话密钥
     * @param sequence 序列号
     * @return Base64编码的加密认证器
     */
    private String buildAuthenticatorBase64(String clientId, byte[] sessionKey, int sequence)
            throws GeneralSecurityException {
        AuthenticatorDto dto = new AuthenticatorDto(
                clientId == null ? "" : clientId,
                System.currentTimeMillis(),
                sequence
        );
        return SessionCrypto.sealToBase64(GSON.toJson(dto).getBytes(StandardCharsets.UTF_8), sessionKey);
    }

        /**
     * 格式化错误信息
     */
    private static String formatError(JsonObject rep) {
        return ApiJson.tryParseError(rep.toString())
                .map(e -> e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message()))
                .orElseGet(() -> rep.has("message") ? rep.get("message").getAsString() : rep.toString());
    }

     /**
     * 发送AS请求 - 用户登录
     * 
     * 流程：
     * 1. 构建AS_REQ消息（包含用户名、密码哈希）
     * 2. 发送到KDC
     * 3. 接收AS_REP响应
     * 4. 解密加密部分，获取TGT和TGS会话密钥
     * 
     * @param userId 用户ID
     * @param passwordPlain 明文密码
     * @param internalNetwork 是否内网（影响标志位）
     * @return true=成功，false=失败
     */
    public boolean sendAsRequest(String userId, String passwordPlain, boolean internalNetwork)
            throws IOException {
        // 模拟模式：不发送真实请求
        if (settings.mockEnabled()) {
            log.accept("AS_REQ skipped (client.mock.enabled=true)");
            session.clear();
            session.setLastAsRepJson("{\"mock\":true}");
            return true;
        }
        session.clear();

        // 步骤1: 计算密码哈希
        String pwdHash = HeaderMac.sha256HexUtf8(passwordPlain);

        // 步骤2: 构建AS请求体
        AsRequestPayload body = new AsRequestPayload(
                userId,
                pwdHash,
                "TGS_SERVICE", // 请求TGS服务
                System.currentTimeMillis(),
                Long.toHexString(System.nanoTime()) // 随机数（防重放）
        );
        byte[] payload = body.toJsonBytes();
        int s = seq.getAndIncrement();  // 获取序列号
        
        // 步骤3: 构建协议帧（添加MAC）
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_AS_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                s,
                payload,
                settings.protocolKey()
        );

        log.accept("AS_REQ -> AS " + settings.asHost() + ":" + settings.asPort() + " seq=" + s
                + " crypto=DES");

        // 步骤4: 发送请求并接收响应
        byte[] raw = tcp.sendAndReceive(settings.asHost(), settings.asPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonObject rep = JsonParser.parseString(json).getAsJsonObject();
        session.setLastAsRepJson(json);

        // 步骤5: 验证响应是否包含必要字段
        if (!rep.has("ticketTgt") || !rep.has("encPart")) {
            log.accept("KDC 拒绝 AS: " + formatError(rep));
            return false;
        }

        // 步骤6: 保存TGT和密文
        session.setTicketTgt(rep.get("ticketTgt").getAsString());
        session.setWireAsEncPartB64(rep.get("encPart").getAsString());
        session.setSessionUserId(userId);

        // 步骤7: 解密加密部分获取会话密钥
        try {
            // 使用密码派生的密钥解密
            byte[] userKey = SessionCrypto.userKeyFromPasswordHashHex(pwdHash);
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), userKey);
            if (!encInner.has("kcTgs")) {
                log.accept("AS encPart 缺少 kcTgs");
                session.clear();
                return false;
            }
            // 获取TGS会话密钥
            byte[] kt = java.util.Base64.getDecoder().decode(encInner.get("kcTgs").getAsString());
            if (!SessionCrypto.isValidSessionKey(kt)) {
                log.accept("AS encPart kcTgs 长度无效，DES len=" + kt.length);
                session.clear();
                return false;
            }
            // 获取票据有效期和用户权限
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            int userLevel = encInner.has("userLevel") ? encInner.get("userLevel").getAsInt() : 1;
           
            session.setKcTgs(kt);
            session.setUserLevel(userLevel);
            session.setTgtExpireAtMillis(System.currentTimeMillis() + lifetimeSec * 1000L);
            
            log.accept("AS_REP OK，已解密 encPart，Kc_tgs 已缓存");
            bumpAuthSequenceFloor();
            return true;
        
        } catch (GeneralSecurityException e) {
            log.accept("AS encPart 解密失败: " + e.getMessage());
            session.clear();
            return false;
        } catch (Exception e) {
            log.accept("AS encPart 解析失败: " + e.getMessage());
            session.clear();
            return false;
        }
    }

    /**
     * 描述AS认证失败的原因（用于UI显示）
     */
    public String describeAsRepFailure() {
        String json = session.lastAsRepJson();
        if (json == null || json.isBlank()) {
            return "无有效 AS 响应（可能是超时、断连或 MAC 校验失败，请查看联调日志）";
        }
        Optional<ErrorPayload> err = ApiJson.tryParseError(json);
        if (err.isPresent()) {
            ErrorPayload e = err.get();
            return e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message());
        }
        if (session.ticketTgt() != null && session.kcTgs() == null) {
            return "AS_REP 含 ticketTgt，但 encPart 解密失败（密码或 DES 密钥不一致）";
        }
        return "AS_REP 缺少 ticketTgt/encPart（请查看联调日志）";
    }

     /**
     * 发送TGS请求 - 获取服务票据
     * 
     * 流程：
     * 1. 构建认证器（使用kcTgs加密）
     * 2. 构建TGS_REQ消息（包含TGT和认证器）
     * 3. 发送到KDC
     * 4. 接收TGS_REP响应
     * 5. 解密获取ST和服务会话密钥
     * 
     * @param internalNetwork 是否内网
     * @return true=成功，false=失败
     */
    public boolean sendTgsRequest(boolean internalNetwork) throws IOException {
        // 模拟模式
        if (settings.mockEnabled()) {
            log.accept("TGS_REQ skipped (client.mock.enabled=true)");
            session.setTicketSt("mock");
            session.setKcV(SessionCrypto.randomSessionKey());
            session.setStExpireAtMillis(System.currentTimeMillis() + 30L * 60_000L);
            return true;
        }
        // 检查是否有有效的TGT
        if (session.ticketTgt() == null || session.kcTgs() == null) {
            log.accept("TGS_REQ aborted: 无有效 AS 会话");
            return false;
        }

        // 步骤1: 构建认证器（包含用户ID、时间戳和序列号）
        final int authSeq = authSequence.getAndIncrement();
        final String authB64;
        try {
            authB64 = buildAuthenticatorBase64(session.sessionUserId(), session.kcTgs(), authSeq);
        } catch (GeneralSecurityException e) {
            log.accept("TGS Authenticator 加密失败: " + e.getMessage());
            return false;
        }
        session.setWireTgsAuthenticatorB64(authB64);

        // 步骤2: 构建TGS请求体
        TgsRequestPayload body = new TgsRequestPayload("LIBRARY_SERVICE", session.ticketTgt(), authB64); // 请求Library服务
        byte[] payload = body.toJsonBytes();
        int s = seq.getAndIncrement();
        // 步骤3: 构建协议帧
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_TGS_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                s,
                payload,
                settings.protocolKey()
        );

        log.accept("TGS_REQ -> TGS " + settings.tgsHost() + ":" + settings.tgsPort() + " seq=" + s);
        // 步骤4: 发送请求
        byte[] raw = tcp.sendAndReceive(settings.tgsHost(), settings.tgsPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonObject rep = JsonParser.parseString(json).getAsJsonObject();

        // 步骤5: 验证响应
        if (!rep.has("ticketSt") || !rep.has("encPart")) {
            session.setTicketSt(null);
            session.setKcV(null);
            session.setStExpireAtMillis(0L);
            log.accept("KDC 拒绝 TGS: " + formatError(rep));
            return false;
        }

        session.setWireTgsEncPartB64(rep.get("encPart").getAsString());

        // 步骤6: 解密获取服务会话密钥
        try {
            JsonObject encInner = decryptEncPartToJson(rep.get("encPart").getAsString(), session.kcTgs());
            if (!encInner.has("kcV")) {
                log.accept("TGS encPart 缺少 kcV");
                session.setTicketSt(null);
                session.setKcV(null);
                session.setStExpireAtMillis(0L);
                return false;
            }
            byte[] kv = java.util.Base64.getDecoder().decode(encInner.get("kcV").getAsString());
            if (!SessionCrypto.isValidSessionKey(kv)) {
                log.accept("TGS encPart kcV 长度无效，DES len=" + kv.length);
                session.setTicketSt(null);
                session.setKcV(null);
                session.setStExpireAtMillis(0L);
                return false;
            }
            long lifetimeSec = encInner.has("lifetimeSec") ? encInner.get("lifetimeSec").getAsLong()
                    : 8L * 3600L;
            session.setTicketSt(rep.get("ticketSt").getAsString());
            session.setKcV(kv);
            session.setStExpireAtMillis(System.currentTimeMillis() + lifetimeSec * 1000L);
            log.accept("TGS_REP OK，已解密 encPart，Kc_v 与 ST 已缓存");
            bumpAuthSequenceFloor();
            return true;
        } catch (GeneralSecurityException e) {
            log.accept("TGS encPart 解密失败: " + e.getMessage());
            session.setTicketSt(null);
            session.setKcV(null);
            session.setStExpireAtMillis(0L);
            return false;
        } catch (Exception e) {
            log.accept("TGS encPart 解析失败: " + e.getMessage());
            session.setTicketSt(null);
            session.setKcV(null);
            session.setStExpireAtMillis(0L);
            return false;
        }
    }

       /**
     * 发送AP请求 - 业务请求（带关键词）
     * 
     * 支持ST自动续租：
     * - 如果ST过期（202错误），自动调用sendTgsRequest续租
     * - 续租成功后重试原请求
     * 
     * @param keyword 搜索关键词
     * @param levelFilter 权限过滤
     * @param internalNetwork 是否内网
     * @param action 操作类型
     * @return AP请求结果
     */
    public ApExchangeResult sendApRequest(String keyword, Integer levelFilter, boolean internalNetwork, int action)
            throws IOException {
        // 模拟模式
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            ApResponsePayload payload = new ApResponsePayload(
                    StatusCodes.SUCCESS,
                    "（mock）未发送 AP_REQ",
                    session.sessionUserId(),
                    session.userLevel(),
                    "INTERNAL",
                    action,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    BusinessResultPayload.empty("mock", "Mock 模式")
            );
            return new ApExchangeResult(true, payload, formatPayloadForUi(payload), StatusCodes.SUCCESS);
        }
        // 检查是否有有效的ST
        if (session.ticketSt() == null || session.kcV() == null) {
            throw new IOException("无有效 TGS 会话（请先成功获取 ST）");
        }

        // 第一次执行
        ApExchangeResult first = executeApOnce(keyword, levelFilter, internalNetwork, action);
        // 如果成功、不是票据过期、或未启用自动续租，直接返回
        if (first.success() || first.statusCode() != StatusCodes.ERR_TICKET_EXPIRED || !settings.stAutoRenew()) {
            return first;
        }
        // ST过期，自动续租
        log.accept("ST 已过期(status=202)，尝试自动续期 TGS");
        if (!sendTgsRequest(internalNetwork)) {
            return first;
        }
        log.accept("ST 续期成功，重试 AP_REQ");
        return executeApOnce(keyword, levelFilter, internalNetwork, action);
    }

    /**
     * 发送 AP 请求 - 带资源 ID（馆员 / 管理员操作）
     *
     * 与 sendApRequest 区别：resourceId、resourceHint 由 UI 直接指定
     * （如 approve:123、list、on/off）
     * 支持 ST 过期自动续租
     */
    public ApExchangeResult sendApRequestWithResource(int resourceId, String resourceHint,
            boolean internalNetwork, int action) throws IOException {
        if (settings.mockEnabled()) {
            log.accept("AP_REQ skipped (client.mock.enabled=true)");
            ApResponsePayload payload = new ApResponsePayload(
                    StatusCodes.SUCCESS,
                    "（mock）未发送 AP_REQ",
                    session.sessionUserId(),
                    session.userLevel(),
                    "INTERNAL",
                    action,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    BusinessResultPayload.empty("mock", "Mock 模式")
            );
            return new ApExchangeResult(true, payload, formatPayloadForUi(payload), StatusCodes.SUCCESS);
        }
        if (session.ticketSt() == null || session.kcV() == null) {
            throw new IOException("无有效 TGS 会话（请先成功获取 ST）");
        }
        BusinessRequest business = new BusinessRequest(resourceId, action, resourceHint, null);
        ApExchangeResult first = executeApOnce(business, internalNetwork);
        if (first.success() || first.statusCode() != StatusCodes.ERR_TICKET_EXPIRED || !settings.stAutoRenew()) {
            return first;
        }
        log.accept("ST 已过期(status=202)，尝试自动续期 TGS");
        if (!sendTgsRequest(internalNetwork)) {
            return first;
        }
        log.accept("ST 续期成功，重试 AP_REQ");
        return executeApOnce(business, internalNetwork);
    }

    /**
 * 发送KDC管理员请求 - 用户管理操作
 * 
 * 功能：
 * - 列出所有用户
 * - 冻结用户账号
 * - 解冻用户账号
 * 
 * 特点：
 * - 使用TGT（而不是ST）直接与KDC通信
 * - 需要管理员权限（level=3）
 * 
 * @param command 命令类型：LIST_USERS, FREEZE, UNFREEZE
 * @param targetUserId 目标用户ID（冻结/解冻时需要）
 * @param internalNetwork 是否内网
 * @return AP请求结果
 */
    public ApExchangeResult sendKdcAdminRequest(String command, String targetUserId, boolean internalNetwork)
            throws IOException {
        int action = com.netclass.library.common.ActionCodes.USER_ADMIN;
        if (settings.mockEnabled()) {
            log.accept("KDC_ADMIN_REQ skipped (client.mock.enabled=true)");
            ApResponsePayload payload = new ApResponsePayload(
                    StatusCodes.SUCCESS,
                    "（mock）未发送 KDC 管理请求",
                    session.sessionUserId(),
                    session.userLevel(),
                    "INTERNAL",
                    action,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    BusinessResultPayload.empty("mock", "Mock 模式")
            );
            return new ApExchangeResult(true, payload, formatPayloadForUi(payload), StatusCodes.SUCCESS);
        }
        // 检查是否有有效的TGT
        if (session.ticketTgt() == null || session.kcTgs() == null) {
            throw new IOException("无有效 AS/TGT 会话（请先成功登录）");
        }

        // 构建认证器（使用kcTgs加密）
        int authSeq = authSequence.getAndIncrement();
        String authB64;
        try {
            authB64 = buildAuthenticatorBase64(session.sessionUserId(), session.kcTgs(), authSeq);
        } catch (GeneralSecurityException e) {
            throw new IOException("KDC 管理 Authenticator 加密失败", e);
        }

        // 构建KDC管理员请求体
    KdcAdminRequestPayload body = new KdcAdminRequestPayload(
            session.ticketTgt(),  // TGT票据
            authB64,              // 认证器
            command,              // 命令：LIST_USERS/FREEZE/UNFREEZE
            targetUserId,         // 目标用户ID
            null
    );
        byte[] payload = body.toJsonBytes();
        int s = seq.getAndIncrement();
        
        // 构建协议帧
        byte[] frame = PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_KDC_ADMIN_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                s,
                payload,
                settings.protocolKey()
        );

        log.accept("KDC_ADMIN_REQ -> KDC " + settings.kdcHost() + ":" + settings.kdcPort()
                + " seq=" + s + " command=" + command
                + (targetUserId == null || targetUserId.isBlank() ? "" : " target=" + targetUserId));
        // 发送请求
        byte[] raw = tcp.sendAndReceive(settings.kdcHost(), settings.kdcPort(), frame, s);
        byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
        String json = new String(jsonBytes, StandardCharsets.UTF_8);
        log.accept("KDC_ADMIN_REP raw JSON length=" + json.length());
        return parseKdcAdminRep(json);
    }

    /**
 * 执行一次AP请求（带关键词）
 * 
 * 将关键词转换为BusinessRequest对象
 * 支持：
 * - 纯数字关键词：作为resourceId
 * - 非数字关键词：作为hint命令
 * 
 * @param keyword 搜索关键词或命令
 * @param levelFilter 权限过滤
 * @param internalNetwork 是否内网
 * @param action 操作类型
 * @return AP请求结果
 */
    private ApExchangeResult executeApOnce(String keyword, Integer levelFilter, boolean internalNetwork, int action)
            throws IOException {
        String k = keyword == null ? "" : keyword.trim();
        int resourceId = 1001;// 默认资源ID
        // 判断是否是纯数字ID
        if ("1001".equals(k) || "1002".equals(k) || "2001".equals(k) || "2002".equals(k)
                || "3001".equals(k) || "3002".equals(k)) {
            resourceId = Integer.parseInt(k);
        }
        // 非数字作为hint命令（如"approve:123"、"freeze:user"等）
        String hint = (!k.isEmpty()
                && !"1001".equals(k)
                && !"1002".equals(k)
                && !"2001".equals(k)
                && !"2002".equals(k)
                && !"3001".equals(k)
                && !"3002".equals(k)) ? k : null;
        int actionCode = action > 0 ? action : 1;
        return executeApOnce(new BusinessRequest(resourceId, actionCode, hint, levelFilter), internalNetwork);
    }

    /**
 * 执行一次AP请求（核心方法）
 * 
 * 特点：
 * - 支持重试机制
 * - 每次重试使用新的认证器序号
 * - 使用sendOnce而非sendAndReceive（避免序号重用）
 * 
 * @param business 业务请求对象
 * @param internalNetwork 是否内网
 * @return AP请求结果
 */
    private ApExchangeResult executeApOnce(BusinessRequest business, boolean internalNetwork) throws IOException {
        int s = seq.getAndIncrement();
        log.accept("AP_REQ -> Library " + settings.libraryHost() + ":" + settings.libraryPort() + " seq=" + s
                + " business=" + business);

        int retryMax = settings.retryMax();
        List<Long> delays = settings.retryDelaysMs();
        IOException last = null;
        // 重试循环
        for (int attempt = 0; attempt <= retryMax; attempt++) {
            try {
                // 构建AP请求帧
                byte[] frame = buildApRequestFrame(business, internalNetwork, s);
                // 发送请求（使用sendOnce，不自动重试）
                byte[] raw = tcp.sendOnce(settings.libraryHost(), settings.libraryPort(), frame, s);
                byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
                String json = new String(jsonBytes, StandardCharsets.UTF_8);
                log.accept("AP_REP raw JSON length=" + json.length());
                return parseApRep(json);
            } catch (IOException e) {
                last = e;
                if (attempt < retryMax) {
                    long sleepMs = delays.get(Math.min(attempt, delays.size() - 1));
                    String detail = apFailureDetail(e);
                    log.accept("AP_REQ 失败: " + detail + " — 重试 " + (attempt + 1) + "/" + retryMax + "（新 Authenticator 序号）");
                    try {
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("AP 重试被中断 seq=" + s, ie);
                    }
                }
            }
        }
        if (last != null) {
            throw new IOException(apFailureDetail(last), last);
        }
        throw new IOException("AP 未发送 seq=" + s);
    }

    /**
 * 获取AP失败详情（用于日志）
 * @param e 异常
 * @return 友好的错误描述
 */
    private String apFailureDetail(IOException e) {
        if (e instanceof SocketTimeoutException) {
            return "等待图书馆 Server 回包超时（" + settings.readTimeoutMs() + "ms），请确认 Server 已启动且数据库可用";
        }
        String msg = e.getMessage();
        return (msg == null || msg.isBlank()) ? e.getClass().getSimpleName() : msg;
    }

    /**
     * 构建AP请求帧
     *
     * 流程：
     * 1. 生成认证器（使用 kcV 加密）
     * 2. 加密业务数据（使用 kcV 加密）
     * 3. 使用用户 RSA 私钥签名（clientSignature，双向不可否认）
     * 4. 构建 AP_REQ 消息体（含 timestamp、nonce、签名）
     * 5. 封装协议帧（含 MAC）
     *
     * @param business 业务请求
     * @param internalNetwork 是否内网
     * @param wireSeq 线程序列号
     * @return 协议帧
     */
    private byte[] buildApRequestFrame(BusinessRequest business, boolean internalNetwork, int wireSeq)
            throws IOException {
        int authSeq = authSequence.getAndIncrement(); // 认证器序号递增
        try {
        // 1. 构建并加密认证器
        String authEncB64 = buildAuthenticatorBase64(session.sessionUserId(), session.kcV(), authSeq);
        
        // 2. 加密业务数据
        String businessEncB64 = SessionCrypto.sealToBase64(
                GSON.toJson(business).getBytes(StandardCharsets.UTF_8), session.kcV());
        
        // 缓存密文（用于调试面板）
        session.setWireApAuthenticatorB64(authEncB64);
        session.setWireApBusinessPayloadB64(businessEncB64);

        // 3. RSA 数字签名（双向不可否认：客户端不可抵赖）
        PrivateKey userPrivateKey = rsaKeyStore.loadPrivateKey(session.sessionUserId())
                .orElseThrow(() -> new IOException("缺少用户 RSA 私钥: " + session.sessionUserId()
                        + "，请确认 rsa-keys/" + session.sessionUserId() + "-private.pem 存在"));
        long requestTimestamp = System.currentTimeMillis();
        String requestNonce = UUID.randomUUID().toString();
        String clientCanonical = NonRepudiationCanonical.clientRequest(
                session.sessionUserId(),
                business.action(),
                business.resourceId(),
                business.resourceHint(),
                requestTimestamp,
                requestNonce,
                businessEncB64
        );
        String clientSignature = RsaDigitalSignature.signBase64(clientCanonical, userPrivateKey);
        session.setApClientCanonical(clientCanonical);
        session.setApClientSignature(clientSignature);
        session.setApServerCanonical(null);
        session.setApServerSignature(null);
        session.setApServerVerifyStatus(null);

        // 4. 构建AP请求体
        ApRequestPayload body = new ApRequestPayload(
                session.ticketSt(),
                authEncB64,
                businessEncB64,
                clientSignature,
                requestTimestamp,
                requestNonce
        );
        byte[] payload = body.toJsonBytes();

        // 5. 构建协议帧
        return PacketCodec.buildFrame(
                ProtocolConstants.HEADER_LENGTH + payload.length,
                ProtocolConstants.MSG_AP_REQ,
                PacketCodec.flags(!internalNetwork),
                PacketCodec.algoDefault(),
                wireSeq,
                payload,
                settings.protocolKey()
            );
        } catch (GeneralSecurityException e) {
            throw new IOException("AP 加密失败", e);
        }
    }

    /**
     * 解析AP响应
     *
     * 处理两种响应格式：
     * 1. 加密响应（encResponse）：需要用 kcV 解密
     * 2. 明文响应（plainResponse）：直接使用
     * 3. 验证服务端 RSA 签名（serverSignature，双向不可否认）
     *
     * @param json 原始JSON响应
     * @return AP请求结果
     */
    private ApExchangeResult parseApRep(String json) {
        if (json == null || json.isBlank()) {
            return new ApExchangeResult(false, null, "空 AP 响应", StatusCodes.ERR_BAD_REQUEST);
        }
        // 检查是否为错误响应
        Optional<ErrorPayload> topErr = ApiJson.tryParseError(json);
        if (topErr.isPresent() && !json.contains("encResponse")) {
            ErrorPayload e = topErr.get();
            String text = e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message());
            return new ApExchangeResult(false, null, text, e.status());
        }

        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("errorCode")) {
                return new ApExchangeResult(false, null, formatError(root), StatusCodes.ERR_BAD_REQUEST);
            }

            String payloadJson;
            // 加密响应：需要用kcV解密
            if (root.has("encResponse") && !root.get("encResponse").isJsonNull() && session.kcV() != null) {
                session.setWireApRepEncResponseB64(root.get("encResponse").getAsString());
                byte[] inner = SessionCrypto.unsealFromBase64(root.get("encResponse").getAsString(), session.kcV());
                payloadJson = new String(inner, StandardCharsets.UTF_8);
            // 明文响应（如错误消息）
            } else if (root.has("plainResponse") && !root.get("plainResponse").isJsonNull()) {
                payloadJson = root.get("plainResponse").getAsString();
            } else {
                payloadJson = json;
            }

            // 解析负载
            ApResponsePayload payload = ApResponsePayload.fromJson(payloadJson);
            if (payload == null) {
                return new ApExchangeResult(false, null, payloadJson, StatusCodes.ERR_BAD_REQUEST);
            }
            // 验证服务端 RSA 数字签名
            if (root.has("serverSignature") && !root.get("serverSignature").isJsonNull()) {
                String serverSignature = root.get("serverSignature").getAsString();
                long responseTimestamp = root.has("responseTimestamp")
                        ? root.get("responseTimestamp").getAsLong()
                        : 0L;
                String serverCanonical = NonRepudiationCanonical.serverResponse(
                        payload.clientId() == null ? "" : payload.clientId(),
                        payload.action(),
                        payload.status(),
                        responseTimestamp,
                        payloadJson
                );
                session.setApServerCanonical(serverCanonical);
                session.setApServerSignature(serverSignature);
                if (!RsaDigitalSignature.verifyBase64(
                        serverCanonical, serverSignature, settings.libraryServerPublicKey())) {
                    session.setApServerVerifyStatus("失败：服务端 RSA 数字签名验签未通过");
                    return new ApExchangeResult(false, null, "服务端 RSA 数字签名验签失败",
                            StatusCodes.ERR_SIGNATURE_INVALID);
                }
                session.setApServerVerifyStatus("通过（使用 library.server.rsa.public.pem 验签，双向不可否认）");
                log.accept("AP_REP 服务端 RSA 验签通过 (双向不可否认)");
            } else {
                session.setApServerCanonical(null);
                session.setApServerSignature(null);
                session.setApServerVerifyStatus("（响应无 serverSignature 字段，未验签）");
            }
            boolean ok = payload.status() == StatusCodes.SUCCESS;
            return new ApExchangeResult(ok, payload, formatPayloadForUi(payload), payload.status());
        } catch (Exception e) {
            return new ApExchangeResult(false, null, "解析 AP_REP: " + e.getMessage(), StatusCodes.ERR_BAD_REQUEST);
        }
    }

    /**
     * 解析 KDC 管理员响应（用户列表 / 冻结 / 解冻）
     * 转为统一的 ApExchangeResult 供 UI 展示
     */
    private ApExchangeResult parseKdcAdminRep(String json) {
        Optional<ErrorPayload> topErr = ApiJson.tryParseError(json);
        if (topErr.isPresent() && !json.contains("businessResult")) {
            ErrorPayload e = topErr.get();
            String text = e.errorCode() + (e.message().isEmpty() ? "" : " - " + e.message());
            return new ApExchangeResult(false, null, text, e.status());
        }
        try {
            KdcAdminResponsePayload rep = KdcAdminResponsePayload.fromJson(json);
            ApResponsePayload payload = new ApResponsePayload(
                    rep.status(),
                    rep.message(),
                    session.sessionUserId(),
                    session.userLevel(),
                    "INTERNAL",
                    com.netclass.library.common.ActionCodes.USER_ADMIN,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    rep.businessResult()
            );
            return new ApExchangeResult(
                    rep.status() == StatusCodes.SUCCESS,
                    payload,
                    formatPayloadForUi(payload),
                    rep.status()
            );
        } catch (Exception e) {
            return new ApExchangeResult(false, null, "解析 KDC_ADMIN_REP: " + e.getMessage(),
                    StatusCodes.ERR_BAD_REQUEST);
        }
    }

    /**
     * 将 ApResponsePayload 格式化为 UI 可读文本
     * 包含：消息、资源名、下载摘要、businessResult 行列表等
     */
    public static String formatPayloadForUi(ApResponsePayload payload) {
        if (payload == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendLine(sb, payload.message());
        if (payload.resourceName() != null) {
            appendLine(sb, "资源: " + payload.resourceName() + " (L" + payload.requiredLevel() + ")");
        }
        if (payload.data() != null && !payload.data().isBlank()) {
            appendLine(sb, payload.data());
        }
        if (payload.downloadBase64() != null && !payload.downloadBase64().isBlank()) {
            appendLine(sb, "[downloadBase64 长度=" + payload.downloadBase64().length() + " 字符]");
        }
        BusinessResultPayload result = payload.businessResult();
        if (result != null) {
            if (result.title() != null && !result.title().isBlank()) {
                appendLine(sb, result.title());
            }
            if (result.attributes() != null) {
                for (Map.Entry<String, String> entry : result.attributes().entrySet()) {
                    appendLine(sb, entry.getKey() + ": " + entry.getValue());
                }
            }
            if (result.lines() != null) {
                for (String line : result.lines()) {
                    appendLine(sb, line);
                }
            }
        }
        if (payload.businessData() != null && !payload.businessData().isBlank()) {
            appendLine(sb, payload.businessData().replace("\\n", "\n"));
        }
        return sb.length() > 0 ? sb.toString() : payload.toJson();
    }

    /** 向 StringBuilder 追加一行（跳过空行） */
    private static void appendLine(StringBuilder sb, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(text);
    }

    /**
     * 密文弹窗四段 HTML 内容
     * 供 KerberosTracePanel「查看密文」标签页展示
     */
    public record CipherTextSections(
            String algorithmHtml,
            String sessionCacheHtml,
            String wireCipherHtml,
            String cryptoCompareHtml,
            String rsaHtml
    ) {
    }

    /**
     * 构建密文弹窗所需的五段 HTML
     * 1. 算法说明  2. 会话缓存  3. 线路密文  4. 加解密对照  5. RSA 不可否认
     */
    public CipherTextSections buildCipherTextSections() {
        String emptyHint = "";
        if (!hasAnyWireCipher()) {
            emptyHint = htmlNote("尚无 DES 密文缓存，请依次完成：登录(AS) → Kerberos 页 TGS → 业务模块 AP");
        }
        return new CipherTextSections(
                htmlWrap(buildAlgorithmHtml() + emptyHint),
                htmlWrap(buildSessionCacheHtml()),
                htmlWrap(buildWireCipherHtml()),
                htmlWrap(buildCryptoCompareHtml()),
                htmlWrap(buildRsaHtml())
        );
    }

    /** @deprecated 弹窗请用 {@link #buildCipherTextSections()} */
    public String formatCipherTextSummary() {
        CipherTextSections s = buildCipherTextSections();
        return stripHtml(s.algorithmHtml()) + "\n\n" + stripHtml(s.sessionCacheHtml())
                + "\n\n" + stripHtml(s.wireCipherHtml()) + "\n\n" + stripHtml(s.cryptoCompareHtml())
                + "\n\n" + stripHtml(s.rsaHtml());
    }

    /** 第一节：DES 与 Kerberos 在本课设中的用法说明 */
    private String buildAlgorithmHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append(htmlHeading("DES 与 Kerberos 在本课设中的用法"));
        htmlLine(sb, "对称算法", "自实现 DES/ECB/NoPadding");
        htmlLine(sb, "会话密钥", "8 字节，由 KDC 在 encPart 中下发");
        htmlLine(sb, "线路上敏感字段", "Base64 包装的 DES 密文；外层 TCP 帧另有 MAC");
        htmlLine(sb, "密钥流转", "AS：口令派生密钥 → TGS：Kc_tgs → AP：Kc_v");
        htmlLine(sb, "不可否认", "AP 阶段附加 RSA 数字签名（clientSignature / serverSignature）");
        return sb.toString();
    }

    /** 第二节：本机已缓存的会话状态（用户、密钥、票据） */
    private String buildSessionCacheHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append(htmlHeading("本机已解析/缓存的状态（非线路上明文）"));
        htmlLine(sb, "当前用户", nullToDash(session.sessionUserId()));
        htmlLine(sb, "用户等级", "L" + (session.userLevel() > 0 ? session.userLevel() : "-"));
        htmlLine(sb, "Kc_tgs", keyDesc(session.kcTgs()));
        htmlLine(sb, "Kc_v", keyDesc(session.kcV()));
        htmlBlock(sb, "TGT 字段 ticketTgt（仍为密文票根）", wrapPreview(session.ticketTgt(), 2000));
        htmlBlock(sb, "ST 字段 ticketSt（仍为密文票根）", wrapPreview(session.ticketSt(), 2000));
        if (session.lastAsRepJson() != null && !session.lastAsRepJson().isBlank()) {
            htmlBlock(sb, "AS_REP 原始 JSON", wrapPreview(session.lastAsRepJson(), 2000));
        }
        return sb.toString();
    }

    /** 第三节：各阶段线路 Base64 密文（AS/TGS/AP 完整长度） */
    private String buildWireCipherHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append(htmlHeading("发送/接收时缓存的 Base64 密文（完整长度）"));
        appendWireBlockHtml(sb, "【AS→C】encPart", "AS 响应加密部分，内含 Kc_tgs", session.wireAsEncPartB64());
        appendWireBlockHtml(sb, "【C→TGS】Authenticator", "TGS 请求认证体，Kc_tgs 加密",
                session.wireTgsAuthenticatorB64());
        appendWireBlockHtml(sb, "【TGS→C】encPart", "TGS 响应加密部分，内含 Kc_v 与 ST",
                session.wireTgsEncPartB64());
        appendWireBlockHtml(sb, "【C→V】AP Authenticator", "AP 认证体，Kc_v 加密",
                session.wireApAuthenticatorB64());
        appendWireBlockHtml(sb, "【C→V】AP businessPayload", "业务 JSON，Kc_v 加密",
                session.wireApBusinessPayloadB64());
        appendWireBlockHtml(sb, "【V→C】AP_REP encResponse", "AP 响应密文，Kc_v 解密",
                session.wireApRepEncResponseB64());
        return sb.toString();
    }

    /** 第四节：用本地会话密钥解密后的明文对照 */
    private String buildCryptoCompareHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append(htmlHeading("用本地会话密钥可还原的明文对照"));
        appendCryptoExplainHtml(sb, "AS encPart", "用户口令 SHA-256 → DES 密钥",
                "JSON{ kcTgs, lifetimeSec, userLevel … }",
                session.wireAsEncPartB64(), null, DecryptStyle.NONE);
        appendCryptoExplainHtml(sb, "TGS Authenticator", "Kc_tgs",
                "JSON{ clientId, timestamp, sequence }",
                session.wireTgsAuthenticatorB64(), session.kcTgs(), DecryptStyle.UTF8_JSON);
        appendCryptoExplainHtml(sb, "TGS encPart", "Kc_tgs",
                "JSON{ kcV, lifetimeSec … }",
                session.wireTgsEncPartB64(), session.kcTgs(), DecryptStyle.ENC_PART);
        appendCryptoExplainHtml(sb, "AP Authenticator", "Kc_v",
                "JSON{ clientId, timestamp, sequence }",
                session.wireApAuthenticatorB64(), session.kcV(), DecryptStyle.UTF8_JSON);
        appendCryptoExplainHtml(sb, "AP businessPayload", "Kc_v",
                "JSON{ resourceId, action, resourceHint … }",
                session.wireApBusinessPayloadB64(), session.kcV(), DecryptStyle.UTF8_JSON);
        appendCryptoExplainHtml(sb, "AP_REP encResponse", "Kc_v",
                "JSON 业务响应",
                session.wireApRepEncResponseB64(), session.kcV(), DecryptStyle.UTF8_JSON);
        return sb.toString();
    }

    /** 第五节：AP 阶段 RSA 数字签名（待签明文 + 线路签名 + 验签结果） */
    private String buildRsaHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append(htmlHeading("AP 阶段 RSA 双向不可否认"));
        htmlLine(sb, "算法", "RSA-SHA256（签名值以 Base64 出现在 AP JSON 中，非 DES 密文）");
        htmlLine(sb, "客户端私钥", "rsa-keys/" + nullToDash(session.sessionUserId()) + "-private.pem");
        htmlLine(sb, "服务端公钥", "classpath:rsa-keys/server-public.pem（验 serverSignature）");
        if (!hasAnyRsaEvidence()) {
            sb.append(htmlNote("尚无 RSA 签名缓存。请完成至少一次 AP 业务请求（如 Kerberos 页「AP 探测」或图书查询）后再查看。"));
            return sb.toString();
        }
        htmlBlock(sb, "【C→V】待签明文（clientCanonical）",
                "userId|action|resourceId|resourceHint|timestamp|nonce|SHA256(businessPayloadB64)\n\n"
                        + nullToDash(session.apClientCanonical()));
        htmlBlock(sb, "【C→V】clientSignature（线路明文 Base64）",
                wrapPreview(session.apClientSignature(), 4000));
        htmlBlock(sb, "【V→C】待签明文（serverCanonical）",
                "clientId|action|status|responseTimestamp|SHA256(plainResponseJson)\n\n"
                        + nullToDash(session.apServerCanonical()));
        htmlBlock(sb, "【V→C】serverSignature（线路明文 Base64）",
                wrapPreview(session.apServerSignature(), 4000));
        htmlLine(sb, "客户端验签结果", nullToDash(session.apServerVerifyStatus()));
        return sb.toString();
    }

    private boolean hasAnyRsaEvidence() {
        return nonEmpty(session.apClientSignature())
                || nonEmpty(session.apServerSignature())
                || nonEmpty(session.apClientCanonical());
    }

    private static String htmlWrap(String body) {
        return "<html><body style='font-family:微软雅黑,SansSerif;font-size:13px;color:#2a3344;margin:10px'>"
                + body + "</body></html>";
    }

    private static String htmlHeading(String text) {
        return "<p style='margin:0 0 12px 0'><b style='font-size:15px;color:#1a56db'>" + htmlEsc(text) + "</b></p>";
    }

    private static void htmlLine(StringBuilder sb, String label, String value) {
        sb.append("<p style='margin:4px 0'><b>").append(htmlEsc(label)).append("</b>：")
                .append(htmlEsc(value)).append("</p>");
    }

    private static void htmlBlock(StringBuilder sb, String label, String value) {
        sb.append("<p style='margin:10px 0 4px 0'><b>").append(htmlEsc(label)).append("</b></p>");
        sb.append("<pre style='font-family:Consolas,monospace;font-size:12px;background:#f4f6fb;"
                + "padding:8px;border-radius:4px;white-space:pre-wrap;word-break:break-all'>")
                .append(htmlEsc(value)).append("</pre>");
    }

    private static String htmlNote(String text) {
        return "<p style='margin:12px 0;padding:8px;background:#fff8e6;border-left:4px solid #f0a500'>"
                + htmlEsc(text) + "</p>";
    }

    private static String htmlEsc(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String stripHtml(String html) {
        return html.replaceAll("<[^>]+>", "").replace("&amp;", "&")
                .replace("&lt;", "<").replace("&gt;", ">");
    }

    private static void appendWireBlockHtml(StringBuilder sb, String label, String note, String b64) {
        sb.append("<p style='margin:14px 0 6px 0'><b style='color:#0d6b5c'>").append(htmlEsc(label)).append("</b></p>");
        sb.append("<p style='margin:2px 0;color:#5a6578'>").append(htmlEsc(note)).append("</p>");
        if (b64 == null || b64.isEmpty()) {
            sb.append("<p>（尚未产生）</p>");
        } else {
            sb.append("<p><b>Base64</b> 共 <b>").append(b64.length()).append("</b> 字符：</p>");
            sb.append("<pre style='font-family:Consolas,monospace;font-size:11px;background:#f4f6fb;"
                    + "padding:8px;white-space:pre-wrap;word-break:break-all'>")
                    .append(htmlEsc(b64)).append("</pre>");
        }
    }

    private void appendCryptoExplainHtml(StringBuilder sb, String name, String keyHint, String plainDesc,
            String b64, byte[] sessionKey, DecryptStyle style) {
        sb.append("<div style='margin:12px 0;padding:10px;border:1px solid #dde3ef;border-radius:6px'>");
        sb.append("<p style='margin:0 0 6px 0'><b style='font-size:14px'>").append(htmlEsc(name)).append("</b></p>");
        htmlLine(sb, "所用密钥", keyHint);
        htmlLine(sb, "明文结构", plainDesc);
        String decrypt;
        if (b64 == null || b64.isEmpty()) {
            decrypt = "（无密文）";
        } else if (style == DecryptStyle.NONE || sessionKey == null) {
            decrypt = "（需用户口令密钥；登录后未保留口令，不在此展示）";
        } else {
            try {
                String plain = switch (style) {
                    case ENC_PART -> decryptEncPartToJson(b64, sessionKey).toString();
                    case UTF8_JSON -> new String(SessionCrypto.unsealFromBase64(b64, sessionKey), StandardCharsets.UTF_8);
                    default -> "";
                };
                decrypt = wrapPreview(plain, 500);
            } catch (Exception e) {
                decrypt = "（失败 - " + e.getMessage() + "）";
            }
        }
        sb.append("<p style='margin:6px 0'><b>解密结果</b>：</p>");
        sb.append("<pre style='font-family:Consolas,monospace;font-size:12px;background:#eefaf3;"
                + "padding:8px;white-space:pre-wrap'>").append(htmlEsc(decrypt)).append("</pre>");
        sb.append("</div>");
    }

    /** 是否已有任意一段线路密文缓存 */
    private boolean hasAnyWireCipher() {
        return nonEmpty(session.wireAsEncPartB64())
                || nonEmpty(session.wireTgsAuthenticatorB64())
                || nonEmpty(session.wireTgsEncPartB64())
                || nonEmpty(session.wireApAuthenticatorB64())
                || nonEmpty(session.wireApBusinessPayloadB64())
                || nonEmpty(session.wireApRepEncResponseB64());
    }

    private static boolean nonEmpty(String s) {
        return s != null && !s.isBlank();
    }

    private static String nullToDash(String s) {
        return s == null || s.isBlank() ? "（无）" : s;
    }

    private static String keyDesc(byte[] key) {
        if (key == null || key.length == 0) {
            return "（未获取）";
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : key) {
            hex.append(String.format("%02x", b));
        }
        return hex + " （" + key.length + " 字节，仅内存）";
    }

    private static String wrapPreview(String text, int lineWidth) {
        if (text == null || text.isBlank()) {
            return "（无）";
        }
        String oneLine = text.replace('\n', ' ').replace('\r', ' ');
        if (oneLine.length() <= lineWidth) {
            return oneLine;
        }
        return oneLine.substring(0, lineWidth) + "…（共 " + text.length() + " 字符，完整内容见第三节）";
    }

    /** 解密风格：不解密 / UTF-8 JSON / encPart 结构 */
    private enum DecryptStyle { NONE, UTF8_JSON, ENC_PART }

    /** 将 AP_REP 原始 JSON 格式化为 UI 文本（处理 plainResponse 包装） */
    public static String formatApRepForUi(String json) {
        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.has("plainResponse") && !o.get("plainResponse").isJsonNull()) {
                return formatPayloadForUi(ApResponsePayload.fromJson(o.get("plainResponse").getAsString()));
            }
        } catch (Exception ignored) {
            return json;
        }
        return json;
    }

    /**
     * AP / KDC 管理请求的统一返回结构
     * @param success 业务是否成功
     * @param payload 解析后的响应体
     * @param displayText UI 展示文本
     * @param statusCode 状态码（含 ERR_TICKET_EXPIRED 等）
     */
    public record ApExchangeResult(
            boolean success,
            ApResponsePayload payload,
            String displayText,
            int statusCode
    ) {
    }
}
