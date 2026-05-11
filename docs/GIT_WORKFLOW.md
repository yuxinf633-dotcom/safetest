# Git 协作流程（与设计文档第 7.4 节一致）

## 分支模型

| 分支 | 用途 |
|------|------|
| `main` | 稳定可演示；保护主分支，禁止直接推送未经评审的实验性提交。 |
| `dev` | 日常集成；功能分支合并目标优先为 `dev`。 |
| `feature-client` | 王楠：客户端与联调入口。 |
| `feature-kdc` | 刘紫妍：KDC（AS/TGS）。 |
| `feature-server` | 冯宇欣：图书馆服务端。 |

## 初始化状态（已完成于本仓库）

- `main` 与 `dev` 在首个骨架提交上指向同一提交均可；推送时两个分支都应存在于远程，便于组员以 `dev` 为起点。

## 组员日常流程

1. 克隆仓库后切换到 dev 并更新：

   ```bash
   git checkout dev
   git pull origin dev
   ```

2. 创建或切换到个人功能分支（从 `dev` 拉出）：

   ```bash
   git checkout -b feature-kdc
   ```

3. 开发与本地提交：

   ```bash
   git add -A
   git commit -m "feat(kdc): describe change"
   ```

4. 合并回 dev（通过 Merge Request / Pull Request 或直接由集成负责人合并，按课程组约定执行）。

5. 里程碑节点由负责人将 `dev` 合并至 `main` 并打标签（可选）。

## 禁止项

- 禁止在 `main` 上直接开发。
- 禁止跳过自测与协议变更文档就更改报文字段。
- 合并前尽量保证 `mvn clean verify` 通过。
