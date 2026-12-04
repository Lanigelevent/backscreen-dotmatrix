# MIGRATION · backscreen-dotmatrix 文档合并记录

> **文件性质**：本次合并时点记录（非现行权威）；现行结构以 `docs/INDEX.md` 为准；后续已追加 `THIRD-PARTY.md` 与 `records/` 双件（开发日志/待办）。

日期：2026-12-03
规范：项目维护手册中的 DOC-STANDARD.md（仓外资产，不在本仓）
原仓库：`repos/内部 Git 服务/backscreen-dotmatrix`（只读，未改动）
产出：`docs-optimized/backscreen-dotmatrix/`

## 1. 合并策略

- **说明性文档**（overview / architecture / decisions / operations / usage / testing / rules / troubleshooting）合并为 8 份：README（已有）+ INDEX + ARCHITECTURE + DECISIONS + OPERATIONS + USAGE + TESTING + CONTRIBUTING + TROUBLESHOOTING。
- **追加型记录**（CHANGELOG / HANDOFF / ROADMAP / BACKLOG / archive）**原文复制**到 `records/`，不改写。
- **社区模板**（`.github/ISSUE_TEMPLATE`、PR 模板）保留原位，不复制。
- 文档数量：说明性 17 份 → 8 份日常文档（-53%）；总阅读面（含 records）由 37 份 → 8 份日常 + 5 份查阅资产 + 模板。

## 2. 文件级映射

| 原文件 | 新位置 | 处理 |
|---|---|---|
| `docs/01-overview/README.md` | `docs/ARCHITECTURE.md` §1–3 | 合并，删除类入口说明与元信息块 |
| `docs/02-architecture/README.md` | `docs/ARCHITECTURE.md` §4 | 合并（仅保留分层约定） |
| `docs/02-architecture/SYSTEM.md` | `docs/ARCHITECTURE.md` §4–9 | 合并，组件表/链路/约束/局限全文保留 |
| `docs/03-decisions/README.md` | `docs/DECISIONS.md` 编号规则 | 合并 |
| `docs/03-decisions/DECISIONS.md` | `docs/DECISIONS.md` | 7 条决策全文保留 + 新增索引表 |
| `docs/05-troubleshooting/README.md` | `docs/TROUBLESHOOTING.md` | 9 类故障全文保留（含定位命令、失败方案、未根治说明） |
| `docs/06-operations/README.md` | `docs/OPERATIONS.md` §1–2、§4–9 | 合并 |
| `docs/06-operations/BUILD-ENV.md` | `docs/OPERATIONS.md` §2–3、§7 | 合并，工具链路径/九步/脚本约束保留 |
| `docs/RULES.md` | `docs/CONTRIBUTING.md` §2–5 | R-001~022 全部保留 |
| `CONTRIBUTING.md` | `docs/CONTRIBUTING.md` §1、§8 | 合并，社区流程与双语要点保留 |
| `SECURITY.md` | `docs/CONTRIBUTING.md` §6 | 合并 |
| `CODE_OF_CONDUCT.md` | `docs/CONTRIBUTING.md` §7 | 合并为要点，保留官方链接 |
| `docs/08-memory/INDEX.md` | `docs/INDEX.md` §5 | 合并，高频上下文/硬约定/取数命令保留 |
| `docs/INDEX.md` | `docs/INDEX.md` | 重写导航 + 取代关系 + 登记规则 |
| `README.md` 使用/验证节 | `docs/USAGE.md` | 抽取为独立使用文档；README 保留十节摘要 |
| `README.md` 测试节 + 判据说明 | `docs/TESTING.md` | 汇总为唯一测试入口 |
| `docs/04-progress/CHANGELOG.md` | `records/CHANGELOG.md` | 原文复制 |
| `docs/04-progress/HANDOFF-2026-11-06.md` | `records/HANDOFF-2026-11-06.md` | 原文复制 |
| `docs/07-tasks/ROADMAP-2026-11-06.md` | `records/ROADMAP-2026-11-06.md` | 原文复制 |
| `docs/07-tasks/BACKLOG.md` | `records/BACKLOG.md` | 原文复制 |
| `docs/archive/2026-11-06-doc-restructure/` | `records/archive-2026-11-06-doc-restructure/` | 原文复制 |
| `docs/08-memory/`（目录） | 已并入 `docs/INDEX.md` §5 | 目录可删除（原文件保留在仓库） |

## 3. 删除的重复内容（均可在原文中找回）

- 每份文档的 8 行元信息块（创建日期/状态/权威范围/所有者/复核期限/主导模式/上次复核）：合并后由 INDEX 的统一声明替代。
- 5 份「类入口 README」的「本类管什么/不管什么/文档清单/类内约定」：属导航性重复，合并到 INDEX。
- 各文档末尾「相关文档」表：改由 INDEX 的文档地图统一承担。
- README 与 SYSTEM 重复的「五页签/推送节奏」：README 保留摘要，细节只在 USAGE。
- 06-operations 与 RULES 重复的「禁令」：操作步骤留在 OPERATIONS，纪律条目统一在 CONTRIBUTING。

## 4. 待确认项

1. **交接点时效**：`records/HANDOFF-2026-11-06.md` 为 2026-11-06 状态；当前仓库 HEAD 已在其后多次提交。需确认当前接手入口是否仍以该文件为准，或应生成新交接点。
2. **实测读数出处**：DEC-005「每秒抖动近百次」、DEC-006「灭屏 135 秒 CPU 时间持续增长」为当时实测，未注明设备/系统版本；复现时需重新测量。
3. **工具链绝对路径**：`OPERATIONS.md` 保留 `<本机用户目录>\...` 路径（原 BUILD-ENV 即如此），含用户名；换机必须修改，若要公开仓建议改为占位符。
4. **版本快照**：原 `OPERATIONS.md` 示例使用 `9.76 / 166`，`USAGE.md`/`INDEX.md` 不写版本字面量；需确认示例版本是否需随当前 APK 更新。
5. **`.内部维护工具/memory/`**：原仓库存在的 7 份工作记忆（2026-10-31~11-06）未纳入合并（属会话记忆而非项目说明）；如需保留，应归入 `records/memory/` 并在 INDEX 登记。
6. **`docs/04-progress/README.md`**：类入口文件未在映射表中（内容仅为导航），已由 INDEX 取代；确认可删除。

## 5. 验证

- 结构：新文档均为 H1 唯一、H2 分层，无跳级。
- 链接：新文档之间的 Markdown 链接已校验（见交付自检结果）；`records/` 路径为项目根相对路径，已在 INDEX 标注基准。
- 内容：原文事实（命令、参数、退出码、路径、判据、限制、失败方案）逐条保留；未新增任何未在原文出现的功能或命令。

## 6. 回滚

删除 `docs-optimized/backscreen-dotmatrix/` 即可；原仓库文件未改动。