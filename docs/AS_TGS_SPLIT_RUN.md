# AS / TGS 分机运行

## 角色与 IP

| 机器 | IP | 进程 |
|------|-----|------|
| 王楠（Client + AS） | 192.168.129.239 | `run-as.ps1` + `run-client.ps1` |
| 刘紫妍（TGS + MySQL） | 192.168.129.224 | `run-tgs.ps1` + MySQL |
| 冯宇欣（Library Server） | 192.168.129.1 | `run-server.ps1` |

## 重要：Maven 启动方式

**不要**用 `mvn exec:java -pl kdc -am`（会误在父 POM 上执行 exec 而失败）。

在项目根目录用脚本（推荐）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-as.ps1
powershell -ExecutionPolicy Bypass -File scripts\run-tgs.ps1
powershell -ExecutionPolicy Bypass -File scripts\run-client.ps1
powershell -ExecutionPolicy Bypass -File scripts\run-server.ps1
```

或手动两步：

```powershell
mvn -pl kdc -am compile
mvn -pl kdc exec:java '-Dkdc.role=as'    # 本机 AS
mvn -pl kdc exec:java '-Dkdc.role=tgs'  # 224  TGS
```

## 192.168.129.239（你：AS + Client）

终端 1 — AS：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-as.ps1
```

成功标志：`KDC server started on 0.0.0.0:8888 role=AS`

终端 2 — Client：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-client.ps1
```

本机 `kdc/application-local.properties` 已设 `kdc.role=as`，MySQL 连 224。

## 192.168.129.224（队友：TGS + MySQL）

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-tgs.ps1
```

成功标志：`role=TGS`。MySQL 监听 `0.0.0.0:3306`。

## 192.168.129.1（冯宇欣：Server）

```powershell
powershell -ExecutionPolicy Bypass -File scripts\run-server.ps1
```

## 客户端请求走向

```text
AS_REQ  -> 192.168.129.239:8888
TGS_REQ -> 192.168.129.224:8888
AP_REQ  -> 192.168.129.1:9999
```

AS、TGS、Server 的 JDBC 默认都指向 224 的 MySQL：

```properties
jdbc.url=jdbc:mysql://192.168.129.224:3306/kerberos_library?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai
jdbc.user=root
jdbc.password=123456
```

## 防火墙（224 上 MySQL / 8888 需放行）

```powershell
powershell -ExecutionPolicy Bypass -File scripts\open-demo-firewall-ports.ps1
```
