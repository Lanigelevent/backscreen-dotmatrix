# 背屏点阵工坊 · 文档索引

> **权威范围**：日常文档导航与登记（八份日常 + 公开项目引用台账）。
> **不是权威**：事实正文在各文档与源码；记录原文在 `records/`。

> 唯一导航。回答「读哪份、哪份权威、旧文档去哪了」。
> 维护规则：新增/合并文档必须先在本页第 2 节登记；同一事实只在一处定义（R-017）。

## 1. 阅读路径

| 你是 | 从这里开始 |
|---|---|
| **要用它** | 根 `README.md` → `docs/USAGE.md` → 卡住查 `docs/TROUBLESHOOTING.md` |
| **要改它** | `docs/ARCHITECTURE.md` → `docs/CONTRIBUTING.md` → `docs/TESTING.md` |
| **要装它/出包** | `docs/OPERATIONS.md` |
| **出问题** | `docs/TROUBLESHOOTING.md` 第 0 节硬判据 → 对应条目 |
| **要评估** | `README.md`（边界）→ `docs/ARCHITECTURE.md` 第 9 节（局限）→ `records/CHANGELOG.md` 最新批次 |

## 2. 文档地图与权威范围

| 文件 | 权威范围 | 不管什么 |
|---|---|---|
| `README.md` / `README.en.md` | 门面：定位、十节摘要、入口 | 命令细节、故障定位 |
| `docs/INDEX.md` | 导航、阅读路径、取代关系、高频上下文 | 技术事实 |
| `docs/ARCHITECTURE.md` | 定位、术语、分层、组件职责、推送链路、外部依赖、硬约束、架构局限 | 参数默认值（以 `Prefs.java` 为准） |
| `docs/DECISIONS.md` | 每条决策的背景、候选、理由、代价、状态 | 当前实现细节 |
| `docs/OPERATIONS.md` | 环境、工具链、构建九步、安装部署、配置项、命令与风险、判据入口、禁令 | 故障根因分析 |
| `docs/USAGE.md` | 日常使用、五页签、推送节奏、硬判据、日志关键词、FAQ | 安装构建 |
| `docs/TESTING.md` | 测试分层、判据四组、CI、通过标准、覆盖边界 | 工程纪律（见 CONTRIBUTING） |
| `docs/CONTRIBUTING.md` | 社区贡献、R-001~022、安全披露、行为准则、接手顺序 | 技术机制 |
| `docs/TROUBLESHOOTING.md` | 9 类故障：现象→根因→定位→修复→预防→验证→失败方案 | 机制原理（见 ARCHITECTURE） |
| `docs/THIRD-PARTY.md` | 公开项目引用台账：引用来源与仓库地址、引用部分、本项目位置、许可证、依据 | 许可证全文（以各上游为准） |

## 3. 查阅型资产（不参与日常阅读）

> 下表路径相对**项目根**（`records/` 与 `docs/` 平级）；本页位于 `docs/`，从本页跳转请加 `../`。

| 路径 | 内容 | 纪律 |
|---|---|---|
| `records/CHANGELOG.md` | 按批次的变更流水、当前版本与产物取值方式、未验证事项 | 只追加，不回改 |
| `records/HANDOFF-2026-11-06.md` | 2026-11-06 交接点：状态、中断原因、恢复第一步 | 历史快照 |
| `records/ROADMAP-2026-11-06.md` | 任务与可检验的完成判据 | 任务权威源 |
| `records/BACKLOG.md` | 未完成项派生视图 | 冲突以 ROADMAP 为准 |
| `records/archive-2026-11-06-doc-restructure/` | 重构前的全部原始文档（含 ADR-001~003、KEY 机制说明、后台推送失效 runbook） | 只增不改，不按现状读 |
| `tests/`、`tools/`（仓库内） | 测试台与工具链实现 | 以代码为准，本目录不复制 |
| `.github/`、`.内部 Git 服务/`（仓库内） | Issue/PR 模板与 CI 编排 | — |

## 4. 取代关系（本次合并）

