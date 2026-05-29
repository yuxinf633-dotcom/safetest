# 第一步：配置与启动 — 逐行讲解

> 阅读顺序：`pom.xml` → `application.properties` → `application-local.properties` → `ClientSettings.java` → `ClientUI.main` / 构造函数开头  
> 在总流程中的位置：**程序启动 → 读配置 → 创建 Kerberos 服务**，尚未登录。

---

## 总流程中的位置

```text
main() → new ClientUI()
           ├─ ClientSettings.load()     ← 本步核心
           └─ new KerberosClientService(settings, ...)
```

---

## 1. `client/pom.xml` 逐行

| 行号 | 代码 | 解释 |
|------|------|------|
| 1 | `<?xml ...?>` | XML 声明，Maven 项目描述文件 |
| 2-5 | 注释 | 说明本文件管理依赖与构建 |
| 6-8 | `<project ...>` | Maven 项目根，命名空间 |
| 11 | `<modelVersion>4.0.0</modelVersion>` | POM 模型版本 |
| 14-19 | `<parent>` | 继承父工程 `library-kerberos-parent`，版本与公共编译配置在父 `pom.xml` |
| 22 | `<artifactId>client</artifactId>` | 本模块名叫 **client** |
| 23 | `<packaging>jar</packaging>` | 打成 jar，可 `java -jar` 或 `exec:java` 运行 |
| 26 | `<description>...</description>` | 描述：Swing 客户端 + Kerberos 流程 |
| 31-35 | `common-utils` 依赖 | **必看**：协议帧、DTO、DES/RSA 全在公共模块，Client 只调用 |
| 38-48 | `gson` 依赖 | JSON 序列化：AS/TGS/AP 消息体都是 JSON |
| 51-55 | `flatlaf` 依赖 | Swing 现代皮肤 |
| 63-69 | `exec-maven-plugin` | 配置 `mainClass=ClientUI`，故 `mvn -pl client exec:java` 从这里启动 |

---

## 2. `application.properties` 逐行

路径：`client/src/main/resources/application.properties`（打进 jar，提交 Git）

| 行号 | 代码 | 解释 |
|------|------|------|
| 1 | `# Kerberos library client...` | 注释：本机运行客户端的默认配置 |
| 2 | `kdc.host=192.168.129.224` | **AS/TGS** 目标机器 IP（连刘紫妍 KDC） |
| 3 | `kdc.port=8888` | KDC 监听端口，须与对方 `kdc.bind.port` 一致 |
| 4 | `library.host=192.168.129.224` | **AP 业务** 目标 IP（图书馆 Server） |
| 5 | `library.port=9999` | Server 监听端口 |
| 7 | 注释 | Server 业务可能较慢，读超时不要太小 |
| 8 | `# TCP 连接超时` | 注释 |
| 9 | `connect.timeout.ms=8000` | `Socket.connect` 最多等 8 秒，超时 → Connect timed out |
| 10 | `# TCP 读超时` | 注释 |
| 11 | `read.timeout.ms=20000` | 等对方回包最多 20 秒 |
| 12 | `# AP 重试次数` | 注释 |
| 13 | `retry.max=1` | 额外重试 1 次（共 2 次尝试），用于 `TcpExchange.sendAndReceive` |
| 14 | `# AP 重试间隔` | 注释 |
| 15 | `retry.delays.ms=3000` | 重试前睡眠 3000ms |
| 17 | `# 最大帧大小` | 注释 |
| 18 | `frame.max.bytes=1048576` | 单帧最大 1MB，防恶意大包 |
| 20 | `# 离线演示` | 注释 |
| 21 | `client.mock.enabled=false` | `true` 时不真连网，Kerberos 服务返回 mock |
| 23 | `# ST 过期` | 注释 |
| 24 | `client.st.auto.renew=true` | AP 收到 status=202 时自动再 TGS 并重发 AP |
| 26 | `# 联调丢包模拟` | 注释 |
| 27 | `network.drop.probability=0.0` | 0=关闭模拟丢包（课设联调一般 0） |
| 28 | `network.extra.delay.ms=0` | 额外延迟毫秒，0=不加延迟 |
| 30 | `# 64 位 hex` | 注释 |
| 31 | `protocol.key.hex=a1b2...` | **32 字节密钥的十六进制**，三端一致，用于帧 **MAC**（非 DES） |
| 33 | `# RSA 密钥目录` | 注释 |
| 34 | `client.rsa.keys.dir=rsa-keys` | 用户私钥目录名（相对路径会转绝对路径） |
| 35 | `# Server 公钥 PEM` | 注释 |
| 36 | `library.server.rsa.public.pem.path=classpath:rsa-keys/server-public.pem` | 从 classpath 读 Server 公钥，验 AP_REP 的 `serverSignature` |

---

## 3. `application-local.properties` 逐行

路径：`client/src/main/resources/application-local.properties`（**.gitignore 不提交**）

