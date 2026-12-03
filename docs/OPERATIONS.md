# 背屏点阵工坊 · 安装、构建与运维

> 权威范围：环境前提、工具链、构建、安装部署、配置项、命令与风险、判据入口、禁令。
> 不是权威：机制与约束见 `ARCHITECTURE.md`；故障处理见 `TROUBLESHOOTING.md`。

## 1. 环境前提

| 项 | 要求 |
|---|---|
| 构建机 | Windows，安装 JDK 17 与 Android SDK build-tools 34 |
| 设备 | STEPX Neo，已开启 USB 调试并授权本机 |
| 依赖 | 无 Gradle、无网络依赖；构建只需 `aapt2` / `javac` / `d8` / `zipalign` / `apksigner` |
| 手机端前提 | 设备安装白名单、`SYSTEM_ALERT_WINDOW=allow`、`cached_apps_freezer=disabled` |

## 2. 工具链（机器相关，换机必改）

路径写在 `app/build.cmd` 顶部三个变量中：

| 变量 | 含义 | 当前值（机器相关） |
|---|---|---|
| `BT` | Android SDK build-tools 目录 | `<本机用户目录>\toolchain\android-sdk\build-tools\34.0.0` |
| `PLAT` | 编译用 `android.jar` | `<本机用户目录>\toolchain\android-sdk\platforms\android-34\android.jar` |
| `JAVA_HOME` | JDK 目录 | `<本机用户目录>\toolchain\jdk-17` |

版本锁定：

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17 | 编译目标为 Java 8 语法 |
| build-tools | 34.0.0 | 提供 aapt2 / d8 / zipalign / apksigner |
| 编译平台 | android-34 | 与清单 `targetSdkVersion` 一致 |
| Gradle | 不使用 | 全流程批处理直调命令行工具 |

> 编译用的 android-34 平台包未导出全部公开常量（例如传感器唤醒类型常量）。遇到「找不到符号」时先确认常量是否真的存在于本机平台包，不要直接假定代码写错。

## 3. 从零构建

产物输出到**仓库根目录**（不在 `dist/`）；`full` 版把 `app/assets/` 整目录注入 APK，`light` 版不含钥匙组件。

```bash
# Windows（主链路）
cmd //c "app\\build.cmd <versionName> <versionCode> full"

# Linux（历史脚本，需自行确认与 Windows 链路等价）
./app/build.sh <versionName> <versionCode>
```

构建九步（顺序不可调整）：

1. 把 `versionName` / `versionCode` 写回 `AndroidManifest.xml`。
2. `aapt2 compile` 编译 `res/`。
3. `aapt2 link` 生成基础 APK。
4. `javac` 编译 `src/`（`-bootclasspath` 指向 `PLAT`）。
5. `d8` 把 class 转成 `classes.dex`。
6. 把 dex 追加进 APK（aapt2 不负责 dex）。
7. `full` 模式下把 `assets/` 整目录追加进 APK（钥匙组件从这里进包）。
8. `zipalign -p 4` 对齐。
9. `apksigner` 签名并自校验。

签名使用你自己的 keystore，口令的提供方式见脚本内注释；密钥材料不入库。构建会把版本字段写回 `app/AndroidManifest.xml`，不要手改。

**脚本约束（踩过的坑）**：

| 约束 | 原因 |
|---|---|
| 批处理注释只用纯 ASCII | cmd 按 GBK 解析，UTF-8 中文注释会破坏整段脚本 |
| 先 `jar` 打包 class 再喂 `d8` | 直接传文件列表会撞 cmd 的 8K 行长限制 |
| 调用 `d8.bat` / `apksigner.bat` 必须加 `call` | 否则控制权一去不回，脚本提前结束 |
| dex 与 assets 注入用 PowerShell 的 ZipArchive | 批处理无内置 ZIP 操作能力 |
| 产物输出到仓库根目录 | 历史产物归档在 `dist/`，构建脚本不写入该目录 |

产物形态：

| 模式 | 命令 | 产物 | 说明 |
|---|---|---|---|
| 分发版 | `build.cmd <ver> <code> full` | `dotmatrix-native-<ver>-full.apk` | 内嵌钥匙组件，可直接部署到干净设备 |
| 轻量版 | `build.cmd <ver> <code> light` | `dotmatrix-native-<ver>.apk` | 不含钥匙组件，需另行分发 |

## 4. 安装与部署

以下命令在仓库根目录执行，`<serial>` 替换为设备序列号。

