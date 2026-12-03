# 背屏点阵工坊 · 测试与质量判据

> 权威范围：测试分层、判据命令、通过标准、覆盖边界、CI 说明。
> 不是权威：构建与部署命令见 `OPERATIONS.md`；工程纪律见 `CONTRIBUTING.md`。

## 1. 测试分层

| 层级 | 命令 | 覆盖什么 | 依赖 |
|---|---|---|---|
| PC 测试台 | `cmd //c "tests\\run-tests.cmd"` | 渲染、协议解析、输入与规则逻辑（纯 Java，Mock MCP 服务） | JDK 17 |
| 文档结构判据 | `powershell -File tools/docs-check.ps1` | 链接、层级、元信息、登记 | PowerShell |
| 产物/钥匙/部署判据 | `powershell -File 内部判据脚本 -Mode all` | hashes / key / docs / deploy 四组 | PowerShell；deploy 组需设备 |
| 哈希清单校验 | `powershell -File 内部判据脚本 -Mode hashes` | `SHA256SUMS.txt` 无 BOM、无缺失、无内容不匹配 | — |
| 设备侧只读检查 | 由 `内部判据脚本 -Mode deploy` 执行 | 应用版本、推送模式、全局冻结开关、唤醒锁、通道连通性、传感器注册 | 真机连接 |
| 真机验收 | 见 `USAGE.md` 第 5 节 | 真实推帧记录 `push len=391 ... ok=true` | 真机 + 钥匙组件 |

PC 测试台失败会以非零退出码结束，可直接作为 CI 判据。

## 2. 判据四组（`内部判据脚本`）

| 组 | 检查内容 |
|---|---|
| hashes | 校验清单无 BOM、条目无缺失、无内容不匹配、无绝对路径 |
| key | 内嵌钥匙包的 apiKey 与源码常量一致、applicationId 与包名常量一致、无旧包名残留、协议版本与版本号一致 |
| docs | 文档结构（链接存在、目录与标题一致、元信息字段、链接文字无泛化词、无标题跳级）、版本登记 |
| deploy | 设备侧只读检查（见上表） |

设备未连接时可只跑前三组：`-Mode hashes`、`-Mode key`、`-Mode docs`。

## 3. CI

- 编排：`.github/workflows/ci.yml`（GitHub）与 `.内部 Git 服务/workflows/ci.yml`（内部 Git 服务）各一份，两端内容等价。
- 触发：push 与 PR。
- 内容：PC 测试台 + 文档/结构判据；设备侧检查不在 CI 中运行。
- 徽章：README 使用 GitHub Actions 的 `ci.yml` 徽章（真实存在）。

## 4. 通过标准

- PC 测试台退出码 0；
- 文档判据与结构判据无红项；
- 设备侧「改好了」的标准只能是真实推帧记录（`push len=391 ... ok=true`）；
- 涉及安装的改动，安装后 `appops get` 必须为 `allow`。

## 5. 覆盖边界（诚实清单）

- **判据只验文本属性**：链接、结构、字段、期限；**不验句子是否为真**。一句通顺但描述着已删除内容的话可以全绿（工程约束 R-021）。
- **设备侧检查只读**：不驱动推送、不修改设备状态；真实行为仍需真机验收。
- **PC 测试台不覆盖系统交互**：传感器事件、系统冻结、MCP 服务真实行为都依赖真机。
- **背屏内容不可截图验证**：独立硬件 LED + 无读回接口，只能实翻目视。
- **CI 不覆盖真机**：runner 无设备、无钥匙组件、无背屏。

## 6. 一轮改动的最小闭环

1. 改源码 → 构建 → 装机 → 重新授权 → 翻面实推，读 `push.log` 确认 `ok=true`。
2. 跑 PC 测试台与文档判据。
3. 显式路径暂存，提交前核对 `git diff --cached --name-only`。
4. 提交信息不得内联反引号或 `$()` 内容（shell 会做命令替换）。

## 7. 文档结构变更提示（本轮合并）

原测试内容分散在 `README.md`「开发与测试」、`06-operations/README.md`「判据入口」与 `RULES.md` 的验证条款；本文件是唯一汇总处，其余位置改为指针。