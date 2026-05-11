# Kerberos 图书馆管理系统（多模块 Maven）

父工程：`library-kerberos-parent`，子模块：`common-utils`、`client`、`kdc`、`server`。

## 环境要求

- **JDK 25**（与课程设计文档一致）
- **Maven 3.9+**（需加入 `PATH`；若需 Wrapper，在可访问 Maven Central 的网络下于项目根执行 `mvn -N wrapper:wrapper`）
- 编码与格式：**UTF-8**、**LF**、**4 空格缩进**（见仓库根目录 `.editorconfig`）

## 构建与运行

在项目根目录执行：

```bash
mvn -q clean verify
```

运行客户端（Swing UI）：

```bash
cd client
mvn -q exec:java
```

运行 KDC / 图书馆服务端占位入口：

```bash
cd kdc && mvn -q exec:java
cd ../server && mvn -q exec:java
```

## Git 分支约定（摘要）

- **main**：稳定可演示；仅合并已通过联调的变更。
- **dev**：日常集成。
- **feature-client / feature-kdc / feature-server**：各人从 **dev** 检出后创建，开发完成后合并回 **dev**。

详见 [docs/GIT_WORKFLOW.md](docs/GIT_WORKFLOW.md) 与 [docs/DEV_ENVIRONMENT.md](docs/DEV_ENVIRONMENT.md)。

## 首次推送（王楠）

在远程创建空仓库后：

```bash
git remote add origin <远程仓库 HTTPS 或 SSH URL>
git push -u origin main
git push -u origin dev
```

组员克隆后：

```bash
git clone <URL>
cd net_class
git checkout dev
git pull origin dev
git checkout -b feature-kdc   # 或 feature-client / feature-server
```
