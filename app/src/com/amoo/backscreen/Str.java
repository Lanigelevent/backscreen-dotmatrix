package com.amoo.backscreen;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

/**
 * 多语言：中文为源语言，英文走词典替换。
 *
 * 设计取舍：工程不用资源系统（res/values-en），因为 UI 全部由代码构建、
 * 字符串散在 24 个文件里。这里用一张 zh→en 精确映射表，UI 助手（tv/toast/alert 等）
 * 在出口处统一过一遍 Str.t()：命中就替换，没命中原样返回。这样动态内容
 * （通知正文、用户输入）天然不翻译，内部匹配用的中文键（如应用分类）也不受影响。
 *
 * 模式：0 跟随系统（中文环境用 zh，否则 en）；1 中文；2 English。
 */
public final class Str {

    public static final int FOLLOW = 0;
    public static final int ZH = 1;
    public static final int EN = 2;

    private static int mode = FOLLOW;

    private Str() {
    }

    /** 进程内各处（Activity / Service）启动时调用一次。 */
    public static void init(Context c) {
        int pref = c == null ? FOLLOW : new Prefs(c).language;
        mode = pref;
    }

    public static int mode() {
        return mode;
    }

    public static boolean en() {
        if (mode == EN) return true;
        if (mode == ZH) return false;
        String lang = java.util.Locale.getDefault().getLanguage();
        return !"zh".equals(lang);
    }

    /** 出口翻译：英文模式下查表，未收录的原文返回。 */
    public static String t(String zh) {
        if (zh == null || !en()) return zh;
        String v = DICT.get(zh);
        return v != null ? v : zh;
    }

    private static final Map<String, String> DICT = new HashMap<String, String>();

    private static void d(String zh, String en) {
        DICT.put(zh, en);
    }

