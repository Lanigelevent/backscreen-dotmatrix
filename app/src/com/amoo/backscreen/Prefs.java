package com.amoo.backscreen;

import android.content.Context;
import android.content.SharedPreferences;

/** 本机设置。字段与模板的 prefs 一一对应，默认值也照抄。 */
public final class Prefs {

    private static final String NAME = "dotmatrix";

    // 亮度与版式（模板 Wl 默认值）
    public int timeBright = 255;
    public int battBright = 200;
    public int weatherBright = 200;
    public String clockTemplate = "c1";
    public boolean nightMode = false;
    public boolean guideDismissed = false;
    public boolean keyHostPrompted = false;

    // 推送
    public boolean autoRefresh = true;   // 对应模板 keepAlive
    public boolean autoWake = true;      // 背屏熄灭时自动点亮
    /** 点阵屏（背屏）推送开关：本应用只控制背屏点阵，开启即推时间/电量到背屏。默认开启。 */
    public boolean backPushEnabled = true;
    /** 推送节奏：event = 仅在背屏可能被点亮时补推一帧（省电）；minute = 每分钟常驻刷新 */
    public String pushMode = "event";

    // 天气
    public String weatherCity = "";
    public String weatherText = "";
    public int weatherTemp = Integer.MIN_VALUE;
    public int weatherHigh = Integer.MIN_VALUE;
    public int weatherLow = Integer.MIN_VALUE;

    // 编辑状态
    public String patternSource = "photo";
    /** 俄罗斯方块历史最高分（跨会话持久化，由 FrameService 在每局结算时更新） */
    public int bestScore = 0;
    public int heartSize = 13;
    public int heartBright = 255;
    public int textSize = 13;
    public String badgeStyle = "letter";   // letter / icon
    public int brush = 1;                  // 1×1 / 2×2 / 3×3
    public boolean autoRemind = true;
    /** 语言：0 跟随系统 / 1 中文 / 2 English */
    public int language = 0;
    /** 日程轮播指针：轮播推送日程时指向下一条 */
    public int calIdx = 0;

    // 内容模式：clock 自定义时钟 / anim 自转动效 / agent 系统动画
    public String contentMode = "clock";
    /** 自转动效名：breathe / twinkle / eq / life / fire / blink / marquee / gif */
    public String animName = "breathe";
    /** 亮屏追帧：亮屏期间每 45 秒补推一帧，避免背屏时间停滞 */
    public boolean screenCatchUp = true;
    /** GIF 动效来源（SAF Uri 字符串） */
    public String gifUri = "";
    /** 横幅动效文本 */
    public String animText = "HELLO DOTMATRIX";

