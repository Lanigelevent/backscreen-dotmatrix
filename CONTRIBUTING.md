# 贡献指南

感谢关注本项目。这是一个**单人维护、Apache-2.0 许可的项目**（见 [LICENSE](LICENSE)），接受贡献的方式与大型开源项目不同，请先读本页再动手。

## 可以做什么

- **报告缺陷**：通过 [GitHub Issues](https://github.com/Lanigelevent/backscreen-dotmatrix/issues) 提交，尽量附上设备型号、Android 版本、应用版本与 `push.log` 相关片段（提交前确认不含个人信息）。
- **提建议**：功能建议请说明使用场景与期望行为，而不是只给结论。
- **安全报告**：按 [SECURITY.md](SECURITY.md) 走私密通道，不要公开披露。

## 提交 PR 前

外部 PR 会被审阅，但**不承诺合并**。提交前请确认：

1. 改动聚焦单一目的，不夹带无关重构；
2. 通过 PC 测试台（`tests/run-tests.cmd`）与文档判据（`tools/docs-check.ps1`）；
3. 遵守 [工程约束](docs/RULES.md) 中的编号纪律，尤其是：
   - 任何新增推帧路径必须计入 120 次/分的限流预算（R-011）；
   - 所有通道调用必须在工作线程（R-012）；
   - 批处理脚本注释只用纯 ASCII（R-015）；
   - 不引入第三方依赖与 AndroidX（R-016）；
   - 显式路径暂存，禁止全量暂存（R-007）。
4. 涉及界面的改动附上真机截图；涉及推送链路的改动附上 `push.log` 真实推帧证据。

提交 PR 即表示你同意你的贡献在 [LICENSE](LICENSE) 条款下被本项目使用；若你不同意，请不要提交。

## 开发环境

- JDK 17；构建另需 Android SDK build-tools 34.0.0 与 android-34 平台包；
- 构建、测试与排障命令见 [README](README.md) 的「构建」「开发与测试」两节；
- 工具链版本锁定与步骤顺序见 [构建环境与工具链](docs/06-operations/BUILD-ENV.md)。

## 文档与提交信息

- 文档写作遵循 `docs/` 树的分层约定，同一事实只在一处定义（R-017）；会变化的量只写取数方法（R-018）。
- 提交信息建议使用 `type(scope): subject` 形式（如 `fix(frameservice): …`），不得内联反引号或 `$()` 内容（R-006）。

## English

This is a single-maintainer project licensed under Apache-2.0 (see [LICENSE](LICENSE)). Bugs and suggestions are welcome via GitHub Issues. External PRs are reviewed but not guaranteed to be merged. Before submitting, run the PC test harness (`tests/run-tests.cmd`) and the docs gate (`tools/docs-check.ps1`), follow the numbered rules in [Engineering Rules](docs/RULES.md), and include on-device evidence for anything that touches the push path. By submitting a PR you agree that your contribution may be used under the project license.