| 原文档 | 原权威范围 | 现权威位置 |
|---|---|---|
| `docs/01-overview/README.md` | 定位、边界、术语、运行前提 | `ARCHITECTURE.md` 第 1–3 节 |
| `docs/02-architecture/README.md` + `SYSTEM.md` | 分层、组件、链路、依赖、约束、局限 | `ARCHITECTURE.md` 第 4–9 节 |
| `docs/03-decisions/{README,DECISIONS}.md` | 决策与代价 | `DECISIONS.md` |
| `docs/06-operations/{README,BUILD-ENV}.md` | 环境、构建、安装、命令、判据、禁令 | `OPERATIONS.md` |
| `README.md` 使用/验证节 | 使用流程、硬判据、日志 | `USAGE.md` |
| 分散的测试/判据说明 | 测试分层与通过标准 | `TESTING.md` |
| `docs/RULES.md` + `CONTRIBUTING.md` + `SECURITY.md` + `CODE_OF_CONDUCT.md` | 纪律、协作、安全、行为 | `CONTRIBUTING.md` |
| `docs/05-troubleshooting/README.md` | 9 类故障 | `TROUBLESHOOTING.md` |
| `docs/08-memory/INDEX.md` | 高频上下文、指针、取数命令 | 本页第 5 节 |
| `docs/INDEX.md` | 树内索引 | 本页 |

## 5. 高频上下文与取数命令（原 08-memory 合并）

**当前阶段**：主链路已闭环（翻面即时推送 + 背面朝上分钟刷新），工作重心转到验证收口与文档治理（截至 2026-11-06 交接点）。

**活跃约束**：推帧限流 120 次/分；MCP 调用必须在工作线程；游戏模式有勿扰守卫。

**最易踩的坑**：① 覆盖安装会重置 appops，必须先装后授权；② 加速度计是 `Non-wakeup`，CPU 深睡即丢事件；③ 切回正面时清帧会让应用内容整体消失；④ 门禁只验结构不验事实。

**硬约定速查**：

| 约定 | 内容 |
|---|---|
| 包名 | `com.amoo.backscreen`（旧包名 `com.amoo.dotmatrix` 已废弃，源码中不得出现） |
| 画布 | 17 列 × 23 行 = 391 格 |
| 通道端点 | `http://127.0.0.1:8765/mcp` |
| 安装白名单键 | `settings secure usb_install_item_com.amoo.backscreen` |
| 日志位置 | `/sdcard/Android/data/com.amoo.backscreen/files/push.log` |
| 诊断文件 | 应用私有目录 `files/` 下的诊断 JSON |
| 关键日志字段 | `face -> BACK_UP`、`push len=391`、`sensor lag=`、`cache=`、`push coalesced` |
| 文档编号 | 决策 `DEC-`、任务 `T-`、约束 `R-`，均三维序号，只追加不重排 |

**数值获取方式**（会变化的量一律现取）：

```bash
# 当前安装版本
adb -s <serial> shell dumpsys package com.amoo.backscreen | grep versionName
# 最新构建产物
ls -t dotmatrix-native-*-full.apk | head -1
# 产物体积与哈希
sha256sum dotmatrix-native-*-full.apk | tail -1
# 源码规模
find app/src -name "*.java" | wc -l
find app/src -name "*.java" -exec cat {} + | wc -l
# 校验清单条目数
wc -l < SHA256SUMS.txt
# 最近 5 次真实推帧
adb -s <serial> shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -5"
```

## 6. 新会话开局三步

1. 读本页（一分钟）。
2. 读 `records/HANDOFF-2026-11-06.md` 的当前状态与恢复第一步。
3. 需要动代码时，先读 `CONTRIBUTING.md` 第 2–5 节与 `ARCHITECTURE.md` 第 8–9 节。

## 7. 文档结构变更提示（本轮合并）

原 9 份说明文档 + 4 份根治理文档合并为 8 份日常文档 + `THIRD-PARTY.md`；`records/` 保留全部追加型记录原文。合并明细见 `MIGRATION.md`。