    // 通道
    /** 系统为「钥匙」作品容器（本人发布）签发的 API key。该 key 的生效条件是这个作品包处于已安装并激活状态，
     *  与调用方进程无关 —— 实测已装包时本应用（不同包名、不同 uid）可直连 8765 通过鉴权。 */
        // Public mirror: the platform-issued key is intentionally not included.
    // Enter your own key via More menu -> API channel, or rebuild with your own key.
    public static final String DEF_KEY =
            "";
    /** 旧钥匙组件（背屏工坊 0.13.0）的 key：升级安装时用于把存量设置迁移到新 key。 */
        public static final String LEGACY_KEY =
            "";
    public String mcpKey = DEF_KEY;
    public String mcpEndpoint = McpClient.DEF_ENDPOINT;

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
        timeBright = sp.getInt("timeBright", 255);
        battBright = sp.getInt("battBright", 200);
        weatherBright = sp.getInt("weatherBright", 200);
        clockTemplate = sp.getString("clockTemplate", "c1");
        nightMode = sp.getBoolean("nightMode", false);
        guideDismissed = sp.getBoolean("guideDismissed", false);
        keyHostPrompted = sp.getBoolean("keyHostPrompted", false);
        autoRefresh = sp.getBoolean("autoRefresh", true);
        autoWake = sp.getBoolean("autoWake", true);
        backPushEnabled = sp.getBoolean("backPushEnabled", true);
        pushMode = sp.getString("pushMode", "event");
        weatherCity = sp.getString("weatherCity", "");
        weatherText = sp.getString("weatherText", "");
        weatherTemp = sp.getInt("weatherTemp", Integer.MIN_VALUE);
        weatherHigh = sp.getInt("weatherHigh", Integer.MIN_VALUE);
        weatherLow = sp.getInt("weatherLow", Integer.MIN_VALUE);
        patternSource = sp.getString("patternSource", "photo");
        bestScore = sp.getInt("bestScore", 0);
        heartSize = sp.getInt("heartSize", 13);
        heartBright = sp.getInt("heartBright", 255);
        textSize = sp.getInt("textSize", 13);
        badgeStyle = sp.getString("badgeStyle", "letter");
        brush = sp.getInt("brush", 1);
        autoRemind = sp.getBoolean("autoRemind", true);
        language = sp.getInt("language", 0);
        calIdx = sp.getInt("calIdx", 0);
        contentMode = sp.getString("contentMode", "clock");
        animName = sp.getString("animName", "breathe");
        screenCatchUp = sp.getBoolean("screenCatchUp", true);
        gifUri = sp.getString("gifUri", "");
        animText = sp.getString("animText", "HELLO DOTMATRIX");
        mcpKey = sp.getString("mcpKey", DEF_KEY);
        if (mcpKey == null || mcpKey.trim().isEmpty()) mcpKey = DEF_KEY;
        // 存量安装迁移：旧钥匙组件的 key 自动换成新钥匙
        if (LEGACY_KEY.equals(mcpKey)) mcpKey = DEF_KEY;
        mcpEndpoint = sp.getString("mcpEndpoint", McpClient.DEF_ENDPOINT);
    }

    public void save() {
        sp.edit()
                .putInt("timeBright", timeBright)
                .putInt("battBright", battBright)
                .putInt("weatherBright", weatherBright)
                .putString("clockTemplate", clockTemplate)
                .putBoolean("nightMode", nightMode)
                .putBoolean("guideDismissed", guideDismissed)
                .putBoolean("keyHostPrompted", keyHostPrompted)
                .putBoolean("autoRefresh", autoRefresh)
                .putBoolean("autoWake", autoWake)
                .putBoolean("backPushEnabled", backPushEnabled)
                .putString("pushMode", pushMode)
                .putString("weatherCity", weatherCity)
                .putString("weatherText", weatherText)
                .putInt("weatherTemp", weatherTemp)
                .putInt("weatherHigh", weatherHigh)
                .putInt("weatherLow", weatherLow)
                .putString("patternSource", patternSource)
                .putInt("bestScore", bestScore)
                .putInt("heartSize", heartSize)
                .putInt("heartBright", heartBright)
                .putInt("textSize", textSize)
                .putString("badgeStyle", badgeStyle)
                .putInt("brush", brush)
                .putBoolean("autoRemind", autoRemind)
                .putInt("language", language)
                .putInt("calIdx", calIdx)
                .putString("contentMode", contentMode)
                .putString("animName", animName)
                .putBoolean("screenCatchUp", screenCatchUp)
                .putString("gifUri", gifUri)
                .putString("animText", animText)
                .putString("mcpKey", mcpKey)
                .putString("mcpEndpoint", mcpEndpoint)
                .apply();
    }

    /** 模板版式名：c1 时间 + 电量 / c2 只显示时间 / c6 电量单显 / c7 时间 + 天气 */
    public String templateName() {
        if ("c2".equals(clockTemplate)) return "只显示时间";
        if ("c6".equals(clockTemplate)) return "电量单显";
        if ("c7".equals(clockTemplate)) return "时间 + 天气";
        return "时间 + 电量";
    }
}
