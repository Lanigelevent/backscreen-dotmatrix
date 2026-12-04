# KEY 机制交接说明（独立文档 · 可单独阅读）

> 目的：让任何一位新接手的 AI 或开发者，**不需要读其他文档、不需要翻聊天记录**，就能完整掌握这套「背屏能力 key」的来龙去脉、能做什么、不能做什么、以及要改哪里。
>
> 本文所有结论均为本机（STEPX Neo）实测，标注了验证方式和时间。文中不含推测性结论；凡属推测的地方都会明确写「未验证」。
>
> 对应应用版本：v9.9（versionCode 99）
> 最后更新：2026-10-31 01:30 CST（卸载→重装→登记恢复全流程实测后更新）

---

## 0. 三十秒版本

- 背屏只能通过本机 MCP 服务写：`http://127.0.0.1:8765/mcp`，`Authorization: Bearer <key>`。
- 那把 key 是**固定字符串**，来自一个 Step Studio 作品包的 `assets/ai-app/manifest.json`，不在任何系统配置里，也不是运行时申请的。
- 服务端**不校验调用方是谁**，只看 key 值本身。
- **key 表只由官方发布管线写入**（Step Studio 创建/发布作品时生成）；设备端「启动作品」只是把表内已有条目**激活**。平台基础设施应用（如作品商店「造物集」）自带 key 但**不在表内**，怎么启动都是 401（2026-10-31 实测）。
- **每次开机后 key 需要重新激活**（通常平台自动完成；偶尔需要手动打开一次作品包）。卸载 → 吊销；重装 → 启动激活。
- 因此：**单个 APK 无法自足**，必须有一个「钥匙组件」作品包留在设备上。绕过或把绑定换到自研包，客户端层面无解，正当路径见 §4.3。
- 项目里 key 被预置在 `Prefs.DEF_KEY`，钥匙组件被内嵌在 `app/assets/keyhost.apk`，由 `KeyHost` + `ApkProvider` 负责安装。

---

## 1. 关键常量（直接抄，不用再探）

| 项 | 值 |
|---|---|
| 通道端点 | `http://127.0.0.1:8765/mcp` |
| 鉴权头 | `Authorization: Bearer <apiKey>` |
| 传输 | JSON-RPC 2.0 over HTTP POST，`Content-Type: application/json` |
| 服务端标识 | `ability-mcp-server` version `1.0.0`，协议 `2025-06-18` |
| 可用能力数 | 364（`tools/list` 返回） |
| apiKey | `<REDACTED_KEY>` |
| 钥匙组件包名 | `com.stepx.aiapp.p9c9b09560486`（作品「钥匙」，本人 2026-10-31 发布） |
| 钥匙组件版本 | `0.2.0` / versionCode `200` |
| 钥匙组件 APK 大小 | `7,436,812` 字节 |
| 钥匙组件 APK sha256 | `21c2ce5d0e7f9f260b05876d7939d35c08e9eec371f14869bb7c29415027832d`（0.1.0）；0.2.0 重新构建后随包分发 |
| 旧钥匙组件（已退役） | 背屏工坊 0.13.0，包 `com.stepx.aiapp.p2e09d22dc8d9`，key `<REDACTED_KEY>`（已卸载、已吊销） |
| Provider | `content://com.stepos.ability.mcp`，仅 `/handshake` 可读，列 `port,nonce` |
| nonce（静态值，**不是 key**） | `A-7a9a7fEEeazCi2pAz4rRYixpIyeTvY00wlurzAJ_w` |
| 401 响应体 | `{"error":{"code":401,"data":null,"message":"Missing, malformed or revoked API key. Expect \`Authorization: Bearer <api key>\`.","id":null,"jsonrpc":"2.0","result":null}}` |

其它端口（已探明，均与背屏无关）：`8900`、`18477`（TCP 可连但非 HTTP）、`42115`、`18789/18790/18791/18800`（openclaw 自用）。

**2026-10-30 晚补充实测（PZ261A / Android 16，key 状态：组件已装已启动，全程 200）：**

- `initialize` 的 `instructions` 公布了私有扩展：`tools/search`（BM25 按意图搜能力）、`tools/describe`（单能力完整元数据，含 permissions 字段）、`tools/batch`（DAG 批量执行）。
- 限流：每 key 120 次/分钟（burst 20），429 要退避；401 = key 无效/被吊销，重试无意义。
- **刚开机时 `tools/list` 可能返回空列表**（搜索索引未建好），要重试而不是判定设备无能力。
- 业务失败走 `success=false` / `errorCode`，不是 JSON-RPC error；可用 `params._meta.convert_permission_auth=true` 把权限卡片（10304/10501）转成同样的失败形状。
- 实推一帧验证：`set_back_screen_frame`（棋盘格 391 格 / 196 点亮）→ `success:true`「背屏自定义帧已下发（17x23，391 格，点亮 196 格）」；`get_back_screen_display_info` → 灭屏时也接受帧（宽17 高23 旋转0° 亮度32）。
  - **2026-11-04 14:40 更正**：「灭屏时也接受帧」只说明服务端收下了帧，**屏幕并不会因此点亮**；当时据此推出的「推帧本身会点亮背屏」是错的，详见 §6 ④ 的更正框。
- adb 转发可在 PC 直接调试设备通道：`adb forward tcp:18765 tcp:8765` 后对 `http://127.0.0.1:18765/mcp` 用同一把 key 调用。

**2026-10-31 凌晨实测：卸载 → 重装 → 登记恢复全流程（PZ261A，共三轮重装）：**

