# docs 树内索引

> **创建日期**：2026-11-06
> **当前状态**：维护中
> **权威范围**：docs 树内每份文档的归属、权威范围、取代关系、当前是否有效
> **不是权威**：仓库总导航见根 `README.md`；文档内容以各文档自身为准
> **所有者**：工程保障团队
> **复核期限**：2026-12-06（每月复核）
> **主导模式**：参考
> **上次复核**：2026-11-06

## 1. 门面文档（docs 根）

| 文件 | 权威范围 | 状态 |
|---|---|---|
| `INDEX.md` | 本索引：归属与取代关系 | 生效 |
| `RULES.md` | 工程约束，编号 `R-` | 生效 |

## 2. 正文八类

| 类目录 | 入口 | 正文文档 | 权威范围 |
|---|---|---|---|
| `01-overview/` | `README.md` | 同类入口即正文 | 定位、边界、术语 |
| `02-architecture/` | `README.md` | `SYSTEM.md` | 分层、链路、硬约束、局限 |
| `03-decisions/` | `README.md` | `DECISIONS.md` | 决策与代价 |
| `04-progress/` | `README.md` | `CHANGELOG.md`、`HANDOFF-2026-11-06.md` | 变更流水、交接点 |
| `05-troubleshooting/` | `README.md` | 同类入口即正文 | 现象、根因、修复、失败方案 |
| `06-operations/` | `README.md` | `BUILD-ENV.md` | 操作步骤、工具链 |
| `07-tasks/` | `README.md` | `ROADMAP-2026-11-06.md`、`BACKLOG.md` | 任务与判据、未完成汇总 |
| `08-memory/` | `INDEX.md` | 同类入口即正文 | 高频上下文、指针、取数命令 |

## 3. 冻结层与归档

| 路径 | 内容 | 纪律 |
|---|---|---|
| `archive/2026-11-06-doc-restructure/` | 重构前的全部原始文档 | 只增不改，不参与日常跟踪 |

## 4. 取代关系

| 原文档 | 原权威范围 | 现权威位置 | 归档位置 |
|---|---|---|---|
| `背屏点阵工坊-项目说明.md` | 项目全貌（含版本流水、技术要点、已知问题） | 拆分为 `01-overview/README.md`、`02-architecture/SYSTEM.md`、`04-progress/CHANGELOG.md`、`05-troubleshooting/README.md`、`06-operations/README.md` | `archive/2026-11-06-doc-restructure/` |
| `KEY机制交接说明.md` | 钥匙机制常量、实测矩阵、故障对应、部署前提 | 常量与取数进 `08-memory/INDEX.md`；机制进 `02-architecture/SYSTEM.md`；决策进 `03-decisions/DECISIONS.md`；部署进 `06-operations/README.md`；故障进 `05-troubleshooting/README.md` | `archive/2026-11-06-doc-restructure/` |
| `adr/ADR-001.md`–`ADR-003.md` | 三条独立决策记录 | 合并为 `03-decisions/DECISIONS.md` 的 `DEC-005`、`DEC-006` 及其背景 | `archive/2026-11-06-doc-restructure/adr/` |
| `runbooks/后台推送失效.md` | 后台推送排障流程 | `05-troubleshooting/README.md` 第 0 节与第 1–7 条 | `archive/2026-11-06-doc-restructure/runbooks/` |

> 历史快照仅用于追溯，**不得据其推断当前行为**。需要当前事实时，走本篇第 2 节的权威位置。

## 5. 登记检查

新增文档时必须同时做到：

1. 在本篇第 2 节对应类别中登记（文件名 + 权威范围）。
2. 在该类入口文档的「文档清单」中登记。
3. 若取代了旧文档，在第 4 节补一行取代关系。

文档结构判据 `tools/docs-check.ps1` 会检查「类目录中的文档是否都在本篇登记」。

## 6. 类内约定

- 类目录内不再建二级目录（批次记录 `BATCHES/` 除外）。
- 文档文件名用中文名词短语或英文大写单词，不用日期后缀（交接点与任务卡除外）。
- 每份正文文档必须带元信息块，字段固定见手册 §6.1。
- 归档区文档豁免元信息要求，但需在归档目录的说明文件里做目录级声明。

## 相关文档

| 文档 | 关系 |
|---|---|
| `../README.md` | 仓库统一入口，负责仓根导航 |
| `08-memory/INDEX.md` | 新会话的高频上下文与取数命令 |
| `archive/2026-11-06-doc-restructure/README.md` | 归档区说明与目录级豁免声明 |
