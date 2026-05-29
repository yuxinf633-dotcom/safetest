# AS / TGS 直接运行

现在已经改成直接运行，不需要手动传参数。

## 你的电脑：192.168.129.224

开 3 个 PowerShell，分别运行：

```powershell
mvn -pl kdc exec:java
```

```powershell
mvn -pl server exec:java
```

```powershell
mvn -pl client exec:java
```

这台电脑上的 KDC 会自动识别为 TGS。

## AS 电脑：192.168.129.239

只运行：

```powershell
mvn -pl kdc exec:java
```

这台电脑上的 KDC 会自动识别为 AS。

## 自动连接的地址

客户端会自动这样发请求：

```text
AS_REQ  -> 192.168.129.239:8888
TGS_REQ -> 192.168.129.224:8888
AP_REQ  -> 192.168.129.224:9999
```

AS、TGS、Library Server 都默认连接你的 MySQL：

```properties
jdbc.url=jdbc:mysql://192.168.129.224:3306/kerberos_library?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai
jdbc.user=root
jdbc.password=123456
```

## 第一次只做一次

数据库远程授权我已经帮你执行过了。

如果另一台电脑连不上你的电脑，说明 Windows 防火墙没放行。用管理员身份打开 PowerShell，运行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\open-demo-firewall-ports.ps1
```

它会放行：

```text
3306  MySQL
8888  TGS/KDC
9999  Library Server
```