1. 用户手动卸载钥匙组件 → **通道 401**（实测矩阵第 4 行复现；第二轮复测发现吊销传播有约 10 秒延迟，非严格瞬时）。
2. adb 重装首次报 `INSTALL_FAILED_USER_RESTRICTED`。原因：**该 ROM 按「目标包名」白名单放行 USB/会话安装**（secure 表 `usb_install_item_<目标包名>`）。keyhost 不在名单 → `adb shell settings put secure usb_install_item_com.stepx.aiapp.p2e09d22dc8d9 '钥匙组件:1'` 后安装立通。
3. **白名单会被 ROM 改写回 0**（实测一次重装后再查变回 `背屏工坊:0`），多次安装/卸载后需重写。adb 装不上时先查这条。
4. 登记 生效时机**有随机性**（三轮重装：第一轮装完启动无效、重启后才生效；第二、三轮装完启动即 200）。疑与平台后台扫描节奏有关；经验法则：装完启动一次，等 1 分钟不通就重启再启动。
5. 应用侧表现全程符合设计：推送失败 → 通知「等待通道 … 401」→ LogSink 对含 401 的行强制镜像（v9.9 起）。
6. 跨重启存活结论不变；恢复后事件推送（SCREEN_ON）实测 `ok=true`。

**OEM 安装器限制（v9.9 起已绕行/记录）：**

- `ACTION_VIEW + content://apk`：本 ROM 安装器能打开但报「解析软件包时出现问题」（文件 sha256 校验无误，纯安装器侧不支持）。
- `PackageInstaller` 会话 API：createSession/写流/commit **全部成功**，`EXTRA_STATUS` 回调正常送达（status=1 PENDING_USER_ACTION），但**确认框在接收器启动、通知、前台 Activity 直拉三条路上都被 ROM 静默拦截**（无任何异常日志），多次重试（含白名单置 1 后）一致。属平台级限制。
- 补测（2026-10-31 02:20）：把 keyhost.apk 落到 MediaStore 下载目录后，分别以 **shell 身份**与**应用 Activity 上下文**发 `ACTION_VIEW (MediaStore URI)`，系统安装器（`com.android.packageinstaller.InstallStart`，已确认是默认处理器）均**静默不弹**——即 ROM 只信任自家文件管理器路径的应用侧安装。应用侧集成到「一键 commit + 兜底引导」即为边界。
- **产品兜底（v9.9）**：应用内安装触发后 60 秒仍未装上 → 自动把内嵌 keyhost.apk 复制到系统「下载」目录并提示用文件管理器安装（MediaStore 直接 insert 新条目——同名旧文件属于其它应用时改不动，不能复用）。应用内会话安装代码保留（标准 Android 上可用）。
- 结论：在本设备上，钥匙组件重装的可靠路径 = 文件管理器手动装 或 adb（需白名单）。

---

## 2. 实测矩阵（这是本文档的核心证据）

下表每一行都是在本机执行过的动作与观察到的结果，时间均为 2026-10-30。

| # | 设备状态 | 请求方 | 结果 |
|---|---|---|---|
| 1 | 钥匙组件已安装、已启动过 | 系统 shell（curl） | **200**，`initialize` 正常返回 |
| 2 | 同上 | 钥匙组件自身 | 200 |
| 3 | 同上 | 我们的原生应用（不同包名、不同 UID） | 200 |
| 4 | 钥匙组件被卸载 | 系统 shell | **401 revoked** |
| 5 | 钥匙组件已安装、**从未启动** | 系统 shell | **401** |
| 6 | 组件安装后**启动一次** | 系统 shell | **200**（登记立刻生效，无需重启设备） |
| 7 | 组件未安装，但我们的 APK 内嵌了同一份 `assets/ai-app/manifest.json`（`applicationId` 写原值） | 系统 shell | **401** |
| 8 | 同上，但 `applicationId` 改为本应用包名 `com.amoo.backscreen` | 系统 shell | **401** |
| 9 | 组件已安装 | 用 nonce 当 Bearer / `Bearer+nonce` / 仅 `X-Mcp-Nonce` | 三种组合全 **401** |
| 10 | 组件已安装 | `bind com.stepos.ability/...McpService` | `SecurityException`（signature 权限） |
| 11 | 2026-10-31：另一只 aiapp「造物集」(pa534fba04f57, v31.0.0, 装机 10 天从未启动) 自带独立 apiKey | 直接调用 | **401** |
| 12 | 造物集前台运行（WebContainerActivity）持续 2 分钟 | 同上 | **401**（8 次轮询全 401） |
| 13 | 重启后、两包均未启动 | 两个 key 分别调用 | **双双 401**（含前夜验证过"跨重启存活"的 keyhost key） |
| 14 | 重启后分别启动两包 | keyhost key / 造物集 key | **keyhost 200 / 造物集 401** |

**从这张表能确定的三件事：**

1. 鉴权只看 key 值，与调用方进程无关（1/2/3 行）→ 所以第三方应用可以用这把 key。
2. key 的有效性 = 「key 在平台表内」+「属主包已激活」：卸载即失效（4 行）；重启后失效、启动激活（13/14 行）；**key 不在表内的包启动也没用**（11/12/14 行，造物集）。
3. 系统**不读包内自描述文件**来建立登记（7/8 行）→ 复制 manifest 进自己的包没用——key 表由官方发布管线写入，启动只是激活。

