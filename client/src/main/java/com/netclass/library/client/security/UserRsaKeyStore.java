/**
 * UserRsaKeyStore - 用户 RSA 密钥本地存储
 *
 * 功能：
 * 1. 加载演示账号的私钥（classpath rsa-keys/{userId}-private.pem）
 * 2. 注册时生成密钥对并写入本地目录
 * 3. 读取公钥 PEM 供 KDC 注册使用
 *
 * 说明：
 * - 私钥仅保存在客户端，用于 AP_REQ 的 clientSignature
 * - 公钥在注册时上传 KDC，Server 验签时使用
 */
package com.netclass.library.client.security;

import com.netclass.library.common.crypto.RsaDigitalSignature;
import com.netclass.library.common.crypto.RsaKeyResources;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.Optional;

/**
 * 每用户 RSA 私钥管理
 * 优先读本地目录，其次读 classpath 演示密钥
 */
public final class UserRsaKeyStore {

    private final Path keysDirectory;  // 用户密钥目录（client.rsa.keys.dir）

    public UserRsaKeyStore(Path keysDirectory) {
        this.keysDirectory = keysDirectory;
    }

    /**
     * 加载用户 RSA 私钥
     * 查找顺序：本地 {userId}-private.pem → classpath rsa-keys/{userId}-private.pem
     *
     * @param userId 用户 ID
     * @return 私钥；找不到时 empty
     */
    public Optional<PrivateKey> loadPrivateKey(String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        try {
            // 1. 本地文件（注册后写入）
            Path file = keysDirectory.resolve(userId + "-private.pem");
            if (Files.isRegularFile(file)) {
                return Optional.of(RsaDigitalSignature.loadPrivateKeyPem(Files.readString(file, StandardCharsets.UTF_8)));
            }
            // 2. classpath 演示密钥
            String classpath = "rsa-keys/" + userId + "-private.pem";
            try {
                return Optional.of(RsaDigitalSignature.loadPrivateKeyPem(RsaKeyResources.readClasspathPem(classpath)));
            } catch (IllegalStateException ignored) {
                return Optional.empty();
            }
        } catch (IOException | GeneralSecurityException e) {
            return Optional.empty();
        }
    }

    /**
     * 生成 RSA 密钥对并保存到本地目录
     * 注册新用户时调用；同时写入 private.pem 与 public.pem
     *
     * @param userId 用户 ID
     * @return 新生成的密钥对
     */
    public KeyPair generateAndStore(String userId) throws IOException, GeneralSecurityException {
        KeyPair pair = RsaDigitalSignature.generateKeyPair();
        Files.createDirectories(keysDirectory);
        Path privateFile = keysDirectory.resolve(userId + "-private.pem");
        Path publicFile = keysDirectory.resolve(userId + "-public.pem");
        Files.writeString(privateFile, RsaDigitalSignature.toPemPrivate(pair.getPrivate()), StandardCharsets.UTF_8);
        Files.writeString(publicFile, RsaDigitalSignature.toPemPublic(pair.getPublic()), StandardCharsets.UTF_8);
        return pair;
    }

    /**
     * 读取用户公钥 PEM（注册请求上传 KDC）
     *
     * @param userId 用户 ID
     * @return PEM 格式公钥字符串
     */
    public String readPublicKeyPem(String userId) throws IOException, GeneralSecurityException {
        Path publicFile = keysDirectory.resolve(userId + "-public.pem");
        if (Files.isRegularFile(publicFile)) {
            return Files.readString(publicFile, StandardCharsets.UTF_8);
        }
        Optional<PrivateKey> privateKey = loadPrivateKey(userId);
        if (privateKey.isEmpty()) {
            throw new IOException("No RSA key pair found for user: " + userId);
        }
        throw new IOException("Public key file missing for user: " + userId);
    }
}
