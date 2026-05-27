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

    public RegistrationService(KdcDirectory directory) {
        this.directory = directory;
    }

    public KdcServiceResult process(byte[] payload) {
        JsonObject req;
        try {
            req = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "register body not JSON");
        }
        if (!req.has("userId") || !req.has("passwordHash") || !req.has("rsaPublicKeyPem")) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_MALFORMED_JSON", "missing userId/passwordHash/rsaPublicKeyPem");
        }
        String userId = req.get("userId").getAsString().trim();
        String passwordHash = req.get("passwordHash").getAsString().trim().toLowerCase();
        String rsaPublicKeyPem = req.get("rsaPublicKeyPem").getAsString().trim();
        String displayName = req.has("displayName") ? req.get("displayName").getAsString() : userId;
        int userLevel = req.has("userLevel") ? req.get("userLevel").getAsInt() : 1;
        if (userId.isEmpty() || passwordHash.length() != 64 || rsaPublicKeyPem.isEmpty()) {
            return err(StatusCodes.ERR_BAD_REQUEST, "ERR_INVALID_USER", "userId, passwordHash or rsaPublicKeyPem invalid");
        }
        if (userLevel != 1) {
            return err(StatusCodes.ERR_LEVEL_DENIED, "ERR_REGISTER_DENIED", "only reader self-registration allowed");
        }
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

    private static KdcServiceResult err(int status, String code, String message) {
        return new KdcServiceResult(
                ErrorPayload.of(status, code, message).toJsonBytes(),
                ProtocolConstants.MSG_ERR
        );
    }
}
