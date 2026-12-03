# 背屏点阵工坊

[![CI](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml/badge.svg)](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84)

[简体中文](README.md) | [English](README.en.md)

> STEPX Neo 背屏（17×23 MiniLED，391 格）的原生 Android 应用。翻到背面即显示当前时间与电量；也可以推送素材、图片、文字、手绘、动效与通知提醒。独立 APK，不依赖作品容器运行时，不引入任何第三方库。

一句话说清边界：它只服务于**这一台设备的这一块背屏**，不做通用点阵屏工具，不做多机型适配，不绕过平台鉴权。

## 目录

- [1. 简介](#1-简介)
- [2. 功能特性](#2-功能特性)
- [3. 工作原理](#3-工作原理)
- [4. 环境要求](#4-环境要求)
- [5. 构建](#5-构建)
- [6. 安装与部署](#6-安装与部署)
- [7. 配置](#7-配置)
- [8. 使用与验证](#8-使用与验证)
- [9. 架构与仓库结构](#9-架构与仓库结构)
- [10. 开发与测试](#10-开发与测试)
- [11. 已知限制与排障](#11-已知限制与排障)
- [12. 文档导航](#12-文档导航)
- [13. 社区与贡献](#13-社区与贡献)
- [14. 许可与第三方](#14-许可与第三方)

## 1. 简介

原始形态是一个跑在 Step Studio 作品容器里的点阵工具：页面由平台运行时承载，点阵写入靠容器转发。这个形态能出画面，但有三处绕不过去——

| 问题 | 表现 | 原生重写后的处理 |
|---|---|---|
| 容器生命周期不可控 | 退到后台后画面停在最后一帧 | 常驻前台服务 + 传感器事件 + 分钟广播驱动推帧 |
| 界面受平台页面约束 | 素材、图案、文字、手绘要来回跳页 | 自绘五页签，编辑类能力合并到一页内分段切换 |
| 依赖平台 SDK | 构建链重、无法精确控制请求次数 | 零依赖构建（aapt2 / javac / d8 / zipalign / apksigner） |

重写保留了原工具的版式参数与素材语义（模板 `c1`/`c2`/`c6`/`c7`、亮度分级、夜间降亮），把「什么时候推、推什么、推给哪块屏」全部收进应用自己手里。

### 1.1 术语速查

| 术语 | 含义 |
|---|---|
| 背屏 | 设备背面的 17×23 MiniLED 点阵区，本应用唯一的输出面 |
| 帧 | 一次下发的 391 格数据，每格是 0–255 的亮度 |
| 钥匙 / keyhost | 用户自有 Studio 作品包，携带被平台认可的 API Key；应用不生成也不修改它 |
| 通道 / MCP | 本机 HTTP JSON-RPC 服务（`127.0.0.1:8765/mcp`），写背屏的唯一合法入口 |
| 翻面即推 | 默认节奏：检测到背面朝上就推一帧当前内容 |
| 自定义帧 | 通过通道写入、由系统持久保存的帧；背屏点亮时优先派发它 |

## 2. 功能特性

### 2.1 五个页签

| 页签 | 能做什么 | 关键点 |
|---|---|---|
| 时钟 | 选模板、调亮度、开夜间降亮 | 四种版式：时间 + 电量、只显示时间、电量单显、时间 + 天气；夜间自动降亮 |
| 编辑 | 素材、图案、文字、手绘四段页内切换 | 内置素材栅格；相册图片取景 + 阈值 + 抖动；文字点阵化；手绘三档笔刷（1×1 / 2×2 / 3×3） |
| 动效 | 程序化动效、内置灰度动画、相册 GIF、体感游戏 | 呼吸、星空、音浪、生命、烟花、秒跳、横幅；爱心、雪落、波浪、流星、风车、方块；GIF 后台解码、超帧率自动跳帧 |
| 提醒 | 通知到达时把来源与标题推上背屏 | 微信、QQ、短信等来源识别；按来源分类筛选；可关自动提醒 |
| 设置 | 全局偏好集中管理 | 推送节奏、亮屏追帧、夜间自动降亮、运动触发灵敏度、背屏熄灭自动点亮 |

右下角的圆形 `↑` 是「发送到背屏」：任何时候点一下就把当前画面手动推一帧，用于调试或补推；日常靠翻面与亮屏事件自动推送。

「体感俄罗斯方块」是彩蛋型功能：倾斜手机左右移动、前倾旋转，游戏期间背屏常亮并完全勿扰，退出后自动恢复原内容与推送。

### 2.2 顶栏「更多」菜单

能力通道（API Key）、背屏状态、导出备份、导入备份、清空所有数据、使用说明、安装钥匙组件、后台保活设置、推送节奏、语言（跟随系统 / 中文 / English）、复制帧码。

低频调试项（复制帧码）与破坏性操作（清空数据）都收在菜单里，不占常驻界面。

### 2.3 两种推送节奏

| 节奏 | 行为 | 耗电 | 什么时候用 |
|---|---|---|---|
| 翻面即推（默认） | 翻到背面立即推一帧；背面朝上期间按整分刷新；翻回正面停止刷新并让背屏熄灭 | 较低：只在翻面与整分工作 | 日常使用 |
| 每分钟常驻 | 后台每分钟推一帧，不翻面也保持内容新鲜 | 明显更高：需持锁并关闭系统冻结 | 需要背屏长期动态，且能接受待机耗电 |

切换入口在「设置」页与「更多」菜单，两处指向同一设置项。

## 3. 工作原理

```
        翻转                    朝向判定                写屏
  ┌─────────────┐   ┌──────────────────────┐   ┌──────────────────┐
  │ 加速度计 5Hz │ → │ z < −5.5 判背面朝上  │ → │ 点亮 → 组帧 → 下发 │
  └─────────────┘   │ 同朝向 2 秒内只处理一次│   └──────────────────┘
                     └──────────────────────┘            │
                                                          ↓
                                    背面朝上：对齐整分再推；翻回正面：停止
```

一次翻面推送的八步：采集（加速度计回调）→ 判定（z 轴阈值）→ 节流（同朝向 2 秒一次）→ 点亮（工作线程调系统能力）→ 组帧（按模板渲染 391 格）→ 下发（经 MCP 通道写入）→ 续刷（背面朝上按整分循环）→ 收尾（翻回正面停止循环、熄灭，**保留**已写入的帧）。失败分支、组件边界与逐项职责以[系统组成与约束](docs/02-architecture/SYSTEM.md)第 3 节为准。

### 3.1 三个外部前提

| 前提 | 形式 | 缺失表现 |
|---|---|---|
| 系统 MCP 服务 | 本机 HTTP JSON-RPC，`127.0.0.1:8765/mcp` | 所有推送失败，界面显示「等待通道」 |
| 钥匙组件 | 独立 APK，需被平台激活过一次，提供被认可的 API Key | 通道返回 401 |
| 系统背屏服务 | `BackScreenDisplayManager`（运行在 `system_server`） | 无法点亮或接管背屏 |

钥匙的生效条件是「那个作品包已安装并激活」，与本应用进程无关，因此不同包名、不同 uid 也能通过鉴权；应用**不生成、不修改、不仿冒** key。公开分发不包含任何钥匙组件或 API Key，需使用你自己的作品包。

### 3.2 三条硬约束

| 约束 | 违反后果 |
|---|---|
| 推帧限流 120 次/分（burst 20），401 与 429 一律不重试 | 重试会放大限流，关键帧被丢，画面停在旧内容 |
| 所有通道调用必须在工作线程 | 主线程网络异常，界面卡死或 ANR |
| 翻面路径不得清除自定义帧 | 背屏回落到系统待机图层，应用内容整体消失 |

## 4. 环境要求

| 项 | 要求 |
|---|---|
| 设备 | STEPX Neo（Step AOS），17×23 MiniLED 背屏 |
| Android | 最低 API 26，目标 API 34；实际验证机为 Android 16 / API 36 |
| 网络 | 不需要外网，唯一通信是本机回环 |
| 设备侧前提 | 安装白名单、`SYSTEM_ALERT_WINDOW=allow`、`cached_apps_freezer=disabled` |
| 构建机 | Windows（主链路）或 Linux（历史脚本）；JDK 17 + Android SDK build-tools 34 + android-34 平台包 |
| 钥匙组件 | 你自己的 Studio 作品包（本仓库不附带） |
| 许可 | Apache License 2.0（见[许可与第三方](#14-许可与第三方)） |

## 5. 构建

产物输出到**仓库根目录**（不在 `dist/`），`full` 版会把 `app/assets/` 整目录注入 APK，`light` 版不含钥匙组件。

```bash
# Windows（主链路）
cmd //c "app\\build.cmd <versionName> <versionCode> full"

# Linux（历史脚本，需自行确认与 Windows 链路等价）
./app/build.sh <versionName> <versionCode>
```

工具链路径与签名参数在 `app/build.cmd` / `app/build.sh` 顶部配置，属机器相关配置，换机时按脚本注释调整：

- 需要 `aapt2` / `d8` / `zipalign` / `apksigner`（build-tools 34.0.0）与 `android.jar`（android-34）、JDK 17；
- 签名使用你自己的 keystore，口令的提供方式见脚本内注释；密钥材料不入库，口令不进入公开仓；
- 构建会把 `versionName` / `versionCode` 写回 `app/AndroidManifest.xml`，不要手改版本字段。

构建工具链的版本锁定与步骤顺序见[构建环境与工具链](docs/06-operations/BUILD-ENV.md)。

## 6. 安装与部署

以下命令在仓库根目录执行，`<serial>` 替换为设备序列号。

```bash
# 1) 设备安装白名单（未配置时 adb 安装会被系统拒绝）
adb -s <serial> shell "settings put secure usb_install_item_com.amoo.backscreen '<名称>:1'"

# 2) 安装（会重置 appops，故必须在授权之前）
adb -s <serial> install -r dotmatrix-native-<versionName>-full.apk

# 3) 授权与全局开关（顺序不可颠倒）
adb -s <serial> shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow
adb -s <serial> shell settings put global cached_apps_freezer disabled

# 4) 启动
adb -s <serial> shell am force-stop com.amoo.backscreen
adb -s <serial> shell am start -n com.amoo.backscreen/.MainActivity
```

一次性完成上述步骤的封装脚本：`deploy.cmd <apk路径> [adb路径]`（依次完成白名单 → 钥匙组件 → 通道自检 → 主应用 → 重新授权 → 关全局冻结 → 启动）。

### 6.1 三个必须知道的部署事实

1. **覆盖安装会重置 appops**：`adb install -r` 之后必须重新授权，否则推送静默失效，界面上却看不出异常。
2. **全局冻结开关是整机代价**：`cached_apps_freezer=disabled` 会让所有后台应用都不再被系统冻结，待机耗电上升；撤销用 `enabled`，但翻面唤醒会立刻失效。
3. **顺序固定为「装 → 授权 → 开关 → 启动」**：`deploy.cmd` 已把顺序固化；手工部署时同样按第 6 节命令顺序执行并回读确认。

逐条命令的作用、风险与回滚方式见[运维手册](docs/06-operations/README.md)的命令清单。

## 7. 配置

| 设置项 | 位置 | 说明 |
|---|---|---|
| 推送节奏 | 设置页 / 更多菜单 | 翻面即推（默认）或每分钟常驻 |
| 能力通道 API Key | 更多菜单 → 能力通道 | 填写你自己的 Studio 作品包签发的 key；本仓库不含默认 key |
| 夜间自动降亮 | 设置页 | 按时间段降低背屏亮度 |
| 亮屏追帧 | 设置页 | 背屏点亮时补推最新内容 |
| 运动触发灵敏度 | 设置页 | 调节翻面检测阈值相关参数 |
| 背屏熄灭自动点亮 | 设置页 | 推送前是否自动点亮背屏 |
| 语言 | 更多菜单 | 跟随系统 / 中文 / English |
| 通知提醒 | 提醒页 | 按来源分类筛选，可整体关闭 |

设置项默认值与读写逻辑以 `app/src/com/amoo/backscreen/Prefs.java` 为准。

## 8. 使用与验证

### 8.1 日常使用

- **翻面看时间**：把手机翻到背面，背屏立即显示当前时间与电量；背面朝上期间按整分刷新；翻回正面停止刷新并熄灭，已写入的帧保留。
- **手动补推**：点右下角浮动 `↑` 按钮，任何画面立即推一帧（日志记为 manual push）。
- **自定义画面**：编辑页选素材/图片/文字/手绘，确认预览后推送；自定义帧持久保存，背屏点亮时优先派发。
- **提醒上屏**：通知到达时把来源与标题推上背屏；可在提醒页按来源筛选。

### 8.2 唯一硬判据

只认真实推帧记录，不认「服务在跑」「心跳在跑」「通知还在」——这三者在推送实际失败时同样成立，历史上多次因此误判为已修复。

```bash
adb -s <serial> shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -5"
```

判据：出现 `push len=391 ... ok=true`，且同一行的 `time=HH:mm` 与设备当前时间一致。

### 8.3 日志关键词对照

| 关键词 | 含义 |
|---|---|
| `face -> BACK_UP (z=…, lag=…ms)` | 已判定翻面，`lag` 是传感器事件送达延迟 |
| `back up: done in …ms, sensor lag=…, cache=HH:mm` | 组帧完成，以及本次所用的是哪一刻的时间 |
| `push len=391 ... ok=true` | 真实写屏成功 |
| `push coalesced` | 5 秒内的重复推帧被合流（正常，不是失败） |
| `push no-retry` | 401 或 429 直接放弃（设计如此） |
| `minute tick on` | 分钟广播已注册并触发 |
| `backup tick on` | 背面朝上的整分刷新循环已启动 |

## 9. 架构与仓库结构

### 9.1 分层

```
┌────────────────────────────────────────────────┐
│ 界面层   MainActivity / DotView / SliderView   │
│          ToggleView / Theme / Str              │
├────────────────────────────────────────────────┤
│ 内容层   Engine / Font / Img / Draw / Presets  │
│          Library / Remind / Anim / GifFrames   │
│          TetrisGame                            │
├────────────────────────────────────────────────┤
│ 业务层   FrameService（前台服务，推送编排）    │
│          BackScreen（背屏业务封装）            │
├────────────────────────────────────────────────┤
│ 通道层   McpClient（JSON-RPC over HTTP）       │
├────────────────────────────────────────────────┤
│ 授权层   KeyHost / ApkProvider / InstallStatus │
├────────────────────────────────────────────────┤
│ 基础设施 Prefs / Clock / LogSink / Crash       │
│          BootReceiver / MinuteReceiver         │
│          NotificationWatcher                   │
└────────────────────────────────────────────────┘
```

组件职责、一次调用的完整链路与架构性局限见[系统组成与约束](docs/02-architecture/SYSTEM.md)。

### 9.2 仓库结构

```
.
├── app/
│   ├── AndroidManifest.xml        版本号与权限（versionName 的唯一写入点）
│   ├── build.cmd                  构建：aapt2 → javac → d8 → 对齐 → 签名
│   ├── build.sh                   Linux 历史构建脚本
│   ├── assets/anims/              内置灰度动画 GIF
│   ├── res/                       图标、网络安全配置
│   └── src/com/amoo/backscreen/   全部 Java 源码，唯一模块
├── tests/                         PC 测试台（纯 Java，不依赖设备）
│   ├── run-tests.cmd              一键编译并运行三套测试
│   └── src/com/amoo/backscreen/   测试与 Mock MCP 服务
├── tools/
│   ├── testdeps/org.json.jar      测试依赖（唯一第三方 jar）
│   ├── docs-check.ps1             文档结构判据（链接、层级、元信息、登记）
│   └── gen-hashes.ps1             重生成 SHA256SUMS.txt
├── docs/                          分层文档，入口 docs/INDEX.md
├── deploy.cmd                     装机封装：白名单 → 钥匙 → 自检 → 主应用 → 授权 → 关全局冻结 → 启动
└── dotmatrix-native-*-full.apk    构建产物（本地生成，不入库）
```

构建中间件（`app/out`、`app/build`）、签名文件、APK 与 `dist/` 均按 `.gitignore` 排除，不进版本库。

## 10. 开发与测试

### 10.1 改哪里

| 想改什么 | 主要文件 | 注意 |
|---|---|---|
| 界面、页签、卡片布局 | `MainActivity`、`Theme`、`DotView`、`ToggleView` | 文案走 `Str.t()`，新增键必须登记进词典，否则英文界面回落中文 |
| 推送时机、传感器、刷新循环 | `FrameService` | 任何新增推帧路径都要计入限流预算，并检查游戏模式守卫 |
| 通道协议与请求 | `McpClient` | 客户端版本号必须与清单同源，协议版本改动要实跑验证 |
| 背屏业务、诊断导出 | `BackScreen` | 401/429 不重试；导出名要避开旧包同名文件 |
| 渲染模板、字形、素材 | `Engine`、`Font`、`Presets`、`Img` | 画布固定 391 格，不改分辨率 |
| 设置项与默认值 | `Prefs` | 新增字段要同时改读取、保存、默认值三处 |
| 双语文案 | `Str` | 中英成对登记 |

### 10.2 测试与判据

```bash
# PC 测试台：渲染、协议解析、输入与规则逻辑（JDK 17）
cmd //c "tests\\run-tests.cmd"

# 文档结构判据：链接、层级、元信息、登记
powershell -File tools/docs-check.ps1
```

- 测试失败会以非零退出码结束，可直接作为 CI 判据；
- 设备侧只读检查（推送模式、冻结开关、唤醒锁、通道连通性）需要连接样机，由配套运维脚本执行；
- 判据只验结构，不验句子是否为真。**门禁全绿不等于文档描述为真**，这条边界写进了[工程约束](docs/RULES.md) R-021。

### 10.3 一轮改动的最小闭环

1. 改源码 → 构建 → 装机 → 重新授权 → 翻面实推，读 `push.log` 确认 `ok=true`。
2. 跑 PC 测试台与文档判据。
3. 显式路径暂存，提交前核对 `git diff --cached --name-only`。
4. 提交信息不得内联反引号或 `$()` 内容（shell 会做命令替换）。

提交前必须全绿的清单与禁令见[工程约束](docs/RULES.md)的「提交与验证」一节；判定为「改好了」的标准只能是真实推帧记录。

## 11. 已知限制与排障

### 11.1 已知限制

以下不是待修的缺陷，是这台设备与这套系统能力决定的现状。机制与代价论证以[系统组成与约束](docs/02-architecture/SYSTEM.md)第 7 节为准，改动前请先读[决策记录](docs/03-decisions/DECISIONS.md)。

| 限制 | 影响 | 当前应对 |
|---|---|---|
| 本机加速度计全部是 `Non-wakeup` | CPU 深睡时事件停在硬件 FIFO，翻面延迟从毫秒变成秒 | 事件模式持部分唤醒锁，并注册距离感应器作唤醒补丁 |
| 系统冻结优先级高于唤醒锁 | 无事件标志时进程被挂起，唤醒锁被标记为 DISABLED | 关闭全局冻结开关（整机代价） |
| 没有读回帧内容的接口 | 背屏是独立硬件 LED，系统只上报一个 Display，**无法截图验证** | 只能实翻确认；日志证明「写进去了」，不能证明「长什么样」 |
| 系统自带背屏控制运行在 `system_server` 内 | 它能深睡刷新是因为直接调用厂商 HAL，第三方应用无法复制 | 接受数百毫秒级的翻转延迟，不做等价承诺 |
| 限流由平台侧控制 | 应用只能减少请求，不能提高配额 | 节流 + 合流 + 不重试 |

翻转送达延迟的实测分布与未验项记录在[变更流水](docs/04-progress/CHANGELOG.md)，不要当成恒定值引用。

### 11.2 排障速查

| 现象 | 先查什么 | 详细条目 |
|---|---|---|
| 翻到背面完全没反应 | 进程是否存活、是否被冻结、全局冻结开关是否被重置 | [排障手册第 1 节](docs/05-troubleshooting/README.md) |
| 时间停在翻面那一刻 | 背面朝上的整分刷新循环是否启动 | [排障手册第 2 节](docs/05-troubleshooting/README.md) |
| 界面显示「等待通道」但通道其实正常 | 握手是否返回 200、钥匙组件是否已安装并激活 | [排障手册第 3 节](docs/05-troubleshooting/README.md) |
| 升级安装后一切正常但推送不通 | appops 是否被覆盖安装重置 | [运维手册](docs/06-operations/README.md)的命令清单 |
| 出现 429 | 是否有并发推帧路径绕过了节流 | [系统组成与约束](docs/02-architecture/SYSTEM.md)第 6 节 |

排障手册每一条都带「失败方案记录」，列出已实测无效的路，避免重复踩。

## 12. 文档导航

按「多久看一次」分三层。文档体系与取代关系见[文档树内索引](docs/INDEX.md)。

### 12.1 常用（改了必须同步）

| 文档 | 回答什么 |
|---|---|
| [项目概述](docs/01-overview/README.md) | 是什么、边界在哪、术语定义 |
| [系统组成与约束](docs/02-architecture/SYSTEM.md) | 由什么组成、一次调用的完整链路、硬约束、已知局限 |
| [工程约束](docs/RULES.md) | 不可妥协的纪律，逐条编号，违反后果 |
| [排障手册](docs/05-troubleshooting/README.md) | 现象 → 根因 → 定位 → 修复 → 失败方案 |
| [运维手册](docs/06-operations/README.md) | 命令怎么跑、风险在哪、什么不能做 |

### 12.2 按需（碰到对应任务才读）

| 位置 | 内容 |
|---|---|
| [决策记录](docs/03-decisions/DECISIONS.md) | 为什么这样定、代价是什么、哪条已被取代 |
| [变更流水](docs/04-progress/CHANGELOG.md) | 各批次做了什么、证据、未验项 |
| [交接点](docs/04-progress/HANDOFF-2026-11-06.md) | 当前状态、恢复第一步 |
| [任务卡](docs/07-tasks/ROADMAP-2026-11-06.md) | 还有什么没做、判据是什么 |
| [未完成汇总](docs/07-tasks/BACKLOG.md) | 派生视图，冲突以任务卡为准 |
| [记忆索引](docs/08-memory/INDEX.md) | 新会话接手的高频上下文与取数命令 |
| [构建环境](docs/06-operations/BUILD-ENV.md) | 工具链版本与构建步骤顺序 |

## 13. 社区与贡献

- 缺陷与建议请走 [GitHub Issues](https://github.com/Lanigelevent/backscreen-dotmatrix/issues)，提交前请先读[贡献指南](CONTRIBUTING.md)；
- 参与本项目即表示同意遵守[行为准则](CODE_OF_CONDUCT.md)；
- 安全问题请按[安全政策](SECURITY.md)私下报告，不要在公开 issue 中披露细节。

本项目是单人维护的自用项目：欢迎 issue 与可复现的缺陷报告；外部 PR 会被审阅，但不承诺合并（贡献按 Apache-2.0 许可接收，见下节）。

## 14. 许可与第三方

### 14.1 许可

自有代码采用 **Apache License 2.0**：允许在保留版权与许可声明的前提下使用、修改与分发。Copyright 2026 Lanigelevent。全文见 [LICENSE](LICENSE)。

### 14.2 第三方

- 随包第三方件只有钥匙组件（来自用户自有 Studio 作品包），不对外公开分发；
- 项目本身不引入任何第三方库或 AndroidX；`tools/testdeps/org.json.jar` 仅用于 PC 测试台，不进入 APK；
- 构建与签名所需的 keystore 仅存在于构建机，不入库；签名口令不进入公开仓。

### 14.3 版本与产物

版本号以 `app/AndroidManifest.xml` 的 `versionName` / `versionCode` 为准；版本流水、产物哈希与未验项记录在[变更流水](docs/04-progress/CHANGELOG.md)，不要手抄数字。
