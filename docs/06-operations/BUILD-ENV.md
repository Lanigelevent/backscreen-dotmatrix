# 构建环境与工具链

> **创建日期**：2026-11-06
> **当前状态**：维护中
> **权威范围**：构建工具链的路径、版本、构建步骤顺序、脚本约束
> **不是权威**：命令的风险标注见 `docs/06-operations/README.md`
> **所有者**：工程保障团队
> **复核期限**：2027-05-06（工具链升级时同步更新）
> **主导模式**：参考
> **上次复核**：2026-11-06

## 1. 工具链路径

路径来自构建机环境变量（`ANDROID_HOME` / `JAVA_HOME`）或 `app/build.cmd` 顶部的三个变量，**属机器相关配置**，换机必须同步修改：

| 变量 | 含义 | 当前值 |
|---|---|---|
| `BT` | Android SDK build-tools 目录 | `%ANDROID_HOME%\build-tools\34.0.0` |
| `PLAT` | 编译用 `android.jar` | `%ANDROID_HOME%\platforms\android-34\android.jar` |
| `JAVA_HOME` | JDK 目录 | `%JAVA_HOME%` |

## 2. 版本锁定

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17 | 编译目标为 Java 8 语法 |
| build-tools | 34.0.0 | 提供 aapt2 / d8 / zipalign / apksigner |
| 编译平台 | android-34 | 与清单中的 `targetSdkVersion` 一致 |
| Gradle | 不使用 | 全流程为批处理脚本直调命令行工具 |

> 编译用的 `android-34` 平台包未导出全部公开常量（例如传感器唤醒类型常量）。遇到「找不到符号」时先确认该常量是否真的存在于本机平台包，不要直接假定代码写错。

## 3. 构建步骤顺序

`build.cmd` 固定执行九步，顺序不可调整：

1. 把 `versionName` / `versionCode` 写回 `AndroidManifest.xml`。
2. `aapt2 compile` 编译 `res/`。
3. `aapt2 link` 生成基础 APK。
4. `javac` 编译 `src/`（`-bootclasspath` 指向 `PLAT`）。
5. `d8` 把 class 转成 `classes.dex`。
6. 把 dex 追加进 APK（`aapt2` 不负责 dex）。
7. `full` 模式下把 `assets/` 整目录追加进 APK（钥匙组件从这里进包）。
8. `zipalign -p 4` 对齐。
9. `apksigner` 签名并自校验。

## 4. 脚本约束（踩过的坑）

| 约束 | 原因 |
|---|---|
| 批处理文件注释只用纯 ASCII | cmd 按 GBK 解析，UTF-8 中文注释会破坏整段脚本 |
| 先 `jar` 打包 class 再喂 `d8` | 直接传文件列表会撞 cmd 的 8K 行长限制 |
| 调用 `d8.bat` / `apksigner.bat` 必须加 `call` | 否则控制权一去不回，脚本提前结束 |
| dex 与 assets 注入用 PowerShell 的 ZipArchive | 批处理无内置 ZIP 操作能力 |
| 产物输出到仓库根目录 | 历史产物归档在 `dist/`，构建脚本不写入该目录 |

## 5. 产物形态

| 模式 | 命令 | 产物 | 说明 |
|---|---|---|---|
| 分发版 | `build.cmd <ver> <code> full` | `dotmatrix-native-<ver>-full.apk` | 内嵌钥匙组件，可直接部署到干净设备 |
| 轻量版 | `build.cmd <ver> <code> light` | `dotmatrix-native-<ver>.apk` | 不含钥匙组件，需要另行分发 |

## 6. 校验产物一致性

```bash
# 重生成校验清单（覆盖写 SHA256SUMS.txt）
powershell -File tools/gen-hashes.ps1

# 校验（示例：逐文件比对）
certutil -hashfile dotmatrix-native-<ver>-full.apk SHA256
```

清单只登记发布产物（`dotmatrix-native-*.apk`）与钥匙包，不登记源码——源码变动不需要重生成清单。

## 相关文档

| 文档 | 关系 |
|---|---|
| `docs/06-operations/README.md` | 命令清单与风险标注 |
| `docs/02-architecture/SYSTEM.md` | 构建产物在系统中的位置与作用 |
