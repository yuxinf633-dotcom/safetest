# 刘紫妍 · Client 阅读任务（4 小包）

> **你的 Server 角色：** 224 跑 **TGS** + MySQL  
> **Client 里只需认：** TGS 连哪、界面哪两步、报文叫什么、Session 多什么  
> **不用追：** ClientUI → Coordinator → Service 整条调用链（王楠讲）

预计时间：**约 1～1.5 小时**

---

## 包 1：配置（5 分钟）

**文件：** `client/src/main/resources/application.properties`

**只看这两行：**

```properties
tgs.host=192.168.129.224
tgs.port=8888
```

本机 IP 不同时，改 `application-local.properties` 里同名项（该文件不提交 Git）。

**简答题 1：** Client 发 TGS_REQ 时，TCP 连哪台机器的哪个端口？

---

## 包 2：Kerberos 调试页 UI（15 分钟）

**文件：** `client/src/main/java/com/netclass/library/client/ui/KerberosTracePanel.java`

**只看：**

- 六步列表 **第 3、4 行**（C→TGS、TGS→C）
- 按钮 **「TGS 取票」**
- 页面下方 **「协议报文（线路 SEND / RECV）」** 文本区

**简答题 2：** 登录成功后，Kerberos 页哪两个步骤对应 TGS？成功时这两步显示什么状态？

---

## 包 3：报文类型名字（10 分钟）

**文件：** `client/src/main/java/com/netclass/library/client/net/WirePacketUiFormatter.java`

**只看方法 `msgTypeName` 里：**

```java
case ProtocolConstants.MSG_TGS_REQ -> "TGS_REQ";
case ProtocolConstants.MSG_TGS_REP -> "TGS_REP";
```

**简答题 3：** 报文区里 msgType 为 `TGS_REQ(0x03)`、`TGS_REP(0x04)` 分别表示什么？

---

## 包 4：Session 里 TGS 多了什么（15 分钟）

**文件：** `client/src/main/java/com/netclass/library/client/session/KerberosSession.java`

**只看字段注释：**

| 字段 | 含义 |
|------|------|
| `ticketTgt` / `kcTgs` | 登录（AS）后已有 |
| `ticketSt` / `kcV` | **TGS 成功后新增** |

对照 Kerberos 页 **「当前票据（TGT / ST）」** 表格：TGS 前后 ST 一行变化。

**简答题 4：** TGS 成功后，Client 的 Session 里新多了哪两样？（说中文即可：服务票据 + 服务会话密钥）

---

## 演示任务（答辩约 1 分钟）

**前提：** 王楠本机已启动 AS + Client，且已登录拿到 TGT。

1. 王楠登录 Client  
2. **你操作：** 侧边栏 → **Kerberos 协议** → 点 **「TGS 取票」**  
3. **指给老师讲三处：**
   - Client 六步第 3、4 步变 **「成功」**
   - 报文区出现 `SEND ... TGS_REQ` 和 `RECV ... TGS_REP`（目标 224:8888）
   - **你 224 终端** KDC 日志里有 `ST issued`（或 `role=TGS` 收到 TGS_REQ）

**对照你负责的 KDC 代码（可选）：** `kdc/.../TicketGrantingService.java` — 验 TGT、签 ST

---

## 可选边缘（有空再看，不看也不影响）

- `ClientModules.java` — 模块名字常量  
- `application-local.properties` — 本机覆盖 `tgs.host`

---

## 不用看的（避免绕晕）

- `ClientUI.java`、`ClientAuthCoordinator.java`、`ClientApCoordinator.java`  
- `KerberosClientService.java` 全文  
- 图书查询、馆员、管理员各 Panel  

有问题问王楠即可。