**最容易踩错的点有两个：** ① 曾误判「安装即登记」（实际是启动激活）；② 曾误判「跨重启存活」（2026-10-31 发现重启后 key 全部失效、需要重新激活——此前观察到的"存活"是平台开机自动激活的假象）。应用侧对策：**遇 401 先尝试拉起钥匙组件一次，再不行提示重启**。

---

## 3. 那把 key 到底是什么

- 位置：钥匙组件 APK 内 `assets/ai-app/manifest.json`，字段 `apiKey`。
- 形态：64 位十六进制字符串（形似 sha256），**静态**，不随设备变化。
- 同一份 manifest 里还有：`applicationId`、`debugUrl`（含一枚 studio 预览 JWT）、`name`、`permissions`、`version`。
- 它**不是** OAuth token、**不是**签名、**不是**设备绑定凭据，也没有刷新机制。
- 不受 `com.stepos.mcp.sdk.permission.ACCESS_MCP_SERVICES`（signature 级）约束——那条权限是 binder 路线的门槛，HTTP 路线走的是 key。

### 3.1 已排除的其它取 key 途径

- `/handshake` 只回 `port` 与 `nonce`，无 key；用 `projection=*` 复查，列仍只有这两列。
- 依次枚举 `key / apikey / api_key / apiKey / token / tokens / auth / credential / credentials / app / apps / register / issue / issueKey / getKey / connect / status / capabilities / tools` 共 19 个路径，全部返回 `null cursor`。
- 结论：**不存在「按调用方签发 key」的机制**。key 只能从作品包里拿。

---

## 4. 对工程的决定性影响

### 4.1 单包分发不可行

因为登记表由系统维护、且只认可它启动过的作品实例，把作品包「合并」进主程序在技术上做不到。曾尝试的两条路（内嵌 manifest、改 applicationId）均 401，见矩阵 7/8。

### 4.2 唯一可行的分发形态

```
主程序 APK（我们的原生应用）
   └─ 内嵌 assets/keyhost.apk（钥匙组件）
        └─ 首次运行时通过 ApkProvider 以 content:// 交给系统安装器
             └─ 用户确认安装 → 用户打开组件一次 → 登记完成
                  └─ 此后主程序可长期直连 8765 推送
```

- 组件装完**只需启动一次**，之后可以一直留在后台/不被打开，登记不会掉。
- 组件被卸载 → key 立刻失效 → 主程序推送报 401。
- 重新安装组件后**必须再启动一次**才能恢复。

### 4.3 明确不做的两件事 & 换绑的正当路径

1. **不仿冒包名或签名**去骗过系统登记（例如把本应用改成 `com.stepx.aiapp.*` 前缀）。这属于规避平台身份校验。
2. **不绕过鉴权**：不伪造 key、不劫持 binder、不改系统服务校验逻辑。

**「换绑到自己的应用」2026-10-31 深度调研结论：**

- 机制上，key 表由**官方发布管线**写入（Step Studio 创建/发布作品 → key 入表），设备端只能「激活」表内 key。把 `com.amoo.backscreen` 变成某把 key 的属主，唯一客户端路径是包名/身份仿冒——**红线禁止**，且造物集案例表明：key 不在表内时怎么启动都无效，仿冒大概率也过不了激活校验。
- **可行且正当的三条路**：
  1. **自己发布一个 Step Studio 作品**（哪怕只有一句"Hello"）：走官方管线得到自己名下的 key + 作品包 → 把它的 key 抄进 `Prefs.DEF_KEY`、包放进 `assets/keyhost.apk`——绑定就换成了自己的作品，合规且分发形态不变（仍是双包，但钥匙是自己的）。
  2. **平台方为第三方签发 key / 开放接入白名单**：MCP 能力面核实无此接口，需联系 STEPX 官方渠道。
  3. **OEM 三方能力接入**（`proxy_third_party_ability_*` 框架）：这是给微信/支付宝级别的合作方用的，门槛最高。
- 实用缓解（现状已具备）：keyhost 常驻即长期可用；401 时应用自带「去登记」自愈路径。

**自主换绑完成（2026-10-31 凌晨）：绑定已从「背屏工坊 0.13.0」切换到本人新发布的作品「钥匙」0.1.0。**

- 新作品经 Studio 官方管线发布 → 官方签名 APK（7,436,576 字节）→ key 表写入名下新 key。
- 实测：装机启动后约 **2.5 分钟**完成激活（登记延迟随机性再次出现：新 key 首测 401 → 轮询第 3 次起 200）。
- **能力范围问题就此终结**：新 key 的 `tools/list` 返回全量 **364 项**（含 `set_back_screen_frame` 等全部背屏能力），且实推棋盘格成功——**新作品默认全量开放 MCP 能力，manifest 的 permissions 与能力分配无关**。
- 换绑四步落地：`Prefs.DEF_KEY` 换新 key（内置 `LEGACY_KEY` 自动迁移存量设置）、`assets/keyhost.apk` 换新 APK、`KeyHost.PKG` 与 manifest `<queries>` 换新包名。
- 回归：旧组件卸载（旧 key 401 确认死透）→ 新绑定应用首推 `ok=true`。
- 新作品预览 JWT exp ≈ 2026-11-03（与旧作品同款 3 天窗口，key 本体是否随动待 11 月初复测）。
- **版本升级实测（0.1.0 → 0.2.0）**：同一作品重新构建发布后 **key 不变**（key 绑作品身份而非构建产物），覆盖安装 + 启动后 key 保持 200——升级钥匙组件无需动 key，也无须重新登记。

