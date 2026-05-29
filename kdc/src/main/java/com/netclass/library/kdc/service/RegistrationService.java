package com.netclass.library.kdc.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.RoleCodes;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.dto.ErrorPayload;
import com.netclass.library.common.dto.RegisterResponsePayload;
import com.netclass.library.kdc.directory.KdcDirectory;

import java.nio.charset.StandardCharsets;

public final class RegistrationService {

    private final KdcDirectory directory;

    // 注入用户目录依赖
    public RegistrationService(KdcDirectory directory) {
        this.directory = directory;
    }

    // 处理读者自助注册请求：校验字段并写入新用户
    public KdcServiceResult process(byte[] payload) {
        // ① 解析请求
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "register body not JSON");
        }
        if (!req.has("userId") || !req.has("passwordHash") || !req.has("rsaPublicKeyPem")) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "missing userId/passwordHash/rsaPublicKeyPem");
        }
        // ② 字段校验
        String userId = req.get("userId").getAsString().trim();
        String passwordHash = req.get("passwordHash").getAsString().trim().toLowerCase();
        //rsa，有更改！
        String rsaPublicKeyPem = req.get("rsaPublicKeyPem").getAsString().trim();
        String displayName = req.has("displayName") ? req.get("displayName").getAsString() : userId;
        int userLevel = req.has("userLevel") ? req.get("userLevel").getAsInt() : 1;
        if (userId.isEmpty() || passwordHash.length() != 64 || rsaPublicKeyPem.isEmpty()) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_INVALID_USER", "userId, passwordHash or rsaPublicKeyPem invalid");
        }
        // ③ 角色限制
        if (userLevel != 1) {
            return err(StatusCodes.ERR_LEVEL_DENIED, "ERR_REGISTER_DENIED", "only reader self-registration allowed");
        }//自助注册只能注册普通读者
        // ④ 写入用户 + 返回
        //rsa，有更改！
        if (!directory.registerUser(userId, passwordHash, userLevel, displayName, rsaPublicKeyPem)) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_USER_EXISTS", "user already exists");
        }
        RegisterResponsePayload ok = new RegisterResponsePayload(
                StatusCodes.SUCCESS,
                "注册成功",
                userId,
                RoleCodes.READER
        );
        return new KdcServiceResult(ok.toJson().getBytes(StandardCharsets.UTF_8), ProtocolConstants.MSG_REGISTER_REP);
    }

    // 根据状态码、错误码和消息构造错误响应
    private static KdcServiceResult err(int status, String code, String message) {
        return new KdcServiceResult(
                ErrorPayload.of(status, code, message).toJsonBytes(),
                ProtocolConstants.MSG_ERR
        );
    }
}
