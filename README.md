# 背屏点阵工坊

[![CI](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml/badge.svg)](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84)

[简体中文](README.md) | [English](README.en.md)

## 项目简介

STEPX Neo 背屏（17×23 MiniLED，391 格）的原生 Android 应用。翻到背面即显示当前时间与电量；也可以推送素材、图片、文字、手绘、动效与通知提醒。独立 APK，不依赖作品容器运行时，不引入任何第三方库。

它只服务于这一台设备的这一块背屏：不做通用点阵屏工具，不做多机型适配，不绕过平台鉴权。原始形态是跑在 Step Studio 作品容器里的点阵工具，原生重写解决了容器生命周期不可控、界面受平台页面约束、依赖平台 SDK 三处问题，同时保留原工具的版式参数与素材语义（模板 `c1`/`c2`/`c6`/`c7`、亮度分级、夜间降亮），把「什么时候推、推什么、推给哪块屏」全部收进应用自己手里。

## 目录

- [项目简介](#项目简介)
- [适用场景](#适用场景)
- [核心功能](#核心功能)
- [安装与运行](#安装与运行)
- [配置说明](#配置说明)
- [使用示例](#使用示例)
- [目录结构](#目录结构)
- [测试](#测试)
- [贡献指南](#贡献指南)
- [许可证](#许可证)

## 适用场景

- 在 STEPX Neo 背面显示时间、电量、天气与自定义画面。
- 把相册图片、文字、手绘、GIF 动效转成 391 格点阵推送。
- 通知到达时把来源与标题推上背屏（可按来源筛选）。
- 翻面即推、背面朝上整分刷新的日常使用方式。

不适用：

- 通用点阵屏工具或多机型适配。
- 绕过平台鉴权、伪造或分发 API Key。
- 期望「无设备也能截图验证背屏内容」的场景（系统没有读回帧内容的接口）。

## 核心功能

### 五个页签

| 页签 | 能做什么 | 关键点 |
|---|---|---|
| 时钟 | 选模板、调亮度、开夜间降亮 | 四种版式：时间 + 电量、只显示时间、电量单显、时间 + 天气 |
| 编辑 | 素材、图案、文字、手绘四段页内切换 | 内置素材栅格；相册图片取景 + 阈值 + 抖动；文字点阵化；手绘三档笔刷 |
| 动效 | 程序化动效、内置灰度动画、相册 GIF、体感游戏 | 呼吸、星空、音浪、生命、烟花、秒跳、横幅；GIF 后台解码、超帧率自动跳帧 |
| 提醒 | 通知到达时把来源与标题推上背屏 | 微信、QQ、短信等来源识别；按来源分类筛选；可关自动提醒 |
| 设置 | 全局偏好集中管理 | 推送节奏、亮屏追帧、夜间降亮、运动触发灵敏度、背屏熄灭自动点亮 |

右下角圆形 `↑` 是「发送到背屏」：任何时候点一下就把当前画面手动推一帧，用于调试或补推。体感俄罗斯方块是彩蛋功能：倾斜手机左右移动、前倾旋转，游戏期间背屏常亮并完全勿扰，退出后恢复原内容与推送。

### 两种推送节奏

| 节奏 | 行为 | 耗电 | 什么时候用 |
|---|---|---|---|
| 翻面即推（默认） | 翻到背面立即推一帧；背面朝上期间按整分刷新；翻回正面停止刷新并让背屏熄灭 | 较低 | 日常使用 |
| 每分钟常驻 | 后台每分钟推一帧，不翻面也保持内容新鲜 | 明显更高：需持锁并关闭系统冻结 | 需要背屏长期动态，且能接受待机耗电 |

### 三条硬约束

| 约束 | 违反后果 |
|---|---|
| 推帧限流 120 次/分（burst 20），401 与 429 一律不重试 | 重试会放大限流，关键帧被丢，画面停在旧内容 |
| 所有通道调用必须在工作线程 | 主线程网络异常，界面卡死或 ANR |
| 翻面路径不得清除自定义帧 | 背屏回落到系统待机图层，应用内容整体消失 |

### 三个外部前提

| 前提 | 形式 | 缺失表现 |
|---|---|---|
| 系统 MCP 服务 | 本机 HTTP JSON-RPC，`127.0.0.1:8765/mcp` | 所有推送失败，界面显示「等待通道」 |
| 钥匙组件 | 独立 APK，需被平台激活过一次，提供被认可的 API Key | 通道返回 401 |
| 系统背屏服务 | `BackScreenDisplayManager`（运行在 `system_server`） | 无法点亮或接管背屏 |

钥匙的生效条件是「那个作品包已安装并激活」，与本应用进程无关；应用不生成、不修改、不仿冒 key。公开分发不包含任何钥匙组件或 API Key。

### 已知限制

| 限制 | 影响 | 当前应对 |
|---|---|---|
| 本机加速度计全部是 `Non-wakeup` | CPU 深睡时事件停在硬件 FIFO，翻面延迟从毫秒变成秒 | 事件模式持部分唤醒锁，并注册距离感应器作唤醒补丁 |
| 系统冻结优先级高于唤醒锁 | 无事件标志时进程被挂起，唤醒锁被标记为 DISABLED | 关闭全局冻结开关（整机代价） |
| 没有读回帧内容的接口 | 背屏是独立硬件 LED，系统只上报一个 Display，无法截图验证 | 只能实翻确认；日志证明「写进去了」，不能证明「长什么样」 |
| 系统自带背屏控制运行在 `system_server` 内 | 它能深睡刷新是因为直接调用厂商 HAL，第三方应用无法复制 | 接受数百毫秒级的翻转延迟，不做等价承诺 |
| 限流由平台侧控制 | 应用只能减少请求，不能提高配额 | 节流 + 合流 + 不重试 |

## 安装与运行

### 环境要求

| 项 | 要求 |
|---|---|
| 设备 | STEPX Neo（Step AOS），17×23 MiniLED 背屏 |
| Android | 最低 API 26，目标 API 34；实际验证机为 Android 16 / API 36 |
| 网络 | 不需要外网，唯一通信是本机回环 |
| 设备侧前提 | 安装白名单、`SYSTEM_ALERT_WINDOW=allow`、`cached_apps_freezer=disabled` |
| 构建机 | Windows（主链路）或 Linux（历史脚本）；JDK 17 + Android SDK build-tools 34 + android-34 平台包 |
| 钥匙组件 | 你自己的 Studio 作品包（本仓库不附带） |

### 构建

产物输出到仓库根目录（不在 `dist/`），`full` 版会把 `app/assets/` 整目录注入 APK，`light` 版不含钥匙组件。

```bash
# Windows（主链路）
cmd //c "app\\build.cmd <versionName> <versionCode> full"

# Linux（历史脚本，需自行确认与 Windows 链路等价）
./app/build.sh <versionName> <versionCode>
```

工具链路径与签名参数在 `app/build.cmd` / `app/build.sh` 顶部配置。需要 `aapt2` / `d8` / `zipalign` / `apksigner`（build-tools 34.0.0）与 `android.jar`（android-34）、JDK 17；**未提供 `release.keystore` 时自动生成/使用 Android debug keystore**（可直接构建安装试用）；正式分发请用你自己的 keystore，密钥材料不入库。构建会把 `versionName` / `versionCode` 写回 `app/AndroidManifest.xml`，不要手改版本字段。工具链版本锁定与步骤顺序见[构建环境与工具链](docs/OPERATIONS.md)。

### 安装与部署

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

三个必须知道的部署事实：

1. 覆盖安装会重置 appops：`adb install -r` 之后必须重新授权，否则推送静默失效。
2. 全局冻结开关是整机代价：`cached_apps_freezer=disabled` 会让所有后台应用不再被冻结，待机耗电上升。
3. 顺序固定为「装 → 授权 → 开关 → 启动」：`deploy.cmd` 已把顺序固化；手工部署同样按上述命令顺序执行并回读确认。

## 配置说明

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

设置项默认值与读写逻辑以 `app/src/com/amoo/backscreen/Prefs.java` 为准。顶栏「更多」菜单还提供：能力通道、背屏状态、导出/导入备份、清空所有数据、使用说明、安装钥匙组件、后台保活设置、复制帧码。

## 使用示例

**示例 1：翻面看时间**

把手机翻到背面，背屏立即显示当前时间与电量；背面朝上期间按整分刷新；翻回正面停止刷新并熄灭，已写入的帧保留。

**示例 2：手动补推与自定义画面**

点右下角浮动 `↑` 按钮立即推一帧；编辑页选素材/图片/文字/手绘，确认预览后推送。自定义帧持久保存，背屏点亮时优先派发。

**示例 3：验证推送真的成功（唯一硬判据）**

```bash
adb -s <serial> shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -5"
```

判据：出现 `push len=391 ... ok=true`，且同一行的 `time=HH:mm` 与设备当前时间一致。只认真实推帧记录，不认「服务在跑」「心跳在跑」「通知还在」。

日志关键词：`face -> BACK_UP`（已判定翻面）、`back up: done`（组帧完成）、`push len=391 ... ok=true`（写屏成功）、`push coalesced`（5 秒内重复推帧被合流，正常）、`push no-retry`（401/429 直接放弃，设计如此）、`minute tick on`（分钟广播已注册）。

## 目录结构

```text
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

构建中间件（`app/out`、`app/build`）、签名文件、APK 与 `dist/` 均按 `.gitignore` 排除。

## 测试

```bash
# PC 测试台：渲染、协议解析、输入与规则逻辑（JDK 17）
cmd //c "tests\\run-tests.cmd"

# 文档结构判据：链接、层级、元信息、登记
powershell -File tools/docs-check.ps1
```

| 层级 | 说明 |
|---|---|
| PC 测试台 | 纯 Java，不依赖设备；失败以非零退出码结束，可直接作为 CI 判据 |
| 文档结构判据 | 只验结构（链接、层级、元信息、登记），不验句子是否为真 |
| 设备侧只读检查 | 推送模式、冻结开关、唤醒锁、通道连通性；需连接样机 |
| CI | GitHub Actions [ci.yml](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml) |

通过判据：测试命令退出码 0；设备侧「改好了」的标准只能是真实推帧记录（`push len=391 ... ok=true`）。门禁全绿不等于文档描述为真（工程约束 R-021）。

## 贡献指南

- 缺陷与建议走 [GitHub Issues](https://github.com/Lanigelevent/backscreen-dotmatrix/issues)，提交前先读 [CONTRIBUTING.md](docs/CONTRIBUTING.md)。
- 参与即表示同意遵守 [CODE_OF_CONDUCT.md](docs/CONTRIBUTING.md)；安全问题按 [SECURITY.md](docs/CONTRIBUTING.md) 私下报告。
- 本项目是单人维护的自用项目：欢迎 issue 与可复现的缺陷报告；外部 PR 会被审阅，但不承诺合并（贡献按 Apache-2.0 接收）。
- 一轮改动的最小闭环：改源码 → 构建 → 装机 → 重新授权 → 翻面实推读 `push.log` → 跑 PC 测试台与文档判据 → 显式路径暂存并核对 `git diff --cached --name-only`。
- 开工前先读 [工程约束](docs/CONTRIBUTING.md) 与[系统组成与约束](docs/ARCHITECTURE.md)；改设置项要同时改读取、保存、默认值三处（`Prefs.java`）。

## 许可证

自有代码采用 **Apache License 2.0**，允许在保留版权与许可声明的前提下使用、修改与分发，Copyright 2026 Lanigelevent，全文见 [LICENSE](LICENSE)。

第三方：随包第三方件只有钥匙组件（来自用户自有 Studio 作品包），不对外公开分发；项目本身不引入任何第三方库或 AndroidX；`tools/testdeps/org.json.jar` 仅用于 PC 测试台，不进入 APK；构建与签名所需的 keystore 仅存在于构建机，不入库。版本号以 `app/AndroidManifest.xml` 的 `versionName` / `versionCode` 为准。