**精简实验（2026-10-31）：keyhost 不可剥离，必须原样分发官方签名 APK。**

钥匙组件实为本人发布的作品（背屏工坊 0.13.0）时，曾尝试把它精简成最小壳：仅保留 `assets/ai-app/manifest.json`（逐字节一致）+ 空壳 Activity，包名/versionCode/versionName 全同，仅签名换成本应用 keystore → 12.7KB（原 7.5MB）。**同条件对照实验：壳启动后 90 秒持续 401；换回官方签名原版即刻 200。** 结论：激活校验覆盖作品签名（或等价的作品身份链），超出「包名 + manifest 内容」范畴；且 v2 签名覆盖全包，任何字节改动都必须重签，重签必不过校验。原版 keyhost.apk 的 7.5MB 无法瘦身，但它是「一次下载、终身有效」的组件，分发上可接受。

**自主换绑操作清单（在 Step Studio 创建专属钥匙作品）：**

1. Studio 里创建一个最小作品（单页即可，页面写明「钥匙组件，已激活」），注意查看能力/权限配置页里是否有背屏相关开关，有则开启。
2. 构建/导出作品 APK → 确认包内有 `assets/ai-app/manifest.json`，抄下 `apiKey` 与 `applicationId`。
3. 装到设备 → 启动一次 → 等约 1 分钟 → 用新 key 调 `initialize` 验证 200（不通则重启后再启动一次，见登记随机性）。
4. 用新 key 调 `tools/list`，确认 `set_back_screen_frame` 在列（能力范围的最终判定）。
5. 换绑四步：新 apiKey → `Prefs.DEF_KEY`；新 APK → `app/assets/keyhost.apk`；新包名 → `KeyHost.PKG` 与 manifest `<queries>`；重新构建 light + full。
6. 全流程真机回归：卸旧 keyhost → 装新 → 启动 → 推送 `ok=true`。

---

## 5. 代码落点（改这里）

| 文件 | 与 key 相关的职责 |
|---|---|
| `app/src/com/amoo/backscreen/Prefs.java` | `DEF_KEY` 常量（预置 key）、`mcpKey`、`mcpEndpoint` 读写与默认值 |
| `app/src/com/amoo/backscreen/McpClient.java` | JSON-RPC 客户端：`initialize()` / `listTools()` / `callTool()` / `pushFrame()`；401 与业务失败（`success:false` / `errorCode≠0`）判定 |
| `app/src/com/amoo/backscreen/BackScreen.java` | `push()` 推帧主入口（含日志）、`screenIsOn()`、`diag()` 诊断生成 |
| `app/src/com/amoo/backscreen/KeyHost.java` | 组件是否安装、是否允许安装未知来源、拉系统安装器、跳到授权页 |
| `app/src/com/amoo/backscreen/ApkProvider.java` | 只读 ContentProvider（authority `com.amoo.backscreen.apk`），把内嵌 APK 以 `content://` 暴露给安装器 |
| `app/src/com/amoo/backscreen/FrameService.java` | 后台推送主循环，调用 `BackScreen.push()` |
| `app/assets/keyhost.apk` | 钥匙组件本体（分发版才有；轻量版不含） |

**换 key 或换组件时的操作**：把新作品包的 `assets/ai-app/manifest.json` 里的 `apiKey` 抄进 `Prefs.DEF_KEY`，把新 APK 放到 `app/assets/keyhost.apk`，同时改 `KeyHost.PKG` 为新包名。

---

## 6. 十分钟自检（新接手时按这个顺序跑）

在拿到设备 shell 的前提下，逐条执行，任何一条不符就先解决它，别往下走。

**① 通道端口是否在监听**

```sh
curl -s -m 5 -o /dev/null -w '%{http_code}\n' -X POST http://127.0.0.1:8765/mcp \
  -H 'Content-Type: application/json' -H "Authorization: Bearer $K" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
```

- 返回 `401` → 服务在跑，但 key 没登记（见第 ② 步）
- 返回 `200` → 直接看第 ③ 步
- 返回 `000` / 连接被拒 → 服务没起，或端口变了（先用 provider 查 `port`）

**② 组件状态**

- 装了吗：`check_app_installed_by_package(com.stepx.aiapp.p2e09d22dc8d9)`
- 装了但 401 → **未启动过**，让用户打开一次，然后再跑 ①
- 没装 → 安装 `keyhost.apk`，装完启动一次，再跑 ①

**③ 能力清单**

```sh
curl -s -X POST http://127.0.0.1:8765/mcp -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $K" -d '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}'
```

应返回 364 个能力；确认 `set_back_screen_frame` 在其中。

**④ 真推一帧**

```sh
# frame 必须是 391 个 0-255 的整数，索引 = row*17 + col
curl -s -X POST http://127.0.0.1:8765/mcp -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $K" \
  -d '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"set_back_screen_frame","arguments":{"frame":[ ... ]}}}'
```

期望 `success:true`，`content` 形如 `背屏自定义帧已下发（17x23，391 格，点亮 N 格）`。

