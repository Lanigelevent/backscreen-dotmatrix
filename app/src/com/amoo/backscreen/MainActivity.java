package com.amoo.backscreen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 背屏点阵工坊 · 原生复刻版。六个页签与模板一一对应。 */
public class MainActivity extends Activity {

    private static final int REQ_IMAGE = 21;
    private static final int REQ_GIF = 22;

    private static final String[] TABS = {"clock", "editor", "anim", "remind", "settings"};
    private static final String[] TAB_LABEL = {"时钟", "编辑", "动效", "提醒", "设置"};
    /** 「编辑」页的四个子页：素材 / 图案 / 文字 / 手绘。v9.63 起合并为一个 Tab，用页内分段切换，
     *  原来四个各占一个顶部 Tab，导致顶栏拥挤且要在四个页面间来回跳。 */
    private static final String[] EDITOR_TABS = {"presets", "pattern", "text", "draw"};
    private static final String[] EDITOR_LABELS = {"素材", "图案", "文字", "手绘"};
    private String subTab = "presets";
    private static final String[] TPL_ID = {"c1", "c2", "c6", "c7"};
    private static final String[] TPL_LABEL = {"时间 + 电量", "只显示时间", "电量单显", "时间 + 天气"};

    private Prefs prefs;
    private Library lib;
    private final int[] frame = M.blank();
    private String source = "时钟电量";

    private String tab = "clock";
    private String presetCat = "all";
    private String remindCat = "all";

    private TextView statusPill;
    private FrameLayout host;
    private LinearLayout tabBar;

    private final Img.P imgP = new Img.P();
    private Uri imageUri = null;
    private DotView patternPreview;
    private ImageView thumb;
    private EditText textInput;
    private EditText cityInput;
    private TextView weatherMeta;
    private EditText contactInput;
    private int[] undoStack = null;
    private int[] drawBase = null;
    private int[] redoStack = null;
    private int paramGroup = 0;                 // 0 取景 / 1 明暗 / 2 渲染
    private String calendarText = "";
    /** 今日日程缓存（[时刻, 标题]），供轮播推送使用 */
    private List<String[]> calEvents = null;
    /** 引导安装钥匙组件后置位：回到本页时若已装好，自动拉起一次完成登记 */
    private boolean keyhostWatch = false;
    /** 后台保活提示：每次启动最多提示一次（未加入电池优化白名单时）。 */
    private boolean keepAlivePrompted = false;
    /** 主线程侧的电量缓存：读失败时复用，不伪装 50%（与 FrameService 同策略） */
    private static volatile int lastLevel = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Str.init(getApplicationContext());
        Crash.install(getApplicationContext());
        prefs = new Prefs(this);
        lib = new Library(this);
        imgP.threshold = 118;
        imgP.autoThreshold = false;
        imgP.cropFill = true;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
        root.addView(header());
        root.addView(tabStrip());

        host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // v9.76：去掉常驻的底部按钮条。翻面即推模式下「发送到背屏」很少手动点，
        // 却长期占掉一整条高度；改为右下角圆形浮动按钮，屏幕高度还给内容。
        // 「复制帧码」属低频调试功能，移入「更多」菜单（见 moreDialog 末项）。
        FrameLayout shell = new FrameLayout(this);
        shell.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shell.addView(pushFab());
        setContentView(shell);

