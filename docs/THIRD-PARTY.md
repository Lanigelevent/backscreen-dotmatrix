# 公开项目引用台账

> **权威范围**：本项目引用的全部公开项目、引用部分与仓库地址（唯一清单）。
> **不是权威**：工具链版本以 `app/build.cmd` 与 CI 配置为准；许可证全文以各上游仓库为准。
> **维护规则**：新增/升级依赖或引入素材、二进制时同批更新本表；移除时删行，不留死行。

## 1. 直接依赖与运行时依赖

| 公开项目 | 仓库地址 | 引用类型 | 引用部分 | 本项目位置/用途 | 许可证 | 依据 |
|---|---|---|---|---|---|---|
| JSON-java（org.json） | https://github.com/douglascrockford/JSON-java | 直接依赖 | `org.json.jar` 20231013（唯一第三方 jar） | PC 测试台 JSON 解析；**不进 APK** | JSON License（需复核，见待确认） | `tools/testdeps/org.json.jar`（pom.properties）；README:182,223 |
| Eclipse Temurin JDK 17 | https://github.com/adoptium/temurin17-binaries | 运行时 | `javac`/`java` 17 | 构建 + PC 测试台；CI 同版本 | GPL-2.0 + Classpath 例外 | `app/build.cmd`；`.github/workflows/ci.yml` |
| AOSP Android SDK（Build-Tools 34.0.0 / platform android-34） | https://android.googlesource.com/platform/build/ | 运行时 | `aapt2`、`d8`、`zipalign`、`apksigner`、`android.jar` | 资源编译、dex、对齐、签名 | Apache-2.0 | `app/build.cmd:18-64`；README:102 |
| Android platform-tools（adb） | https://android.googlesource.com/platform/packages/modules/adb/ | 运行时 | `adb install/appops/forward/logcat` | 装机、授权、端口转发、日志 | Apache-2.0 | `deploy.cmd` |
| GitHub Actions（checkout / setup-java） | https://github.com/actions/checkout | 运行时 | CI 检出与 JDK 安装 | `.github/workflows/ci.yml` | MIT | ci.yml |
| PowerShell | https://github.com/PowerShell/PowerShell | 运行时 | `build-version.ps1`、`build-zip.ps1`、`gen-hashes.ps1`、`docs-check.ps1` | 构建与文档/哈希门禁 | MIT | `app/build.cmd:29`；`tools/*.ps1` |

本项目为原生 Java APK，README 自述“不引入任何第三方运行库 / AndroidX”；APK 内无第三方 jar。

## 2. 代码 / 数据 / 模型级引用

| 公开项目 | 仓库地址 | 引用类型 | 引用部分 | 本项目位置/用途 | 许可证 | 依据 |
|---|---|---|---|---|---|---|
| STEPX Neo / StepOS 背屏 MCP 服务（设备平台，非公开） | 无公开仓库（设备厂商平台） | 运行时 | 系统 MCP 写屏通道 | 运行时背屏推送与鉴权 | 设备条款 | docs/ARCHITECTURE.md:18,33,47 |
| keyhost.apk（用户自有 Studio 作品包） | 无公开仓库（用户自有，不对外分发） | 代码·数据 | 鉴权钥匙宿主 APK | `app/assets/keyhost.apk`（full 包） | 用户自有 | README:223；ARCHITECTURE:47 |

仓库内无 `vendor/`、`third_party/` 与随仓分发的第三方源码；`app/assets/anims` 的 GIF 素材来源未在仓内登记（见待确认）。

## 3. 仅参考设计 / 接口（无代码引入）

- StepOS MCP 协议：按设备平台公开说明对接写屏，不引入平台代码。
- AOSP 构建链：按官方命令行工具使用，不复制其实现。

## 4. ⚠ 待确认

| 项 | 现状 | 核实方法 |
|---|---|---|
| org.json 许可证文本 | jar 内 pom 只标版本，许可证全文未随仓 | 从 Maven Central 元数据核对；JSON License 属非 OSI 许可，需确认分发合规 |
| keyhost.apk 版本与 sha256 | 仅说明来自用户自有 Studio 作品包 | 记录版本号与 sha256 到发布清单 |
| anims GIF 素材来源 | 仓内无来源/授权登记 | 逐文件登记来源与授权，或替换为自制素材 |
| Temurin/Android SDK/adb 版本钉定 | 文档写 17/34.0.0，未写完整版本号与校验和 | 在 `app/build.cmd` 或 README 环境节补完整版本与 sha |

## 5. 维护规则

- 引用范围：测试/构建 jar、JDK、Android SDK/Build-Tools、adb、CI Action、素材与设备平台。
- 地址必须可点击；无法确认写 `⚠ 待确认` 并给核实方法，不得编造。
- 依赖或素材变更同批更新本表；本表与 [INDEX](INDEX.md) 同批登记。