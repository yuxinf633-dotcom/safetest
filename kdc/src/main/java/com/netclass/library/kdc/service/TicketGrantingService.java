package com.netclass.library.kdc.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.SessionCrypto;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.ServiceTicketPayload;
import com.netclass.library.common.dto.TgsEncPartPayload;
import com.netclass.library.common.dto.TgsResponsePayload;
import com.netclass.library.common.log.DistributedLogger;
import com.netclass.library.kdc.config.KdcSettings;
import com.netclass.library.kdc.directory.KdcDirectory;
import com.netclass.library.kdc.directory.KdcUserRecord;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

/**
 * TGS 票据授权：校验 TGT + Authenticator，签发 ST。
 */
public final class TicketGrantingService {

    private static final String LIBRARY_SERVICE = "LIBRARY_SERVICE";  //图书馆服务
    private static final long AUTH_TIMESTAMP_SKEW_MS = 300_000L;    //时间戳误差窗口
    private static final long ST_LIFETIME_SEC = 30L * 60L;  //ST生命周期

    private final KdcSettings settings;  //KDC配置
    private final KdcDirectory directory;

    // 注入 KDC 配置与用户目录依赖
    public TicketGrantingService(KdcSettings settings, KdcDirectory directory) {
        this.settings = settings;
        this.directory = directory;
    }

