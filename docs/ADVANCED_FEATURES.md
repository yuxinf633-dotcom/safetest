# 高级特性说明（M4+）

## 1. AES PacketSeal（`crypto.mode=aes`）

- 会话字段（`encPart`、`authenticator`、`businessPayload`、`encResponse`）使用 **AES-256-CBC + HMAC-SHA256（EtM）**。
- 票据 TGT/ST 仍使用 **AES IV||ciphertext**（无内层 MAC，与主密钥加密一致）。
- 三端 `application.properties` 须一致：`crypto.mode=aes` 或 `des`。

## 2. MySQL

1. 执行 `sql/schema.sql` 建库建表。
2. 在 **kdc**、**server** 的 `application-local.properties` 配置：

```properties
jdbc.url=jdbc:mysql://127.0.0.1:3306/kerberos_library?useSSL=false&serverTimezone=UTC
jdbc.user=root
jdbc.password=你的密码
```

`jdbc.url` 留空时使用内存种子数据。

## 3. ST 自动续租

`client.st.auto.renew=true`：AP 收到 `status=202` 时自动 TGS 并重放一次 AP（对用户无感）。

## 4. 10% 丢包模拟

客户端 `network.drop.probability=0.10`：发送/接收随机丢包，配合 `retry.max=3` 观察重传。

## 5. ERR_FREQ_LIMIT

外网模式（首部 flag bit0=1）下，KDC/Library 对同一用户滑动窗口限流（默认 30 次/60 秒）。

## 6. 下载 action=2

- 资源 **2001、3001** 的 `biz_action_code=2`（仅允许下载）。
- UI 选择「下载 (action=2)」；成功响应含 `downloadBase64` 字段。
