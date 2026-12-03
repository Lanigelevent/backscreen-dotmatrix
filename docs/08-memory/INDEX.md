# 记忆索引

> **创建日期**：2026-11-06
> **当前状态**：维护中
> **权威范围**：高频上下文、指针索引、硬约定速查、数值获取命令
> **不是权威**：本篇只做索引与速查，所有事实以指针指向的文档为准
> **所有者**：工程保障团队
> **复核期限**：2026-12-06（每月复核）
> **主导模式**：参考
> **上次复核**：2026-11-06

## 1. 高频上下文

| 项 | 内容 |
|---|---|
| 当前阶段 | 主链路已闭环（翻面即时推送 + 背面朝上分钟刷新），工作重心转到验证收口与文档治理 |
| 活跃约束 | 推帧限流 120 次/分；MCP 调用必须在工作线程；游戏模式有勿扰守卫 |
| 最易踩的坑 | ① 覆盖安装会重置 appops，必须先装后授权；② 加速度计是 `Non-wakeup`，CPU 深睡即丢事件；③ 切回正面时清帧会让应用内容整体消失；④ 门禁只验结构不验事实 |

## 2. 指针索引

| 想找什么 | 去哪看 | 权威范围 |
|---|---|---|
| 项目是什么、边界在哪 | `docs/01-overview/README.md` | 定位、能力、术语 |
| 系统由什么组成、硬约束 | `docs/02-architecture/SYSTEM.md` | 分层、链路、局限 |
| 为什么这样设计 | `docs/03-decisions/DECISIONS.md` | 决策与代价 |
| 现在做到哪了 | `docs/04-progress/CHANGELOG.md` | 批次流水、版本 |
| 出问题怎么查 | `docs/05-troubleshooting/README.md` | 现象→根因→修复 |
| 命令怎么跑 | `docs/06-operations/README.md` | 操作与风险 |
| 还有什么没做 | `docs/07-tasks/ROADMAP-2026-11-06.md` | 任务与判据 |
| 团队必须守什么 | `docs/RULES.md` | 工程纪律 |
| 文档怎么导航 | `docs/INDEX.md` | 树内索引与取代关系 |

## 3. 硬约定速查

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

## 4. 数值获取方式

会变化的量一律现取，不要抄写：

```bash
# 当前安装版本
adb -s <serial> shell dumpsys package com.amoo.backscreen | grep versionName

# 最新构建产物
ls -t dotmatrix-native-*-full.apk | head -1

# 产物体积与哈希
sha256sum dotmatrix-native-*-full.apk | tail -1

# 源码规模（文件数与行数）
find app/src -name "*.java" | wc -l
find app/src -name "*.java" -exec cat {} + | wc -l

# 校验清单条目数
wc -l < SHA256SUMS.txt

# 最近 5 次真实推帧
adb -s <serial> shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -5"
```

## 5. 新会话开局三步

1. 读本篇（一分钟）。
2. 读 `docs/04-progress/HANDOFF-2026-11-06.md` 的当前状态与恢复第一步。
3. 需要动代码时，先读 `docs/RULES.md` 与 `docs/02-architecture/SYSTEM.md` 的硬约束。

## 相关文档

| 文档 | 关系 |
|---|---|
| `docs/INDEX.md` | 树内索引与取代关系 |
| `README.md` | 仓库统一入口 |
