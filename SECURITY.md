# 安全政策 / Security Policy

## 支持的版本

只有仓库最新状态（默认分支的最新提交）接受安全修复；历史版本不单独维护。

## 报告安全问题

**请不要在公开 issue、讨论区或 PR 中披露漏洞细节。**

请优先使用 GitHub 的私密报告通道：

1. 打开仓库的 **Security** 选项卡；
2. 选择 **Report a vulnerability**（Private vulnerability reporting）；
3. 描述影响范围、复现步骤与可能的修复方向。

如果该通道不可用，请通过维护者 GitHub 账号 [@Lanigelevent](https://github.com/Lanigelevent) 发起私下联系。

## 范围说明

- 本应用只与本机回环地址 `127.0.0.1:8765` 通信，不访问外网；与网络边界相关的问题不在本仓库范围内。
- 本仓库**不包含**任何钥匙组件、API Key、签名密钥或凭据；如果你在本仓库任何位置看到了疑似凭据，请立即按上述通道报告。
- 设备侧系统服务（`system_server`、StepOS 冻结机制、MCP 通道）属于平台责任范围；涉及平台自身的问题请向设备厂商报告。

## English

Only the latest state of the default branch receives security fixes.

Please report vulnerabilities privately via the repository's **Security → Report a vulnerability** (GitHub Private Vulnerability Reporting) channel. Do not disclose details in public issues, discussions or pull requests. If that channel is unavailable, contact the maintainer privately via GitHub [@Lanigelevent](https://github.com/Lanigelevent).

This app only talks to the loopback address `127.0.0.1:8765` and makes no outbound network requests. The repository contains no keyhost packages, API keys, signing keys or credentials. Platform-side components (`system_server`, StepOS freezer, the MCP channel) are the vendor's responsibility.
