# 王楠 ↔ 刘紫妍（KDC）协作与联调

## 分工建议

| 角色 | 内容 |
|------|------|
| **王楠（你）** | 已在 `client` 侧实现协议帧、重试与 UI；可在 `feature-kdc` 上提交 **KDC 协议骨架**（TCP + MAC + 占位 AS_REP/TGS_REP），减少刘紫妍从零搭 Socket 的时间。 |
| **刘紫妍** | 在骨架类 **`KdcClientSession`**（或新建包）里替换桩实现：**用户校验、TGT/ST 签发、encPart 加密、数据库** 等设计文档中的 AS/TGS 逻辑。 |

## Git 推荐流程

1. **更新 dev**：`git checkout dev`，`git pull origin dev`  
2. **刘紫妍专属分支**：`git checkout -b feature-kdc`（若你已建好可直接拉她的分支协作）  
3. **王楠代笔骨架后**：在 `feature-kdc` 上 `commit` → `push origin feature-kdc`  
4. **刘紫妍**：`git fetch`，`git checkout feature-kdc`，`git pull`，继续开发  
5. **合并**：功能稳定后由一人发起 **Merge Request：`feature-kdc` → `dev`**（不要在 `main` 上直接开发）

## IP 与配置（不要把你室友的真实 IP 提交进仓库）

- **客户端**：把仅本机使用的覆盖文件放到  
  `client/src/main/resources/application-local.properties`  
  （已在 `.gitignore` 中忽略）。可复制 `application-local.properties.example` 改名后填写：  

  ```properties
  kdc.host=刘紫妍机器的实际IP或127.0.0.1
  kdc.port=8888
  ```

- **KDC 侧**：监听默认 **`0.0.0.0:8888`**（`kdc/src/main/resources/application.properties`）。刘紫妍本机如需改端口，可用同目录下的 **`application-local.properties`**（同样被 git 忽略）。

## 本地验证（两台或一台电脑）

**终端 1 — KDC**

```powershell
cd D:\python_code\net_class
mvn -pl kdc -am package -q
mvn -pl kdc exec:java
```

看到 `KDC listening on 0.0.0.0:8888` 即就绪。

**终端 2 — Client**

确保 `client.mock.enabled=false`，且 `kdc.host` 指向运行 KDC 的机器（本机联调用 `127.0.0.1`，写在 `application-local.properties`）。

```powershell
cd D:\python_code\net_class
mvn clean install -q
cd client
mvn exec:java
```

登录后应能通过 **AS → TGS**（仍为占位 JSON；**AP** 需冯宇欣的图书馆服务）。

## 刘紫妍改代码时的抓手

- **入口**：`com.netclass.library.kdc.KdcApplication`  
- **协议处理**：`com.netclass.library.kdc.net.KdcClientSession` — 替换 `STUB_TGT` / `STUB_ST` 分支内的逻辑，保留 **长度前缀帧 + `PacketCodec.verifyAndExtractPayload` / `buildFrame`** 与 **响应 `msgType`**（AS_REP=`0x02`，TGS_REP=`0x04`）。  
- **共用协议**：`common-utils` 中的 `PacketCodec`、`WireFraming`、`HeaderMac` — **勿复制粘贴第二套实现**，避免三端 MAC 不一致。