        if (Build.VERSION.SDK_INT >= 33) {
            try {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 31);
                }
            } catch (Throwable ignored) {
            }
        }
        refreshClockFrame();
        show("clock");
        checkKeyHost();
        if (prefs.autoRefresh) FrameService.start(this);
        new Thread(new Runnable() {
            public void run() {
                BackScreen.writeDiag(MainActivity.this);
            }
        }).start();
    }

    // ---------------- 骨架 ----------------

    private View header() {
        // v9.75：顶栏重排为两行，去掉与标签重复的页面名（如「时钟电量」）。
        // 原来一行里挤着「标题 + 小字页面名 + 状态胶囊 + 更多」，右侧两个胶囊视觉很重；
        // 现在：第一行「标题 + 更多」，第二行只有一个带色点的状态（无胶囊底）。
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = tv("背屏点阵工坊", 16, Theme.TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView more = tv("更多", Theme.CAPTION, Theme.TEXT);
        more.setPadding(dp(10), dp(5), dp(10), dp(5));
        more.setBackground(Theme.pill(this, false));
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                moreDialog();
            }
        });
        row.addView(more);
        box.addView(row);

        // 状态行：色点 + 文字，去掉胶囊底，视觉更轻（颜色由 updateStatusPill 决定）
        statusPill = tv("● 检测中", Theme.CAPTION, Theme.TEXT_DIM);
        statusPill.setPadding(0, dp(3), 0, 0);
        box.addView(statusPill);

        updateStatusPill();
        return box;
    }

    private View tabStrip() {
        // v9.74：由「5 个独立圆形按钮」改为「一整条分段控件」。
        // 旧实现每个 Tab 是 WRAP_CONTENT × 40dp + pill 圆角 40dp，2 个汉字被撑成近圆形，
        // 5 个圆挤在左侧、右边留白，既拥挤又不整体（真机 bounds：5×130px 只占到屏宽 2/3）。
        // 现在：一条圆角轨道，5 段等权均分铺满，选中段填主色，视觉上与卡片风格统一。
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(Theme.segmentTrack(this));
        int pad = dp(3);
        track.setPadding(pad, pad, pad, pad);
        tabBar = track;
        for (int i = 0; i < TABS.length; i++) {
            final String id = TABS[i];
            TextView b = tv(TAB_LABEL[i], Theme.BODY, Theme.TEXT_DIM);
            b.setGravity(Gravity.CENTER);
            b.setBackground(Theme.segmentItem(this, false));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    show(id);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(36), 1f);
            if (i > 0) lp.leftMargin = dp(2);
            track.addView(b, lp);
        }
        // 外层给左右留白，避免轨道紧贴屏幕边缘
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(Theme.BG);
        wrap.setPadding(dp(16), dp(4), dp(16), dp(8));
        wrap.addView(track, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    /** 右下角「发送到背屏」浮动按钮：替代原先常驻的底部按钮条（v9.76）。
     *  只在需要手动补推时点；日常靠翻面/亮屏事件自动推送。 */
    private View pushFab() {
        TextView f = tv("↑", 22f, Theme.PRIMARY_FG);
        f.setGravity(Gravity.CENTER);
        f.setBackground(Theme.circle(Theme.PRIMARY));
        f.setElevation(dp(8));
        f.setContentDescription(Str.t("发送到背屏"));
        f.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pushNow();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, dp(20), dp(22));
        f.setLayoutParams(lp);
        return f;
    }

    private void show(String id) {
        // 「编辑」页的四个子页统一归到 editor Tab（v9.63 合并），页面内部用分段切换
        if (isEditorSub(id)) {
            subTab = id;
            id = "editor";
        }
        tab = id;
        for (int i = 0; i < tabBar.getChildCount(); i++) {
            TextView b = (TextView) tabBar.getChildAt(i);
            boolean active = TABS[i].equals(id);
            b.setTextColor(active ? Theme.PRIMARY_FG : Theme.TEXT_DIM);
            b.setBackground(Theme.segmentItem(this, active));
            // 选中段加粗，补足「仅靠填色」在小字号下的可辨识度
            b.setTypeface(null, active ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
        }
        // v9.75：页面名不再显示在顶栏（与标签重复），标签本身就是位置指示
        host.removeAllViews();
        View page;
        if ("editor".equals(id)) page = pageEditor();
        else if ("anim".equals(id)) page = pageAnim();
        else if ("remind".equals(id)) page = pageRemind();
        else if ("settings".equals(id)) page = pageSettings();
        else page = pageClock();
        host.addView(page);
    }

    private static boolean isEditorSub(String id) {
        for (int i = 0; i < EDITOR_TABS.length; i++) if (EDITOR_TABS[i].equals(id)) return true;
        return false;
    }

    /** 「编辑」页：顶部固定分段（素材/图案/文字/手绘）+ 下方对应子页。 */
    private View pageEditor() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(Theme.BG);
        wrap.addView(editorSegBar());
        View page;
        if ("pattern".equals(subTab)) page = pagePattern();
        else if ("text".equals(subTab)) page = pageText();
        else if ("draw".equals(subTab)) page = pageDraw();
        else page = pagePresets();
        wrap.addView(page, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return wrap;
    }

    private View editorSegBar() {
        int idx = 0;
        for (int i = 0; i < EDITOR_TABS.length; i++) if (EDITOR_TABS[i].equals(subTab)) idx = i;
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(12), dp(6), dp(12), 0);
        bar.setBackgroundColor(Theme.BG);
        bar.addView(chips(EDITOR_LABELS, idx, new OnPick() {
            public void onPick(int i) {
                show(EDITOR_TABS[i]);
            }
        }));
        return bar;
    }

    // ---------------- 时钟电量 ----------------

    private void refreshClockFrame() {
        int level = Clock.battery(this);
        if (level >= 0) {
            lastLevel = level;
        } else {
            level = lastLevel >= 0 ? lastLevel : -1;
        }
        if (level < 0) level = 0;
        Integer temp = prefs.weatherTemp == Integer.MIN_VALUE ? null : prefs.weatherTemp;
        String kind = Engine.kindOf(prefs.weatherText);
        M.copy(Engine.clockAuto(prefs.clockTemplate, Clock.hhmm(),
                prefs.timeBright, prefs.battBright, level, temp, kind, prefs.nightMode), frame);
    }

    private View pageClock() {
        prefs = new Prefs(this);
        refreshClockFrame();
        ScrollView s = scroller();
        LinearLayout c = column();

        if (!prefs.guideDismissed) {
            LinearLayout guide = card("开始使用", "三步把第一帧送到背屏");
            guide.addView(body(Str.t("1. 在「时钟」页选一种版式，下方画布即时预览。") + "\n"
                    + Str.t("2. 想自定义画面，去「编辑」页（素材 / 图案 / 文字 / 手绘）。") + "\n"
                    + Str.t("3. 点底部「发送到背屏」；之后把手机翻到背面，会自动推一次实时时间与电量。")));
            addFullButton(guide, "关闭提示", false, new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.guideDismissed = true;
                    prefs.save();
                    show("clock");
                }
            });
            c.addView(guide);
        }

        LinearLayout preview = card("当前画面", M.litCount(frame) + Str.t(" 格点亮 · ") + Str.t(source));
        preview.addView(centeredCanvas(frame, dp(260)));
        c.addView(preview);

        LinearLayout layout = card("版式", prefs.templateName());
        int sel = 0;
        for (int i = 0; i < TPL_ID.length; i++) if (TPL_ID[i].equals(prefs.clockTemplate)) sel = i;
        layout.addView(chips(TPL_LABEL, sel, new OnPick() {
            public void onPick(int i) {
                prefs.clockTemplate = TPL_ID[i];
                prefs.save();
                show("clock");
            }
        }));
        if (prefs.nightMode && Engine.isNight()) {
            layout.addView(body("当前为夜间时段 · 亮度已降到 35%"));
        }
        c.addView(layout);

        LinearLayout weather = card("天气", weatherLabel());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        cityInput = input("北京市");
        if (!prefs.weatherCity.isEmpty()) cityInput.setText(prefs.weatherCity);
        row.addView(cityInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(dp(92), dp(40));
        wlp.leftMargin = dp(8);
        row.addView(actionBtn("刷新天气", false, new View.OnClickListener() {
            public void onClick(View v) {
                fetchWeather();
            }
        }), wlp);
        weather.addView(row);
        weather.addView(body("地级市直接填在「城市」；县级市（如义乌市）也填城市，服务端会自动匹配。"));
        c.addView(weather);

        LinearLayout bright = card("亮度", "");
        bright.addView(slider("时间亮度", prefs.timeBright, 0, 255, "", new OnSlide() {
            public void onSlide(int v) {
                prefs.timeBright = v;
                prefs.save();
                refreshClockFrame();
            }
        }));
        bright.addView(slider("电量亮度", prefs.battBright, 0, 255, "", new OnSlide() {
            public void onSlide(int v) {
                prefs.battBright = v;
                prefs.save();
                refreshClockFrame();
            }
        }));
        bright.addView(slider("天气亮度", prefs.weatherBright, 0, 255, "", new OnSlide() {
            public void onSlide(int v) {
                prefs.weatherBright = v;
                prefs.save();
            }
        }));
        c.addView(bright);

        // 全局设置（夜间自动降亮 / 自动推送 / 后台与息屏 / 亮屏追帧 / 运动触发灵敏度）
        // 已统一迁移到「设置」页（Tab：设置），见 pageSettings()，避免同一设置多处可改。

        s.addView(c);
        return s;
    }

    // ---------------- 全局设置 ----------------

    /** 「设置」页：集中全局偏好（推送 / 后台息屏 / 省电 / 运动灵敏度），逐项配说明。
     *  原分散在「时钟」页与「动效」页的全局开关已迁移至此，避免同一设置多处可改。 */
    private View pageSettings() {
        prefs = new Prefs(this);
        ScrollView s = scroller();
        LinearLayout c = column();

        // —— 推送与刷新 ——
        LinearLayout push = card("自动推送", prefs.autoRefresh ? "开启" : "关闭");
        push.addView(toggle("时间或电量变化即推送", prefs.autoRefresh, new OnToggle() {
            public void onToggle(boolean on) {
                prefs.autoRefresh = on;
                prefs.save();
                if (on) FrameService.start(MainActivity.this);
                else FrameService.stop(MainActivity.this);
                updateStatusPill();
            }
        }));
        push.addView(body(Str.t("开启后：时间或电量变化时，App 会主动把新帧送到背屏。")
                + "\n" + Str.t("按整分钟对齐刷新；切到后台后由常驻前台服务继续运行，息屏也能推。")));
        c.addView(push);

        LinearLayout rhythm = card("推送节奏", "minute".equals(prefs.pushMode) ? "每分钟常驻" : "翻面即推");
        rhythm.addView(toggle("每分钟常驻刷新（更准，略耗电）", "minute".equals(prefs.pushMode), new OnToggle() {
            public void onToggle(boolean on) {
                prefs.pushMode = on ? "minute" : "event";
                prefs.save();
                FrameService.applyContent(MainActivity.this);
                updateStatusPill();
            }
        }));
        rhythm.addView(body(Str.t("· 翻面即推（默认·最省电）：只在手机被拿起/翻转、亮屏、通知到达时推一帧，平时不唤醒、不占电。")
                + "\n" + Str.t("· 每分钟常驻：后台每分钟准时刷新，背屏常亮时时间更跟手，但会常驻唤醒锁并持续耗电。")));
        c.addView(rhythm);

        // v9.75：v9.67 起亮屏追帧循环只在「每分钟常驻」模式启动（事件模式下实测 100% 被朝向
        // 闸门 skip，纯耗电）。这里如实标注适用范围，避免用户以为开了就生效。
        final boolean catchUpApplies = "minute".equals(prefs.pushMode);
        LinearLayout cu = card("亮屏追帧",
                catchUpApplies ? (prefs.screenCatchUp ? "已开启" : "已关闭") : "仅每分钟常驻");
        cu.addView(toggle("亮屏期间每 45 秒补推一帧", prefs.screenCatchUp, new OnToggle() {
            public void onToggle(boolean on) {
                prefs.screenCatchUp = on;
                prefs.save();
            }
        }));
        cu.addView(body(Str.t(catchUpApplies
                ? "解决「静止时背屏时间停滞」：只要亮着屏，时间就持续更新；息屏后回到事件驱动省电模式。"
                : "当前是「翻面即推」模式，此开关不生效——该模式靠翻面/亮屏事件推帧，"
                + "不跑每 45 秒轮询（实测每次都被朝向闸门跳过，纯耗电）。"
                + "需要背屏常亮时持续走时，请把「推送节奏」切到每分钟常驻。")));
        c.addView(cu);

        // —— 点阵屏推送（本应用只控制背屏，不向主屏推送） ——
        LinearLayout screens = card("点阵屏推送", prefs.backPushEnabled ? "已开启" : "已关闭");
        screens.addView(toggle("把时间电量推到背屏点阵屏", prefs.backPushEnabled, new OnToggle() {
            public void onToggle(boolean on) {
                prefs.backPushEnabled = on;
                prefs.save();
                FrameService.applyContent(MainActivity.this);
                updateStatusPill();
            }
        }));
        screens.addView(body(Str.t("· 本应用只控制背部点阵屏，不向主屏推送任何内容。")
                + "\n" + Str.t("· 开启后：手机背面朝上（背屏可见）时，把当前时间与电量推到背屏点阵屏。")
                + "\n" + Str.t("· 关闭后：本应用不再推送，背屏交由系统接管。")));
        c.addView(screens);

        // —— 后台与息屏 ——
        LinearLayout wake = card("后台与息屏", prefs.autoWake ? "默认开启" : "已关闭");
        wake.addView(toggle("背屏熄灭时自动点亮后再推送", prefs.autoWake, new OnToggle() {
            public void onToggle(boolean on) {
                prefs.autoWake = on;
                prefs.save();
                FrameService.applyContent(MainActivity.this);
                updateStatusPill();
            }
        }));
        wake.addView(body(Str.t("· 自动点亮：背屏熄灭后，App 会先点亮背屏再推时间电量，确保息屏也看得见。")
                + "\n" + Str.t("· 主屏显示需授予「显示在其他应用上」权限（点开开关会自动引导）。")));
        c.addView(wake);

        // —— 省电 ——
        LinearLayout night = card("夜间自动降亮", prefs.nightMode ? "已开启" : "已关闭");
        night.addView(toggle("22:00 - 07:00 自动降到 35% 亮度", prefs.nightMode, new OnToggle() {
            public void onToggle(boolean on) {
                prefs.nightMode = on;
                prefs.save();
                refreshClockFrame();
            }
        }));
        night.addView(body(Str.t("深夜自动调暗背屏，避免刺眼并省电；白天恢复全亮。")));
        c.addView(night);

        // —— 运动触发灵敏度（v9.42 新增）——
        LinearLayout motion = card("运动触发灵敏度", "防颠簸误触发");
        motion.addView(body(Str.t("推送仅在「较大加速度」且「陀螺仪角度变化」同时发生时才触发：")
                + "\n" + Str.t("· 加速度门槛 > 14 m/s²（约 1.4g）：仅真正的大冲击或翻转才算；")
                + "\n" + Str.t("· 陀螺仪转角累计 > 18°：手机姿态确实变了；")
                + "\n" + Str.t("两者须在 0.9 秒内同时发生。")
                + "\n" + Str.t("路上颠簸（只有线性晃动、手机没翻面）不会触发，避免频繁误推。")));
        c.addView(motion);

        // —— 后台保活授权（v9.45 新增：定制系统会把后台闹钟按「待机桶」无限推迟，授权后可彻底解决）——
        boolean exempt = false, exact = false;
        try {
            android.os.PowerManager pm2 = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            exempt = pm2 != null && pm2.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable ignored) {
        }
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                android.app.AlarmManager am2 = getSystemService(android.app.AlarmManager.class);
                exact = am2 != null && am2.canScheduleExactAlarms();
            } else exact = true;
        } catch (Throwable ignored) {
        }
        LinearLayout ka = card("后台保活授权",
                (exempt ? "电池豁免 ✓ " : "电池豁免 ✗ ") + (exact ? "精确闹钟 ✓" : "精确闹钟 ✗"));
        ka.addView(body(Str.t("本机为定制系统，未授权时系统会把后台闹钟按「待机桶」无限推迟，"
                + "导致息屏后推送停摆。已通过常驻心跳兜底（无需授权也能每分钟刷新），"
                + "但授权这两项可让服务更稳、更省电。")
                + "\n" + Str.t("点此前往系统设置授权（电池豁免 + 精确闹钟）。")));
        final boolean fExempt = exempt, fExact = exact;
        ka.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                if (!fExempt) requestBatteryExempt();
                if (!fExact) requestExactAlarm();
                if (fExempt && fExact) toast(Str.t("已授权，后台保活无忧"));
            }
        });
        c.addView(ka);

        s.addView(c);
        return s;
    }

    private String weatherLabel() {
        if (prefs.weatherTemp == Integer.MIN_VALUE) return "未设置";
        String t = prefs.weatherText.isEmpty() ? "" : prefs.weatherText + " ";
        return t + prefs.weatherTemp + "°";
    }

    private void fetchWeather() {
        prefs.weatherCity = cityInput.getText().toString().trim();
        prefs.save();
        if (prefs.mcpKey.isEmpty()) {
            toast("未接天气服务：能力通道未配置");
            return;
        }
        // 天气为可选功能：走同一个能力通道
        new Thread(new Runnable() {
            public void run() {
                McpClient cli = BackScreen.client(MainActivity.this);
                JSONObject args = new JSONObject();
                try {
                    args.put("city", prefs.weatherCity);
                } catch (Throwable ignored) {
                }
                final McpClient.Result r = cli.callTool("get_weather", args);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!r.ok) {
                            toast("天气获取失败：" + r.text);
                            return;
                        }
                        // 成功后刷新时钟帧以显示新天气
                        try {
                            JSONObject o = new JSONObject(r.text);
                            String txt = o.optString("text", "");
                            int temp = o.optInt("temp", Integer.MIN_VALUE);
                            prefs.weatherText = txt;
                            prefs.weatherTemp = temp;
                            prefs.save();
                        } catch (Throwable ignored) {
                        }
                        show("clock");
                    }
                });
            }
        }).start();
    }

    // ---------------- 素材库 ----------------

    private View pagePresets() {
        ScrollView s = scroller();
        LinearLayout c = column();

        int mine = lib.list().size();
        LinearLayout head = card("素材", Str.t("内置素材 ") + Presets.all().size()
                + Str.t(" 个 · 我的 ") + mine + Str.t(" 个"));
        int ci = 0;
        for (int i = 0; i < Presets.CATS.length; i++) if (Presets.CATS[i].equals(presetCat)) ci = i;
        head.addView(chips(Presets.CAT_LABEL, ci, new OnPick() {
            public void onPick(int i) {
                presetCat = Presets.CATS[i];
                show("presets");
            }
        }));
        c.addView(head);

        LinearLayout grid = card("素材列表", Presets.count(presetCat, mine) + Str.t(" 个"));
        if ("mine".equals(presetCat)) {
            List<Library.Entry> mineList = lib.list();
            if (mineList.isEmpty()) {
                grid.addView(body("还没有自己的素材。做出画面后点「保存到素材库」。"));
            } else {
                LinearLayout row = null;
                int col = 0;
                for (int i = 0; i < mineList.size(); i++) {
                    final Library.Entry e = mineList.get(i);
                    if (col == 0) {
                        row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        grid.addView(row);
                    }
                    View cell = presetCell(e.name, safeFromBs1(e.bs1), new View.OnClickListener() {
                        public void onClick(View v) {
                            M.copy(safeFromBs1(e.bs1), frame);
                            source = Str.t(e.name);
                            show("presets");
                            toast(Str.t("已应用到画布：") + e.name);
                        }
                    });
                    cell.setOnLongClickListener(new View.OnLongClickListener() {
                        public boolean onLongClick(View v) {
                            confirmDelete(e.name);
                            return true;
                        }
                    });
                    row.addView(cell, cellWeight(1f, dp(4)));
                    col++;
                    if (col == 4) col = 0;
                }
            }
        } else {
            List<Presets.Item> items = "all".equals(presetCat) ? Presets.all() : Presets.byCat(presetCat);
            LinearLayout row = null;
            int col = 0;
            for (int i = 0; i < items.size(); i++) {
                final Presets.Item it = items.get(i);
                if (col == 0) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    grid.addView(row);
                }
                row.addView(presetCell(it.name, it.frame(), new View.OnClickListener() {
                    public void onClick(View v) {
                        M.copy(it.frame(), frame);
                        source = Str.t(it.name);
                        show("presets");
                        toast(Str.t("已应用到画布：") + it.name);
                    }
                }), cellWeight(1f, dp(4)));
                col++;
                if (col == 4) col = 0;
            }
        }
        c.addView(grid);

        LinearLayout ops = card("素材操作", "");
        addFullButton(ops, "保存到素材库", false, new View.OnClickListener() {
            public void onClick(View v) {
                askName();
            }
        });
        addHalfButtons(ops, "导入帧码", "导出全部素材", false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        importBs1();
                    }
                },
                new View.OnClickListener() {
                    public void onClick(View v) {
                        String text = lib.exportAll();
                        BackScreen.copy(MainActivity.this, text);
                        toast("素材已导出并复制到剪贴板（" + lib.list().size() + Str.t(" 条）"));
                    }
                });
        c.addView(ops);

        s.addView(c);
        return s;
    }

    private int[] safeFromBs1(String s) {
        try {
            return M.fromBs1(s);
        } catch (Throwable t) {
            return M.blank();
        }
    }

    private View presetCell(String name, int[] f, View.OnClickListener l) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(6), dp(2), dp(6));
        DotView dv = new DotView(this);
        dv.setFrame(f);
        // 让画布随格子宽度自适应，避免被固定宽高裁切
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(78));
        cell.addView(dv, dlp);
        TextView t = tv(name, 10, Theme.TEXT_DIM);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(t);
        cell.setOnClickListener(l);
        return cell;
    }

    private void confirmDelete(final String name) {
        new AlertDialog.Builder(this)
                .setTitle(Str.t("删除素材"))
                .setMessage(Str.t("确定删除「") + name + Str.t("」？"))
                .setPositiveButton(Str.t("删除"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        lib.remove(name);
                        show("presets");
                        toast("已删除");
                    }
                })
                .setNegativeButton(Str.t("取消"), null)
                .show();
    }

    private void loadCalendar() {
        if (checkSelfPermission("android.permission.READ_CALENDAR")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.READ_CALENDAR"}, 41);
            return;
        }
        final List<String[]> events = new ArrayList<String[]>();
        try {
            java.util.Calendar start = java.util.Calendar.getInstance();
            start.set(java.util.Calendar.HOUR_OF_DAY, 0);
            start.set(java.util.Calendar.MINUTE, 0);
            start.set(java.util.Calendar.SECOND, 0);
            long from = start.getTimeInMillis();
            long to = from + 24L * 3600 * 1000;
            android.net.Uri uri = android.provider.CalendarContract.Instances.CONTENT_URI;
            android.net.Uri.Builder b = uri.buildUpon();
            android.content.ContentUris.appendId(b, from);
            android.content.ContentUris.appendId(b, to);
            android.database.Cursor cur = getContentResolver().query(b.build(),
                    new String[]{
                            android.provider.CalendarContract.Instances.TITLE,
                            android.provider.CalendarContract.Instances.BEGIN},
                    null, null,
                    android.provider.CalendarContract.Instances.BEGIN + " ASC");
            if (cur != null) {
                while (cur.moveToNext() && events.size() < 10) {
                    String title = cur.getString(0);
                    long begin = cur.getLong(1);
                    if (title == null || title.trim().isEmpty()) continue;
                    String hhmm = new java.text.SimpleDateFormat("HH:mm",
                            java.util.Locale.CHINA).format(new java.util.Date(begin));
                    events.add(new String[]{hhmm, title.trim()});
                }
                cur.close();
            }
        } catch (Throwable t) {
            toast("读取日历失败：" + t.getClass().getSimpleName());
            return;
        }
        calEvents = events;
        if (events.isEmpty()) {
            calendarText = "今天没有日程";
            show("remind");
            toast("今天没有日程");
            return;
        }
        calendarText = Str.t("今日 ") + events.size() + Str.t(" 条");
        final String[] items = new String[events.size()];
        for (int i = 0; i < events.size(); i++) {
            items[i] = events.get(i)[0] + "  " + events.get(i)[1];
        }
        new AlertDialog.Builder(this)
                .setTitle(Str.t("今日日程"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        useCalendarEvent(events.get(which)[1]);
                    }
                })
                .setNegativeButton(Str.t("关闭"), null)
                .show();
    }

    /** 把一条日程生成为当前画面的提醒帧（手选与轮播共用）。 */
    private void useCalendarEvent(String title) {
        NotificationWatcher.Event e = new NotificationWatcher.Event();
        e.app = "日程";
        e.title = title;
        M.copy(remindFrame(e), frame);
        source = Str.t("日程");
        show("remind");
        toast("已生成日程帧");
    }

    /** 日程轮播：按 calIdx 顺序把今日日程逐条推上背屏，多条时反复循环。 */
    private void rotateCalendar() {
        if (calEvents == null || calEvents.isEmpty()) {
            loadCalendar();
            return;
        }
        int idx = Math.abs(prefs.calIdx) % calEvents.size();
        prefs.calIdx = idx + 1;
        prefs.save();
        useCalendarEvent(calEvents.get(idx)[1]);
        pushNow();
    }

    private void askName() {
        final EditText et = input("给这条素材起个名字");
        new AlertDialog.Builder(this)
                .setTitle(Str.t("保存到素材库"))
                .setView(et)
                .setPositiveButton(Str.t("保存"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String name = et.getText().toString().trim();
                        if (name.isEmpty()) name = "素材" + (System.currentTimeMillis() % 1000);
                        lib.save(name, frame);
                        toast("已保存：" + name);
                        show("presets");
                    }
                })
                .setNegativeButton(Str.t("取消"), null)
                .show();
    }

    private void importBs1() {
        final EditText et = input("BS1:17x23:...");
        et.setTextColor(Theme.TEXT);
        new AlertDialog.Builder(this)
                .setTitle(Str.t("导入帧码"))
                .setView(et)
                .setPositiveButton(Str.t("导入到画布"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            M.copy(M.fromBs1(et.getText().toString()), frame);
                            source = Str.t("导入");
                            show(tab);
                            toast("已导入");
                        } catch (IllegalArgumentException e) {
                            toast(e.getMessage());
                        }
                    }
                })
                .setNegativeButton(Str.t("取消"), null)
                .show();
    }

    // ---------------- 图案 ----------------

    private View pagePattern() {
        ScrollView s = scroller();
        LinearLayout c = column();

        LinearLayout pick = card("图片转点阵", imageUri == null ? "先选择一张图片" : "已载入");

        // 大画布：居中，按 17:23 反算宽度
        LinearLayout canvasRow = new LinearLayout(this);
        canvasRow.setGravity(Gravity.CENTER_HORIZONTAL);
        patternPreview = new DotView(this);
        patternPreview.setFrame(frame);
        int ph = dp(260);
        canvasRow.addView(patternPreview, new LinearLayout.LayoutParams(
                Math.round(ph * M.W / (float) M.H), ph));
        pick.addView(canvasRow);

        // 原图缩略图 + 说明，放在画布下方一行
        LinearLayout originRow = new LinearLayout(this);
        originRow.setOrientation(LinearLayout.HORIZONTAL);
        originRow.setGravity(Gravity.CENTER_VERTICAL);
        originRow.setPadding(0, dp(8), 0, 0);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Theme.input(this));
        originRow.addView(thumb, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView originLabel = body(imageUri == null
                ? "原图：还没选" : "原图：已载入，改动参数会实时预览");
        originLabel.setPadding(dp(10), 0, 0, 0);
        originRow.addView(originLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pick.addView(originRow);

        addFullButton(pick, "从相册选择", false, new View.OnClickListener() {
            public void onClick(View v) {
                pickImage();
            }
        });
        c.addView(pick);

        LinearLayout params = card("参数", "");
        params.addView(chips(new String[]{"取景", "明暗", "渲染"}, paramGroup, new OnPick() {
            public void onPick(int i) {
                paramGroup = i;
                show("pattern");
            }
        }));
        if (paramGroup == 0) {
        params.addView(slider("缩放", Math.round(imgP.scale * 100), 100, 300, "%", new OnSlide() {
            public void onSlide(int v) {
                imgP.scale = v / 100f;
                reRenderPattern();
            }
        }));
        params.addView(slider("左右位移", imgP.dx + 100, 0, 200, "", new OnSlide() {
            public void onSlide(int v) {
                imgP.dx = v - 100;
                reRenderPattern();
            }
        }));
        params.addView(slider("上下位移", imgP.dy + 100, 0, 200, "", new OnSlide() {
            public void onSlide(int v) {
                imgP.dy = v - 100;
                reRenderPattern();
            }
        }));
        params.addView(slider("旋转", imgP.rotate90 * 90, 0, 270, "°", new OnSlide() {
            public void onSlide(int v) {
                imgP.rotate90 = v / 90;
                reRenderPattern();
            }
        }));
        }
        if (paramGroup == 1) {
        params.addView(slider("阈值", imgP.threshold, 0, 255, "", new OnSlide() {
            public void onSlide(int v) {
                imgP.threshold = v;
                imgP.autoThreshold = false;
                reRenderPattern();
            }
        }));
        params.addView(slider("亮度", imgP.bright + 100, 0, 200, "", new OnSlide() {
            public void onSlide(int v) {
                imgP.bright = v - 100;
                reRenderPattern();
            }
        }));
        params.addView(slider("对比", (int) (imgP.gamma * 100), 50, 250, "%", new OnSlide() {
            public void onSlide(int v) {
                imgP.gamma = v / 100f;
                reRenderPattern();
            }
        }));
        }
        if (paramGroup == 2) {
        params.addView(toggle("抖动（Floyd–Steinberg）", imgP.dither, new OnToggle() {
            public void onToggle(boolean on) {
                imgP.dither = on;
                reRenderPattern();
            }
        }));
        params.addView(toggle("灰度多档", imgP.gray, new OnToggle() {
            public void onToggle(boolean on) {
                imgP.gray = on;
                reRenderPattern();
            }
        }));
        params.addView(toggle("反相（白底黑图用）", imgP.invert, new OnToggle() {
            public void onToggle(boolean on) {
                imgP.invert = on;
                reRenderPattern();
            }
        }));
        params.addView(toggle("裁切铺满", imgP.cropFill, new OnToggle() {
            public void onToggle(boolean on) {
                imgP.cropFill = on;
                reRenderPattern();
            }
        }));
        }
        c.addView(params);

        LinearLayout heart = card("爱心图案", "");
        int hs = prefs.heartSize == 10 ? 0 : (prefs.heartSize == 15 ? 2 : 1);
        heart.addView(chips(new String[]{"小 10", "中 13", "大 15"}, hs, new OnPick() {
            public void onPick(int i) {
                prefs.heartSize = i == 0 ? 10 : (i == 2 ? 15 : 13);
                prefs.save();
                show("pattern");
            }
        }));
        heart.addView(slider("亮度", prefs.heartBright, 0, 255, "", new OnSlide() {
            public void onSlide(int v) {
                prefs.heartBright = v;
                prefs.save();
            }
        }));
        addFullButton(heart, "用爱心填充画布", false, new View.OnClickListener() {
            public void onClick(View v) {
                M.copy(Engine.heart(prefs.heartSize >= 13, prefs.heartBright), frame);
                source = "爱心";
                show("pattern");
                toast("已填充爱心");
            }
        });
        c.addView(heart);

        s.addView(c);
        return s;
    }

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            startActivityForResult(i, REQ_IMAGE);
        } catch (Throwable t) {
            toast("没有可用的文件选择器");
        }
    }

    /** 选 GIF 作为动效来源：SAF 选择器 + 持久化读权限。 */
    private void pickGif() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_GIF);
        } catch (Throwable t) {
            toast("没有可用的文件选择器");
        }
    }

    private void reRenderPattern() {
        if (imageUri == null) {
            toast("先选择一张图片");
            return;
        }
        android.graphics.Bitmap bmp = decode(imageUri, 1024);
        M.copy(Img.convert(bmp, imgP), frame);
        source = "图案";
        if (patternPreview != null) patternPreview.setFrame(frame);
    }

    // ---------------- 文字 ----------------

    private View pageText() {
        ScrollView s = scroller();
        LinearLayout c = column();

        LinearLayout card = card("文字", "自动栅格化到 17 × 23");
        textInput = input("输入中文，自动栅格化到点阵");
        textInput.setSingleLine(false);
        card.addView(textInput);
        final int si = prefs.textSize <= 10 ? 0 : (prefs.textSize >= 15 ? 2 : 1);
        card.addView(chips(new String[]{"小 10", "中 13", "大 15"}, si, new OnPick() {
            public void onPick(int i) {
                prefs.textSize = i == 0 ? 10 : (i == 2 ? 15 : 13);
                prefs.save();
                show("text");
            }
        }));
        addFullButton(card, "显示到背屏", true, new View.OnClickListener() {
            public void onClick(View v) {
                String t = textInput.getText().toString().trim();
                if (t.isEmpty()) {
                    toast("先输入文字");
                    return;
                }
                M.copy(Img.text(t, Engine.sizeLevel(prefs.textSize), 255), frame);
                source = "文字";
                pushNow();
            }
        });
        c.addView(card);

        LinearLayout prev = card("预览", M.litCount(frame) + " 格点亮");
        prev.addView(centeredCanvas(frame, dp(260)));
        c.addView(prev);

        s.addView(c);
        return s;
    }

    // ---------------- 手绘 ----------------

    private View pageDraw() {
        ScrollView s = scroller();
        LinearLayout c = column();

        LinearLayout draw = card("手绘", "在点阵上点按或拖动即可绘制");
        final DotView dv = new DotView(this);
        dv.setEditable(true);
        dv.setBrush(prefs.brush);
        dv.setFrame(frame);
        dv.setOnChange(new DotView.OnChange() {
            public void onChanged(int[] f) {
                M.copy(f, frame);
                source = "手绘";
            }
        });
        LinearLayout drawRow = new LinearLayout(this);
        drawRow.setGravity(Gravity.CENTER);
        drawRow.addView(dv, new LinearLayout.LayoutParams(dp(215), dp(290)));
        draw.addView(drawRow);
        draw.addView(chips(new String[]{"细 1×1", "中 2×2", "粗 3×3"}, prefs.brush - 1, new OnPick() {
            public void onPick(int i) {
                prefs.brush = i + 1;
                prefs.save();
                show("draw");
            }
        }));
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.addView(actionBtn("撤销", false, new View.OnClickListener() {
            public void onClick(View v) {
                if (undoStack == null) {
                    toast("没有可撤销的操作");
                    return;
                }
                redoStack = M.dup(frame);
                M.copy(undoStack, frame);
                undoStack = null;
                show("draw");
            }
        }), weight(1f, dp(6)));
        tools.addView(actionBtn("重做", false, new View.OnClickListener() {
            public void onClick(View v) {
                if (redoStack == null) {
                    toast("没有可重做的操作");
                    return;
                }
                undoStack = M.dup(frame);
                M.copy(redoStack, frame);
                redoStack = null;
                show("draw");
            }
        }), weight(1f, dp(6)));
        tools.addView(actionBtn("清空画布", false, new View.OnClickListener() {
            public void onClick(View v) {
                undoStack = M.dup(frame);
                redoStack = null;
                M.fill(frame, 0);
                show("draw");
            }
        }), weight(1f, 0));
        draw.addView(tools);
        LinearLayout tools2 = new LinearLayout(this);
        tools2.setOrientation(LinearLayout.HORIZONTAL);
        tools2.addView(actionBtn("水平镜像", false, new View.OnClickListener() {
            public void onClick(View v) {
                undoStack = M.dup(frame);
                M.copy(Engine.mirrorH(frame), frame);
                show("draw");
            }
        }), weight(1f, dp(6)));
        tools2.addView(actionBtn("垂直镜像", false, new View.OnClickListener() {
            public void onClick(View v) {
                undoStack = M.dup(frame);
                M.copy(Engine.mirrorV(frame), frame);
                show("draw");
            }
        }), weight(1f, dp(6)));
        tools2.addView(actionBtn("旋转 180°", false, new View.OnClickListener() {
            public void onClick(View v) {
                undoStack = M.dup(frame);
                M.copy(Engine.rotate180(frame), frame);
                show("draw");
            }
        }), weight(1f, 0));
        draw.addView(tools2);
        c.addView(draw);

        LinearLayout bright = card("亮度", "");
        bright.addView(slider("整帧亮度", 100, 20, 100, "%", new OnSlide() {
            public void onSlide(int v) {
                if (drawBase == null) drawBase = M.dup(frame);
                M.copy(Engine.dim(drawBase, v), frame);
            }
        }));
        c.addView(bright);

        s.addView(c);
        return s;
    }

    // ---------------- 提醒 ----------------

    private View pageRemind() {
        ScrollView s = scroller();
        LinearLayout c = column();

        LinearLayout auto = card("新提醒自动显示", prefs.autoRemind ? "开启" : "关闭");
        auto.addView(toggle("收到消息时自动把提醒帧推到背屏", prefs.autoRemind, new OnToggle() {
            public void onToggle(boolean on) {
                prefs.autoRemind = on;
                prefs.save();
            }
        }));
        c.addView(auto);

        boolean granted = notificationAccess(this);
        List<NotificationWatcher.Event> list = NotificationWatcher.snapshot();
        LinearLayout box = card("提醒列表", granted
                ? (list.size() + Str.t(" 条")) : Str.t("未开启通知使用权"));
        int ci = 0;
        String[] catLabel = {"全部", "微信", "QQ", "短信", "电话"};
        String[] catKey = {"all", "微信", "QQ", "短信", "电话"};
        for (int i = 0; i < catKey.length; i++) if (catKey[i].equals(remindCat)) ci = i;
        box.addView(chips(catLabel, ci, new OnPick() {
            public void onPick(int i) {
                remindCat = i == 0 ? "all" : new String[]{"", "微信", "QQ", "短信", "电话"}[i];
                show("remind");
            }
        }));
        if (!granted) {
            addFullButton(box, "去开启通知使用权", false, new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (Throwable t) {
                        toast("请到系统设置里手动开启");
                    }
                }
            });
        }
        int shown = 0;
        for (final NotificationWatcher.Event e : list) {
            if (!"all".equals(remindCat) && !remindCat.equals(e.app)) continue;
            if (shown >= 12) break;
            shown++;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(0, dp(6), 0, dp(6));
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView src = tv(e.app, Theme.CAPTION, Theme.PRIMARY);
            top.addView(src);
            TextView title = tv("  " + e.title, Theme.BODY, Theme.TEXT);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.addView(top);
            if (!e.text.isEmpty()) {
                TextView bodyTv = tv(e.text, Theme.CAPTION, Theme.TEXT_DIM);
                bodyTv.setMaxLines(2);
                item.addView(bodyTv);
            }
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    M.copy(remindFrame(e), frame);
                    source = Str.t("提醒") + " " + Str.t(e.app);
                    show("remind");
                    toast("已生成提醒帧");
                }
            });
            box.addView(item);
        }
        if (list.isEmpty()) box.addView(body("还没有消息。开启通知使用权后，微信、QQ、短信的提醒会出现在这里。"));
        addHalfButtons(box, "检查新提醒", "载入示例提醒", false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        show("remind");
                        toast("已刷新");
                    }
                },
                new View.OnClickListener() {
                    public void onClick(View v) {
                        NotificationWatcher.addEvent("com.tencent.mm", "妈妈", "降温了，记得多穿点衣服");
                        NotificationWatcher.addEvent("com.tencent.mobileqq", "老王", "晚上上号打游戏");
                        NotificationWatcher.addEvent("com.android.mms", "快递员", "您本月流量已使用 80%");
                        show("remind");
                    }
                });
        c.addView(box);

        LinearLayout cal = card("日程", calendarText.isEmpty() ? "未读取" : calendarText);
        addFullButton(cal, "读取日程", false, new View.OnClickListener() {
            public void onClick(View v) {
                loadCalendar();
            }
        });
        // 多事件排队：逐条轮播推送，不用每次手动挑
        addFullButton(cal, "轮播推送日程", false, new View.OnClickListener() {
            public void onClick(View v) {
                rotateCalendar();
            }
        });
        cal.addView(body("读取系统日历里今天的日程，选一条即可生成提醒帧。"));
        c.addView(cal);

        LinearLayout custom = card("自定义提醒帧", "");
        contactInput = input("联系人（最多 4 字）");
        custom.addView(contactInput);
        custom.addView(chips(new String[]{"字母角标", "图标角标"},
                "icon".equals(prefs.badgeStyle) ? 1 : 0, new OnPick() {
                    public void onPick(int i) {
                        prefs.badgeStyle = i == 1 ? "icon" : "letter";
                        prefs.save();
                        show("remind");
                    }
                }));
        addFullButton(custom, "生成提醒帧", false, new View.OnClickListener() {
            public void onClick(View v) {
                String name = contactInput.getText().toString().trim();
                if (name.isEmpty()) name = "提醒";
                NotificationWatcher.Event e = new NotificationWatcher.Event();
                e.app = "微信";
                e.title = name;
                M.copy(remindFrame(e), frame);
                source = Str.t("提醒") + " " + Str.t("微信");
                show("remind");
                toast("已生成");
            }
        });
        custom.addView(body("只读通知的标题与正文，不读取聊天数据库；数据只存本机。"));
        c.addView(custom);

        s.addView(c);
        return s;
    }

    // ---------------- 动效中心 ----------------

    private View pageAnim() {
        prefs = new Prefs(this);
        ScrollView s = scroller();
        LinearLayout c = column();

        String mode = prefs.contentMode;
        LinearLayout modeCard = card("内容模式", modeLabel(mode));
        int mi = "anim".equals(mode) ? 1 : ("agent".equals(mode) ? 2 : 0);
        modeCard.addView(chips(new String[]{"时钟", "自转动效", "系统动画"}, mi, new OnPick() {
            public void onPick(int i) {
                prefs.contentMode = i == 1 ? "anim" : (i == 2 ? "agent" : "clock");
                prefs.save();
                FrameService.applyContent(MainActivity.this);
                show("anim");
            }
        }));
        modeCard.addView(body(Str.t("时钟 = 自定义时钟帧；自转动效 = 应用生成的动态画面；系统动画 = 厂商内置动画（不推送自定义帧）。")));
        c.addView(modeCard);

        if ("anim".equals(mode)) {
            // 体感俄罗斯方块（开关式）
            LinearLayout gm = card("体感俄罗斯方块", FrameService.gameMode ? "游戏中" : "关闭");
            if (FrameService.gameMode) {
                LinearLayout gr = new LinearLayout(this);
                gr.setOrientation(LinearLayout.HORIZONTAL);
                gr.setGravity(Gravity.CENTER);
                TextView sc = tv("得分 " + FrameService.gameScore + " · 消行 " + FrameService.gameLines, Theme.BODY, Theme.PRIMARY);
                sc.setGravity(Gravity.CENTER);
                gr.addView(sc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                gm.addView(gr);
            }
            addFullButton(gm, FrameService.gameMode ? "关闭游戏" : "开始游戏", !FrameService.gameMode, new View.OnClickListener() {
                public void onClick(View v) {
                    if (FrameService.gameMode) {
                        FrameService.stopGame(MainActivity.this);
                        toast("游戏已关闭");
                    } else {
                        FrameService.startGame(MainActivity.this);
                        toast("游戏开始！倾斜手机控制方块");
                    }
                    show("anim");
                }
            });
            gm.addView(body(Str.t("倾斜手机左右移动方块；前倾旋转方块。背屏常亮显示游戏画面，游戏期间完全勿扰：通知不会打断画面，退出后自动恢复。")));
            c.addView(gm);

            // 预制动画（游戏模式下滑动到顶部可见但选择无效）
            LinearLayout pre = card("预制动画", animLabel(prefs.animName));
            String[] pkeys = {"a:heart", "a:snow", "a:wave", "a:meteor", "a:spin", "a:tetris"};
            String[] plabels = new String[pkeys.length];
            int pi = -1;
            for (int i = 0; i < pkeys.length; i++) {
                plabels[i] = Str.t(animLabel(pkeys[i]));
                if (pkeys[i].equals(prefs.animName)) pi = i;
            }
            pre.addView(chips(plabels, pi, new OnPick() {
                public void onPick(int i) {
                    if (FrameService.gameMode) { toast("游戏模式中，请先关闭游戏"); return; }
                    prefs.animName = pkeys[i];
                    prefs.save();
                    FrameService.applyContent(MainActivity.this);
                    show("anim");
                }
            }));
            pre.addView(body(Str.t("内置灰度动画，选中即播；比自转动效更细腻（亮度分级渲染）。")));
            c.addView(pre);

            // 实时预览：小画布轮询服务端最新动效帧
            final LinearLayout pv = card("实时预览", "0.7 秒/帧");
            final DotView pdv = new DotView(this);
            pdv.setFrame(FrameService.lastAnimFrame == null ? frame : FrameService.lastAnimFrame);
            pv.addView(pdv, new LinearLayout.LayoutParams(dp(140), dp(190)));
            final android.os.Handler ph = new android.os.Handler(android.os.Looper.getMainLooper());
            ph.postDelayed(new Runnable() {
                public void run() {
                    if (isDestroyed() || isFinishing()) return;
                    if (FrameService.lastAnimFrame != null) pdv.setFrame(FrameService.lastAnimFrame);
                    ph.postDelayed(this, 700);
                }
            }, 700);
            c.addView(pv);

            LinearLayout anim = card("动效样式", animLabel(prefs.animName));
            String[] keys = Anim.NAMES;
            String[] labels = new String[keys.length];
            int si = 0;
            for (int i = 0; i < keys.length; i++) {
                labels[i] = Str.t(animLabel(keys[i]));
                if (keys[i].equals(prefs.animName)) si = i;
            }
            anim.addView(chips(labels, si, new OnPick() {
                public void onPick(int i) {
                    prefs.animName = Anim.NAMES[i];
                    prefs.save();
                    FrameService.applyContent(MainActivity.this);
                    show("anim");
                }
            }));

            if ("marquee".equals(prefs.animName)) {
                final EditText mt = input("横幅文本");
                mt.setText(prefs.animText);
                mt.setSingleLine(true);
                anim.addView(mt);
                addFullButton(anim, "应用横幅", false, new View.OnClickListener() {
                    public void onClick(View v) {
                        prefs.animText = mt.getText().toString().trim();
                        if (prefs.animText.isEmpty()) prefs.animText = "HELLO DOTMATRIX";
                        prefs.save();
                        FrameService.applyContent(MainActivity.this);
                        toast("横幅已更新");
                    }
                });
                anim.addView(body(Str.t("文本栅格化成条带后横向滚动，2 列/帧。仅建议大写字母、数字与符号。")));
            }

            if ("gif".equals(prefs.animName)) {
                addFullButton(anim, "从相册选 GIF", false, new View.OnClickListener() {
                    public void onClick(View v) {
                        pickGif();
                    }
                });
                anim.addView(body(Str.t(prefs.gifUri.isEmpty()
                        ? "还没选择 GIF：点上面按钮从文件中选择。"
                        : "GIF 已就绪，解码在后台完成，帧率超限会自动跳帧。")));
            }

            anim.addView(body(Str.t("约 0.7 秒一帧（平台限流 120 次/分之内）；亮屏播放，息屏暂停，亮屏自动恢复。")));
            c.addView(anim);
        }

        if ("clock".equals(mode)) {
            LinearLayout tip = card("全局设置", "已集中到「设置」页");
            tip.addView(body(Str.t("背屏熄灭自动点亮、正面朝上主屏显示、推送节奏、夜间降亮、亮屏追帧、运动灵敏度等全局项，")
                    + Str.t("已统一放到底部「设置」Tab，便于集中管理与说明。")));
            c.addView(tip);
        }

        if ("agent".equals(mode)) {
            LinearLayout ag = card("系统动画", "厂商内置");
            ag.addView(body(Str.t("背屏内容由系统 agent 动画接管，本应用不再推送自定义帧；切回时钟或动效即恢复推送。")));
            c.addView(ag);
        }

        s.addView(c);
        return s;
    }

    private String modeLabel(String m) {
        if ("anim".equals(m)) return "自转动效";
        if ("agent".equals(m)) return "系统动画";
        return "时钟";
    }

    private String animLabel(String k) {
        if ("twinkle".equals(k)) return "星空";
        if ("eq".equals(k)) return "音浪";
        if ("life".equals(k)) return "生命";
        if ("fire".equals(k)) return "烟花";
        if ("blink".equals(k)) return "秒跳";
        if ("marquee".equals(k)) return "横幅";
        if ("gif".equals(k)) return "GIF";
        if ("a:heart".equals(k)) return "爱心";
        if ("a:snow".equals(k)) return "雪落";
        if ("a:wave".equals(k)) return "波浪";
        if ("a:meteor".equals(k)) return "流星";
        if ("a:spin".equals(k)) return "风车";
        if ("a:tetris".equals(k)) return "方块";
        return "呼吸";
    }

    private int[] remindFrame(NotificationWatcher.Event e) {
        return Remind.frame(this, e.app, e.title);
    }

    // ---------------- 更多 ----------------

    private void moreDialog() {
        final String[] items = {
                Str.t("能力通道（API Key）"),
                Str.t("背屏状态"),
                Str.t("导出备份"),
                Str.t("导入备份"),
                Str.t("清空所有数据"),
                Str.t("使用说明"),
                Str.t("安装钥匙组件"),
                Str.t("后台保活设置"),
                Str.t("推送节奏"),
                Str.t("语言"),
                Str.t("复制帧码")
        };
        new AlertDialog.Builder(this)
                .setTitle(Str.t("更多"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0:
                                mcpDialog();
                                break;
                            case 1:
                                showBackScreenState();
                                break;
                            case 2:
                                exportBackup();
                                break;
                            case 3:
                                importBackup();
                                break;
                            case 4:
                                clearAll();
                                break;
                            case 5:
                                help();
                                break;
                            case 6:
                                doInstallKeyHost();
                                break;
                            case 7:
                                keepAliveDialog();
                                break;
                            case 8:
                                pushModeDialog();
                                break;
                            case 9:
                                languageDialog();
                                break;
                            case 10:
                                // 低频调试功能，从底部按钮条移入菜单（v9.76）
                                BackScreen.copy(MainActivity.this, M.toBs1(frame));
                                toast("已复制帧码");
                                break;
                            default:
                                help();
                                break;
                        }
                    }
                })
                .show();
    }

    /** 语言：跟随系统 / 中文 / English。切换后重建页面即时生效。 */
    private void languageDialog() {
        final String[] items = {Str.t("跟随系统"), Str.t("中文"), Str.t("English")};
        new AlertDialog.Builder(this)
                .setTitle(Str.t("语言"))
                .setSingleChoiceItems(items, prefs.language, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.language = w;
                        prefs.save();
                        Str.init(MainActivity.this);
                        d.dismiss();
                        // 页签/标题/底栏只在 onCreate 建一次，必须整体重建才能全部切换
                        recreate();
                    }
                })
                .setNegativeButton(Str.t("取消"), null)
                .show();
    }


    /** 首次启动：钥匙组件（提供通道 key 的作品包）不在就引导装一次。 */
    private void checkKeyHost() {
        if (KeyHost.installed(this) || prefs.keyHostPrompted) return;
        prefs.keyHostPrompted = true;
        prefs.save();
        new AlertDialog.Builder(this)
                .setTitle(Str.t("还差一步"))
                .setMessage(Str.t("推屏要用系统签发给作品包的授权串，这份授权随包安装一起登记。"
                        + "下面会装一个静默组件（不占桌面、不用打开），装完就能直连背屏。"))
                .setPositiveButton(Str.t("去安装"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        doInstallKeyHost();
                    }
                })
                .setNegativeButton(Str.t("稍后"), null)
                .show();
    }

    private void doInstallKeyHost() {
        if (!KeyHost.canInstall(this)) {
            toast("先允许本应用安装其他应用");
            KeyHost.openInstallPermission(this);
            return;
        }
        // 无感登记：装完回到本页时自动把组件拉起一次（登记发生在「启动」而非「安装」）
        keyhostWatch = true;
        if (!KeyHost.install(this)) {
            keyhostWatch = false;
            // 部分 ROM 拦死一切应用侧安装确认：把安装包落进下载目录，交给文件管理器
            if (KeyHost.exportToDownload(this) != null) {
                toast("已把安装包放到「下载」目录，请用文件管理器安装");
            } else {
                toast("组件释放失败，请重试");
            }
            return;
        }
        // 前台轮询双阶段：① 等 PENDING → 由前台页面直拉确认框；
        // ② 15 秒还没装上（ROM 拦确认框）→ 用下载目录 MediaStore URI 拉系统安装器（文件管理器同款路径）；
        // ③ 60 秒仍未装上 → 提示去文件管理器安装
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            int rounds = 0;
            boolean fired = false;
            boolean opened = false;
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                rounds++;
                if (!fired) {
                    if (InstallStatus.pendingConfirm != null) {
                        fired = true;
                        firePendingConfirm();
                        h.postDelayed(this, 5000);
                        return;
                    }
                    if (rounds < 30) h.postDelayed(this, 500);
                    return;
                }
                if (KeyHost.installed(MainActivity.this)) return;   // 装好了，onResume 会自动登记
                if (rounds >= 33 && !opened) {
                    opened = true;
                    if (!KeyHost.openDownloadInstaller(MainActivity.this)) {
                        toast("已把安装包放到「下载」目录，请用文件管理器安装");
                    }
                    h.postDelayed(this, 5000);
                    return;
                }
                if (rounds < 60) {
                    h.postDelayed(this, 5000);
                    return;
                }
                toast("请到文件管理器安装「下载」目录里的 keyhost.apk");
            }
        }, 500);
    }

    @Override
    protected void onResume() {
        super.onResume();
        firePendingConfirm();
        // 后台保活（关键前提）：未加入电池优化白名单时，StepOS 会「冻结」本应用后台进程并禁用
        // 唤醒锁（dumpsys 可见 reason=FROZEN），心跳/闹钟/传感器全部停摆 → 后台不推送。
        // 每次启动若仍未豁免，提示一次引导授权（ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
        // 直开本包开关，等同把应用加入 deviceidle 白名单）。
        if (android.os.Build.VERSION.SDK_INT >= 23 && !keepAlivePrompted) {
            try {
                android.os.PowerManager pm =
                        (android.os.PowerManager) getSystemService(POWER_SERVICE);
                boolean exempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
                if (!exempt) {
                    keepAlivePrompted = true;
                    keepAliveDialog();
                }
            } catch (Throwable ignored) {
            }
        }
        // 用户从安装器回来：组件已装好就立刻拉起一次，免去「再去打开组件」这一步
        if (keyhostWatch) {
            keyhostWatch = false;
            if (KeyHost.installed(this)) {
                if (!KeyHost.launch(this)) toast("请打开一次钥匙组件完成登记");
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // MainActivity 已在前台时，桥接意图走这里而不是 onResume
        firePendingConfirm();
    }

    /** 安装会话待用户确认：由前台页面代拉系统确认框（接收器直接拉会被后台限制拦掉）。 */
    private void firePendingConfirm() {
        if (InstallStatus.pendingConfirm == null) return;
        Intent confirm = InstallStatus.pendingConfirm;
        InstallStatus.pendingConfirm = null;
        try {
            startActivity(confirm);
        } catch (Throwable t) {
            BackScreen.log(this, "confirm start fail: " + t);
        }
    }


    /** 后台保活：电池优化白名单 + 精确闹钟授权，两项做完息屏也能按分钟刷新。 */
    private void keepAliveDialog() {
        boolean exempt = false, exact = true;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            exempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable ignored) {
        }
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                android.app.AlarmManager am = getSystemService(android.app.AlarmManager.class);
                exact = am != null && am.canScheduleExactAlarms();
            }
        } catch (Throwable ignored) {
        }
        if (exempt && exact) return;   // 两项都已授权，无需提示
        StringBuilder sb = new StringBuilder();
        sb.append(Str.t("本机系统会把后台应用「冻结」，冻结后推送完全停摆。已检测到："));
        sb.append("\n").append(exempt ? Str.t("· 电池优化白名单：已授权 ✓")
                : Str.t("· 电池优化白名单：未授权 ✗（必须授权，否则后台会被冻结）"));
        sb.append("\n").append(exact ? Str.t("· 精确闹钟：已授权 ✓")
                : Str.t("· 精确闹钟：未授权 ✗（建议授权，整分更准）"));
        sb.append("\n\n").append(Str.t("点「去授权」逐项开启；电池优化选择「不限制 / 允许后台运行」。"));
        new AlertDialog.Builder(this)
                .setTitle(Str.t("后台保活（必读）"))
                .setMessage(sb.toString())
                .setPositiveButton(Str.t("去授权"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (!exemptNow()) requestBatteryExempt();
                        requestExactAlarm();
                    }
                })
                .setNegativeButton(Str.t("稍后"), null)
                .show();
    }

    /** 当前是否已在电池优化白名单。 */
    private boolean exemptNow() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private void requestBatteryExempt() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                toast("已在电池优化白名单");
            } else {
                Intent i = new Intent(
                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(android.net.Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        } catch (Throwable t) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {
            }
        }
    }

    private void requestExactAlarm() {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                if (getSystemService(android.app.AlarmManager.class) != null
                        && !getSystemService(android.app.AlarmManager.class).canScheduleExactAlarms()) {
                    startActivity(new Intent(
                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:" + getPackageName())));
                }
            }
        } catch (Throwable ignored) {
        }
    }


    /** 推送节奏：事件驱动（省电）/ 每分钟常驻。 */
    private void pushModeDialog() {
        final String[] items = {
                Str.t("只在背屏点亮时补推一帧（省电，默认）"),
                Str.t("每分钟常驻刷新（耗电，背屏常亮时更准）")
        };
        int cur = "minute".equals(prefs.pushMode) ? 1 : 0;
        new AlertDialog.Builder(this)
                .setTitle(Str.t("推送节奏"))
                .setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.pushMode = w == 1 ? "minute" : "event";
                        prefs.save();
                        FrameService.stop(MainActivity.this);
                        if (prefs.autoRefresh) FrameService.start(MainActivity.this);
                        toast(w == 1 ? "已改为每分钟刷新" : "已改为点亮时推送");
                        d.dismiss();
                    }
                })
                .show();
    }

    private void mcpDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(tv("通道地址", Theme.CAPTION, Theme.TEXT_DIM));
        final EditText ep = input(McpClient.DEF_ENDPOINT);
        ep.setText(prefs.mcpEndpoint);
        box.addView(ep);
        box.addView(tv("API Key（系统签发给「背屏工坊」作品包的授权串，已预置）", Theme.CAPTION, Theme.TEXT_DIM));
        final EditText key = input("粘贴 key");
        key.setText(prefs.mcpKey);
        key.setSingleLine(true);
        box.addView(key);
        box.addView(body("这把 key 与「背屏工坊」作品包的安装状态绑定：包在，key 就有效（与哪个进程调用无关）；包被卸载，key 立即吊销。所以推屏需要该作品包留在设备上，但不需要打开它。"));
        new AlertDialog.Builder(this)
                .setTitle(Str.t("能力通道"))
                .setView(box)
                .setPositiveButton(Str.t("连一下"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.mcpEndpoint = ep.getText().toString().trim();
                        prefs.mcpKey = key.getText().toString().trim();
                        prefs.save();
                        testChannel();
                    }
                })
                .setNegativeButton(Str.t("保存"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.mcpEndpoint = ep.getText().toString().trim();
                        prefs.mcpKey = key.getText().toString().trim();
                        prefs.save();
                        toast("已保存");
                    }
                })
                .show();
    }

    private void testChannel() {
        new Thread(new Runnable() {
            public void run() {
                final McpClient cli = BackScreen.client(MainActivity.this);
                final McpClient.Result init = cli.initialize();
                final McpClient.Result tools = init.ok ? cli.listTools() : null;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!init.ok) {
                            alert(Str.t("通道没通"), init.text
                                    + Str.t("\n\n常见原因：\n1. 预置 key 与当前作品包不匹配；\n2. 「背屏工坊」作品包已被卸载，key 随之吊销（重装该包即可恢复）；\n3. 端点端口不是 8765。"));
                            return;
                        }
                        String n = Str.t("未知");
                        if (tools != null && tools.ok) {
                            try {
                                JSONObject o = new JSONObject(tools.text);
                                JSONObject res = o.optJSONObject("result");
                                n = res == null ? "0" : String.valueOf(res.optJSONArray("tools").length());
                            } catch (Throwable ignored) {
                            }
                        }
                        updateStatusPill();
                        alert(Str.t("通道已连通"), Str.t("可用能力 ") + n + Str.t(" 个。现在「发送到背屏」会直接推帧。"));
                    }
                });
            }
        }).start();
    }

    private void showBackScreenState() {
        new Thread(new Runnable() {
            public void run() {
                final McpClient.Result r = BackScreen.client(MainActivity.this).displayInfo();
                runOnUiThread(new Runnable() {
                    public void run() {
                        alert(Str.t("背屏状态"), r.ok ? r.text : Str.t("读取不到：") + r.text);
                    }
                });
            }
        }).start();
    }

    private void exportBackup() {
        String data = lib.exportAll();
        BackScreen.copy(this, data);
        String path = writeTextFile("dotmatrix-backup.txt", data);
        toast(path.isEmpty() ? Str.t("备份已复制到剪贴板") : Str.t("已导出到 ") + path);
    }

    private void importBackup() {
        final EditText et = input("粘贴备份文本，或输入 CLEAR 清空");
        et.setSingleLine(false);
        et.setMinLines(5);
        new AlertDialog.Builder(this)
                .setTitle(Str.t("导入备份"))
                .setView(et)
                .setPositiveButton(Str.t("导入"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String text = et.getText().toString();
                        if (text.trim().equalsIgnoreCase("CLEAR")) {
                            clearAllData();
                            return;
                        }
                        int n = lib.importAll(text);
                        toast(n > 0 ? (Str.t("已导入 ") + n + Str.t(" 条素材")) : Str.t("没有识别到可导入的素材"));
                        show("presets");
                    }
                })
                .setNegativeButton(Str.t("取消"), null)
                .show();
    }

    private void clearAll() {
        new AlertDialog.Builder(this)
                .setTitle(Str.t("清空所有数据"))
                .setMessage(Str.t("素材、设置与提醒记录都会清空，且不可恢复。"))
                .setPositiveButton(Str.t("清空"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        clearAllData();
                    }
                })
                .setNegativeButton(Str.t("取消"), null)
                .show();
    }

    private void clearAllData() {
        lib.clearAll();
        NotificationWatcher.clear();
        prefs = new Prefs(this);
        prefs.guideDismissed = false;
        prefs.save();
        toast("已清空");
        show("clock");
    }

    private void help() {
        alert("使用说明",
                Str.t("1. 六个页签分别做时钟电量、素材、图案、文字、手绘、提醒。") + "\n"
                        + Str.t("2. 版式四选一：时间+电量 / 只显示时间 / 电量单显 / 时间+天气。") + "\n"
                        + Str.t("3. 自动推送按整分钟对齐；背屏熄灭时先点亮再推。") + "\n"
                        + Str.t("4. 素材库支持保存、导入帧码、导出全部。") + "\n"
                        + Str.t("5. 不联网，数据只存本机。"));
    }

    // ---------------- 动作 ----------------

    private void pushNow() {
        String mode = prefs.contentMode;
        if (!"clock".equals(mode)) {
            toast("anim".equals(mode) ? Str.t("自转动效播放中：背屏内容由动效引擎接管") : Str.t("系统动画模式下不推送自定义帧"));
            return;
        }
        if ("clock".equals(tab)) refreshClockFrame();
        BackScreen.log(this, "manual push time=" + Clock.hhmm() + " batt=" + Clock.battery(this));
        final int[] snapshot = new int[M.N];
        System.arraycopy(frame, 0, snapshot, 0, Math.min(frame.length, M.N));
        toast("正在推送…");
        // 网络请求必须在工作线程：主线程直接发请求会被系统拦成 NetworkOnMainThreadException
        new Thread(new Runnable() {
            public void run() {
                final BackScreen.R r = BackScreen.push(MainActivity.this, snapshot);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (r.ok) {
                            toast("已发送到背屏");
                        } else {
                            alert("这一帧没能直接上屏", r.msg);
                        }
                        updateStatusPill();
                    }
                });
            }
        }).start();
    }

    private void updateStatusPill() {
        if (statusPill == null) return;
        String text;
        int color;
        // 以「最近真实推帧成功」为准（BackScreen.lastOkAt），而不是只看服务在不在跑：
        // 服务在跑但一帧都没推出去时不应该显示「推送中」，也不该用「未连接」吓人（v9.63）。
        long okAt = BackScreen.lastOkAt;
        boolean recentOk = okAt > 0 && System.currentTimeMillis() - okAt < 180000L;
        if (recentOk && FrameService.failStreak == 0) {
            text = "● " + Str.t("推送中");
            color = Theme.PRIMARY;
        } else if (FrameService.failStreak > 0) {
            text = "● " + Str.t("等待通道");
            color = Theme.WARNING;
        } else {
            text = "● " + Str.t("待推送");
            color = Theme.TEXT_DIM;
        }
        statusPill.setText(text);
        statusPill.setTextColor(color);
    }

    // ---------------- 小工具 ----------------

    private int dp(float v) {
        return Theme.dp(this, v);
    }

    private TextView tv(String text, float sizePx, int color) {
        // 见 Theme：尺寸均按 CSS px 换算，避免系统字体缩放带来的整体位移
        TextView t = new TextView(this);
        t.setText(Str.t(text));
        // 用 px 而非 sp：模板是按 CSS px 排版的，跟随系统字体缩放会整体跑版
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(sizePx));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView body(String text) {
        TextView t = tv(text, Theme.BODY, Theme.TEXT_DIM);
        t.setLineSpacing(dp(8), 1f);
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private EditText input(String hint) {
        EditText e = new EditText(this);
        e.setHint(Str.t(hint));
        e.setTextColor(Theme.TEXT);
        e.setHintTextColor(Theme.TEXT_DIM);
        e.setTextSize(Theme.BODY);
        e.setBackground(Theme.input(this));
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        e.setMinHeight(dp(40));
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp(Theme.BODY));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        // 底部留出浮动按钮的高度，避免最后一张卡片被遮挡（v9.76）
        c.setPadding(dp(16), dp(6), dp(16), dp(74));
        return c;
    }

    private ScrollView scroller() {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setClipToPadding(false);
        return s;
    }

    private LinearLayout card(String title, String meta) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Theme.card(this));
        c.setPadding(dp(11), dp(11), dp(11), dp(11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        c.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        // v9.76：卡片标题由「全大写 + 等宽字 + 0.14 字间距」改为常规中文字重 + 加粗。
        // 旧样式偏「终端风」，中英混排时刻度过大、层级反而不清；现在标题 13sp 加粗压住正文，
        // 右侧 meta 仍是 12sp 弱色，层次更明确。
        TextView t = tv(title, 13f, Theme.TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (meta != null && !meta.isEmpty()) {
            TextView m = tv(meta, Theme.CAPTION, Theme.TEXT_DIM);
            head.addView(m);
        }
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dp(6);
        c.addView(head, hlp);
        return c;
    }

    private View slider(final String label, int value, final int min, final int max,
                        final String suffix, final OnSlide cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, dp(2));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(tv(label, Theme.BODY, Theme.TEXT), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView val = tv(value + suffix, Theme.CAPTION, Theme.TEXT_DIM);
        val.setTypeface(Typeface.MONOSPACE);
        top.addView(val);
        box.addView(top);

        final SliderView sv = new SliderView(this);
        sv.setRange(min, max);
        sv.setValue(value);
        sv.setOnChange(new SliderView.OnChange() {
            public void onChange(int v, boolean fromUser) {
                val.setText(v + suffix);
                if (fromUser) cb.onSlide(v);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32));
        lp.topMargin = dp(2);
        box.addView(sv, lp);
        return box;
    }

    private View toggle(String title, boolean checked, final OnToggle cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.addView(tv(title, Theme.BODY, Theme.TEXT), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ToggleView tv2 = new ToggleView(this);
        tv2.setChecked(checked);
        tv2.setOnToggle(new ToggleView.OnToggle() {
            public void onToggle(boolean on) {
                cb.onToggle(on);
            }
        });
        row.addView(tv2, new LinearLayout.LayoutParams(dp(40), dp(22)));
        return row;
    }

    private View chips(String[] labels, int selected, final OnPick cb) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(2), 0, dp(2));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean active = i == selected;
            TextView t = tv(labels[i], Theme.CAPTION, active ? Theme.PRIMARY : Theme.TEXT_DIM);
            t.setPadding(dp(10), dp(7), dp(10), dp(7));
            t.setBackground(Theme.chip(this, active));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    cb.onPick(idx);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            row.addView(t, lp);
        }
        hs.addView(row);
        return hs;
    }

    private Button actionBtn(String text, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(Str.t(text));
        b.setAllCaps(false);
        b.setTextSize(Theme.BODY);
        b.setTextColor(primary ? Theme.PRIMARY_FG : Theme.TEXT);
        b.setBackground(Theme.box(this, primary));
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    /** 卡片内整行按钮：高度 40，左右撑满父容器 */
    private void addFullButton(LinearLayout parent, String text, boolean primary,
                               View.OnClickListener l) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        lp.topMargin = dp(8);
        parent.addView(actionBtn(text, primary, l), lp);
    }

    /** 卡片内并排按钮：各占一半，高度 40 */
    private void addHalfButtons(LinearLayout parent, String left, String right,
                                boolean leftPrimary, View.OnClickListener l1,
                                View.OnClickListener l2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        rlp.topMargin = dp(8);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(40), 1f);
        l.rightMargin = dp(8);
        row.addView(actionBtn(left, leftPrimary, l1), l);
        row.addView(actionBtn(right, false, l2), new LinearLayout.LayoutParams(0, dp(40), 1f));
        parent.addView(row, rlp);
    }

    private LinearLayout.LayoutParams bottomWeight(float w, int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), w);
        lp.rightMargin = rightMargin;
        return lp;
    }

    /** 素材格：宽度按权重均分，高度随内容，不能被压扁 */
    private LinearLayout.LayoutParams cellWeight(float w, int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private LinearLayout.LayoutParams weight(float w, int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), w);
        lp.rightMargin = rightMargin;
        return lp;
    }

    /** 居中画布：外层水平居中，内部按 17:23 比例 */
    private View centeredCanvas(int[] f, int heightPx) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        DotView dv = new DotView(this);
        dv.setFrame(f);
        int w = Math.round(heightPx * M.W / (float) M.H);
        row.addView(dv, new LinearLayout.LayoutParams(w, heightPx));
        return row;
    }

    private void toast(String s) {
        s = Str.t(s);
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void alert(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(Str.t(title)).setMessage(Str.t(msg))
                .setPositiveButton(Str.t("知道了"), null).show();
    }

    private boolean notificationAccess(Context c) {
        try {
            String flat = Settings.Secure.getString(c.getContentResolver(),
                    "enabled_notification_listeners");
            if (flat == null) return false;
            return flat.contains(c.getPackageName() + "/" + NotificationWatcher.class.getName());
        } catch (Throwable t) {
            return false;
        }
    }

    private String writeTextFile(String name, String content) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Uri col = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                try {
                    getContentResolver().delete(col,
                            android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                            new String[]{name});
                } catch (Throwable ignored) {
                }
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(col, v);
                if (uri != null) {
                    java.io.OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os != null) {
                        os.write(content.getBytes("UTF-8"));
                        os.close();
                        return "Download/" + name;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private android.graphics.Bitmap decode(Uri uri, int max) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            java.io.InputStream is = getContentResolver().openInputStream(uri);
            android.graphics.BitmapFactory.decodeStream(is, null, o);
            if (is != null) is.close();
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > max) sample *= 2;
            android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
            o2.inSampleSize = sample;
            java.io.InputStream is2 = getContentResolver().openInputStream(uri);
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(is2, null, o2);
            if (is2 != null) is2.close();
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 41 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            loadCalendar();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_IMAGE && res == RESULT_OK && data != null && data.getData() != null) {
            imageUri = data.getData();
            android.graphics.Bitmap b = decode(imageUri, 512);
            if (thumb != null && b != null) thumb.setImageBitmap(b);
            reRenderPattern();
            toast("已转成点阵");
        }
        if (req == REQ_GIF && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                // 持久化读权限：重启后动效引擎仍能重新解码
                getContentResolver().takePersistableUriPermission(data.getData(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            prefs.gifUri = data.getData().toString();
            prefs.animName = "gif";
            prefs.save();
            FrameService.applyContent(this);
            toast("GIF 已选定，解码中");
            show("anim");
        }
    }

    interface OnSlide {
        void onSlide(int v);
    }

    interface OnToggle {
        void onToggle(boolean on);
    }

    interface OnPick {
        void onPick(int i);
    }
}
