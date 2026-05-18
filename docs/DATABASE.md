# 数据库说明

## 导入

**PowerShell（推荐）** — 在项目目录执行：

```powershell
cd D:\python_code\net_class\sql
.\import.ps1
```

或使用 mysql 内置 `source`（不要用 `<` 管道，易乱码）：

```powershell
& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u root -p --default-character-set=utf8mb4 -e "source D:/python_code/net_class/sql/schema.sql"
```

**CMD**：

```cmd
mysql -u root -p --default-character-set=utf8mb4 < D:\python_code\net_class\sql\schema.sql
```

## 配置 JDBC

在 `kdc`、`server` 的 `application-local.properties` 中设置（勿提交密码）：

```properties
jdbc.url=jdbc:mysql://127.0.0.1:3306/kerberos_library?useSSL=false&serverTimezone=Asia/Shanghai
jdbc.user=root
jdbc.password=你的密码
```

## 演示账号（口令均为 `123456`）

| 账号 | 角色 | user_level |
|------|------|------------|
| 20260001 | 读者 | 1 |
| GUEST_01 | 游客读者 | 1 |
| 20260002 | 馆员 | 2 |
| ADMIN_01 | 管理员 | 3 |

## 核心表

| 表 | 负责人 | 用途 |
|----|--------|------|
| kdc_user_credentials | 刘紫妍 | 用户、等级、冻结、失败计数 |
| kdc_auth_failure_log | 刘紫妍 | 认证失败审计 |
| kdc_ticket_revocation | 刘紫妍 | 强制下线 |
| lib_book | 冯宇欣 | 图书主数据 |
| lib_borrow_order | 冯宇欣 | 借还流程 |
| lib_reservation | 冯宇欣 | 预约 |
| lib_audit_log | 冯宇欣 | 操作审计 |
| lib_resource_catalog | 冯宇欣 | AP 资源/电子文件 |

## AP action 与业务

见 `common-utils` 中 `ActionCodes` 与 `docs/PERMISSION_MATRIX.md`。
