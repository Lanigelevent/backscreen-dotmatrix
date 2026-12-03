package com.amoo.backscreen;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.SensorEventListener;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.Arrays;
import java.util.List;

/**
 * 常驻刷新服务：对齐整分推帧。
 *
 * 这是原生应用相对 WebView 版本的核心差别 —— 进程里有真正的前台服务，
 * 计时不会因为界面不可见而被冻结。
 */
public class FrameService extends Service {

    public static final String CH_ID = "frame";
    /** 应用内广播：请立刻补推一帧（通知到达等时机）。 */
    public static final String ACTION_PUSH_NOW = "com.amoo.backscreen.PUSH_NOW";
    /** 应用内指令：内容模式变更（时钟/动效/系统动画），重新接管背屏内容。 */
    public static final String ACTION_APPLY = "com.amoo.backscreen.APPLY_CONTENT";
    /** 整分钟节拍：setAlarmClock 直接投递到本常驻前台服务，同进程内 doPush，绕开后台启动 FGS 限制。 */
    public static final String ACTION_TICK = "com.amoo.backscreen.TICK";
    public static final int NID = 1001;

    /** 自转动效帧间隔（毫秒）：约 1.4 帧/秒，处于平台 120 次/分 限流之内。 */
    private static final long ANIM_INTERVAL = 700L;

    public static volatile boolean running = false;
    public static volatile String lastResult = "未开始";
    public static volatile long lastPushAt = 0;
    /** 推帧合流门：非强制帧 5 秒内只发起一次（v9.60）。
     *  心跳 / 整分广播 / catch-up / 亮屏追帧 各在独立线程里读 lastClockFrame，
     *  「clock unchanged」去重存在竞态，实测同一分钟打出 3 帧，白烧 120/min 限流配额。 */
    private static final Object pushGate = new Object();
    private static volatile long lastPushStartAt = 0L;
    public static volatile int failStreak = 0;
    /** 最近一帧动效画面快照：动效页签的实时预览用 */
    public static volatile int[] lastAnimFrame = null;
    /** 最近一次成功读到的电量：读失败时复用它，不再伪造 50% */
    private static volatile int lastLevel = -1;

    // ---- 体感俄罗斯方块 ----
    public static volatile boolean gameMode = false;
    public static volatile TetrisGame game = null;
    public static volatile int gameScore = 0;
    public static volatile int gameLines = 0;
    private SensorEventListener gameSensor = null;
    private SensorEventListener gameGyro = null;
    /** 体感输入融合（加速度计 + 陀螺仪，EMA 平滑）。纯 Java，逻辑见 GameInput，可 PC 单测。 */
    private final GameInput gameInput = new GameInput();
    /** 体感游戏期间的 CPU 唤醒锁：前台灭屏后保持 CPU 运行，使游戏节拍继续、背屏持续显示，
     *  从而「不必保持亮屏也能玩」。退出游戏/服务销毁时释放。 */
    private android.os.PowerManager.WakeLock gameWl = null;

    /** 后台心跳保活：常驻 PARTIAL_WAKE_LOCK + 每 60s 调用一次 doPush()，
     *  使「每分钟推送时间/电量」完全在常驻前台服务进程内驱动，
     *  不再依赖被 OEM 待机管制(standby bucket)推迟的 AlarmManager(setAlarmClock)。
     *  这是 v9.45 修复「后台无法保活 / 后台推送停摆」的核心：实测服务可常驻 6.5h+，
     *  既然服务一直活着，就由自身心跳保证每分钟刷新，从根本上绕开待机桶对闹钟的无限推迟
     *  （本机 dumpsys 显示 REORDER_ALARMS_FOR_STANDBY 已触发 8000+ 次、应用不在 deviceidle 白名单）。 */
    private android.os.PowerManager.WakeLock keepWl = null;
    private boolean heartbeatOn = false;
    /** v9.70：事件模式专用「只保 CPU 可执行」的唤醒锁。
     *  本机加速度计是 non-wakeUp（dumpsys: "bmi26x Accelerometer Non-wakeup"），
     *  CPU 深睡时事件只能躺在硬件 FIFO 里不投递 —— 实测 22:28 那次翻面成功（lag=112ms），
     *  之后 22:30 的翻面**一条日志都没有**，就是 CPU 已 suspend。
     *  与「每分钟常驻」的区别：**不推帧、不点亮背屏、不排闹钟**，只阻止 suspend。 */
    private android.os.PowerManager.WakeLock awakeWl = null;
    private boolean awakeOn = false;
    /** 亮屏追帧循环是否在跑。事件模式下不启动（实测 100% 无效且每 45s 白唤醒一次，v9.67）。 */
    private boolean catchUpOn = false;
    private final Runnable heartbeatRunnable = new Runnable() {
        public void run() {
            if (!heartbeatOn) return;
            try {
                if (pushActive()) doPush();
            } catch (Throwable t) {
                BackScreen.log(FrameService.this, "heartbeat tick err: " + t);
            }
            if (heartbeatOn) handler.postDelayed(heartbeatRunnable, 60000L);
        }
    };