| 行号 | 代码 | 解释 |
|------|------|------|
| 1 | `# 本机覆盖配置` | 后加载，**覆盖** `application.properties` 同名项 |
| 3-4 | 注释 | 说明临时联调：Server 与 KDC 同机 |
| 6 | `kdc.host=192.168.129.224` | 本机联调 KDC IP |
| 7 | `kdc.port=8888` | 端口 |
| 8 | `library.host=192.168.129.224` | 本机联调 Server IP |
| 9 | `library.port=9999` | 端口 |
| 11 | `network.drop.probability=0.0` | 关闭丢包模拟 |

---

## 4. `ClientSettings.java` 逐行

路径：`client/src/main/java/.../config/ClientSettings.java`

### 4.1 文件头与 import（1-29）

| 行号 | 代码 | 解释 |
|------|------|------|
| 1-13 | 文件注释 | 说明本类职责：加载配置、不可变对象、含 RSA |
| 14 | `package ...config` | 包名：配置子包 |
| 16 | `import NetworkChaos` | 联调用：模拟丢包/延迟 |
| 17 | `import RsaDigitalSignature` | 解析 PEM、加载公钥 |
| 18 | `import RsaKeyResources` | 从 classpath 读 PEM 文本 |
| 19 | `import HeaderMac` | 把 `protocol.key.hex` 转成 32 字节 |
| 21-28 | `java.io` / `Path` / `PublicKey` 等 | 读流、路径、RSA 公钥类型 |

### 4.2 字段定义（35-65）

| 行号 | 代码 | 解释 |
|------|------|------|
| 35 | `public final class ClientSettings` | `final`：不可继承；配置只读 |
| 39 | `kdcHost` | 存 `kdc.host` |
| 40 | `kdcPort` | 存 `kdc.port` |
| 41 | `libraryHost` | 存 `library.host` |
| 42 | `libraryPort` | 存 `library.port` |
| 45 | `connectTimeoutMs` | TCP 连接超时 |
| 46 | `readTimeoutMs` | TCP 读超时 |
| 49 | `retryMax` | 最大重试次数 |
| 50 | `retryDelaysMs` | 每次重试间隔列表 |
| 53 | `frameMaxBytes` | 最大帧长 |
| 54 | `mockEnabled` | 是否 mock |
| 55 | `protocolKey` | **byte[32]**，帧 MAC 密钥 |
| 58 | `networkChaos` | 丢包/延迟模拟器对象 |
| 61 | `stAutoRenew` | ST 过期是否自动续 |
| 64 | `rsaKeysDirectory` | 用户 RSA 私钥目录 Path |
| 65 | `libraryServerPublicKey` | Server RSA **公钥**对象（启动时加载） |

### 4.3 私有构造函数（71-103）

| 行号 | 代码 | 解释 |
|------|------|------|
| 71 | `private ClientSettings(` | 私有：外部只能 `load()` 创建 |
| 72-86 | 参数列表 | 与上面字段一一对应 |
| 88-102 | `this.xxx = xxx` | 赋值给 final 字段，之后不可改 |

### 4.4 `load()` 方法（116-191）

| 行号 | 代码 | 解释 |
|------|------|------|
| 116 | `public static ClientSettings load()` | 静态工厂：全局入口读配置 |
| 117 | `Properties p = new Properties()` | Java 键值对容器 |
| 121-126 | 读 `application.properties` | `ClassLoader.getResourceAsStream`：从 classpath 读，与运行目录无关 |
| 124 | `p.load(in)` | 加载到 Properties |
| 130-135 | 读 `application-local.properties` | 同名 key **覆盖** 前面的值 |
| 138 | `retryMax = Integer.parseInt(...)` | 解析重试次数，默认 "1" |
| 139 | `dropProb = Double.parseDouble(...)` | 丢包概率，默认 0.10（properties 里常改 0.0） |
| 140 | `delayMs = Long.parseLong(...)` | 额外延迟 |
| 143 | `rsaKeysDir = Path.of(...).toAbsolutePath()` | RSA 目录转绝对路径 |
| 144 | `readPem(p, "library.server...", "rsa-keys/...")` | 读 Server 公钥 PEM 字符串 |
| 145-150 | `loadPublicKeyPem` | PEM → `PublicKey`；失败抛 IOException（启动失败弹窗） |
| 153 | `return new ClientSettings(` | 构造不可变对象 |
| 155-156 | `kdc.host` / `kdc.port` | 传入 KDC 地址 |
| 159-160 | `library.host` / `library.port` | 传入 Server 地址 |
| 163-164 | 超时 | connect / read |
| 167-168 | retryMax + parseDelays | 重试策略 |
| 171 | frame.max.bytes | 帧上限 |
| 174 | mockEnabled | mock 开关 |
| 177-179 | HeaderMac.parseProtocolKeyHex | **协议 MAC 密钥** 32 字节 |
| 182 | `new NetworkChaos(dropProb, delayMs)` | 封装丢包/延迟 |
| 185 | stAutoRenew | ST 自动续租 |
| 188-189 | rsaKeysDir + serverPublicKey | RSA 相关 |

