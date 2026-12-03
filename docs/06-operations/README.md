# 运维手册

> **创建日期**：2026-11-06
> **当前状态**：维护中
> **权威范围**：环境前提、从零搭建、日常工作流、命令清单与风险标注、判据入口、禁令
> **不是权威**：工具链路径与版本细节见 `docs/06-operations/BUILD-ENV.md`；故障处理见 `docs/05-troubleshooting/README.md`
> **所有者**：工程保障团队
> **复核期限**：2027-05-06（工具链升级时同步更新）
> **主导模式**：操作指南
> **上次复核**：2026-11-06

## 1. 环境前提

| 项 | 要求 |
|---|---|
| 构建机 | Windows，安装 JDK17 与 Android SDK build-tools 34 |
| 设备 | STEPX Neo，已开启 USB 调试并授权本机 |
| 依赖 | 无 Gradle、无网络依赖；构建只需 aapt2 / javac / d8 / zipalign / apksigner |

工具链路径写在 `app/build.cmd` 顶部，属机器相关配置，具体值见 `docs/06-operations/BUILD-ENV.md`。

## 2. 从零搭建

以下命令均在仓库根目录执行，`<serial>` 替换为设备序列号。

```bash
# 1) 构建（产物落在仓库根目录，不在 dist/）
cmd //c "app\\build.cmd 9.76 166 full"

# 2) 设备安装白名单（未配置时 adb 安装会被系统拒绝）
adb -s <serial> shell "settings put secure usb_install_item_com.amoo.backscreen '背屏点阵工坊:1'"

# 3) 安装（会重置 appops，故必须在授权之前）
adb -s <serial> install -r dotmatrix-native-9.76-full.apk

# 4) 授权与全局开关（顺序不可颠倒）
adb -s <serial> shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow
adb -s <serial> shell settings put global cached_apps_freezer disabled

# 5) 启动
adb -s <serial> shell am force-stop com.amoo.backscreen
adb -s <serial> shell am start -n com.amoo.backscreen/.MainActivity
```

一次性完成上述步骤的封装脚本：`deploy.cmd <apk路径> [adb路径]`。

该脚本**无条件**关闭全局 `cached_apps_freezer`，两种推送节奏都需要它：系统冻结优先于唤醒锁，开关为 `enabled` 时进程在灭屏数秒后被挂起，翻面永远等不到传感器回调（依据见 `docs/03-decisions/DECISIONS.md` 的 DEC-005、DEC-006）。脚本第三个参数只是控制台标签，不改变任何设备设置。

## 3. 日常工作流

| 阶段 | 动作 |
|---|---|
| 开发 | 改源码 → `app/build.cmd <ver> <code> full` → 装机 → 观察 `push.log` |
| 验证 | 先跑 PC 测试台，再跑结构判据，最后真机确认 |
| 发布 | 构建 → 装机 → 重新授权 → 真机推帧验证 → 重生成校验和 → 提交 |
| 文档 | 出现取舍记入决策类，出现新坑当场记入排障类，收尾回填进度流水 |

## 4. 命令清单与风险标注

| 命令 | 作用 | 风险 |
|---|---|---|
| `cmd //c "app\\build.cmd <ver> <code> full"` | 构建分发版 APK | 只读源码、写产物；会改写 `AndroidManifest.xml` 的版本号 |
| `cmd //c "tests\\run-tests.cmd"` | 跑 PC 测试台 | 只读 |
| `powershell -File tools/verify.ps1 -Mode all` | 跑结构判据（含设备侧只读检查） | 只读；设备未连接时设备段会判红 |
| `powershell -File tools/gen-hashes.ps1` | 重生成 `SHA256SUMS.txt` | 覆盖写校验清单 |
| `adb install -r <apk>` | 覆盖安装 | **有副作用**：重置 appops，必须重新授权 |
| `cmd //c "deploy.cmd <apk路径>"` | 白名单 → 钥匙 → 通道自检 → 安装 → 授权 → 关全局冻结 → 启动 | **有副作用**：重装两个应用、重置并重授 appops、改全局冻结开关 |
| `adb shell settings put global cached_apps_freezer disabled` | 关闭全局冻结（两种节奏都必须） | **全局影响**：整机后台应用都不再被冻结，待机耗电上升；撤销用 `enabled`，但翻面唤醒会立即失效 |
| `adb shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow` | 授予悬浮窗能力 | 仅影响本应用 |
| `adb shell am force-stop com.amoo.backscreen` | 停止应用 | **会终止前台服务**，需重新启动 |
| `adb shell pm disable-user --user 0 <pkg>` | 禁用应用 | 保留数据但不可用，可逆 |

## 5. 判据入口

> **公开镜像说明**：`tools/verify.ps1`、`deploy-check.cmd` 与设备侧判据属内部运维工具，不随公开仓提供；PC 测试台与 `tools/docs-check.ps1` 随仓库提供，可作为提交前判据。

结构判据由 `tools/verify.ps1` 提供，分四组：

| 组 | 检查内容 |
|---|---|
| hashes | 校验清单无 BOM、条目无缺失、无内容不匹配、无绝对路径 |
| key | 内嵌钥匙包的 apiKey 与源码常量一致、applicationId 与包名常量一致、无旧包名残留、协议版本与版本号一致 |
| docs | 文档结构（链接存在、目录与标题一致、元信息字段、链接文字无泛化词、无标题跳级）、版本登记 |
| deploy | 设备侧只读检查（应用版本、推送模式、全局冻结开关、唤醒锁状态、通道连通性、传感器已注册） |

设备未连接时可只跑前三组：`-Mode hashes`、`-Mode key`、`-Mode docs`。

> **判据边界**：判据只验文本属性（链接、结构、字段、期限），**不验句子是否为真**。一句通顺但描述着已删除内容的话可以全绿。

## 6. 明确禁令

| 禁令 | 后果 |
|---|---|
| 不得跳过判据直接提交 | 结构漂移无法发现，文档与源码脱节 |
| 不得为通过判据而放宽判据 | 判据失效，退化为「永远全绿」 |
| 不得在未重新授权的情况下宣称安装成功 | appops 被重置，推送实际不通 |
| 不得假定全局冻结开关仍是 `disabled` | 该开关可被系统重置或被其他脚本改动，翻面在灭屏后完全不响应 |
| 不得用「服务在跑」「心跳日志在跑」代替推帧证据 | 历史上多次因此误判为已修复 |
| 不得在 `build.cmd` 里写中文注释 | 批处理按 GBK 解析，UTF-8 注释会破坏整段脚本 |
| 不得物理删除文档 | 违反归档非删除原则，历史证据丢失 |
| 不得在提交信息中内联反引号或 `$()` 内容 | shell 会做命令替换，提交信息被吞或提交失败 |

## 7. 故障入口

出现推送/显示异常，直接转到 `docs/05-troubleshooting/README.md`，按其中的分层检查表逐项排查。

## 相关文档

| 文档 | 关系 |
|---|---|
| `docs/06-operations/BUILD-ENV.md` | 工具链路径与版本锁定 |
| `docs/05-troubleshooting/README.md` | 故障处理 |
| `docs/RULES.md` | 本篇禁令的条目化来源 |