```bash
# 1) 设备安装白名单（未配置时 adb 安装会被系统拒绝）
adb -s <serial> shell "settings put secure usb_install_item_com.amoo.backscreen '背屏点阵工坊:1'"

# 2) 安装（会重置 appops，故必须在授权之前）
adb -s <serial> install -r dotmatrix-native-<versionName>-full.apk

# 3) 授权与全局开关（顺序不可颠倒）
adb -s <serial> shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow
adb -s <serial> shell settings put global cached_apps_freezer disabled

# 4) 启动
adb -s <serial> shell am force-stop com.amoo.backscreen
adb -s <serial> shell am start -n com.amoo.backscreen/.MainActivity
```

一次性封装：`deploy.cmd <apk路径> [adb路径]`（白名单 → 钥匙组件 → 通道自检 → 主应用 → 重新授权 → 关全局冻结 → 启动）。

**三个必须知道的部署事实**：

1. 覆盖安装会重置 appops：`adb install -r` 之后必须重新授权，否则推送静默失效。
2. 全局冻结开关是整机代价：`cached_apps_freezer=disabled` 会让所有后台应用不再被冻结，待机耗电上升；撤销用 `enabled`，但翻面唤醒会立刻失效。
3. 顺序固定为「装 → 授权 → 开关 → 启动」：`deploy.cmd` 已固化；手工部署同样按此顺序并回读确认。

## 5. 配置项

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

## 6. 命令清单与风险

| 命令 | 作用 | 风险 |
|---|---|---|
| `cmd //c "app\\build.cmd <ver> <code> full"` | 构建分发版 APK | 只读源码、写产物；会改写 `AndroidManifest.xml` 的版本号 |
| `cmd //c "tests\\run-tests.cmd"` | 跑 PC 测试台 | 只读 |
| `powershell -File 内部判据脚本 -Mode all` | 跑结构判据（含设备侧只读检查） | 只读；设备未连接时设备段会判红 |
| `powershell -File tools/gen-hashes.ps1` | 重生成 `SHA256SUMS.txt` | 覆盖写校验清单 |
| `adb install -r <apk>` | 覆盖安装 | **有副作用**：重置 appops，必须重新授权 |
| `cmd //c "deploy.cmd <apk路径>"` | 白名单 → 钥匙 → 通道自检 → 安装 → 授权 → 关全局冻结 → 启动 | **有副作用**：重装两个应用、重置并重授 appops、改全局冻结开关 |
| `adb shell settings put global cached_apps_freezer disabled` | 关闭全局冻结（两种节奏都必须） | **全局影响**：整机后台应用不再被冻结，待机耗电上升；撤销用 `enabled`，翻面唤醒会立即失效 |
| `adb shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow` | 授予悬浮窗能力 | 仅影响本应用 |
| `adb shell am force-stop com.amoo.backscreen` | 停止应用 | **会终止前台服务**，需重新启动 |
| `adb shell pm disable-user --user 0 <pkg>` | 禁用应用 | 保留数据但不可用，可逆 |

## 7. 产物校验

```bash
# 重生成校验清单（覆盖写 SHA256SUMS.txt）
powershell -File tools/gen-hashes.ps1

# 校验
powershell -File 内部判据脚本 -Mode hashes
```

清单只登记发布产物（`dotmatrix-native-*.apk`）与钥匙包，不登记源码——源码变动不需要重生成清单。

## 8. 判据入口

结构判据由 `内部判据脚本` 提供，分四组：

| 组 | 检查内容 |
|---|---|
| hashes | 校验清单无 BOM、条目无缺失、无内容不匹配、无绝对路径 |
| key | 内嵌钥匙包的 apiKey 与源码常量一致、applicationId 与包名常量一致、无旧包名残留、协议版本与版本号一致 |
| docs | 文档结构（链接存在、目录与标题一致、元信息字段、链接文字无泛化词、无标题跳级）、版本登记 |
| deploy | 设备侧只读检查（应用版本、推送模式、全局冻结开关、唤醒锁状态、通道连通性、传感器已注册） |

设备未连接时可只跑前三组：`-Mode hashes`、`-Mode key`、`-Mode docs`。

> **判据边界**：判据只验文本属性（链接、结构、字段、期限），**不验句子是否为真**。一句通顺但描述着已删除内容的话可以全绿。

## 9. 明确禁令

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

## 10. 文档结构变更提示（本轮合并）

原 `06-operations/README.md` 与 `06-operations/BUILD-ENV.md` 已合并进本文件；原「相关文档」表与类入口说明删除。命令、风险、九步构建、脚本约束、判据四组均保留。