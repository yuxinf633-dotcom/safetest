# 冯宇欣 · Client 阅读任务（4 小包）

> **你的 Server 角色：** `.1` 跑 **Library Server**（AP 业务，9999）  
> **Client 里只需认：** Server 连哪、查询结果在哪显示、RSA 私钥放哪、AP 报文叫什么  
> **不用追：** ClientUI → Coordinator → Service 整条调用链（王楠讲）

预计时间：**约 1～1.5 小时**

---

## 包 1：配置（5 分钟）

**文件：** `client/src/main/resources/application.properties`

**只看这两行：**

```properties
library.host=192.168.129.1
library.port=9999
```

本机 IP 不同时，改 `application-local.properties` 里同名项。

**简答题 1：** Client 做图书查询（AP）时，TCP 连哪台机器的哪个端口？

---

## 包 2：图书查询界面（20 分钟）

**文件：** `client/src/main/java/com/netclass/library/client/ui/LibraryManagePanel.java`  
（整文件约 76 行，建议通读一遍）

**重点：**

- 标签页 **「图书查询」**
- 方法 **`setQueryResult(String text)`** — 查询结果（或错误文案）写进哪个文本框

**简答题 2：** 用户在「图书管理」里点查询后，成功或失败的文字显示在界面哪一块？

**常见失败：** `访问失败: Connection refused` → 多半是你 `.1` 上 Server 没启动或 IP 配错。

---

## 包 3：用户 RSA 私钥（15 分钟）

**文件：** `client/src/main/java/com/netclass/library/client/security/UserRsaKeyStore.java`  
（约 94 行，看类头注释和主要方法名即可）

**要知道：**

- 每个用户一把 RSA 私钥，注册或演示账号在 **`rsa-keys/`** 目录  
- AP 请求里 **clientSignature** 用这把私钥签（细节王楠讲）

**简答题 3：** AP 阶段客户端签名用的私钥文件大致存在哪里？和 userId 有什么关系？

---

## 包 4：AP 报文类型名字（10 分钟）

**文件：** `client/src/main/java/com/netclass/library/client/net/WirePacketUiFormatter.java`

**只看方法 `msgTypeName` 里：**

```java
case ProtocolConstants.MSG_AP_REQ -> "AP_REQ";
case ProtocolConstants.MSG_AP_REP -> "AP_REP";
```

**简答题 4：** Kerberos 六步里第 5、6 步对应什么报文？报文区里目标 IP 应该是谁（.1）？

---

## 演示任务（答辩约 1 分钟）

**前提：** 王楠已登录 + Kerberos 页已 **TGS 取票**（有 ST）；**你 `.1` 已 `run-server.ps1` 或等价启动 Server**。

1. Client → **图书管理** → **图书查询** → 输入关键词 → 查询  
2. **指给老师讲三处：**
   - 查询结果框有内容，或合理的错误提示  
   - Kerberos 页报文区：`SEND ... AP_REQ` → **`192.168.129.1:9999`**  
   - 报文区：`RECV ... AP_REP`  
   - **你 `.1` 终端** Server 有收到 AP 相关日志  

**对照你负责的 Server 代码（可选）：** 验 ST、`LibraryBusinessService` 等业务

---

## 可选边缘（有空再看，不看也不影响）

- `ApResult.java` — 5 行 record，AP 成功/失败封装  
- `HomePanel.java` — 首页说明文字  
- `application.properties` 里 `library.server.rsa.public.pem.path` — Client 验 Server 回包签名用  

---

## 不用看的（避免绕晕）

- `ClientApCoordinator.java`（业务分发逻辑，王楠讲）  
- `KerberosClientService.java` 里 `sendApRequest` 全文  
- `StaffWorkbenchPanel`、`AdminWorkbenchPanel`（馆员/管理员，时间不够可跳过）  

有问题问王楠即可。

---

## 三机串讲顺序（见老师时）

```text
王楠：登录 → AS → 有 TGT
刘紫妍：TGS 取票 → 有 ST（224）
你：图书查询 → AP（.1 Server）
```
