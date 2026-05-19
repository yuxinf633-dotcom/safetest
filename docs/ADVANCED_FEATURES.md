# 高级特性说明（DES 课设版）

## 1. DES 加密要求

本项目按课程要求固定使用 DES-CBC-PKCS5Padding：

- TGT 使用 KDC/TGS 长期 DES 密钥加密。
- ST 使用 Library Server 长期 DES 密钥加密。
- AS_REP encPart、TGS_REP encPart、Authenticator、businessPayload、AP_REP encResponse 使用会话 DES 密钥加密。
- 三端不再提供算法切换配置项，也不再包含其他对称加密分支。

## 2. MySQL

执行 `sql/schema.sql` 建库建表。然后在 **kdc** 和 **server** 的 `application-local.properties` 配置：

```properties
jdbc.url=jdbc:mysql://127.0.0.1:3306/kerberos_library?useSSL=false&serverTimezone=UTC
jdbc.user=root
jdbc.password=你的密码
```

`jdbc.url` 留空时使用内存种子数据。

## 3. ST 自动续期

`client.st.auto.renew=true`：AP 收到 `status=202` 时自动重新申请 ST 并重发一次 AP。

## 4. 丢包模拟

客户端 `network.drop.probability=0.10`：发送/接收随机丢包，配合 `retry.max=3` 观察重传。

## 5. ERR_FREQ_LIMIT

外网模式（Header flag bit0=1）下，KDC/Library 对同一用户滑动窗口限流，默认 30 次/60 秒。

## 6. 下载 action=2

资源 `biz_action_code=2` 时走下载响应，成功响应包含 `downloadBase64` 字段。
