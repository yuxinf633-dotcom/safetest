# 开发环境统一说明（第 1 小时验收）

## 1. JDK 与 Maven

全员确认：

```bash
java -version    # 期望：OpenJDK 25.x
mvn -version     # 期望：Apache Maven 3.9 及以上
```

未安装 Maven 时：

- Windows：可使用 [Apache Maven](https://maven.apache.org/download.cgi) 解压后将 `bin` 加入 `PATH`，或通过包管理器安装 3.9+。
- 安装完成后在本仓库根目录执行 `mvn clean verify` 应能通过。

## 2. IntelliJ IDEA 设置（建议全员一致）

1. **Encoding**：`Settings` → `Editor` → `File Encodings`  
   - Global / Project：`UTF-8`  
   - 勾选 `Transparent native-to-ascii conversion`（若团队处理属性文件时需要）。

2. **Line endings**：`Settings` → `Editor` → `Code Style` → 对应语言 → 或其它路径下的 `Line separator` 设为 **LF**（与 `.editorconfig` 一致）。

3. **Indent**：`Settings` → `Editor` → `Code Style` → `Java` → `Tabs and Indents`  
   - **Tab size / Indent**：`4`  
   - **Use tab character**：关闭（使用空格）。

4. 打开本仓库根目录作为 Maven 项目：IDEA 应识别父 `pom.xml` 并导入四个子模块。

## 3. VS Code（若有人使用）

安装 **Extension Pack for Java**，工作区仍遵循仓库根目录 `.editorconfig`。

## 4. 时钟与联调（预告）

三机联调前建议操作系统时间与 NTP 同步（设计文档中的防重放与时间窗依赖一致时钟）。