### 4.5 `readPem()`（197-211）

| 行号 | 代码 | 解释 |
|------|------|------|
| 197 | `private static String readPem(...)` | 读 PEM 文件内容为字符串 |
| 198 | `configured = p.getProperty(...).trim()` | 读配置项，去空格 |
| 199 | `if (!configured.isBlank())` | 有配置才走分支 |
| 200-201 | `startsWith("classpath:")` | 显式 classpath 前缀 |
| 201 | `readClasspathPem(...)` | 从 jar 内 resources 读 |
| 203 | `Path.of(configured)` | 否则当文件路径 |
| 204-205 | `Files.isRegularFile` | 磁盘上存在则读文件 |
| 208 | `readClasspathPem(configured...)` | 磁盘没有则仍尝试 classpath（防工作目录不对） |
| 210 | `readClasspathPem(defaultResource)` | 配置为空则用默认资源路径 |

### 4.6 `parseDelays()`（227-251）

| 行号 | 代码 | 解释 |
|------|------|------|
| 227 | `parseDelays(csv, retryMax)` | 把 `"3000"` 或 `"1000,2000"` 转成 List |
| 231-237 | 按逗号 split | 解析每个延迟毫秒 |
| 241-243 | while 填充 | 条数不足用最后一个值补齐 |
| 246-248 | 截断 | 条数过多则截到 retryMax |

### 4.7 Getter（258-367）

| 行号 | 代码 | 解释 |
|------|------|------|
| 258-367 | `kdcHost()` 等 | 只读访问；`KerberosClientService`、`TcpExchange` 通过 settings 取配置 |

**谁在用（验收常问）：**

| Getter | 使用方 |
|--------|--------|
| `kdcHost/port` | `sendAsRequest`、`sendTgsRequest` |
| `libraryHost/port` | `sendApRequest` |
| `protocolKey()` | `PacketCodec.buildFrame` / `verifyAndExtractPayload` |
| `libraryServerPublicKey()` | `parseApRep` 验 Server 签 |
| `rsaKeysDirectory()` | `UserRsaKeyStore` |

---

## 5. `ClientUI.java` 启动相关逐行

### 5.1 `main` 方法（1294-1308）

| 行号 | 代码 | 解释 |
|------|------|------|
| 1294 | `public static void main` | JVM 入口 |
| 1295 | `SwingUtilities.invokeLater(() -> {` | 在 **EDT** 线程创建 UI，Swing 规定 |
| 1297 | `FlatLightLaf.setup()` | 安装 FlatLaf 浅色主题 |
| 1298 | `UIManager.put("defaultFont", ...)` | 全局默认字体 |
| 1299-1300 | `catch (Exception ignored)` | 主题失败不影响启动 |
| 1302 | `ClientUI ui = new ClientUI()` | 构造主窗口；内部 `ClientSettings.load()` |
| 1303 | `ui.setVisible(true)` | 显示窗口 |
| 1304-1307 | `catch` + `JOptionPane` | 构造失败（如 RSA 读不到）弹「启动失败」 |

### 5.2 构造函数开头（126-131）

| 行号 | 代码 | 解释 |
|------|------|------|
| 126 | `public ClientUI() throws IOException` | 配置加载失败向上抛 |
| 128 | `settings = ClientSettings.load()` | **第一步核心**：读 properties → ClientSettings |
| 131 | `kerberos = new KerberosClientService(settings, log)` | 把配置注入协议服务；`log` 写 UI 日志区 |

---

## 6. 与 Kerberos 六步的关系（本步未涉及的部分）

| 配置项 | 用于哪一步 |
|--------|------------|
| `kdc.host:8888` | ① AS_REQ ② TGS_REQ |
| `library.host:9999` | ⑤ AP_REQ |
| `protocol.key.hex` | 每一步帧的 MAC |
| `library.server.rsa.public.pem` | ⑥ AP_REP 验 Server RSA 签 |
| 用户私钥（非本类加载） | ⑤ AP_REQ 客户端 RSA 签 |

`kcTgs`、`kcV`、TGT、ST **不在配置文件**，AS/TGS 成功后存在 `KerberosSession`（第二步讲）。

---

## 7. 自检题

1. 改联调 IP 应改哪个文件？  
2. `protocol.key.hex` 和 DES 会话密钥一样吗？  
3. 启动失败提示 `server-public.pem` 是在哪一行代码弹窗？  
4. `ClientSettings` 为什么用 `final` 字段？  

---

## 下一步

阅读 **第二步：登录 AS** → `LoginPanel` → `handleLogin` → `KerberosClientService.sendAsRequest` → `KerberosSession`。