    static {
        // ---- 通用 ----
        d("确定", "OK");
        d("取消", "Cancel");
        d("保存", "Save");
        d("已保存", "Saved");
        d("删除", "Delete");
        d("已删除", "Deleted");
        d("导入", "Import");
        d("导出", "Export");
        d("清空", "Erase");
        d("已清空", "Cleared");
        d("关闭", "Close");
        d("知道了", "Got it");
        d("稍后", "Later");
        d("去安装", "Install");
        d("去授权", "Grant");
        d("已开启", "On");
        d("已关闭", "Off");
        d("开启", "On");
        d("关闭", "Off");
        d("默认开启", "On by default");
        d("检测中", "Checking");
        d("未知", "unknown");
        d("已刷新", "Refreshed");
        d("已生成", "Created");
        d("已载入", "Loaded");
        d("清除", "Clear");
        d("撤销", "Undo");
        d("重做", "Redo");
        d("尺寸", "Size");
        d("亮度", "Brightness");
        d("预览", "Preview");
        d("参数", "Params");
        d("生成", "Create");
        d("未读取", "Not loaded");
        d("未设置", "Not set");
        d("更多", "More");

        // ---- 页签 / 标题 ----
        d("时钟", "Clock");
        d("素材", "Presets");
        d("图案", "Image");
        d("文字", "Text");
        d("手绘", "Draw");
        d("编辑", "Edit");
        d("翻面即推", "Flip to push");
        d("设置", "Settings");
        d("待推送", "Idle");
        d("提醒", "Remind");
        d("时钟电量", "Clock & battery");
        d("素材库", "Presets");
        d("提醒设置", "Reminders");
        d("背屏点阵工坊", "BackScreen Studio");
        d("时间 + 电量", "Time + battery");
        d("只显示时间", "Time only");
        d("电量单显", "Battery only");
        d("时间 + 天气", "Time + weather");
        d("时间+电量", "Time + battery");
        d("时间+天气", "Time + weather");

        // ---- 状态胶囊 ----
        d("推送中", "Pushing");
        d("等待通道", "No channel");

        // ---- 时钟页 ----
        d("开始使用", "Get started");
        d("三步把第一帧送到背屏", "Three steps to your first frame");
        d("当前画面", "Current frame");
        d(" 格点亮 · ", " cells lit · ");
        d("版式", "Layout");
        d("天气", "Weather");
        d("刷新天气", "Refresh weather");
        d("城市", "City");
        d("夜间自动降亮", "Auto-dim at night");
        d("自动推送", "Auto push");
        d("时间亮度", "Time brightness");
        d("电量亮度", "Battery brightness");
        d("天气亮度", "Weather brightness");
        d("按整分钟对齐刷新，切到后台由常驻服务继续",
                "Refreshed on the minute; a foreground service keeps it going in background");
        d("背屏熄灭时自动点亮后再推", "Wake the back screen first, then push");
        d("后台与息屏", "Background & sleep");
        d("天气获取失败", "Weather fetch failed");

        // ---- 引导 / 帮助 ----
        d("1. 在「版式」里选一种时钟布局，下方画布即时预览。",
                "1. Pick a clock layout; the canvas below previews it live.");
        d("2. 版式四选一：时间+电量 / 只显示时间 / 电量单显 / 时间+天气。",
                "2. Four layouts: time+battery / time only / battery only / time+weather.");
        d("2. 在「素材」「图案」「文字」「手绘」里做出自己想要的画面。",
                "2. Make your own frames in Presets, Image, Text or Draw.");
        d("3. 自动推送按整分钟对齐；背屏熄灭时先点亮再推。",
                "3. Auto push is minute-aligned; a dark back screen is lit before pushing.");
        d("3. 点底部「发送到背屏」，或等自动推送按分钟更新。",
                "3. Tap \"Send to back screen\", or let auto push update each minute.");
        d("4. 素材库支持保存、导入帧码、导出全部。",
                "4. The library can save, import frame codes and export everything.");
        d("5. 不联网，数据只存本机。", "5. No network; all data stays on the device.");
        d("1. 六个页签分别做时钟电量、素材、图案、文字、手绘、提醒。",
                "1. Six tabs: clock & battery, presets, image, text, draw, reminders.");
        d("· 背屏控制里还能设置亮度、自动背光、显示模式与「拍照时背屏联动」。",
                "· Back-screen control also sets brightness, auto backlight, display mode and camera sync.");
        d("· 数据都在本机，可在「更多」导出备份或输入 CLEAR 清空。",
                "· All data is local; export a backup in \"More\" or type CLEAR to wipe.");
        d("开始使用", "Get started");

        // ---- 素材页 ----
        d("内置素材 ", "Built-in ");
        d(" 个 · 我的 ", " built-in · mine ");
        d(" 个", " total");
        d("素材列表", "Preset list");
        d("素材操作", "Preset actions");
        d("保存到素材库", "Save to library");
        d("给这条素材起个名字", "Name this preset");
        d("复制帧", "Copy frame");
        d("已复制帧", "Frame copied");
        d("导入帧码", "Import frame code");
        d("导入帧", "Import frame");
        d("导入到画布", "Import to canvas");
        d("导出全部素材", "Export all presets");
        d("删除素材", "Delete preset");
        d("确定删除「", "Delete \"");
        d("」？", "\"?");
        d("没有可用的文件选择器", "No file picker available");
        d("没有识别到可导入的素材", "Nothing importable found");
        d("已导入 ", "Imported ");
        d(" 条素材", " presets");
        d("已导出 ", "Exported to ");
        d("素材已导出并复制到剪贴板", "Presets exported and copied to clipboard");
        d("备份已复制到剪贴板", "Backup copied to clipboard");
        d("粘贴备份文本，或输入 CLEAR 清空", "Paste backup text, or CLEAR to wipe");

        // ---- 图案页 ----
        d("图片转点阵", "Photo to dots");
        d("先选择一张图片", "Pick an image first");
        d("原图：已载入，改动参数会实时预览", "Original: loaded; edits preview live");
        d("原图：还没", "Original: not loaded yet");
        d("从相册选图", "Pick from gallery");
        d("取景", "Framing");
        d("明暗", "Tone");
        d("渲染", "Render");
        d("缩放", "Zoom");
        d("左右位", "Shift X");
        d("上下位", "Shift Y");
        d("旋转", "Rotate");
        d("阈值", "Threshold");
        d("明暗", "Bright");
        d("对比", "Contrast");
        d("抖动（Floyd–Steinberg）", "Dither (Floyd–Steinberg)");
        d("反相（白底黑图）", "Invert (dark on white)");
        d("灰度多级", "Multi-level gray");
        d("裁切铺满", "Crop to fill");
        d("锐化", "Sharpen");
        d("爱心图案", "Heart");
        d("用爱心填充画布", "Fill canvas with hearts");
        d("已填充爱心", "Hearts filled");
        d("爱心亮度", "Heart brightness");

        // ---- 文字页 ----
        d("自动栅格化到 17 × 23", "Auto-rasterized to 17 × 23");
        d("输入中文，自动栅格化到点阵", "Type text; it is rasterized to the grid");
        d("先输入文字", "Type something first");
        d("单行超过 17 列，已自动缩小", "Line over 17 columns; font shrunk");
        d("行数超过 23 行，超出部分不显示", "Over 23 rows; the rest is cut off");

        // ---- 手绘页 ----
        d("在点阵上点按或拖动即可绘制", "Tap or drag on the grid to draw");
        d("笔刷", "Brush");
        d("清空画布", "Clear canvas");
        d("没有可撤销的操作", "Nothing to undo");
        d("没有可重做的操作", "Nothing to redo");

        // ---- 提醒页 ----
        d("新提醒自动显示", "Auto-show new reminders");
        d("收到消息时自动把提醒帧推到背屏", "Push a reminder frame when a message arrives");
        d("提醒列表", "Reminders");
        d(" 条", " items");
        d("未开启通知使用权", "Notification access off");
        d("去开启通知使用权", "Grant notification access");
        d("请到系统设置里手动开启", "Enable it manually in system settings");
        d("检查新提醒", "Refresh reminders");
        d("载入示例提醒", "Load sample reminders");
        d("日程", "Calendar");
        d("读取日程", "Load calendar");
        d("读取系统日历里今天的日程，选一条即可生成提醒帧。",
                "Load today's events from the system calendar; tap one to make a frame.");
        d("轮播推送日程", "Cycle & push events");
        d("今日日程", "Today's events");
        d("今天没有日程", "No events today");
        d("今日 ", "Today: ");
        d("已生成日程帧", "Calendar frame created");
        d("读取日历失败：", "Calendar read failed: ");
        d("自定义提醒帧", "Custom reminder");
        d("联系人（最多 4 字）", "Contact (max 4 chars)");
        d("生成提醒帧", "Make reminder frame");
        d("已生成提醒帧", "Reminder frame created");
        d("只读通知的标题与正文，不读取聊天数据库；数据只存本机。",
                "Only titles and texts are read — no chat databases; data stays on the device.");
        d("还没有消息。开启通知使用权后，微信、QQ、短信的提醒会出现在这里。",
                "No messages yet. With notification access, WeChat / QQ / SMS reminders appear here.");

        // ---- 应用分类（显示名；内部键保持中文） ----
        d("微信", "WeChat");
        d("短信", "SMS");
        d("电话", "Phone");
        d("钉钉", "DingTalk");
        d("飞书", "Feishu");
        d("企业微信", "WeCom");

        // ---- 内置素材名 ----
        d("全部", "All");
        d("微笑", "Smile");
        d("大笑", "Laugh");
        d("难过", "Sad");
        d("惊讶", "Wow");
        d("眨眼", "Wink");
        d("爱心眼", "Heart eyes");
        d("困了", "Sleepy");
        d("生气", "Angry");
        d("酷", "Cool");
        d("猫", "Cat");
        d("狗", "Dog");
        d("星星眼", "Star eyes");
        d("爱心", "Heart");
        d("星星", "Star");
        d("闪电", "Bolt");
        d("音符", "Note");
        d("箭头向上", "Arrow up");
        d("对勾", "Check");
        d("叉号", "Cross");
        d("月亮", "Moon");
        d("太阳", "Sun");
        d("咖啡", "Coffee");
        d("骷髅", "Skull");
        d("唱片", "Disc");
        d("多云", "Cloudy");
        d("下雨", "Rain");
        d("雪花", "Snow");
        d("信封", "Mail");
        d("播放", "Play");
        d("空边框", "Empty frame");
        d("点阵底纹", "Dot texture");

        // ---- 示例提醒内容 ----
        d("妈妈", "Mom");
        d("老王", "Lao Wang");
        d("快递员", "Courier");
        d("降温了，记得多穿点衣服", "It's getting cold — dress warm");
        d("晚上上号打游戏", "Game night tonight?");
        d("您本月流量已使用 80%", "You've used 80% of your data");

        // ---- 更多 / 对话框 ----
        d("能力通道（API Key）", "Channel (API key)");
        d("背屏状态", "Back screen status");
        d("导出备份", "Export backup");
        d("导入备份", "Import backup");
        d("清空所有数据", "Erase all data");
        d("使用说明", "Help");
        d("安装钥匙组件", "Install key component");
        d("后台保活设置", "Keep-alive settings");
        d("推送节奏", "Push cadence");
        d("语言", "Language");
        d("跟随系统", "System");
        d("中文", "Chinese");
        d("English", "English");
        d("通道地址", "Channel address");
        d("API Key（系统签发给「背屏工坊」作品包的授权串，已预置）",
                "API key (issued to the key-host app package; pre-filled)");
        d("粘贴 key", "Paste key");
        d("这把 key 与「背屏工坊」作品包的安装状态绑定：包在，key 就有效（与哪个进程调用无关）；包被卸载，key 立即吊销。所以推屏需要该作品包留在设备上，但不需要打开它。",
                "The key is bound to the key-host package: installed = valid (regardless of which process calls), uninstalled = revoked. The package must stay on the device but never needs to be opened again.");
        d("能力通道", "Channel");
        d("连一下", "Test");
        d("通道没通", "Channel down");
        d("\n\n常见原因：\n1. 预置 key 与当前作品包不匹配；\n2. 「背屏工坊」作品包已被卸载，key 随之吊销（重装该包即可恢复）；\n3. 端点端口不是 8765。",
                "\n\nCommon causes:\n1. The pre-set key does not match the installed key-host package;\n2. The key-host package was uninstalled and the key revoked (reinstall it to recover);\n3. The endpoint port is not 8765.");
        d("通道已连通", "Channel OK");
        d("可用能力 ", "Available capabilities: ");
        d(" 个。现在「发送到背屏」会直接推帧。",
                ". \"Send to back screen\" now pushes directly.");
        d("读取不到：", "Can't read: ");
        d("素材、设置与提醒记录都会清空，且不可恢复。",
                "Presets, settings and reminder history will be erased. This cannot be undone.");
        d("正在推送…", "Pushing…");
        d("发送到背屏", "Send to back screen");
        d("已发送到背屏", "Sent to back screen");
        d("这一帧没能直接上屏", "This frame didn't reach the screen");
        d("组件已装好，点这里完成登记", "Key component installed — tap to finish registration");
        d("点此完成钥匙组件安装", "Tap to finish installing the key component");
        d("点此打开钥匙组件完成登记", "Tap to open the key component and finish registration");
        d("组件安装", "Component install");
        d("去登记", "Register");
        d("登记完成", "Registered");

        // ---- 钥匙组件引导 ----
        d("还差一步", "One step left");
        d("推屏要用系统签发给作品包的授权串，这份授权随包安装一起登记。"
                + "下面会装一个静默组件（不占桌面、不用打开），装完就能直连背屏。",
                "Pushing needs the key issued to the key-host package; registration happens at install time. "
                        + "A silent component (no icon, never opened) will be installed; after that the channel works directly.");
        d("先允许本应用安装其他应用", "Allow this app to install apps first");
        d("组件释放失败，请重试", "Failed to stage the component; try again");
        d("已把安装包放到「下载」目录，请用文件管理器安装",
                "Installer saved to Downloads — install it with the file manager");

        // ---- 动效中心 ----
        d("动效", "Anim");
        d("动效中心", "Animations");
        d("内容模式", "Content mode");
        d("自转动效", "Auto animation");
        d("系统动画", "System animation");
        d("时钟 = 自定义时钟帧；自转动效 = 应用生成的动态画面；系统动画 = 厂商内置动画（不推送自定义帧）。",
                "Clock = custom clock frame; Auto = app-generated animation; System = vendor built-in (no custom frames pushed).");
        d("动效样式", "Animation style");
        d("呼吸", "Breathe");
        d("星空", "Stars");
        d("音浪", "Waves");
        d("生命", "Life");
        d("烟花", "Fireworks");
        d("约 0.7 秒一帧（平台限流 120 次/分之内）；亮屏播放，息屏暂停，亮屏自动恢复。",
                "~0.7s per frame (within the 120 calls/min limit); plays while screen is on, pauses when off, auto-resumes.");
        d("亮屏追帧", "Screen-on catch-up");
        d("亮屏期间每 45 秒补推一帧", "Push a catch-up frame every 45s while the screen is on");
        d("解决「静止时背屏时间停滞」：只要亮着屏，时间就持续更新；息屏后回到事件驱动省电模式。",
                "Fixes stale time while stationary: keeps updating whenever the screen is on; event-driven power saving when off.");
        d("背屏内容由系统 agent 动画接管，本应用不再推送自定义帧；切回时钟或动效即恢复推送。",
                "The system agent animation takes over the back screen; switch back to Clock or Anim to resume pushing.");
        d("系统动画由厂商内置，启用后不再推送自定义帧", "Vendor built-in animation; custom frames are not pushed while enabled");
        d("自转动效播放中：背屏内容由动效引擎接管", "Animation playing: the back screen is driven by the animation engine");
        d("系统动画模式下不推送自定义帧", "No custom frames are pushed in system-animation mode");
        d("动效播放中", "Animation playing");
        d("秒跳", "Seconds");
        d("横幅", "Marquee");
        d("GIF", "GIF");
        d("应用横幅", "Apply banner");
        d("横幅文本", "Banner text");
        d("从相册选 GIF", "Pick a GIF");
        d("GIF 已选定，解码中", "GIF selected — decoding");
        d("GIF 解码中…", "Decoding GIF…");
        d("还没选择 GIF：点上面按钮从文件中选择。", "No GIF yet — tap the button above to pick one.");
        d("GIF 已就绪，解码在后台完成，帧率超限会自动跳帧。", "GIF ready; decoding runs in background, frames skip automatically if over the rate limit.");
        d("文本栅格化成条带后横向滚动，2 列/帧。仅建议大写字母、数字与符号。",
                "Text is rasterized into a strip and scrolls 2 columns per frame. Uppercase, digits and symbols look best.");
        d("横幅已更新", "Banner updated");
        d("预制动画", "Pre-baked");
        d("爱心", "Heart");
        d("雪落", "Snow");
        d("波浪", "Wave");
        d("流星", "Meteor");
        d("风车", "Pinwheel");
        d("方块", "Tetris");
        d("内置灰度动画，选中即播；比自转动效更细腻（亮度分级渲染）。",
                "Built-in grayscale animations — richer shading than the procedural ones.");
        d("动效加载中…", "Loading animation…");
        d("体感俄罗斯方块", "Tilt Tetris");
        d("游戏中", "Playing");
        d("未开始", "Not started");
        d("开始游戏", "Start Game");
        d("结束游戏", "End Game");
        d("游戏开始！倾斜手机控制方块", "Game on! Tilt phone to control");
        d("游戏结束", "Game over");
        d("倾斜手机左右移动方块；前倾旋转方块。背屏常亮显示游戏画面，游戏期间完全勿扰：通知不会打断画面，退出后自动恢复。",
                "Tilt left/right to move, tilt forward to rotate. Back screen stays lit in full do-not-disturb: notifications never interrupt, restored on exit.");
        d("GIF 解码失败，已回退呼吸", "GIF decode failed, fell back to breathe");

        // ---- 保活 ----
        d("后台保活", "Keep-alive");
        d("息屏后系统会冻结进程、延后定时器，推送就会变慢。\n\n"
                + "需要两项授权：\n"
                + "1. 电池优化白名单（允许后台无限制运行）\n"
                + "2. 精确闹钟（允许每分钟准点唤醒）",
                "With the screen off, the system freezes processes and delays timers, slowing pushes.\n\n"
                        + "Two grants are needed:\n"
                        + "1. Battery optimization whitelist (unrestricted background running)\n"
                        + "2. Exact alarms (wake on the minute)");

        // ---- 推送节奏 ----
        d("只在背屏点亮时补推一帧（省电，默认）",
                "Event: push only when the screen may light up (saves power, default)");
        d("每分钟常驻刷新（耗电，背屏常亮时更准）",
                "Minute: refresh every minute (uses power; exact while lit)");
        d("已改为每分钟刷新", "Switched to minute refresh");
        d("已改为点亮时推送", "Switched to event push");

        // ---- 通知 / 服务 ----
        d("已上屏 ", "On screen ");
        d("已上屏", "On screen");
        d("等待通道 ", "No channel ");
        d("推送异常 ", "Push error ");
        d("背屏刷新", "Backscreen refresh");
        d("背屏刷新已启动", "Backscreen refresh started");
        d("背屏工坊", "BackScreen Studio");
        d("未开始", "Not started");

        // ---- 通道错误（BackScreen / McpClient） ----
        d("帧长度不对：需要 ", "Frame size mismatch: need ");
        d(" 个整数，实际 ", " ints, got ");
        d("能力通道未配置：填上 API key 才能推屏，已复制 BS1 到剪贴板",
                "Channel not configured: set an API key to push. BS1 copied to clipboard");
        d("通道拒绝：401 未授权（key 失效或作品包启动过之前的状态）",
                "Channel denied: 401 unauthorized (key revoked, or the key-host package was never launched)");
        d("通道报错：", "Channel error: ");
        d("能力返回失败(", "Capability failed(");
        d(")：", "): ");
        d("连不上本机通道（", "Can't reach the local channel (");
        d("）", ")");
        d("握手失败：", "Handshake failed: ");
        d("调用失败：", "Call failed: ");
        d("组装帧失败：", "Frame build failed: ");
        d("：", ": ");

        // ---- 补漏（第二轮覆盖率检查） ----
        d("把这一帧交给可写背屏的应用", "Hand this frame to an app that can write the back screen");
        d("空内容", "Empty content");
        d("帧长度不足 ", "Frame too short: ");
        d("单行超过 17 格", "Line over 17 columns");
        d("行数超过 23 行", "Over 23 rows");
        d(" 格点亮", " cells lit");
        d("22:00 - 07:00 自动降到 35% 亮度", "22:00 - 07:00 auto-dim to 35% brightness");
        d("按整分钟对齐刷新，切到后台由常驻服务继续跑。",
                "Minute-aligned refresh; a foreground service keeps it running in background.");
        d("背屏熄灭时自动点亮后再推送", "Wake the back screen, then push");
        d("时间或电量变化即推送", "Push when time or battery changes");
        d("当前为夜间时段 · 亮度已降到 35%", "Night hours · brightness lowered to 35%");
        d("地级市直接填在「城市」；县级市（如义乌市）也填城市，服务端会自动匹配。",
                "Type the city name; county-level cities are matched automatically by the server.");
        d("从相册选择", "Pick from gallery");
        d("原图：还没选", "Original: none yet");
        d("左右位移", "Shift X");
        d("上下位移", "Shift Y");
        d("灰度多档", "Multi-level gray");
        d("反相（白底黑图用）", "Invert (for dark-on-white)");
        d("小 10", "S 10");
        d("中 13", "M 13");
        d("大 15", "L 15");
        d("细 1×1", "Fine 1×1");
        d("中 2×2", "Med 2×2");
        d("粗 3×3", "Bold 3×3");
        d("水平镜像", "Flip horizontal");
        d("垂直镜像", "Flip vertical");
        d("旋转 180°", "Rotate 180°");
        d("关闭提示", "Dismiss");
        d("显示到背屏", "Show on back screen");
        d("复制帧码", "Copy frame code");
        d("已复制帧码", "Frame code copied");
        d("已应用到画布：", "Applied to canvas: ");
        d("已保存：", "Saved: ");
        d("已导入", "Imported");
        d("还没有自己的素材。做出画面后点「保存到素材库」。",
                "No presets of your own yet. Make a frame, then tap \"Save to library\".");
        d("素材已导出并复制到剪贴板（", "Presets exported and copied to clipboard (");
        d(" 条）", " items)");
        d("天气获取失败：", "Weather fetch failed: ");
        d("未接天气服务：能力通道未配置", "Weather unavailable: channel not configured");
        d("字母角标", "Letter badge");
        d("图标角标", "Icon badge");
        d("已在电池优化白名单", "Already on the battery whitelist");
        d("已转成点阵", "Converted to dots");
        d("整帧亮度", "Full-frame brightness");
        d("删除素材", "Delete preset");
        d("请打开一次钥匙组件完成登记", "Open the key component once to finish registration");
        d("日程", "Calendar");
    }
}