    private void startHeartbeat() {
        if (heartbeatOn) return;
        if (!pushActive()) return;
        heartbeatOn = true;
        try {
            android.os.PowerManager pm =
                    (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && keepWl == null) {
                keepWl = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "dotmatrix:keep");
            }
            if (keepWl != null && !keepWl.isHeld()) keepWl.acquire();
        } catch (Throwable t) {
            BackScreen.log(this, "heartbeat wl err: " + t);
        }
        BackScreen.log(this, "heartbeat start");
        handler.post(heartbeatRunnable);   // 立即推一帧，之后每 60s 一次
    }

    private void stopHeartbeat() {
        heartbeatOn = false;
        handler.removeCallbacks(heartbeatRunnable);
        try {
            if (keepWl != null && keepWl.isHeld()) keepWl.release();
        } catch (Throwable ignored) {
        }
        keepWl = null;
        BackScreen.log(this, "heartbeat stop");
    }

    /** 事件模式：只持一把 PARTIAL_WAKE_LOCK，让 CPU 不进入 suspend，从而保证
     *  加速度计事件能被投递（本机加速度计是 non-wakeUp）。不推帧、不点屏、不排闹钟，
     *  因此耗电明显低于「每分钟常驻」模式（那档要每分钟组帧+推帧+点亮背屏）。 */
    private void startKeepAwake() {
        if (awakeOn) return;
        awakeOn = true;
        try {
            android.os.PowerManager pm =
                    (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && awakeWl == null) {
                awakeWl = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,
                        "dotmatrix:awake");
                awakeWl.setReferenceCounted(false);
            }
            if (awakeWl != null && !awakeWl.isHeld()) awakeWl.acquire();
            BackScreen.log(this, "awake lock on (flip detection)");
        } catch (Throwable t) {
            BackScreen.log(this, "awake lock err: " + t);
        }
    }

    private void stopKeepAwake() {
        if (!awakeOn) return;
        awakeOn = false;
        try {
            if (awakeWl != null && awakeWl.isHeld()) awakeWl.release();
        } catch (Throwable ignored) {
        }
        awakeWl = null;
        BackScreen.log(this, "awake lock off");
    }

    /** v9.71：事件模式的「每分钟维护」。
     *  作用一（功能）：后台每分钟把当前时间与电量记进缓存，翻面时取到的就是最新值。
     *  作用二（诊断）：翻面日志会带上 cache=HH:mm —— 若它比当前时间旧，说明这一分钟里
     *  进程被 StepOSFreeze 真挂起过（本机加速度计 non-wakeUp，冻结即丢事件）。
     *  注意：与「每分钟常驻」不同，这里**不推帧、不点亮背屏、不排闹钟**，只更新两个变量。 */
    private boolean minuteTickOn = false;
    private volatile String cachedHm = null;
    private volatile int cachedLevel = -1;
    private volatile long cachedAt = 0L;

    private final Runnable minuteTickRunnable = new Runnable() {
        public void run() {
            if (!minuteTickOn) return;
            try {
                cachedHm = Clock.hhmm();
                cachedLevel = Clock.battery(FrameService.this);
                cachedAt = System.currentTimeMillis();
            } catch (Throwable ignored) {
            }
            if (minuteTickOn) {
                // 对齐到下一个整分边界，避免逐分钟漂移
                long now = System.currentTimeMillis();
                long delay = 60000L - (now % 60000L);
                handler.postDelayed(this, delay <= 0L ? 60000L : delay);
            }
        }
    };

    private void startMinuteTick() {
        if (minuteTickOn) return;
        minuteTickOn = true;
        handler.post(minuteTickRunnable);
        BackScreen.log(this, "minute tick on (cached time/battery)");
    }

    private void stopMinuteTick() {
        if (!minuteTickOn) return;
        minuteTickOn = false;
        handler.removeCallbacks(minuteTickRunnable);
        BackScreen.log(this, "minute tick off");
    }

    /** v9.72：背面朝上期间每分钟刷新一帧。
     *  问题：翻面只推一次，而背屏在 always 模式下持续点亮 —— 用户盯着看 4 分钟，
     *  显示的还是翻面那一刻的时间（实测 22:40 推、22:44 屏上仍是 22:40）。
     *  这里只在「背面朝上」期间按整分刷新，翻回正面立刻停止，耗电只发生在用户真正看的时候。 */
    private boolean backUpTickOn = false;

    private final Runnable backUpTickRunnable = new Runnable() {
        public void run() {
            if (!backUpTickOn) return;
            if (faceState != FACE_BACK_UP) {      // 已翻回正面：自动收手
                backUpTickOn = false;
                return;
            }
            try {
                doPush(true);                     // force：绕过 5 秒合流门
            } catch (Throwable t) {
                BackScreen.log(FrameService.this, "backup tick err: " + t);
            }
            if (backUpTickOn) {
                long now = System.currentTimeMillis();
                long delay = 60000L - (now % 60000L);
                handler.postDelayed(this, delay <= 0L ? 60000L : delay);
            }
        }
    };

    private void startBackUpTick() {
        if (backUpTickOn) return;
        backUpTickOn = true;
        long now = System.currentTimeMillis();
        long delay = 60000L - (now % 60000L);
        handler.postDelayed(backUpTickRunnable, delay <= 0L ? 60000L : delay);
        BackScreen.log(this, "backup tick on (minute refresh while back-up)");
    }

    private void stopBackUpTick() {
        if (!backUpTickOn) return;
        backUpTickOn = false;
        handler.removeCallbacks(backUpTickRunnable);
        BackScreen.log(this, "backup tick off");
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean scrOn = true;
    private boolean animActive = false;
    private int animTick = 0;
    private Anim.Gen animGen = null;
    private String animCurName = "";
    private long animIv = 700L;
    private List<int[]> seqFrames = null;
    private List<Long> seqDur = null;
    private int seqIdx = 0;
    private android.hardware.SensorManager sm;
    private android.hardware.Sensor sigMotion;
    private android.hardware.Sensor accel;
    private long lastMotionAt = 0;
    /** 上一成功推送的时钟帧：内容相同且上次成功则跳过，省去冗余推帧（降限流压力 + 省电）。 */
    private int[] lastClockFrame = null;
    private boolean lastClockOk = false;

    // 运动触发双条件（v9.42）：「大加速度」且「陀螺仪角度变化」须在同一配对窗口内同时发生，
    // 才真正推送 —— 从根上消除「路上颠簸（纯线性加速度、设备姿态不变）频繁误触发」。
    private static final float BIG_ACCEL_THRESH = 14.0f;   // 总加速度幅值阈值(m/s²)：真正的大冲击/翻转，而非细碎颠簸
    private static final float GYRO_TURN_DEG = 18.0f;      // 陀螺仪积分累积角度阈值(°)：姿态确实变了才算
    private static final float GYRO_TAU = 0.8f;            // 角度累积衰减时间常数(s)：随机抖动被压制、真实转动快速累积
    private static final long MOTION_WINDOW_MS = 900L;     // 双条件配对窗口：加速度与角度变化须几乎同时发生
    private long lastBigAccelAt = 0;
    private long lastGyroTurnAt = 0;
    private float gyroAngleAccum = 0f;
    private long lastGyroSampleMs = 0;
    private android.hardware.Sensor gyroSensor = null;
    private android.hardware.SensorEventListener gyroTurnListener = null;

    /**
     * 运动触发：背屏是靠设备姿态/运动亮起来的，所以运动传感器是最贴近的信号源。
     * 优先用「显著运动」触发传感器（零功耗，触发一次才唤醒），退化到加速度计。
     * 但无论是显著运动还是加速度计，都只是「大加速度候选」，必须再配合陀螺仪角度变化
     * （tryFireMotion 双条件）才真正推送，避免路上颠簸误触发。
     */
    private final android.hardware.TriggerEventListener trigger =
            new android.hardware.TriggerEventListener() {
                public void onTrigger(android.hardware.TriggerEvent e) {
                    armMotion();          // 触发传感器是一次性的，先重新武装
                    lastBigAccelAt = System.currentTimeMillis();
                    // v9.63：显著运动 = 手机被拿起/翻转。先做一次「一次性朝向采样」再决定是否推帧：
                    // 只有背面朝上（或朝向未知）才推，正面朝上不推——避免放桌上被碰一下也推。
                    // 这次采样替代了原先常驻的加速度计+陀螺仪监听，是本次省电的主要来源。
                    readFaceOnce();
                }
            };

    private final android.hardware.SensorEventListener accelListener =
            new android.hardware.SensorEventListener() {
                public void onSensorChanged(android.hardware.SensorEvent e) {
                    if (e == null || e.values == null) return;
                    float x = e.values[0], y = e.values[1], z = e.values[2];
                    double mag = Math.sqrt(x * x + y * y + z * z);
                    // 仅记录「大加速度」候选（真正的大冲击/翻转，而非细碎颠簸），不直接触发；
                    // 是否推送由 tryFireMotion() 结合陀螺仪角度变化双条件决定
                    if (mag > BIG_ACCEL_THRESH) {
                        lastBigAccelAt = System.currentTimeMillis();
                        tryFireMotion("accel");
                    }
                }

                public void onAccuracyChanged(android.hardware.Sensor s, int a) {
                }
            };

    // ---- 朝向感知（仅用于判断背屏是否可见/是否接管常亮；本应用不再向主屏推送） ----
    private static final int FACE_UNKNOWN = 0;
    private static final int FACE_FRONT_UP = 1;   // 正面朝上 → 背屏朝下不可见，不推、交还系统
    private static final int FACE_BACK_UP = 2;    // 背面朝上 → 背屏可见，接管并推送
    private int faceState = FACE_UNKNOWN;
    /** 最近一次加速度事件的「发生→送达」延迟（ms）。用于量化灭屏下的传感器 batching（v9.69）。 */
    private volatile long lastSensorLagMs = -1L;
    /** 背屏是否由本应用 wake_up 点亮过：只有自己点亮过，翻回正面才需要配对 sleep。
     *  避免启动阶段 UNKNOWN->FRONT_UP 把系统智能显示中的背屏强行熄灭（v9.55）。 */
    private volatile boolean weWokeScreen = false;
    private float lastAz = 0f;
    private android.hardware.Sensor orientAccel = null;
    private android.hardware.Sensor orientGyro = null;
    /** 唤醒型距离感应器：灭屏下唯一能把 AP 叫醒的运动类传感器（v9.69） */
    private android.hardware.Sensor proxSensor = null;
    private android.hardware.SensorEventListener proxListener = null;
    private volatile long lastProxAt = 0L;
    private android.hardware.SensorEventListener orientListener = null;
    private android.hardware.SensorEventListener flipListener = null;

    private Prefs prefs;
    private BroadcastReceiver screenOn;

    public static void start(Context c) {
        Intent i = new Intent(c, FrameService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, FrameService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Str.init(getApplicationContext());
        Crash.install(getApplicationContext());
        try {
            initService();
        } catch (Throwable t) {
            BackScreen.log(this, "service init fail: " + t);
        }
    }

    /** 1x1 全透明悬浮窗：与 `settings put global cached_apps_freezer disabled` 配合，
     *  使 StepOSFreeze 在退后台后仍保留可见窗口 flag。实测（2026-11-04）：
     *  浮窗+freezer enabled → 冻结；浮窗+freezer disabled → 每分钟推帧；
     *  无浮窗+freezer disabled → 冻结。**两个条件缺一不可**（v9.58）。
     *  窗口不接收触摸、不获焦点、alpha=0，不显示内容、不点亮主屏。 */
    private android.view.View keepAliveView = null;

    private void ensureKeepAliveOverlay() {
        if (keepAliveView != null) return;
        try {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                BackScreen.log(this, "overlay not granted, background refresh will be frozen");
                return;
            }
            android.view.WindowManager wm =
                    (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            if (wm == null) return;
            android.view.WindowManager.LayoutParams lp =
                    new android.view.WindowManager.LayoutParams(
                            1, 1,
                            android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                    | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                            android.graphics.PixelFormat.TRANSPARENT);
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
            lp.x = 0;
            lp.y = 0;
            // 关键：alpha 必须**非零**。alpha=0 时 WindowManager 认为该窗口不可见，
            // StepOSFreeze 只记到 FLAG_HAS_FLOAT_WIN_APP（不阻止冻结），于是进程每秒被冻/解冻抖动
            // （实测 100s 内 98~101 次 am_freeze），传感器回调全部丢失，翻面推不出来。
            // 1/255 ≈ 0.4% 不透明度、1×1 像素，肉眼不可见，但能让窗口算作「可见」（v9.65）。
            lp.alpha = 1f / 255f;
            keepAliveView = new android.view.View(this);
            wm.addView(keepAliveView, lp);
            BackScreen.log(this, "keepalive overlay added");
        } catch (Throwable t) {
            BackScreen.log(this, "overlay add failed: " + t);
        }
    }

    /** 移除保活浮窗（v9.63）：默认「翻面即推」模式不需要它，
     *  只有「每分钟常驻」要靠它持续持有 FLAG_IS_VISIBLE 才免于被 StepOS 冻结。 */
    private void removeKeepAliveOverlay() {
        if (keepAliveView == null) return;
        try {
            android.view.WindowManager wm =
                    (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            if (wm != null) wm.removeViewImmediate(keepAliveView);
            BackScreen.log(this, "keepalive overlay removed");
        } catch (Throwable ignored) {
        }
        keepAliveView = null;
    }

    private void initService() {
        prefs = new Prefs(this);
        createChannel();
        startForeground(NID, buildNotification(Str.t("背屏刷新已启动")));
        // 保活浮窗只在「每分钟常驻」挂（见 applySettings 注释：事件模式下它只制造冻结抖动）
        if (!lowPowerEvents()) ensureKeepAliveOverlay();
        running = true;
        BackScreen.log(this, "service start mode=" + new Prefs(this).pushMode);

        screenOn = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                String action = i == null ? null : i.getAction();
                // TIME_TICK 每分钟一条，单独记录，避免与普通事件日志混淆刷屏
                if (Intent.ACTION_TIME_TICK.equals(action)) {
                    onMinuteTick();
                    return;
                }
                BackScreen.log(FrameService.this, "event " + (action == null ? "null" : action));
                if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    scrOn = true;
                    // 游戏模式下亮屏立即推一帧（防系统接管）
                    if (gameMode && game != null) {
                        final int[] gf = game.render();
                        new Thread(new Runnable() {
                            public void run() { BackScreen.push(FrameService.this, gf); }
                        }).start();
                    }
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    scrOn = false;
                }
                // 通知到达：带上事件信息时按「新提醒自动显示」设置改推提醒帧
                if (ACTION_PUSH_NOW.equals(action) && i.hasExtra("app")) {
                    String app = i.getStringExtra("app");
                    String title = i.getStringExtra("title");
                    if (new Prefs(FrameService.this).autoRemind
                            && app != null && !app.isEmpty()) {
                        pushRemind(app, title);
                        return;
                    }
                }
                if (Intent.ACTION_SCREEN_ON.equals(action)
                        || Intent.ACTION_SCREEN_OFF.equals(action)) {
                    // 熄屏前/亮屏时补武装触发器：一次性触发器若在冻结期间丢失就不会自动恢复（v9.66）
                    if (lowPowerEvents()) armMotion();
                    return;   // 屏幕开关交给追帧循环与动效暂停逻辑处理
                }
                onWakeEvent();
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(ACTION_PUSH_NOW);
        // 分钟广播：灭屏 / Doze 下唯一仍会投递的系统广播（dumpsys alarm: time_tick_allowed_while_idle=true）。
        // 每投递一次，StepOSFreeze 就给本进程加 FLAG_USING_BROADCAST 并 cancel_pending，
        // 从而开出约 6 秒解冻窗口 —— 灭屏后台刷新的唯一可行唤醒源（v9.60）。
        f.addAction(Intent.ACTION_TIME_TICK);
        // Android 13+ 起，注册非纯系统广播的接收器必须显式声明导出标记，
        // 否则抛 SecurityException 直接崩掉进程（9.0 的闪退就是这里）。
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenOn, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenOn, f);
            }
        } catch (Throwable t) {
            try {
                registerReceiver(screenOn, f);
            } catch (Throwable ignored) {
            }
        }

        startSensors();

        // 启动时按内容模式接管背屏，之后按用户选择的节奏走
        scheduleAlarm();
        // 亮屏追帧循环只在「每分钟常驻」有意义（该模式要求背屏持续走时）。
        // 事件模式下实测它 100% 是无效工作：亮屏时用户正面看手机，每次都被朝向闸门
        // skip（22:08/22:09/22:13/22:14/22:15 连续 5 次全部 skip）；灭屏时 scrOn=false 不触发。
        // 但每 45 秒仍会白白唤醒一次进程 —— 这是纯耗电，事件模式直接不启动（v9.67）。
        if (!lowPowerEvents()) startCatchUp();
        // 事件模式启动即持锁：否则 CPU 一进入 suspend，加速度计事件就不再投递（v9.70）
        if (pushActive() && lowPowerEvents()) startKeepAwake();
        if (pushActive() && lowPowerEvents()) startMinuteTick();
        initContent();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_TICK.equals(action)) {
            // 闹钟仅作为「服务被杀后的重新拉起」保险；每分钟刷新由常驻心跳(heartbeat)驱动。
            // v9.63：事件模式不跑心跳，也不重排整分闹钟（省电），到此为止即可。
            if (!lowPowerEvents() && !heartbeatOn) startHeartbeat();
            scheduleAlarm();
        } else if (ACTION_APPLY.equals(action)) {
            if (!gameMode) initContent();
        } else if ("com.amoo.backscreen.START_GAME".equals(action)) {
            enterGameMode();
        } else if ("com.amoo.backscreen.STOP_GAME".equals(action)) {
            exitGameMode();
        }
        return START_STICKY;
    }

    /** 按内容模式接管背屏：clock 推时钟帧 / anim 跑自转动效 / agent 让位给系统动画。 */
    private void initContent() {
        prefs = new Prefs(this);
        if (gameMode) return;   // 游戏模式下不改变内容
        String mode = prefs.contentMode;
        if ("agent".equals(mode)) {
            stopAnim();
            disarmMotion();
            new Thread(new Runnable() {
                public void run() {
                    BackScreen.clearFrame(FrameService.this);
                }
            }).start();
        } else if ("anim".equals(mode)) {
            startAnim(prefs.animName);
        } else {
            stopAnim();
            doPush();
        }
        // 按 autoWake 与内容模式接管/交还背屏所有权，并重排后台刷新闹钟
        applyBackScreenOwnership();
        applyMotionArming();
        scheduleAlarm();
        // 朝向监听：两种模式都需要（翻面检测靠它）；事件模式内部自动只挂 5Hz 加速度计
        if ("clock".equals(mode) && prefs.backPushEnabled) startOrientationSensing();
        else stopOrientationSensing();
        // 后台心跳保活：**只有每分钟常驻模式**才需要。
        // 旧实现只判 pushActive()，导致选了「翻面/点亮时推送」也照样每 60s 推帧
        // 并常驻 PARTIAL_WAKE_LOCK —— 这是后台耗电的主要来源之一（v9.63 修正）。
        if (pushActive() && !lowPowerEvents()) startHeartbeat();
        else stopHeartbeat();
        // 事件模式：持「只保 CPU 可执行」的唤醒锁，保证翻面时加速度计事件能被投递（v9.70）
        if (pushActive() && lowPowerEvents()) startKeepAwake();
        else stopKeepAwake();
        // 事件模式：每分钟维护「当前时间/电量」缓存，供翻面时取最新值并作健康探针（v9.71）
        if (pushActive() && lowPowerEvents()) startMinuteTick();
        else stopMinuteTick();
        // 保活浮窗只在「每分钟常驻」挂：实测事件模式下它只带来 FLAG_HAS_FLOAT_WIN_APP，
        // 挡不住冻结，反而让进程每秒被冻/解冻抖动（100s 内 98~101 次），纯耗电（v9.66 回退）。
        if (pushActive() && !lowPowerEvents()) ensureKeepAliveOverlay();
        else removeKeepAliveOverlay();
        // 亮屏追帧循环同样只在每分钟常驻模式跑（事件模式的翻面由加速度计驱动，
        // 不需要周期轮询；见 initService 处的实测说明，v9.67）
        if (pushActive() && !lowPowerEvents()) startCatchUp();
        else stopCatchUp();
    }

    // ---- 体感俄罗斯方块模式 ----

    public static void startGame(Context c) {
        gameMode = true;   // 同步设置：UI 立即反映状态
        try {
            Intent i = new Intent(c, FrameService.class);
            i.setAction("com.amoo.backscreen.START_GAME");
            c.startService(i);
        } catch (Throwable ignored) { }
    }

    public static void stopGame(Context c) {
        gameMode = false;
        try {
            Intent i = new Intent(c, FrameService.class);
            i.setAction("com.amoo.backscreen.STOP_GAME");
            c.startService(i);
        } catch (Throwable ignored) { }
    }

    void enterGameMode() {
        if (gameMode && game != null) return;   // 已在游戏中，不重复启动
        stopAnim();
        disarmMotion();
        if (sm != null && accel != null) sm.unregisterListener(accelListener);
        game = new TetrisGame();
        game.bestScore = prefs.bestScore;   // 载入历史最高分，供结算页与刷新判定使用
        gameInput.reset();   // 新一局：复位平滑状态与连发门控，避免上局残值影响开局
        gameMode = true;
        gameScore = 0; gameLines = 0;
        BackScreen.log(this, "game mode START");

        // 背屏常亮 + 屏蔽系统 agent 动画
        new Thread(new Runnable() {
            public void run() {
                try {
                    McpClient cli = BackScreen.client(FrameService.this);
                    cli.callTool("set_back_screen_display_mode",
                            new org.json.JSONObject().put("mode", "always"));
                    // 屏蔽系统 agent/time 显示（防接管）
                    cli.callTool("set_back_screen_basic_type",
                            new org.json.JSONObject().put("type", "text").put("text", " "));
                } catch (Throwable ignored) { }
            }
        }).start();

        // 传感器：倾斜输入
        if (sm != null) {
            gameSensor = new SensorEventListener() {
                public void onSensorChanged(android.hardware.SensorEvent e) {
                    if (game == null || e.values == null || e.values.length < 3) return;
                    // 加速度计：左右倾斜(ax) + 前后倾斜(ay) + 垂直分量(az)，交给 GameInput 做互补滤波融合
                    long now = System.currentTimeMillis();
                    gameInput.onAccel(e.values[0], e.values[1], e.values[2], now);
                    boolean acted = gameInput.driveMove(game, now);
                    if (gameInput.tryRotate(game)) acted = true;   // 前倾旋转（融合后判定，单次触发门控）
                    // 操作即时反馈：横移/旋转成功后立刻推帧（500ms 合流节流）
                    if (acted) pushGameFrameNow();
                }
                public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
            };
            sm.registerListener(gameSensor,
                    sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER),
                    android.hardware.SensorManager.SENSOR_DELAY_GAME);
            // 陀螺仪：角速度做"主动倾斜/甩动"连续横移触发（普通传感器，无需运行时权限）
            android.hardware.Sensor gyro = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE);
            if (gyro != null) {
                gameGyro = new SensorEventListener() {
                    public void onSensorChanged(android.hardware.SensorEvent e) {
                        if (e == null || e.values == null || e.values.length < 3) return;
                        // 陀螺仪：gx=绕 X 轴(俯仰,用于旋转融合)，gy=绕 Y 轴(滚转,用于横移融合)
                        gameInput.onGyro(e.values[0], e.values[1], System.currentTimeMillis());
                        gameInput.driveMove(game, System.currentTimeMillis());
                    }
                    public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
                };
                sm.registerListener(gameGyro, gyro, android.hardware.SensorManager.SENSOR_DELAY_GAME);
            }
        }

        // 前台灭屏后仍需 CPU 运行：拿 PARTIAL_WAKE_LOCK，使游戏节拍(tick)与背屏(display_mode=always)持续工作
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                gameWl = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "dotmatrix:game");
                gameWl.acquire();
            }
        } catch (Throwable ignored) { }

        handler.removeCallbacks(gameTickR);
        handler.postDelayed(gameTickR, game.fallInterval);
    }

    void exitGameMode() {
        BackScreen.log(this, "game mode STOP score=" + gameScore);
        game = null;
        gameMode = false;
        if (gameWl != null) {
            try { if (gameWl.isHeld()) gameWl.release(); } catch (Throwable ignored) { }
            gameWl = null;
        }
        if (gameSensor != null && sm != null) {
            sm.unregisterListener(gameSensor);
            gameSensor = null;
        }
        if (gameGyro != null && sm != null) {
            sm.unregisterListener(gameGyro);
            gameGyro = null;
        }
        handler.removeCallbacks(gameTickR);
        armMotion();
        new Thread(new Runnable() {
            public void run() {
                try {
                    McpClient cli = BackScreen.client(FrameService.this);
                    cli.callTool("set_back_screen_display_mode",
                            new org.json.JSONObject().put("mode", "auto"));
                    cli.callTool("set_back_screen_basic_type",
                            new org.json.JSONObject().put("type", "agent"));
                } catch (Throwable ignored) { }
            }
        }).start();
        initContent();
    }

    private final Runnable gameTickR = new Runnable() {
        public void run() {
            if (game == null || !gameMode) return;

            // ---- GAME OVER 弹窗 + 结算 + 自动重开 ----
            if (game.over) {
                if (goAnimTick < 0) {
                    goAnimTick = 0;
                    // 结算：刷新历史最高分并持久化（仅在新纪录时写盘）
                    game.bestScore = prefs.bestScore;
                    game.commitBest();
                    if (game.newRecord) { prefs.bestScore = game.bestScore; prefs.save(); }
                }
                int[] f;
                if (goAnimTick < 3) {
                    // 阶段 1：已锁方块闪烁
                    f = game.render();
                    int v = (goAnimTick % 2 == 0) ? 255 : 40;
                    for (int i = 0; i < f.length; i++) if (f[i] > 0 && f[i] < 255) f[i] = v;
                } else if (goAnimTick < 6) {
                    // 阶段 2：全屏暗 + 弹窗边框
                    f = new int[TetrisGame.MW * TetrisGame.MH];
                    int bx0 = 1, by0 = 7, bx1 = 15, by1 = 17;
                    for (int x = bx0; x <= bx1; x++) { f[by0 * TetrisGame.MW + x] = 255; f[by1 * TetrisGame.MW + x] = 255; }
                    for (int y = by0; y <= by1; y++) { f[y * TetrisGame.MW + bx0] = 255; f[y * TetrisGame.MW + bx1] = 255; }
                    // X 图案
                    int cx = TetrisGame.MW / 2, cy = (by0 + by1) / 2;
                    for (int d = 0; d < 4; d++) {
                        setPx(f, cx - 3 + d, cy - 3 + d, 255);
                        setPx(f, cx + 3 - d, cy - 3 + d, 255);
                    }
                    setPx(f, cx, cy, 255);
                } else if (goAnimTick < 14) {
                    // 阶段 3：分数结算页（大号得分 + 消行数 / 后半段展示最高分）
                    f = renderScoreBack(game.score, game.lines, game.bestScore, goAnimTick >= 10);
                } else {
                    // 自动重开：新建游戏引擎，继续游戏模式
                    game = new TetrisGame();
                    goAnimTick = -1;   // 复位，否则下一次 game over 会直接跳过结算动画
                    lastGamePushAt = 0;   // 新一局首帧立即推
                    handler.postDelayed(gameTickR, 500);
                    return;
                }
                goAnimTick++;
                submitGameFrame(f);   // 合流推送：慢通道下不堆积，最新动画帧优先
                handler.postDelayed(this, 500);
                return;
            }

            // ---- 正常游戏节拍 ----
            game.tick();
            gameScore = game.score;
            gameLines = game.lines;
            // 推帧（合流：慢通道下不堆积，始终反映最新棋盘）
            submitGameFrame(game.render());
            handler.postDelayed(this, game.fallInterval);
        }
    };

    private int goAnimTick = -1;
    /** 上次游戏帧实际下发时刻（横移即时反馈的合流节流基准） */
    private volatile long lastGamePushAt = 0;
    /** 游戏帧最小下发间隔：与 120 次/分 限额对齐（持续 ≤2 帧/秒） */
    private static final long GAME_PUSH_MIN_GAP = 500L;

    // ===== 游戏帧合流推送（防慢通道堆积）=====
    /** 推送在途锁：保证同一时刻至多一个推送线程运行。 */
    private final Object gamePushLock = new Object();
    /** 是否有推送在途：在途期间新帧只覆盖最新待推帧，不另起线程、不入队。 */
    private volatile boolean gamePushInFlight = false;
    /** 在途期间累计的最新待推帧（中间帧被合流丢弃）；在途任务结束后自动补推一次。 */
    private volatile int[] gamePendingFrame = null;
    /** 诊断标记：曾在途期间发生状态变更（被合流）。 */
    private volatile boolean gameDirty = false;

    /**
     * 提交一帧游戏画面做合流推送。
     *
     * 问题背景：原单线程 Executor 使用无界队列，MCP 通道变慢（读超时约 8s）时，节拍帧与即时反馈帧
     * 在队列里堆积成 backlog，背屏画面滞后/冻结，通道恢复后又回放一堆陈旧帧。
     *
     * 解决：同一时刻最多一个推送在途；在途期间到达的新帧只覆盖 {@code gamePendingFrame}（丢弃中间帧），
     * 在途任务每推完一帧若发现有待推最新帧则立即补推，直到无待推。因此背屏始终反映最新游戏状态、
     * 永不堆积，行为不变更（仅消除慢通道下的滞后/冻结副作用）。
     */
    private void submitGameFrame(final int[] frame) {
        synchronized (gamePushLock) {
            if (gamePushInFlight) {
                gamePendingFrame = frame;   // 只保留最新，中间帧被合流丢弃
                gameDirty = true;
                return;
            }
            gamePushInFlight = true;
        }
        new Thread(new Runnable() {
            public void run() {
                int[] toPush = frame;
                while (true) {
                    try {
                        BackScreen.R r = BackScreen.push(FrameService.this, toPush);
                        lastPushAt = System.currentTimeMillis();
                        lastGamePushAt = lastPushAt;
                        lastResult = "score=" + gameScore;
                        if (r.msg != null && r.msg.contains("429")) {
                            try { Thread.sleep(2000); } catch (Exception e) { }
                        }
                    } catch (Throwable ignored) { }
                    synchronized (gamePushLock) {
                        if (gamePendingFrame != null) {
                            toPush = gamePendingFrame;   // 推完立即补推最新，消除 backlog
                            gamePendingFrame = null;
                            // 继续循环
                        } else {
                            gamePushInFlight = false;
                            gameDirty = false;
                            break;   // 无待推：退出，释放在途
                        }
                    }
                }
            }
        }).start();
    }

    /** 横移/旋转后的即时画面反馈：间隔足够就立刻推帧并重排节拍；否则不立即触发，
     *  由下个节拍自然带上最新（合流推送保证在途期间不堆积）。 */
    void pushGameFrameNow() {
        if (game == null || !gameMode || game.over) return;
        long now = System.currentTimeMillis();
        if (now - lastGamePushAt >= GAME_PUSH_MIN_GAP) {
            lastGamePushAt = now;
            handler.removeCallbacks(gameTickR);
            handler.postDelayed(gameTickR, game.fallInterval);
            submitGameFrame(game.render());
        }
        // 间隔不足：不立即触发，下一拍 tick 自然带上最新（合流推送保证不堆积）
    }

    static void setPx(int[] f, int x, int y, int v) {
        if (x >= 0 && x < TetrisGame.MW && y >= 0 && y < TetrisGame.MH) f[y * TetrisGame.MW + x] = v;
    }

    /** 在背屏上渲染结算画面：大号得分（≤2 位数用 2× 放大）+ 分隔线 + 小号数字（消行数 / 最高分） */
    static int[] renderScoreBack(int score, int lines, int best, boolean showBest) {
        int[] f = new int[TetrisGame.MW * TetrisGame.MH];
        // 主数字：得分。≤2 位 → 2× 放大（每字体像素画 2×2），否则 1×
        String s = String.valueOf(score);
        boolean big = s.length() <= 2;
        int scale = big ? 2 : 1;
        int dw = 3 * scale, gap = 1 * scale;
        int totalW = s.length() * (dw + gap) - gap;
        int ox = (TetrisGame.MW - totalW) / 2;
        int oy = big ? 4 : 7;
        for (int i = 0; i < s.length(); i++) {
            int d = s.charAt(i) - '0';
            if (d < 0 || d > 9) continue;
            for (int row = 0; row < 5; row++)
                for (int col = 0; col < 3; col++)
                    if ((TetrisGame.DIGIT_FONT[d][row] >> (2 - col) & 1) != 0) {
                        int px = ox + i * (dw + gap) + col * scale;
                        int py = oy + row * scale;
                        for (int dy = 0; dy < scale; dy++)
                            for (int dx = 0; dx < scale; dx++) {
                                int x = px + dx, y = py + dy;
                                if (x >= 0 && x < TetrisGame.MW && y >= 0 && y < TetrisGame.MH)
                                    f[y * TetrisGame.MW + x] = 255;
                            }
                    }
        }
        // 分隔线：短横杠
        for (int x = 5; x <= 11; x++) f[16 * TetrisGame.MW + x] = 90;
        // 副数字：默认显示消行数；结算页后半段(goAnimTick>=10)切换为历史最高分（若有）
        String l = String.valueOf(showBest && best > 0 ? best : lines);
        int lw = 3, lgap = 1;
        int ltW = l.length() * (lw + lgap) - lgap;
        int lox = (TetrisGame.MW - ltW) / 2, loy = 18;
        for (int i = 0; i < l.length(); i++) {
            int d = l.charAt(i) - '0';
            if (d < 0 || d > 9) continue;
            for (int row = 0; row < 5; row++)
                for (int col = 0; col < 3; col++)
                    if ((TetrisGame.DIGIT_FONT[d][row] >> (2 - col) & 1) != 0) {
                        int x = lox + i * (lw + lgap) + col, y = loy + row;
                        if (x >= 0 && x < TetrisGame.MW && y >= 0 && y < TetrisGame.MH)
                            f[y * TetrisGame.MW + x] = 170;
                    }
        }
        return f;
    }

    /** 内容模式变更入口：MainActivity 调用，拉起服务即按新模式接管。 */
    public static void applyContent(Context c) {
        try {
            Intent i = new Intent(c, FrameService.class);
            i.setAction(ACTION_APPLY);
            c.startService(i);
        } catch (Throwable ignored) {
        }
    }

    // ---- 自转动效播放引擎 ----

    private void startAnim(String name) {
        if (gameMode) return;   // 游戏模式勿扰兜底：任何路径都不得在游戏中启动动效引擎
        disarmMotion();   // 动效期间事件推送被接管，传感器静默省电
        if (name.startsWith("a:")) {
            startAssetAnim(name.substring(2));
            return;
        }
        if ("gif".equals(name)) {
            startGif();
            return;
        }
        seqFrames = null;
        seqDur = null;
        animCurName = name;
        animTick = 0;
        animActive = true;
        if ("marquee".equals(name)) {
            Object[] st = Img.textStrip(new Prefs(this).animText, 255);
            animGen = Anim.marquee((int[]) st[0], (Integer) st[1]);
            animIv = 550L;
        } else if ("blink".equals(name)) {
            Prefs p = new Prefs(this);
            int level = Clock.battery(this);
            if (level < 0) level = 80;
            Integer temp = p.weatherTemp == Integer.MIN_VALUE ? null : p.weatherTemp;
            animGen = Anim.blink(p.clockTemplate, p.timeBright, p.battBright, level, temp,
                    Engine.kindOf(p.weatherText), p.nightMode);
            animIv = 1000L;
        } else {
            animGen = Anim.create(name, new java.util.Random());
            animIv = ANIM_INTERVAL;
        }
        BackScreen.log(this, "anim start " + name);
        handler.removeCallbacks(animTickRunnable);
        handler.postDelayed(animTickRunnable, 200);
    }

    /** 预制动画：assets/anims/<file>.gif，灰度解码，后台线程加载。 */
    private void startAssetAnim(final String file) {
        animActive = false;
        updateNotification(Str.t("动效加载中…"));
        new Thread(new Runnable() {
            public void run() {
                GifFrames gf = null;
                try {
                    gf = GifFrames.decodeAsset(FrameService.this, "anims/" + file + ".gif", 240);
                } catch (Throwable t) {
                    BackScreen.log(FrameService.this, "asset anim fail: " + t);
                }
                if (gf == null || gf.frames.isEmpty()) {
                    BackScreen.log(FrameService.this, "asset anim empty: " + file);
                    startAnim("breathe");
                    return;
                }
                seqFrames = gf.frames;
                seqDur = gf.durMs;
                seqIdx = 0;
                animGen = null;
                animCurName = "a:" + file;
                animTick = 0;
                animActive = true;
                BackScreen.log(FrameService.this, "anim start a:" + file
                        + " frames=" + gf.frames.size());
                handler.removeCallbacks(animTickRunnable);
                handler.postDelayed(animTickRunnable, 200);
            }
        }).start();
    }

    /** GIF：解码在后台线程（缩放采样约数百毫秒），完成后切帧序列播放。 */
    private void startGif() {
        final String uri = new Prefs(this).gifUri;
        animActive = false;
        if (uri == null || uri.trim().isEmpty()) {
            BackScreen.log(this, "anim gif: no uri, fallback breathe");
            startAnim("breathe");
            return;
        }
        updateNotification(Str.t("GIF 解码中…"));
        new Thread(new Runnable() {
            public void run() {
                GifFrames gf = null;
                try {
                    gf = GifFrames.decode(FrameService.this, Uri.parse(uri.trim()), 240);
                } catch (Throwable t) {
                    BackScreen.log(FrameService.this, "gif decode fail: " + t);
                }
                if (gf == null || gf.frames.isEmpty()) {
                    BackScreen.log(FrameService.this, "gif decode empty, fallback breathe");
                    startAnim("breathe");
                    return;
                }
                seqFrames = gf.frames;
                seqDur = gf.durMs;
                seqIdx = 0;
                animGen = null;
                animCurName = "gif";
                animTick = 0;
                animActive = true;
                BackScreen.log(FrameService.this, "anim start gif frames=" + gf.frames.size());
                handler.removeCallbacks(animTickRunnable);
                handler.postDelayed(animTickRunnable, 200);
            }
        }).start();
    }

    private void stopAnim() {
        if (animActive) BackScreen.log(this, "anim stop");
        animActive = false;
        seqFrames = null;
        seqDur = null;
        handler.removeCallbacks(animTickRunnable);
        armMotion();
    }

    private final Runnable animTickRunnable = new Runnable() {
        public void run() {
            if (!animActive) return;
            if (!scrOn) {
                // 息屏暂停推送（省电，且背屏大概率不被注视），亮屏自动恢复
                handler.postDelayed(this, 1000);
                return;
            }
            pushAnimFrame();
            long iv = animIv;
            if (seqFrames != null && !seqFrames.isEmpty()) {
                iv = seqDur.get(seqIdx);
                seqIdx = (seqIdx + 1) % seqFrames.size();
            }
            handler.postDelayed(this, iv);
        }
    };

    private final java.util.concurrent.atomic.AtomicBoolean animBusy =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private void pushAnimFrame() {
        if (!animBusy.compareAndSet(false, true)) return;   // 上帧还在推，跳过本拍
        final int[] f;
        if (seqFrames != null && !seqFrames.isEmpty()) {
            f = seqFrames.get(seqIdx);
        } else {
            f = animGen.next();
        }
        lastAnimFrame = f;
        animTick++;
        final String name = animCurName;
        new Thread(new Runnable() {
            public void run() {
                try {
                    BackScreen.R r = BackScreen.push(FrameService.this, f);
                    lastPushAt = System.currentTimeMillis();
                    lastResult = r.msg;
                    if (r.ok) failStreak = 0;
                    else failStreak++;
                    // 平台 429 限流：退避 3 个节拍再继续（令牌桶恢复）
                    if (r.msg != null && r.msg.contains("429")) {
                        BackScreen.log(FrameService.this, "anim rate-limited, backoff");
                        handler.postDelayed(new Runnable() {
                            public void run() {
                                animBusy.set(false);
                            }
                        }, 2100L);
                        return;
                    }
                    if (animTick % 10 == 0) {
                        BackScreen.log(FrameService.this,
                                "anim " + name + " tick=" + animTick + " ok=" + r.ok);
                    }
                    if (animTick % 40 == 0) {
                        updateNotification(Str.t("动效播放中") + " · " + Clock.hhmm());
                    }
                } catch (Throwable t) {
                    BackScreen.log(FrameService.this, "anim push fail: " + t);
                } finally {
                    animBusy.set(false);
                }
            }
        }).start();
    }

    // ---- 亮屏追帧：亮屏期间每 45 秒补一帧，解决「静止时时间停滞」 ----

    private void startCatchUp() {
        if (catchUpOn) return;          // 幂等：重复调用不会叠加多份循环
        catchUpOn = true;
        handler.postDelayed(catchUpRunnable, 45000L);
    }

    private void stopCatchUp() {
        catchUpOn = false;
        handler.removeCallbacks(catchUpRunnable);
    }

    private final Runnable catchUpRunnable = new Runnable() {
        public void run() {
            try {
                Prefs p = new Prefs(FrameService.this);
                long gap = System.currentTimeMillis() - lastPushAt;
                // 重新武装「显著运动」触发器（v9.66）：requestTriggerSensor 是一次性的，
                // 若它恰好在进程被冻结的瞬间触发，投递会被丢弃且**不会自动重新武装**，
                // 之后所有翻面都石沉大海。这里每 45s 补一次（已武装时是幂等的空操作）。
                if (!"minute".equals(p.pushMode)) armMotion();
                if (p.screenCatchUp && scrOn
                        && "clock".equals(p.contentMode)
                        && gap > 30000L) {
                    BackScreen.log(FrameService.this, "catch-up gap=" + gap / 1000 + "s");
                    doPush();
                }
            } catch (Throwable ignored) {
            }
            if (!catchUpOn) return;     // 已切到事件模式：不再自我续期（v9.67）
            handler.postDelayed(this, 45000L);
        }
    };

    private void startSensors() {
        try {
            sm = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
            if (sm == null) return;
            sigMotion = sm.getDefaultSensor(android.hardware.Sensor.TYPE_SIGNIFICANT_MOTION);
            if (sigMotion != null) {
                armMotion();
                BackScreen.log(this, "sensor: significant-motion armed");
            } else {
                accel = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
                if (accel != null) {
                    sm.registerListener(accelListener, accel,
                            android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
                    BackScreen.log(this, "sensor: accelerometer fallback");
                }
            }
            // 朝向监听两种模式都要：它才是「翻面」的真正检测手段（v9.66）。
            // 事件模式只挂加速度计（5Hz，成本很低），不挂 60Hz 陀螺仪。
            if (new Prefs(this).backPushEnabled) startOrientationSensing();
        } catch (Throwable t) {
            BackScreen.log(this, "sensor init fail: " + t);
        }
    }

    /** 常驻监听加速度计(稳态朝向) 与 陀螺仪(翻转即时重判定)。仅用于判断背屏是否可见，点阵屏推送开启时启用。 */
    private void startOrientationSensing() {
        try {
            if (sm == null || orientListener != null) return;
            // 本机（STEPX Neo）加速度计全部是 non-wakeUp（dumpsys sensorservice：
            // "bmi26x Accelerometer Non-wakeup"），灭屏 suspend 时事件只能躺在硬件 FIFO 里，
            // 等系统因别的原因醒来才批量投递 —— 这就是「翻面后过几秒才更新」的真正原因。
            // 硬件不提供唤醒型加速度计，所以加速度计只负责「AP 醒着时的快速判定」，
            // 灭屏下的唤醒交给 proximity（下方 wake-up 补丁，v9.69）。
            orientAccel = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
            orientGyro = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE);
            orientListener = new android.hardware.SensorEventListener() {
                public void onSensorChanged(android.hardware.SensorEvent e) {
                    if (e == null || e.values == null) return;
                    // 事件「发生 → 送达」的延迟：非 wake-up 传感器在灭屏 suspend 时会被
                    // 硬件 FIFO 缓存，这个值会跳到几秒；wake-up + maxReportLatency=0 后应 < 250ms。
                    lastSensorLagMs = android.os.SystemClock.elapsedRealtime() - e.timestamp / 1000000L;
                    updateFace(e.values[2], false);
                }
                public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
            };
            if (orientAccel != null) {
                // SENSOR_DELAY_NORMAL = 200ms；maxReportLatencyUs=0 → 每个事件立即上报，不攒批
                sm.registerListener(orientListener, orientAccel,
                        android.hardware.SensorManager.SENSOR_DELAY_NORMAL, 0);
            }
            // 陀螺仪只在「每分钟常驻」挂：60Hz 连续采样是明显的耗电项，
            // 而翻面判定只需要加速度计 z 轴变号，事件模式不必付这份成本（v9.66）。
            if (lowPowerEvents()) orientGyro = null;
            if (orientGyro != null) {
                flipListener = new android.hardware.SensorEventListener() {
                    public void onSensorChanged(android.hardware.SensorEvent e) {
                        if (e == null || e.values == null) return;
                        float gx = e.values[0], gy = e.values[1], gz = e.values[2];
                        double gm = Math.sqrt(gx * gx + gy * gy + gz * gz);
                        // 显著角速度（设备被翻转）：用最新加速度 z 立即重判定并即时重路由
                        if (gm > 1.2f) updateFace(lastAz, true);
                    }
                    public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
                };
                sm.registerListener(flipListener, orientGyro,
                        android.hardware.SensorManager.SENSOR_DELAY_UI);
            }
            BackScreen.log(this, "sensor: orientation sensing on (accel"
                    + (orientGyro != null ? "+gyro" : "") + ")");
            // ---- 灭屏唤醒补丁（v9.69）----
            // 本机唯一能唤醒 AP 的运动类传感器是 proximity（glsx Proximity Sensor Wakeup，
            // on-change + wakeUp）。它装在正面：手机平放时翻到背面朝上，会使读数由 far 变 near。
            // 事件一到就唤醒 AP，我们立即采样加速度计判朝向 —— 端到端延迟 < 0.5s，
            // 而不是等系统自己醒来（那才是「过几秒」的来源）。
            proxSensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY);
            if (proxSensor != null && proxListener == null) {
                proxListener = new android.hardware.SensorEventListener() {
                    public void onSensorChanged(android.hardware.SensorEvent e) {
                        if (e == null || e.values == null || e.values.length < 1) return;
                        long now = System.currentTimeMillis();
                        // 口袋里反复遮挡会频繁触发，3 秒内只处理一次
                        if (now - lastProxAt < 3000L) return;
                        lastProxAt = now;
                        BackScreen.log(FrameService.this, "prox wake -> " + e.values[0]);
                        readFaceStrict();
                    }
                    public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
                };
                sm.registerListener(proxListener, proxSensor,
                        android.hardware.SensorManager.SENSOR_DELAY_NORMAL, 0);
                BackScreen.log(this, "sensor: proximity wakeup armed");
            }
        } catch (Throwable t) {
            BackScreen.log(this, "orientation sensing fail: " + t);
        }
    }

    private void stopOrientationSensing() {
        try {
            if (sm != null) {
                if (orientListener != null) sm.unregisterListener(orientListener);
                if (flipListener != null) sm.unregisterListener(flipListener);
                if (proxListener != null) sm.unregisterListener(proxListener);
            }
        } catch (Throwable ignored) { }
        orientListener = null;
        flipListener = null;
        proxListener = null;
    }

    /** 加速度计 z 轴判定哪面朝上（z≈+g 正面朝上 / z≈-g 背面朝上）；
     *  倾斜死区(-5.5..+5.5)保持上一已知朝向，避免手持倾斜时反复横跳。陀螺仪大角速度(flip=true)触发即时重路由。 */
    private void updateFace(float z, boolean flip) {
        lastAz = z;
        int target = FACE_UNKNOWN;
        if (z > 5.5f) target = FACE_FRONT_UP;
        else if (z < -5.5f) target = FACE_BACK_UP;
        if (target == FACE_UNKNOWN) return;          // 死区：沿用上一朝向
        if (target != faceState) {
            int prev = faceState;
            faceState = target;
            BackScreen.log(this, "face -> " + (target == FACE_FRONT_UP ? "FRONT_UP" : "BACK_UP")
                    + " (z=" + z + ", lag=" + lastSensorLagMs + "ms)");
            onFaceChanged(prev, target);
        } else if (flip) {
            // 翻转后仍停留在同一朝向：强制按当前朝向重路由一次，确保刚翻过来就显示正确屏
            onFaceChanged(faceState, faceState);
        }
    }

    /** 同一朝向 2 秒内只处理一次：updateFace 的 flip 兜底会在翻面过程里连发多次
     *  onFaceChanged(BACK_UP,BACK_UP)，实测 16:25:13 一秒内触发 6 次 wake + 6 次推帧，
     *  直接打满平台 120/min 限流、把真正要显示的那一帧冲掉（v9.58 修复）。 */
    private volatile long lastFaceActionAt = 0L;
    private volatile int lastFaceActionTarget = -1;

    private void onFaceChanged(int prev, int cur) {
        long nowFace = System.currentTimeMillis();
        if (cur == lastFaceActionTarget && nowFace - lastFaceActionAt < 2000L) return;
        lastFaceActionAt = nowFace;
        lastFaceActionTarget = cur;
        // 翻面专用：整个序列串行执行，且 wake/clear 严格只由朝向变化触发。
        // 绝不能放进 applyBackModeByOrientation()（启动时 faceState=UNKNOWN 会被判成 own 而误点亮）。
        final boolean backUp = (cur == FACE_BACK_UP);
        final Prefs p = new Prefs(this);
        new Thread(new Runnable() {
            public void run() {
                try {
                    McpClient cli = BackScreen.client(FrameService.this);
                    if (backUp) {
                        // v9.73：关键路径只留两次调用（点亮 + 推帧）。
                        // 原来的顺序是 display_mode → wake → push，三次串行 HTTP，
                        // 实测翻面到推帧完成约 1s，用户可感知「慢半拍」。
                        // display_mode(always) 只决定「亮多久」，不影响「这一帧何时出现」，
                        // 挪到推帧之后异步执行，关键路径少一次往返。
                        long tw0 = System.currentTimeMillis();
                        McpClient.Result wake = cli.callTool("wake_up_back_screen",
                                new org.json.JSONObject());
                        long wakeMs = System.currentTimeMillis() - tw0;
                        weWokeScreen = wake.ok;
                        BackScreen.log(FrameService.this, "back up: wake ok=" + wake.ok
                                + " in " + wakeMs + "ms");
                        long t0 = System.currentTimeMillis();
                        doPush(true);   // 点亮后立即推当前时间帧
                        long pushMs = System.currentTimeMillis() - t0;
                        BackScreen.log(FrameService.this, "back up: done in " + pushMs
                                + "ms (wake=" + wakeMs + "ms), sensor lag="
                                + lastSensorLagMs + "ms, cache=" + cachedHm);
                        // 背面朝上期间按整分持续刷新，避免屏一直亮却停在翻面那一刻（v9.72）
                        startBackUpTick();
                        // 常亮模式后置：失败也不影响已经显示的帧
                        cli.callTool("set_back_screen_display_mode",
                                new org.json.JSONObject().put("mode", "always"));
                    } else {
                        // 翻回正面：立即停止「背面朝上期间的分钟刷新」（v9.72）
                        stopBackUpTick();
                        // 关键（v9.57，恢复更名前行为）：**绝不清帧**。
                        // 系统实测：set_back_screen_frame 的自定义帧是持久的 —— 退后台写
                        // `customFrame settings written`、灭屏做 `content latch`，再点亮时派发
                        // `applyPresentation: basic custom frame mainOff` / `basic_frame cells=391`。
                        // 一旦 clear，系统就回落到 basic_type 待机层（agent 动画或系统时钟），
                        // 应用内容在后台消失 —— 这正是「更名前可以、现在不行」的根因。
                        // 只交还亮灭控制（auto + 配对 sleep）；basic_type=time 仅作
                        // 「帧万一被系统清掉」时的兜底，显示时间而不是动画。
                        cli.callTool("set_back_screen_display_mode",
                                new org.json.JSONObject().put("mode", "auto"));
                        cli.callTool("set_back_screen_basic_type",
                                new org.json.JSONObject().put("type",
                                        "agent".equals(p.contentMode) ? "agent" : "time"));
                        // 关键（v9.55）：auto 只是「事件点亮后超时熄灭」，实测从 on 切 auto 后
                        // display_info 仍为亮屏(on)，只有 sleep_back_screen 才能真正熄灭。
                        // 仅当本应用自己 wake 过才 sleep，避免启动时误灭系统智能显示的背屏。
                        if (weWokeScreen) {
                            McpClient.Result s = cli.callTool("sleep_back_screen",
                                    new org.json.JSONObject());
                            BackScreen.log(FrameService.this, "front up: sleep ok=" + s.ok);
                            weWokeScreen = false;
                        }
                    }
                } catch (Throwable ignored) { }
            }
        }).start();
    }

    /** 是否为低功耗「事件驱动」模式（默认）：翻面 / 亮屏时推一帧即可。
     *  该模式不跑心跳、不持常驻唤醒锁、不排整分闹钟、不做连续传感器监听，
     *  只保留硬件显著运动触发器 + 触发后一次性朝向采样（v9.63）。 */
    private boolean lowPowerEvents() {
        return prefs == null || !"minute".equals(prefs.pushMode);
    }

    /** 一次性读朝向：注册加速度计取首个样本判定 z 分量，随后立刻注销（最多等 400ms）。
     *  用于替代常驻监听，在「显著运动触发」后做低功耗朝向判定：
     *  背面朝上经 updateFace -> onFaceChanged 自然触发一次强制推帧；
     *  处于死区（竖持/倾斜）时朝向不可判，但用户确实移动过，直接按运动推一帧，保证翻过来有内容。 */
    private void readFaceOnce() {
        if (sm == null) return;
        final android.hardware.Sensor acc =
                sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        if (acc == null) return;
        final android.hardware.SensorEventListener once = new android.hardware.SensorEventListener() {
            private boolean done = false;

            public void onSensorChanged(android.hardware.SensorEvent e) {
                if (done || e == null || e.values == null || e.values.length < 3) return;
                done = true;
                try {
                    sm.unregisterListener(this);
                } catch (Throwable ignored) {
                }
                float z = e.values[2];
                BackScreen.log(FrameService.this, "face sample z=" + z);
                if (Math.abs(z) > 5.5f) {
                    updateFace(z, true);      // 背面朝上 -> 这次调用会强制推一帧
                } else {
                    onMotion("sig");          // 死区：朝向不可判，但确实动了，照推一帧
                }
            }

            public void onAccuracyChanged(android.hardware.Sensor s, int a) {
            }
        };
        try {
            sm.registerListener(once, acc,
                    android.hardware.SensorManager.SENSOR_DELAY_GAME);
            handler.postDelayed(new Runnable() {
                public void run() {
                    try {
                        sm.unregisterListener(once);
                    } catch (Throwable ignored) {
                    }
                }
            }, 400L);
        } catch (Throwable t) {
            BackScreen.log(this, "face sample fail: " + t);
        }
    }

    /** proximity 唤醒后的一次性采样（v9.69）：**只在判为背面朝上时推帧**。
     *  与 readFaceOnce 的区别是死区/正面朝上一律不推 —— proximity 变化本身不等于
     *  「用户要看背屏」（放口袋、贴脸接电话都会变），盲目推帧只会白烧限流配额。 */
    private void readFaceStrict() {
        if (sm == null) return;
        final android.hardware.Sensor acc =
                sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        if (acc == null) return;
        final android.hardware.SensorEventListener once = new android.hardware.SensorEventListener() {
            private boolean done = false;

            public void onSensorChanged(android.hardware.SensorEvent e) {
                if (done || e == null || e.values == null || e.values.length < 3) return;
                done = true;
                try {
                    sm.unregisterListener(this);
                } catch (Throwable ignored) {
                }
                float z = e.values[2];
                long lag = android.os.SystemClock.elapsedRealtime() - e.timestamp / 1000000L;
                BackScreen.log(FrameService.this, "prox face z=" + z + " lag=" + lag + "ms");
                if (z < -5.5f) updateFace(z, true);   // 背面朝上 -> 立即推一帧
            }

            public void onAccuracyChanged(android.hardware.Sensor s, int a) {
            }
        };
        try {
            sm.registerListener(once, acc,
                    android.hardware.SensorManager.SENSOR_DELAY_GAME);
            handler.postDelayed(new Runnable() {
                public void run() {
                    try {
                        sm.unregisterListener(once);
                    } catch (Throwable ignored) {
                    }
                }
            }, 500L);
        } catch (Throwable t) {
            BackScreen.log(this, "prox face sample fail: " + t);
        }
    }

    private void armMotion() {
        try {
            if (sm != null && sigMotion != null) sm.requestTriggerSensor(trigger, sigMotion);
            // 事件模式（默认）：显著运动触发器本身就是硬件级唤醒，触发后再做一次性朝向采样，
            // **不需要**常驻加速度计与陀螺仪监听。实测两者（陀螺仪还是 SENSOR_DELAY_UI）
            // 会持续把 CPU 唤醒，是后台耗电的主要来源之一（v9.63）。
            if (lowPowerEvents() && sigMotion != null) return;
            if (sm != null && accel != null) {
                sm.registerListener(accelListener, accel,
                        android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
            }
            // 独立陀螺仪角度累积监听：与「主屏显示」开关解耦，保证运动双条件随时可用
            if (sm != null && gyroSensor == null) {
                gyroSensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE);
            }
            if (sm != null && gyroSensor != null) {
                if (gyroTurnListener == null) {
                    gyroTurnListener = new android.hardware.SensorEventListener() {
                        public void onSensorChanged(android.hardware.SensorEvent e) {
                            if (e == null || e.values == null) return;
                            float gx = e.values[0], gy = e.values[1], gz = e.values[2];
                            double gm = Math.sqrt(gx * gx + gy * gy + gz * gz);
                            long now = System.currentTimeMillis();
                            // 角速度积分成角度累积，带指数衰减：随机抖动(正负抵消+衰减)被压制，
                            // 真实持续转动快速累积超过阈值 —— 即「陀螺仪有角度变化」
                            if (lastGyroSampleMs > 0) {
                                float dt = (now - lastGyroSampleMs) / 1000f;
                                if (dt > 0f && dt < 0.25f) {
                                    gyroAngleAccum = gyroAngleAccum * (float) Math.exp(-dt / GYRO_TAU)
                                            + (float) (gm * dt * 57.2958f);
                                }
                            }
                            lastGyroSampleMs = now;
                            if (gyroAngleAccum > GYRO_TURN_DEG) {
                                gyroAngleAccum = 0f;          // 消费掉，避免连续不断触发
                                lastGyroTurnAt = now;
                                // v9.46：真实转动（翻面/拿起看屏）直接推一次——不再要求同时有大加速度，
                                // 否则"拿起手机轻微转动"会被双条件丢弃，表现为不实时更新。
                                onMotion("gyro");
                            }
                        }

                        public void onAccuracyChanged(android.hardware.Sensor s, int a) {
                        }
                    };
                }
                sm.registerListener(gyroTurnListener, gyroSensor,
                        android.hardware.SensorManager.SENSOR_DELAY_UI);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 动效/系统动画模式下静默运动传感器：事件推送已被接管，省去无谓的进程唤醒。 */
    private void disarmMotion() {
        try {
            if (sm != null && sigMotion != null) {
                sm.cancelTriggerSensor(trigger, sigMotion);
            }
            if (sm != null && accel != null) {
                sm.unregisterListener(accelListener);
            }
            if (sm != null && gyroTurnListener != null) {
                sm.unregisterListener(gyroTurnListener);
            }
            gyroAngleAccum = 0f;
            lastGyroSampleMs = 0;
        } catch (Throwable ignored) {
        }
    }

    /**
     * 运动触发双条件闸门：必须「大加速度」与「陀螺仪角度变化」都在配对窗口内同时发生，
     * 才真正推送。路上颠簸只有线性加速度、设备姿态不变 → 角度累积不达标 → 不触发；
     * 真正翻转/甩动时加速度大且姿态大变 → 两者配对 → 触发。从根上消除颠簸误触发。
     */
    private void tryFireMotion(String src) {
        long now = System.currentTimeMillis();
        boolean bigAccel = (now - lastBigAccelAt) < MOTION_WINDOW_MS;
        boolean turned = (now - lastGyroTurnAt) < MOTION_WINDOW_MS;
        if (bigAccel && turned) {
            onMotion(src);
        } else {
            BackScreen.log(this, "motion " + src + " candidate dropped (accel=" + bigAccel
                    + " turn=" + turned + ")");
        }
    }

    /** 检测到设备运动：尝试实时取时间与电量并推送。
     *  注意：doPush() 已按 bgRefreshWanted() 闸门 —— 仅当我们"接管背屏常亮"(autoWake/分钟模式)
     *  时才真正推帧刷新；否则（event 模式且未开自动常亮）晃动不再点亮背屏，从根上消除
     *  "一晃就跳出背屏时钟"的体感。不再有"晃动手势点亮熄屏显示"的副作用。 */
    private void onMotion(final String src) {
        long now = System.currentTimeMillis();
        if (now - lastMotionAt < 4000) return;      // 走路时避免连推
        lastMotionAt = now;
        BackScreen.log(this, "motion " + src + " -> push");
        handler.post(new Runnable() {
            public void run() {
                doPush(true);   // 移动触发：强制推一次，点亮/刷新背屏（不受内容去重影响）
            }
        });
    }

    /** 背屏可能被点亮的时机：亮屏、解锁、充电插拔、通知到达。 */
    /** 整分广播（ACTION_TIME_TICK）。
     *
     *  存在意义：StepOSFreeze 在进程「无任何 flag」6 秒后冻结 uid；前台服务、白名单、闹钟
     *  都不被采信（实测 TICK 闹钟被推迟到「下一次交互」）。但**广播投递**会加
     *  FLAG_USING_BROADCAST 并 cancel_pending。系统 TIME_TICK 带
     *  time_tick_allowed_while_idle=true，是灭屏/Doze 下唯一仍每分钟投递的广播，
     *  于是每分钟天然获得一次解冻窗口，用来把持久的自定义帧刷新成当前时间（v9.60）。
     *
     *  只在「每分钟常驻」模式生效：默认事件驱动模式不额外推帧，避免无谓耗电与限流。 */
    private void onMinuteTick() {
        try {
            prefs = new Prefs(this);
            // 分钟广播能解冻进程，正好用来补武装一次性触发器（v9.66）
            if (lowPowerEvents()) armMotion();
            if (!"minute".equals(prefs.pushMode)) return;
            if (!pushActive()) return;
            BackScreen.log(this, "time tick (unfreeze window) awake=" + scrOn);
            // 走非强制推帧：同分钟内与心跳重复时会命中「clock unchanged」去重，不会打满限流
            doPush();
        } catch (Throwable t) {
            BackScreen.log(this, "time tick failed: " + t);
        }
    }

    private void onWakeEvent() {
        if (System.currentTimeMillis() - lastPushAt < 2500) return;   // 合并密集事件
        handler.post(new Runnable() {
            public void run() {
                doPush();
            }
        });
    }

    /** 推送总闸门：时钟模式下、且「点阵屏推送」开启。
     *  本应用只控制背屏点阵，不再有主屏推送。 */
    private boolean pushActive() {
        Prefs p = new Prefs(this);
        if (!"clock".equals(p.contentMode)) return false;
        return p.backPushEnabled;
    }

    /** 点阵屏（背屏）常亮接管 + 后台刷新：时钟模式、点阵屏推送开启、且（每分钟常驻 或 息屏自动点亮）。
     *  与点阵屏独立推送开关(backPushEnabled)挂钩——若用户关闭点阵屏推送，则不再接管背屏常亮。 */
    private boolean bgRefreshWanted() {
        Prefs p = new Prefs(this);
        if (!"clock".equals(p.contentMode)) return false;
        if (!p.backPushEnabled) return false;
        return "minute".equals(p.pushMode) || p.autoWake;
    }

    /** 背屏所有权接管：时钟模式且 autoWake 开启时，把背屏设为常亮并屏蔽系统默认图层，
     *  使时钟帧在息屏（前台灭屏）下仍可见、可在后台刷新；其余情况交还系统控制。
     *  这是「背屏熄灭时自动点亮后再推送」开关(autoWake)的真正落地 —— 此前该开关是死代码。 */
    /** 运动传感器策略：仅当背屏常亮接管(bgRefreshWanted)时才武装运动触发/加速度监听，
     *  否则解除——避免「背屏不常亮」时每次晃动都唤醒进程去推一帧（既点不亮、又白耗电）。 */
    private void applyMotionArming() {
        if (pushActive()) armMotion(); else disarmMotion();
    }

    /** 背屏所有权接管（朝向感知版）：仅当「接管背屏常亮」且当前背面朝上时才把背屏设为常亮；
     *  正面朝上或朝向未知时交还系统(auto)——避免正面朝上仍强制背屏常亮、连带把主屏 AOD 带亮。
     *  这是「主屏/背屏智能路由」的关键：背屏只在你真正看着它（背面朝上）时才常亮刷新。 */
    private void applyBackScreenOwnership() {
        applyBackModeByOrientation();
    }

    /** 启动 / 内容模式切换时的模式路由；只改 display_mode，绝不点亮或清帧（点亮清帧只由 onFaceChanged 做）。 */
    private void applyBackModeByOrientation() {
        final Prefs p = new Prefs(this);
        // 仅背面朝上（背屏可见）时接管背屏常亮；正面朝上/未知交还系统，避免把主屏 AOD 带亮
        final boolean own = bgRefreshWanted() && faceState != FACE_FRONT_UP;
        new Thread(new Runnable() {
            public void run() {
                try {
                    McpClient cli = BackScreen.client(FrameService.this);
                    if (own) {
                        cli.callTool("set_back_screen_display_mode",
                                new org.json.JSONObject().put("mode", "always"));
                    } else if ("agent".equals(p.contentMode)) {
                        cli.callTool("set_back_screen_display_mode",
                                new org.json.JSONObject().put("mode", "auto"));
                        cli.callTool("set_back_screen_basic_type",
                                new org.json.JSONObject().put("type", "agent"));
                    } else {
                        cli.callTool("set_back_screen_display_mode",
                                new org.json.JSONObject().put("mode", "auto"));
                    }
                } catch (Throwable ignored) { }
            }
        }).start();
    }

    /** 用精确闹钟(setAlarmClock)对齐下一个整分钟；息屏/Doze 下也准点触发。
     *  关键修复（v9.40）：闹钟 PendingIntent 直接投递到本常驻前台服务(PendingIntent.getService)，
     *  闹钟触发后 onStartCommand(ACTION_TICK) 同进程内直接 doPush()，彻底绕开原先
     *  "静态广播 MinuteReceiver → startForegroundService" 在后台/Doze 下被 Android 12+ 拦截
     *  （后台启动前台服务受限）导致推送链静默断裂的问题。setAlarmClock 本身 Doze 豁免且准点，
     *  服务常驻时无需再"启动"前台服务；若服务偶发被杀，setAlarmClock 的豁免也保证能被重新拉起。 */
    private void scheduleAlarm() {
        if (!pushActive()) return;
        // v9.63 省电：事件模式不做每分钟整分闹钟。翻面由硬件显著运动触发器驱动，
        // 不需要闹钟唤醒；进程万一被杀由 START_STICKY + 开机广播兜底。
        // 每分钟常驻模式才排整分闹钟（该模式本身以耗电换准点刷新）。
        if (lowPowerEvents()) {
            // 从「每分钟常驻」切回事件模式时，必须取消已排的整分闹钟，否则它还会再唤醒一次
            try {
                android.app.AlarmManager am =
                        (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                if (am != null) {
                    Intent ci = new Intent(this, FrameService.class);
                    ci.setAction(ACTION_TICK);
                    android.app.PendingIntent cpi = android.app.PendingIntent.getService(this, 1001, ci,
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                    | android.app.PendingIntent.FLAG_IMMUTABLE);
                    am.cancel(cpi);
                    BackScreen.log(this, "alarm cancelled (event mode)");
                }
            } catch (Throwable ignored) {
            }
            return;
        }
        try {
            android.app.AlarmManager am =
                    (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
            if (am == null) return;
            long now = System.currentTimeMillis();
            long next = (now / 60000L + 1) * 60000L + 300L;
            BackScreen.log(FrameService.this, "scheduleAlarm api=" + android.os.Build.VERSION.SDK_INT
                    + " useClock=" + (android.os.Build.VERSION.SDK_INT >= 21) + " next=" + next);
            Intent i = new Intent(this, FrameService.class);
            i.setAction(ACTION_TICK);
            android.app.PendingIntent pi = android.app.PendingIntent.getService(this, 1001, i,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                            | android.app.PendingIntent.FLAG_IMMUTABLE);
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                // 闹钟时钟：Doze 下准时触发 + 后台启动前台服务豁免（核心修复）
                //
                // showIntent 刻意**不再指向 MainActivity**（v9.62）：
                // ① 指向 Activity 会让系统把它当成用户闹钟，状态栏常驻「闹钟」图标；
                // ② 部分 ROM 在闹钟触发时允许后台拉起 showIntent 里的 Activity，
                //    会在夜里把用户的主屏点亮（这正是本应用明确要避免的行为）。
                // 现在指向本服务的一个 PendingIntent：即便被系统投递，也只是触发一次补推，不会弹界面。
                Intent show = new Intent(this, FrameService.class);
                show.setAction(ACTION_PUSH_NOW);
                android.app.PendingIntent sip = android.app.PendingIntent.getService(this, 2001, show,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                | android.app.PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new android.app.AlarmManager.AlarmClockInfo(next, sip), pi);
            } else {
                am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, next, pi);
            }
        } catch (Throwable t) {
            try {
                android.app.AlarmManager am =
                        (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                Intent i = new Intent(this, FrameService.class);
                i.setAction(ACTION_TICK);
                android.app.PendingIntent pi = android.app.PendingIntent.getService(this, 1001, i,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                | android.app.PendingIntent.FLAG_IMMUTABLE);
                if (am != null) am.set(android.app.AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + 60000L, pi);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        stopHeartbeat();
        stopKeepAwake();
        stopMinuteTick();
        stopBackUpTick();
        try {
            if (keepAliveView != null) {
                android.view.WindowManager wm =
                        (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
                if (wm != null) wm.removeViewImmediate(keepAliveView);
                keepAliveView = null;
            }
        } catch (Throwable ignored) { }
        try {
            android.app.AlarmManager am =
                    (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
            Intent i = new Intent(this, FrameService.class);
            i.setAction(ACTION_TICK);
            android.app.PendingIntent pi = android.app.PendingIntent.getService(this, 1001, i,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                            | android.app.PendingIntent.FLAG_IMMUTABLE);
            if (am != null) am.cancel(pi);
        } catch (Throwable ignored) {
        }
        try {
            if (sm != null) {
                if (sigMotion != null) sm.cancelTriggerSensor(trigger, sigMotion);
                sm.unregisterListener(accelListener);
            }
        } catch (Throwable ignored) {
        }
        if (gameWl != null) {
            try { if (gameWl.isHeld()) gameWl.release(); } catch (Throwable ignored) { }
        }
        handler.removeCallbacksAndMessages(null);
        stopOrientationSensing();
        try {
            if (screenOn != null) unregisterReceiver(screenOn);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void doPush() {
        doPush(false);
    }

    /** force=true：绕过「内容未变则跳过」去重，强制推一次。
     *  用于「检测到移动 → 点亮背屏并刷新一次」——即使当前分钟内容与上次相同，
     *  也要真推一帧，确保背屏被点亮/刷新，符合"手机一动就显示当前时间电量"的预期。 */
    private void doPush(final boolean force) {
        // 游戏模式下不推送时钟帧
        if (gameMode) return;
        // 非 clock 模式下背屏内容由动效引擎或系统动画接管，不推时钟帧
        if (!"clock".equals(prefs.contentMode)) return;
        // 仅在「点阵屏推送」开启时才推帧（本应用只控制背屏，不再有主屏推送）。
        if (!pushActive()) return;
        // 推帧合流（v9.60）：非强制帧 5 秒内只发起一次。翻面/运动等 force 帧直接穿透，
        // 保证「翻到背面立刻刷新」这条核心体验不被节流影响。
        if (!force) {
            synchronized (pushGate) {
                long nowMs = System.currentTimeMillis();
                if (nowMs - lastPushStartAt < 5000L) {
                    BackScreen.log(this, "push coalesced (dense triggers)");
                    return;
                }
                lastPushStartAt = nowMs;
            }
        }
        // 常驻服务的 tick 跑在主线程，网络请求必须挪到工作线程
        new Thread(new Runnable() {
            public void run() {
                android.os.PowerManager.WakeLock wl = null;
                try {
                    android.os.PowerManager pm =
                            (android.os.PowerManager) getSystemService(POWER_SERVICE);
                    if (pm != null) {
                        wl = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,
                                "dotmatrix:push");
                        wl.acquire(20000);
                    }
                } catch (Throwable ignored) {
                }
                try {
                    prefs = new Prefs(FrameService.this);
                    int level = Clock.battery(FrameService.this);
                    if (level >= 0) {
                        lastLevel = level;
                    } else {
                        // 读失败：复用上次成功值（可能是 -1），并记录，不再伪装 50%
                        level = lastLevel >= 0 ? lastLevel : -1;
                        BackScreen.log(FrameService.this, "batt read fail, reuse=" + level);
                    }
                    String timeStr = Clock.hhmm();
                    Integer temp = prefs.weatherTemp == Integer.MIN_VALUE ? null : prefs.weatherTemp;
                    // 本应用只控制背屏：正面朝上时背屏朝下不可见，推帧还可能带亮主屏 AOD —— 直接跳过。
                    // 只有翻到背面（背屏可见）才推送；翻面那一帧由 onFaceChanged 强制触发（v9.50）。
                    // 「每分钟常驻」是用户显式要求的后台刷新，必须忽略朝向闸门：
                    // 手机正面朝上平放是最常见姿态，若照旧 skip，整分心跳全部被吃掉，
                    // 后台时间永远停在最后一次推帧（v9.58）。
                    // 推帧本身不点亮屏，只是把持久的自定义帧刷新成当前时间，不会误亮屏。
                    // force 帧（显著运动/翻面唤醒）同样放行：冻结时 faceState 会陈旧地停在 FRONT_UP。
                    final boolean minuteMode = "minute".equals(prefs.pushMode);
                    if (faceState == FACE_FRONT_UP && !force && !minuteMode) {
                        BackScreen.log(FrameService.this, "face front-up, back screen invisible, skip");
                        return;
                    }
                    // 点阵屏推送开关
                    if (!prefs.backPushEnabled) {
                        BackScreen.log(FrameService.this, "back push disabled, skip");
                        return;
                    }
                    // 推背屏点阵
                    int[] f = Engine.clockAuto(prefs.clockTemplate, timeStr,
                            prefs.timeBright, prefs.battBright, level, temp,
                            Engine.kindOf(prefs.weatherText), prefs.nightMode);
                    BackScreen.log(FrameService.this, "frame tpl=" + prefs.clockTemplate
                            + " time=" + timeStr + " batt=" + level
                            + " tB=" + prefs.timeBright + " bB=" + prefs.battBright);
                    // 去重：与上一成功帧完全相同则跳过，避免晃动/亮灭屏/追帧在整分之间重复推同一帧
                    // （背屏仍显示旧帧，内容没变无需重推；降限流压力 + 省电）
                    if (!force && lastClockFrame != null && lastClockOk
                            && Arrays.equals(lastClockFrame, f)) {
                        BackScreen.log(FrameService.this, "clock unchanged, skip");
                        return;
                    }
                    BackScreen.R r = BackScreen.push(FrameService.this, f);
                    lastPushAt = System.currentTimeMillis();
                    lastResult = r.msg;
                    if (r.ok) {
                        failStreak = 0;
                        updateNotification(Str.t("已上屏 ") + Clock.hhmm());
                    } else {
                        failStreak++;
                        updateNotification(Str.t("等待通道 ") + Clock.hhmm() + " · " + shortMsg(r.msg));
                    }
                    lastClockOk = r.ok;
                    if (r.ok) lastClockFrame = f.clone();
                } catch (Throwable t) {
                    failStreak++;
                    lastResult = t.getClass().getSimpleName();
                    updateNotification(Str.t("推送异常 ") + shortMsg(lastResult));
                } finally {
                    try {
                        if (wl != null && wl.isHeld()) wl.release();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }).start();
    }

    // 主屏推送功能已移除（v9.47）：本应用只控制背屏点阵屏。

    private String shortMsg(String s) {
        if (s == null) return "";
        int p = s.indexOf('：');
        if (p > 0) return s.substring(0, p);
        int q = s.indexOf(": ");
        return q > 0 ? s.substring(0, q) : s;
    }

    /** 通知到达的提醒帧：与事件推送同一条工作线程/日志路径，只是帧来源不同。
     *  agent 模式不推自定义帧；anim 模式暂停 30 秒让提醒帧停留，之后自动恢复。
     *  游戏模式完全勿扰：提醒帧不上屏，也不许 30 秒后的动效复活动作踩进游戏。 */
    private void pushRemind(final String app, final String title) {
        if (gameMode) return;   // 游戏勿扰：任何通知不打断游戏画面
        String mode = new Prefs(this).contentMode;
        if ("agent".equals(mode)) return;
        final boolean resumeAnim = "anim".equals(mode);
        if (resumeAnim) stopAnim();
        if (System.currentTimeMillis() - lastPushAt < 2500 && !resumeAnim) return;
        new Thread(new Runnable() {
            public void run() {
                try {
                    int[] f = Remind.frame(FrameService.this, app, title);
                    BackScreen.log(FrameService.this, "remind app=" + app);
                    BackScreen.R r = BackScreen.push(FrameService.this, f);
                    lastPushAt = System.currentTimeMillis();
                    lastResult = r.msg;
                    if (r.ok) {
                        failStreak = 0;
                        updateNotification(Str.t("已上屏 ") + Clock.hhmm());
                    } else {
                        failStreak++;
                        updateNotification(Str.t("等待通道 ") + Clock.hhmm() + " · " + shortMsg(r.msg));
                    }
                } catch (Throwable t) {
                    failStreak++;
                    lastResult = t.getClass().getSimpleName();
                    BackScreen.log(FrameService.this, "remind fail: " + t);
                } finally {
                    if (resumeAnim) {
                        // 让提醒帧停留 30 秒，之后恢复动效播放
                        handler.postDelayed(new Runnable() {
                            public void run() {
                                Prefs p = new Prefs(FrameService.this);
                                if (gameMode) return;   // 等待期间进了游戏：动效不得复活
                                if ("anim".equals(p.contentMode)) startAnim(p.animName);
                            }
                        }, 30000L);
                    }
                }
            }
        }).start();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CH_ID, Str.t("背屏刷新"), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification(String text) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, CH_ID);
        else b = new Notification.Builder(this);
        b.setContentTitle(Str.t("背屏工坊"))
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true);
        // 通道被拒（401 = key 未登记）且钥匙组件已装：多半是「装了没启动过」。
        // 给一个「去登记」按钮，点按即拉起组件完成登记——点通知属于前台行为，不受后台启动限制。
        if (text != null && text.contains("401") && KeyHost.installed(this)) {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(KeyHost.PKG);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                            this, 2002, i,
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                    | android.app.PendingIntent.FLAG_IMMUTABLE);
                    b.addAction(android.R.drawable.ic_menu_manage, Str.t("去登记"), pi);
                }
            } catch (Throwable ignored) {
            }
        }
        return b.build();
    }

    private void updateNotification(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NID, buildNotification(text));
        } catch (Throwable ignored) {
        }
    }
}