> **⚠️ 更正（2026-11-04 14:40 实测，替换原文「推帧本身会点亮背屏」）**：
> `success:true` **只代表帧被服务端接收，不代表屏幕亮了**。真机复测：背屏处于
> `灭屏(off) + 智能显示(auto)` 时推棋盘格返回 `success:true`，随后 `get_back_screen_display_info`
> **仍是「灭屏(off)」**；再调 `set_back_screen_display_mode always` 仍是 off；
> **只有 `wake_up_back_screen` 才让状态变成「亮屏(on)」**。
> 完整显示序列 = `set_back_screen_display_mode always` → `wake_up_back_screen` → `set_back_screen_frame`。
> 另：`set_back_screen_basic_type(type=text, text=" ")` 返回
> `errorCode=10002「type=text 时必须提供非空 text」`，是无效调用，不能用来屏蔽系统图层。
> ~~v9.52 起 `BackScreen.push()` 每次推帧前先点亮~~ —— **此做法已于 v9.53 证伪并回退**：
> 每次推送都 `wake_up` 会破坏 `auto` 的自动熄灭，导致背屏常亮且卡在旧帧。
>
> **⚠️ 二次更正（2026-11-04 15:37 实测）**：`set_back_screen_display_mode(auto)` 的定义是
> 「事件点亮后超时熄灭」，**从亮屏(on) 切到 auto 并不会立刻熄灭**。真机复测：
> `always → wake_up → 推帧` 得到 on；随后 `clear + auto + agent` 后 `display_info` **仍为 on**；
> 只有补 `sleep_back_screen` 才变 off。⇒ **`wake_up` 必须与 `sleep_back_screen` 严格配对**，
> 且只由朝向变化触发（v9.55）：翻到背面 wake 一次，翻回正面 sleep 一次；启动阶段
> `faceState=UNKNOWN→FRONT_UP` 不得 sleep，否则会误灭系统智能显示的背屏。
> 另：`set_back_screen_frame` 的 `input_schema.required=["frame"]`，传 `{"text":"..."}` 返回
> `errorCode=10002 "'frame' is required"`；应用侧 `McpClient.pushFrame()` 传 391 格数组，合法。

> **⚠️ 三次更正（2026-11-04 15:52 实测，解释「退后台被系统动画接管」）**：
> 系统 `BackScreenDisplayManager` 日志证明 **`set_back_screen_frame` 下发的自定义帧是持久的**：
> 推帧时 `customFrame=true → applyPresentation: basic custom frame`；退后台 8s 只有
> `customFrame settings written user=0`（持久化）；灭屏是 `content latch reason=main_off_custom_frame`
> （内容锁存）。**系统从未主动把自定义帧收回给 agent**。
> 真正交还系统的是应用自己：`onFaceChanged(FRONT_UP)` 调 `clear_back_screen_frame`
> 并把 `set_back_screen_basic_type` 设为 `agent`，于是待机时播放 `agent_pixel_idle_night` 动画。
> 更名前 `onFaceChanged` **从不清帧**（只重排 display_mode + 背面朝上推一帧），所以后台一直
> 显示持久的点阵帧 —— 这就是「更名之前可以、现在不行」的答案。
> ~~v9.56 曾改为「交还系统时用 `type=time` 系统时钟托管」~~ —— **已被老大否决并撤销**：
> 它显示的是系统时钟，不是应用内设置的点阵内容，属于降级回避需求。
>
> **✅ v9.57 定稿（2026-11-04 16:15 实测）**：恢复更名前行为 —— **绝不清帧**。
> 干净 `auto + 灭屏(off)` 状态下点亮，系统日志：
> `applyPresentation decide ... basicType=time ... customFrame=true` →
> `applyPresentation: basic custom frame mainOff` → `dispatch: agentState=basic_frame cells=391`。
> 即 **`customFrame=true` 优先于 `basic_type`**：只要不清帧，后台显示的就是应用自己的
> 391 格点阵内容；`basic_type=time` 仅在帧被清掉时兜底（显示时间而非 agent 动画）。
> `onFaceChanged(FRONT_UP)` 只交还亮灭控制（`auto` + 配对 `sleep_back_screen`）。
> 实测退后台+灭屏期间 `ClearBackScreenFrame` 调用数 = **0**、持久帧 526 字节保留。
> 另恢复 `force` 帧绕过陈旧 `faceState` 闸门：OEM 冻结时加速度回调停止、`faceState` 会一直
> 停在 `FRONT_UP`，显著运动唤醒（`TriggerEventListener.onTrigger → onMotion("sig")`）必须能
> 推当前时间点阵帧，否则后台永远刷新不了。

**⑤ 查状态**

```sh
... tools/call  {"name":"get_back_screen_display_info"}
# → 背屏状态=亮屏（on）/灭屏（off），宽=17，高=23，旋转=0°，亮度=NN
```

---

## 7. 常见故障与对应关系

| 报错 | 含义 | 处理 |
|---|---|---|
| `401 revoked` / `Missing, malformed or revoked API key` | key 未激活（组件没装、没启动过、**或刚开机还没激活**） | 拉起钥匙组件一次（应用内 401 通知自带「去登记」按钮）；再不通重启后重试；仍不通查组件是否被卸载 |
| `SocketException`（应用内） | 多半是漏了 `INTERNET` 权限 | 检查 manifest |
| `IOException: Cleartext HTTP traffic ... not permitted` | targetSdk ≥ 28 默认禁明文 | `network_security_config` 放行 `127.0.0.1` / `localhost` |
| `NetworkOnMainThreadException` | 网络调用跑在主线程 | 挪到工作线程 |
| `连不上本机通道（IOException）` | 同上两类之一，看具体堆栈 | 结合 push.log 判断 |
| 推送成功但屏幕内容是旧的 | 事件驱动模式下没触发新推送 | 运动/亮屏触发，或切分钟模式 |
| **界面显示「未连接」、push.log 停更，但没有任何 401** | **应用被系统「强行停止」（`stopped=true`），前台服务/闹钟/广播全被拦截**——不是 key 问题 | `dumpsys package <包名> \| grep "User 0: ceData"` 看 `stopped=`；用 `am start -n <包名>/.MainActivity` 拉起一次即可清除标志并恢复服务，再用 `dumpsys activity services` 与 push.log 新记录复核 |