    // 处理 TGS 请求：校验 TGT 与 Authenticator 并签发服务票据 ST
    public KdcServiceResult process(byte[] payload, boolean externalNetwork) {
        // ① 解析请求 + 校验目标服务
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "TGS_REQ not JSON");
        }
        if (!req.has("ticketTgt")) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "TGS_REQ missing ticketTgt");
        }
        String target = req.has("targetService") ? req.get("targetService").getAsString() : "";
        if (!LIBRARY_SERVICE.equals(target)) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_BAD_TARGET", "targetService must be LIBRARY_SERVICE");
        }

        // ② 解密并校验 TGT
        byte[] tgtBytes;
        try {
            tgtBytes = Base64.getDecoder().decode(req.get("ticketTgt").getAsString());
        } catch (IllegalArgumentException e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "ticketTgt base64");
        }   //解码(Baes64->byte[]密文)

        byte[] tgtPlain;
        try {
            tgtPlain = SessionCrypto.decryptTicket(tgtBytes, settings.tgsMasterKey());
        } catch (GeneralSecurityException e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "TGT decrypt");
        }   //用TGS主密钥解密

        JsonObject tgt;
        try {
            tgt = JsonParser.parseString(new String(tgtPlain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "TGT JSON");
        }   //解析为JSON对象(二进制数据字节byte[]->文字)
        if (!tgt.has("clientId") || !tgt.has("issuedAt") || !tgt.has("lifetimeSec") || !tgt.has("kcTgs")) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "TGT fields");
        }

        String clientId = tgt.get("clientId").getAsString();
        long issuedAt = tgt.get("issuedAt").getAsLong();
        long lifetimeSec = tgt.get("lifetimeSec").getAsLong();
        long now = System.currentTimeMillis();
        if (now > issuedAt + lifetimeSec * 1000L) {
            return err(StatusCodes.ERR_TICKET_EXPIRED, "ERR_TGT_EXPIRED", "TGT lifetime");
        }   //当前时间 > 签发时间 + 有效期说明 TGT 已经过期
        if (directory.isTicketRevoked(clientId, issuedAt)) {
            return err(StatusCodes.ERR_TICKET_EXPIRED, "ERR_TGT_REVOKED", "TGT has been revoked");
        }   //检查 TGT 是否已经被管理员或系统撤销

        // ③ 限流 + 提取 Kc,Tgs
        if (externalNetwork && !settings.externalRateLimiter().tryAcquire(clientId)) {
            return err(ErrorPayload.freqLimit());
        }   //外部网络模式下，限制客户端请求频率

        byte[] kcTgs;
        try {
            kcTgs = Base64.getDecoder().decode(tgt.get("kcTgs").getAsString());
        } catch (Exception e) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "kcTgs in TGT");
        }   //把Kc_tgs提取出来(Base64->byte[]密文)
        if (!SessionCrypto.isValidSessionKey(kcTgs)) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGT_INVALID", "kcTgs key length invalid");
        }   //检查 kcTgs 是否是合法会话密钥

        // ④ 验证 Authenticator
        String authErr = verifyAuthenticator(req, clientId, kcTgs, now);
        if (authErr != null) {
            return err(StatusCodes.ERR_AUTH_FAILED, "ERR_TGS_AUTH_FAILED", authErr);
        }//函数在162行(确认请求者确实掌握 Kc,Tgs，并且请求不是旧消息重放。)

        // ⑤ 查用户 + 签发 ST
        var userOpt = directory.findUser(clientId);
        if (userOpt.isEmpty()) {
            return err(StatusCodes.ERR_USER_NOT_FOUND, "ERR_USER_NOT_FOUND", clientId);
        }
        KdcUserRecord user = userOpt.get(); //查用户

        try {
            byte[] kcV = SessionCrypto.randomSessionKey();  //生成Kc_v
            long stIssued = System.currentTimeMillis();
            long stLifetime = Math.min(lifetimeSec, ST_LIFETIME_SEC);//ST有效期不能超过TGT和ST的有效期；

            String kcVBase64 = Base64.getEncoder().encodeToString(kcV);//转成 Base64
            ServiceTicketPayload stInner = new ServiceTicketPayload(
                    user.userId(),
                    LIBRARY_SERVICE,  //票据是给哪个服务用的(LIBRARY_SERVICE)
                    user.userLevel(),
                    stIssued,   //签发时间
                    kcVBase64,
                    stLifetime  //ST有效期
            );

            byte[] stCipher = SessionCrypto.encryptTicket(
                    stInner.toJsonBytes(),  //转换为二进制数据字节byte[]
                    settings.libraryMasterKey()  //图书馆主密钥加密
            );

            TgsEncPartPayload encInner = new TgsEncPartPayload(kcVBase64, LIBRARY_SERVICE, stLifetime);

            byte[] encPartCipher = SessionCrypto.seal(
                    encInner.toJsonBytes(),
                    kcTgs //用kcTgs加密（encPart是 TGS 返回给客户端看的，只有真正拥有 kcTgs 的客户端才能解开它）
            );

            TgsResponsePayload rep = new TgsResponsePayload(
                    Base64.getEncoder().encodeToString(stCipher),
                    Base64.getEncoder().encodeToString(encPartCipher)
            );  //都转成Base64后组装响应

            // ⑥ 返回 TGS_REP
            DistributedLogger.logEvent("KDC-TGS刘紫妍", "EXEC", StatusCodes.SUCCESS, 0,
                    ProtocolConstants.MSG_TGS_REP, clientId, "ST issued");
            return new KdcServiceResult(rep.toJson().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_TGS_REP);
        } catch (Exception e) {
            return err(StatusCodes.ERR_INTERNAL, "ERR_TGS_INTERNAL", e.getMessage());
        }
    }

    // 解密并校验 Authenticator 中的 clientId 与时间戳是否在允许窗口内
    private String verifyAuthenticator(JsonObject req, String clientIdFromTgt, byte[] kcTgs, long now) {
        if (!req.has("authenticator")) {
            return "missing authenticator";
        }
        String authB64 = req.get("authenticator").getAsString();
        if (authB64 == null || authB64.isBlank()) {
            return "empty authenticator";
        }
        try {
            byte[] authCipher = Base64.getDecoder().decode(authB64);
            byte[] plain = SessionCrypto.unseal(authCipher, kcTgs);
            JsonObject auth = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!auth.has("clientId") || !auth.has("timestamp")) {
                return "authenticator JSON missing clientId/timestamp";
            }
            if (!clientIdFromTgt.equals(auth.get("clientId").getAsString())) {
                return "authenticator clientId does not match TGT";
            }
            long ts = auth.get("timestamp").getAsLong();
            if (Math.abs(now - ts) > AUTH_TIMESTAMP_SKEW_MS) {
                return "authenticator timestamp out of skew window";
            }
            return null;
        } catch (Exception e) {
            return "authenticator invalid: " + e.getMessage();
        }
    }

    // 将 ErrorPayload 封装为错误类型的 KdcServiceResult
    private static KdcServiceResult err(ErrorPayload p) {
        return new KdcServiceResult(p.toJsonBytes(), ProtocolConstants.MSG_ERR);
    }

    // 根据状态码、错误码和消息构造错误响应
    private static KdcServiceResult err(int status, String code, String message) {
        return err(ErrorPayload.of(status, code, message));
    }
}
