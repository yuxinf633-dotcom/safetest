/**
 * ClientRegistrationService - 客户端用户注册服务
 *
 * 功能：
 * 1. 本地生成 RSA 密钥对（双向不可否认所需）
 * 2. 将公钥随注册请求发送给 KDC
 * 3. 通过 TCP 与 KDC 完成 MSG_REGISTER_REQ 交互
 *
 * 流程：
 * 1. generateAndStore → 写入 {userId}-private.pem / public.pem
 * 2. 构建 RegisterRequestPayload（含 rsaPublicKeyPem）
 * 3. 封装协议帧并发送到 KDC
 * 4. 解析注册响应
 */
package com.netclass.library.client.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.netclass.library.client.config.ClientSettings;
import com.netclass.library.client.net.TcpExchange;
import com.netclass.library.client.security.UserRsaKeyStore;
import com.netclass.library.common.ProtocolConstants;
import com.netclass.library.common.StatusCodes;
import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.dto.RegisterRequestPayload;
import com.netclass.library.common.packet.HeaderMac;
import com.netclass.library.common.packet.PacketCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.function.Consumer;

/**
 * 向 KDC 注册新用户
 * 密码以 SHA256 哈希传输；RSA 公钥一并登记供 Server 验签
 */
public final class ClientRegistrationService {

    private final ClientSettings settings;       // 客户端配置
    private final TcpExchange tcp;               // TCP 通信
    private final UserRsaKeyStore rsaKeyStore;   // RSA 密钥存储

    public ClientRegistrationService(ClientSettings settings) {
        this(settings, null);
    }

    public ClientRegistrationService(ClientSettings settings, Consumer<String> wirePacketLog) {
        this.settings = settings;
        this.tcp = new TcpExchange(settings, wirePacketLog);
        this.rsaKeyStore = new UserRsaKeyStore(settings.rsaKeysDirectory());
    }

    /**
     * 注册新用户
     *
     * @param userId 用户 ID
     * @param passwordPlain 明文密码（本地 SHA256 后发送）
     * @param displayName 显示名称（可为 null，默认 userId）
     * @return KDC 返回的成功消息
     * @throws IOException 网络错误或注册被拒绝
     */
    public String register(String userId, String passwordPlain, String displayName) throws IOException {
        try {
            // 步骤1: 生成 RSA 密钥对并保存本地
            KeyPair pair = rsaKeyStore.generateAndStore(userId);
            String publicPem = RsaDigitalSignature.toPemPublic(pair.getPublic());

            // 步骤2: 构建注册请求体（含公钥 PEM）
            RegisterRequestPayload body = new RegisterRequestPayload(
                    userId,
                    HeaderMac.sha256HexUtf8(passwordPlain),
                    displayName == null ? userId : displayName,
                    1,
                    publicPem
            );
            byte[] payload = body.toJsonBytes();
            int seq = 1;

            // 步骤3: 封装协议帧（MSG_REGISTER_REQ + MAC）
            byte[] frame = PacketCodec.buildFrame(
                    ProtocolConstants.HEADER_LENGTH + payload.length,
                    ProtocolConstants.MSG_REGISTER_REQ,
                    PacketCodec.flags(false),
                    PacketCodec.algoDefault(),
                    seq,
                    payload,
                    settings.protocolKey()
            );

            // 步骤4: 发送到 KDC 并等待响应
            byte[] raw = tcp.sendAndReceive(settings.kdcHost(), settings.kdcPort(), frame, seq);
            byte[] jsonBytes = PacketCodec.verifyAndExtractPayload(raw, settings.protocolKey());
            String json = new String(jsonBytes, StandardCharsets.UTF_8);
            JsonObject rep = JsonParser.parseString(json).getAsJsonObject();

            // 步骤5: 解析结果
            if (rep.has("status") && rep.get("status").getAsInt() == StatusCodes.SUCCESS) {
                return rep.has("message") ? rep.get("message").getAsString() : "注册成功";
            }
            if (rep.has("message")) {
                throw new IOException(rep.get("message").getAsString());
            }
            if (rep.has("errorCode")) {
                throw new IOException(rep.get("errorCode").getAsString());
            }
            throw new IOException("注册失败: " + json);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("注册密钥生成失败: " + e.getMessage(), e);
        }
    }
}