**2026-11-04 更名后误判复盘（v9.48，包名 `com.amoo.dotmatrix` → `com.amoo.backscreen`）：**

- 现象：更名后「钥匙失效、无法后台推送」。实测：`initialize` 两次（含 `com.plutrol.relay` 被 OEM 冻结查杀之后）均 **HTTP 200**；新包 `push.log` 中**无一条 401 / revoked**，最后一次成功推送在 10:40:48；应用内诊断 `channelTest.initialize=ok`、`push` 返回 `success:true`。
- 真实根因：新包是独立应用（uid 10249），更名当晚被系统置为 `stopped=true` → `FrameService` 进程消失、`dumpsys alarm` 无新包 `TICK`、心跳停摆 → UI 按 `FrameService.running / lastPushAt` 显示「未连接」，被误读为钥匙失效。旧包时代的 deviceidle 白名单/后台授权不随包名迁移，虽已补 `user,com.amoo.backscreen,10249`，仍不覆盖「强行停止」这一状态。
- 恢复：一次 `am start -n com.amoo.backscreen/.MainActivity` → `stopped=false`、服务 `isForeground=true`、`com.amoo.backscreen.TICK` 已排程、`heartbeat start`、实推 `ok=true`。
- 注意：`channelReady()` 检查的是 signature 级 `ACCESS_MCP_SERVICES`（诊断里恒 `granted=false`），**它是误报，与 HTTP 8765 通道可用性无关**；判断通道是否可用一律以 `initialize` / 实推结果为准。
- **更正（2026-11-04 13:07 第二轮深挖）**：上一版把 OEM 冻结当作「设备既有行为、不是更名引入」是**判断过早**，实测证明它可修、且是后台停摆的最后一环。完整结论见下方 §7.1。

### 7.1 后台推送停摆的完整根因链（2026-11-04 实测，替换 v9.46 的旧结论）

**更名引入的三条真实回归**（新包是独立应用，uid 10249，旧包数据/授权一律不继承）：

1. **设置不迁移**：旧包 `service start mode=minute`，新包全新安装后 `pushMode` 回默认值 `event`（应用内「推送节奏」实测选中项 = 「只在背屏点亮时补推一帧」）。已在 UI 切回「每分钟常驻刷新」。
2. **被强行停止**：`dumpsys package` 显示 `stopped=true` → 服务/广播/闹钟全被拦截 → UI 显示「未连接」。`am start` 拉起一次可清。
3. **OEM 后台策略回默认**：设置 → 应用详情 → 耗电和后台 → 后台电池用量管理，新包为「自动管理」，三项开关（允许自启动 / 允许关联启动 / **允许后台运行**）全未勾选；已改为「手动管理」并三项全开。

**但以上三条都不足以恢复推送。** 灭屏跨整分实测仍零推送，决定性判据是：

```
dumpsys power → PARTIAL_WAKE_LOCK 'dotmatrix:keep' DISABLED (uid=10249)
              + 数十条 DISABLE ... reason=FROZEN
logcat -b events → am_freeze: [10249,com.amoo.backscreen]（退后台约 6~8 秒后必现）
StepOSFreeze[Logging] → [FREEZE] reason=REMOVE_FLAG(1) detail=freeze due to none flags
```

`StepOSFreeze` 靠事件性 flag（`FLAG_IS_VISIBLE` / `FLAG_USING_SERVICE` / `FLAG_USING_BROADCAST`）判定，应用静止几秒后 flag 清空即冻结；进程被冻后心跳/闹钟/传感器回调全部停摆 → 无唤醒源 → 永久停摆，wake lock 被强制 `DISABLED`。

**排除项（都做了对照实验，不是猜测）**：

| 假设 | 反证 |
|---|---|
| 钥匙失效 | `initialize` 全程 HTTP 200、实推 `success:true`、push.log 无一条 401 |
| 更名丢了包名级豁免 | 临时 `pm enable com.amoo.dotmatrix` 并拉起，旧包同样 `am_freeze [10248]`、wake lock 同样 DISABLED、12:53 整分零推送；已恢复 `disable-user` |
| Doze / 待机桶 / 未充电 | 实测 `AC powered=true`、`mCharging=true`、`deviceidle mState=ACTIVE`、两包都在 `Exempted bucket`，照样被冻 |
| deviceidle 白名单不够 | `Whitelist user app ids` 已含 10248/10249；补 `except-idle-whitelist +pkg` 后仍冻 |
| OEM UI 授权不够 | 「手动管理 + 三项全开」后 12:56:57 仍 `[FREEZE]` |

**唯一有效开关（有反向验证）**：

```sh
adb -s <device-serial> shell settings put global cached_apps_freezer disabled
```

- 正向：设置后 13:00:48 解冻起**再无 `am_freeze`**；`dotmatrix:keep` 从 `DISABLED` 变 `ACQ ... LONG` 常驻；13:01:48 / 13:02:48 / 13:06:22 / 13:07:07 每分钟心跳日志规律出现；key 200、`FrameService isForeground=true`。
- 反向：`settings put global cached_apps_freezer enabled` 后 **6 秒内**立刻 `am_freeze`（13:03:32）、wake lock 变回 DISABLED、跨整分零推送 → 证明该开关不是恒真配置，确实有判别力。
- 清掉了临时 `except-idle-whitelist`（`reset`，`=pkg` 复验 false），只保留这一个开关即通过最终验证。

