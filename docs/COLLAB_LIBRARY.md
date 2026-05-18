# 王楠（Client）↔ 冯宇欣（Library Server）AP 联调

## 王楠需要做的

1. **`application-local.properties`**（或默认配置）里 **`library.host` / `library.port`** 指向冯宇欣跑服务的机器；本机联调为 **`127.0.0.1:9999`**。
2. 先完成 **AS + TGS**（拿到 ST），再点 **「查询资源」** 发 **AP_REQ（MsgType=0x05）**。
3. 客户端已按约定组 **`businessPayload`**（Base64 内 JSON）：
   - **`resourceId`**：关键字为 `1001` / `2001` / `3001` 时用该值；否则默认 **1001**，关键字写入 **`resourceHint`**（模糊）。
   - **`action`**：当前固定 **1**（查询）。
   - **不含 `userLevel`**：权限仅来自 ST 解密（服务端鉴权）。
   - **`action`**：`1` 查询 / `2` 下载（2001、3001 仅支持下载）。
   - **`levelFilter`**：与 UI「等级」下拉一致，可选。
4. 响应优先展示 **`plainResponse`**；若无则展示格式化后的整段 JSON。

## 冯宇欣需要保证的

- 监听 **`127.0.0.1:9999`**（或约定 IP）时，TCP 仍使用 **`WireFraming`** 长度前缀 + **`PacketCodec`** 与 **`protocol.key.hex`** 与 client/KDC 一致。
- 入站 **`MsgType=0x05`**，出站 **`MsgType=0x06`**。