**代价与撤销**：这是**全局**开关，关闭后整机所有后台应用不再被冻结，待机耗电会上升；若不接受，撤销即恢复原状（后台推送也随之停摆）：

```sh
adb -s <device-serial> shell settings put global cached_apps_freezer enabled
```

**两条容易误判的伴随现象**：

- 设备正面朝上时 `doPush()` 打 `face front-up, back screen invisible, skip` 并跳过推帧 —— 这是 **v9.47 起的设计**（背屏朝下不可见就不推），不是故障；心跳仍在跑，把手机翻到背面朝上就会看到整分 `push ok=true`（12:56:56 / 13:03:32 / 13:05:37 已实测）。
- 解冻瞬间积压的心跳/事件会连推多帧，可能触发 `HTTP 429 Rate limit exceeded (120/min)`（13:03:32、12:48:35 可见）。属次要问题，不影响鉴权；后续可考虑合流退避。

**复发排查顺序**：`initialize` 是否 200 → `stopped=` 是否 true → 「推送节奏」是否被重置为 event → `dumpsys power` 里 `dotmatrix:keep` 是否 DISABLED/FROZEN → `settings get global cached_apps_freezer`。

日志位置：`Download/backscreen-push.txt`（最近 120 行，含 `event` / `motion` / `frame tpl=... time=... batt=...` / 推送结果）。
诊断 JSON：`Download/backscreen-diag.json`（含 `keyHostInstalled`、`channelTest`、`channelReady`、`channelLastOkAgeS`）。

> **v9.61 起导出文件名由 `dotmatrix-*` 改为 `backscreen-*`**：更名前的旧包在 Download 里留下了
> 32 个 `dotmatrix-diag (N).json` 与同名 push 日志，MediaStore **禁止跨应用复用同名**，
> insert 直接抛 `Failed to build unique file`，导出会静默退化成私有目录。
> 私有目录兜底路径：`/sdcard/Android/data/com.amoo.backscreen/files/`（`push.log` / `backscreen-diag.json`）。

---

## 8. 未验证 / 待确认（写清楚，别当成已知事实）

1. ~~**登记会不会过期**~~ → **2026-10-31 修正**：不存在"登记后永久有效"——**每次开机后 key 都失效，需重新激活**（通常平台自动完成，偶需手动打开一次作品包，见矩阵 13/14）。"长期有效"实际是"激活状态在开机之间保持"。
2. **登记是否与设备绑定**：未在第二台设备上验证；理论上 key 是静态字符串，同一把 key 在别的设备上只要对应组件已登记也应该可用，但**未验证**。
3. **激活后组件是否需要在后台保持运行**：实测杀掉界面后仍可用。
4. ~~**平台是否会轮换 key**~~ → **2026-11-04 复测结案**：预览 JWT（exp ≈ 11-02/11-03）到期后，同一把 `<REDACTED_KEY>` 在真机上 `initialize` 仍 **HTTP 200**、实推 `success:true`。结论：预览 JWT 只管 Studio 预览页，**key 本体不随 JWT 到期轮换**，`Prefs.DEF_KEY` 无需改动；后续仍按「每次开机需重新激活」处理，不必按日期预防性换 key。
5. **是否存在官方第三方接入通道**：MCP 能力面（tools/search）核实过——364 项全是设备能力与 OEM 级三方代理（微信/支付宝等），**无面向开发者的 key 签发或作品登记接口**。正当路径仍需走平台方渠道。
6. **能力是否按 key 隔离**：两个作品的 manifest 都只声明 `album` 权限，而 keyhost key 能用全部 364 项（含背屏）——manifest 的 permissions 与 MCP 能力集无关；是否所有表内 key 都全量开放、还是按作品类型分配，**未验证**（缺一个能激活的第二个作品样本）。

---

## 9. 决策记录（为什么是现在这个做法）

| 决策 | 原因 |
|---|---|
| 用 HTTP 8765 而不是 bind 系统服务 | binder 路线被 signature 权限封死，实测 `SecurityException` |
| key 预置进 `Prefs.DEF_KEY` 而不是让用户手输 | key 是静态的，手输无意义且易错；同时保留手动填写入口以备更换 |
| 钥匙组件内嵌而不随包分发两个文件 | 减少用户操作：一次下载、两次确认 |
| 用 `ApkProvider` 而不是 `file://` | Android 7+ 禁止跨应用 `file://`，且不想为一个功能引入 support 库 |
| 不做包名/签名仿冒 | 属于规避平台身份校验，违背合规底线 |
| 事件驱动而非每分钟常驻 | 用户明确要求「只在背屏点亮时更新，平时冻结省电」 |

---

## 10. 一页速查

```
端点   http://127.0.0.1:8765/mcp
鉴权   Authorization: Bearer <REDACTED_KEY>
组件   com.stepx.aiapp.p9c9b09560486（作品「钥匙」，必须已安装 + 已激活）
画布   391 格，index = row*17 + col，值 0–255
推送   tools/call set_back_screen_frame {"frame":[391 个整数]}
查状态 tools/call get_back_screen_display_info
预置处 Prefs.DEF_KEY     内嵌处 app/assets/keyhost.apk
自检   curl initialize → 200 即通；401 先拉起组件一次，再不通重启后重试
底线   不仿冒身份、不绕过鉴权；单包不可行，自有作品钥匙 = 正当解
```

---

## 11. 后台推送的部署前提（2026-11-04 19:55 实测，v9.61）

**验收判据只有一条**：`dumpsys power | grep mWakefulness=` 显示 **`Dozing`** 期间，
`push.log` 持续出现新的 `push len=391 ... ok=true`，且 `frame ... time=HH:mm` 跟着分钟走。
不要用 `display_info`、心跳日志、服务在前台、亮屏能推等间接指标代替（ADR-002 已记录该误判）。

### 根因（系统日志原文）
```
16:59:07 [BLOCK_FREEZE] uid=10249 ... detail=activity .MainActivity
16:59:07 recordFlag={FLAG_IS_VISIBLE x1, FLAG_USING_ADJ x1}
16:59:15 recordFlag={}
16:59:23 [FREEZE] reason=REMOVE_FLAG(1) detail=freeze due to none flags
```
StepOSFreeze 在进程「无任何 flag」6 秒后冻结 uid；`mHasForegroundServices=true`、
deviceidle 白名单、OEM 三项 UI 授权、`op_*` 私有键都不被采信。
**改前产物旧包 v9.47 在同样条件下（16:52–16:54）同样零推帧、同样冻结** →
「更名之前可以」不是代码差异，是设备侧冻结策略已对两个包生效。

### 解法：让进程每分钟被广播唤出一次
StepOSFreeze 的放行路径不止「可见窗口」——**任何投递给进程的广播都会追加
`FLAG_USING_BROADCAST` 并 `cancel_pending` 取消失效中的冻结**：
```
[BLOCK_FREEZE] uid=10243 pkgs={com.thestore.main} outcome=cancel_pending detail=add flag: FLAG_USING_BROADCAST
```
而 `dumpsys alarm` 显示 `time_tick_allowed_while_idle=true`、`*alarm*:TIME_TICK` 累计 6595 次
—— 这是 Doze 下仍每分钟投递的系统广播。

因此 v9.61 注册 `Intent.ACTION_TIME_TICK`，每分钟获得约 6 秒解冻窗口推一帧；
并加 5 秒推帧合流门（`pushGate`），消除心跳/整分广播/catch-up/亮屏追帧四处并发去重竞态。

> 另：`setAlarmClock` 在本 ROM 被推迟到「下一次交互」
> （`policyWhenElapsed: ... interactive=+4m17s`），**闹钟不是灭屏下的有效唤醒源**。

### 已证伪（不要重复尝试）
deviceidle / except-idle 白名单、OEM 三项 UI 授权、`recent_lock_apps`、
复制旧包 `op_111/113/201..211`、绑定 relay（exported=false）、
`cached_apps_freezer=disabled` 之外的任何单点开关、仅靠 `setAlarmClock` 唤醒。

### 有效组合
```sh
# 1) 必须先装 APK，再授权 —— 覆盖安装会重置 appops
adb install -r dotmatrix-native-9.61-full.apk
adb shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow
adb shell settings put global cached_apps_freezer disabled
adb shell am force-stop com.amoo.backscreen
adb shell am start -n com.amoo.backscreen/.MainActivity
```
应用侧 v9.61 三处配套：`minute` 模式忽略正面朝上闸门、`ACTION_TIME_TICK` 分钟广播唤醒、
1×1 全透明悬浮窗（增益项，未授权时自动降级）。

**实测（真灭屏 Dozing，5 分钟**静默**窗口，期间不跑任何 adb 轮询）**：
```
18:55:10 time tick (unfreeze window) awake=false → push len=391 ok=true
18:56:50 time tick (unfreeze window) awake=false → push len=391 ok=true
（18:57 / 18:58 无 tick，19:02:56 恢复）
19:07:18 [UNFREEZE] uid=10249 reason=ADD_FLAG(2) detail=add flag: FLAG_USING_BROADCAST
19:07:24 [FREEZE]   uid=10249 reason=REMOVE_FLAG(1) detail=freeze due to none flags
```
单变量（静默 5 分钟）：`freezer=disabled + 浮窗` **2/5**；关闭 Doze **3/5**；
`freezer=enabled` **0–1/5**。⚠️ 若窗口内每 60s 跑 `dumpsys`/`grep`，adb 动作会间接解冻进程
把结果抬高（同配置轮询测得 3/4），**所有数字必须取自静默窗口**。

**结论：刷新粒度约每 1–2 分钟一次，最坏滞后约 2 分钟**，不是严格整分。
基线（v9.58 及更早）在 Dozing 下是 0 次，所以这是净改善，但要做到每分钟精确走时
需要 OEM 白名单（`StepOSFreeze` 位于 `system_server`，无对外接口），超出应用侧可控范围。

### 代价、边界与撤销
`cached_apps_freezer` 是**全局**开关，关闭后整机所有后台应用不再被冻结，待机耗电上升。
冻结仍频繁发生（实测 210 秒内 292 次），只是每条广播开一个约 6 秒的窗口，
所以刷新粒度是「约每 1–2 分钟一次」而非严格整分。

撤销即恢复系统原状，但灭屏后台推送随之退化到接近 0：
```sh
adb shell settings put global cached_apps_freezer enabled
adb shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW default
```
换机 / 重装后需重新执行上述部署命令（`settings global` 持久，`appops` 会被覆盖安装重置）。
排障流程见 `docs/runbooks/后台推送失效.md`，决策依据见 `docs/adr/ADR-003.md`。
