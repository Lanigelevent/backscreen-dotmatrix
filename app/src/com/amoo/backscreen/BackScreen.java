package com.amoo.backscreen;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.provider.MediaStore;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 背屏通道适配层。
 *
 * 现状：系统把背屏写入能力收在 com.android.settings 的 McpService 与
 * com.stepos.ailauncher 的 VoiceAbilityService 里，由 ACCESS_MCP_SERVICES 权限保护。
 * 本类只做三件事：能力探测、真实尝试、不可用时的明确降级。绝不伪造推送成功。
 */
public final class BackScreen {

    public static final String PERM = "com.stepos.mcp.sdk.permission.ACCESS_MCP_SERVICES";

    public static class R {
        public final boolean ok;
        public final String msg;

        R(boolean ok, String msg) {
            this.ok = ok;
            this.msg = msg;
        }
    }

    private BackScreen() {
    }

    /** 最近一次真实推帧成功的时刻（0 = 本次进程内还没成功过）。 */
    public static volatile long lastOkAt = 0;

    /**
     * 通道是否可用。
     *
     * v9.61 修正：旧实现判断 `ACCESS_MCP_SERVICES` 权限，那是 **signature 级**权限，
     * 本应用永远拿不到，所以恒定返回 false —— 多次把「钥匙正常、通道正常」误判成
     * 「通道不可用」，把排障带偏。
     *
     * 现在两级判定：① 最近 3 分钟内有过真实推帧成功 → 直接 true（零成本）；
     * ② 没有近期成功记录时做一次真实 `initialize` 握手探活，失败才返回 false。
     * 探活只在诊断路径调用（启动时写 diag），一次请求，不会影响推送主链路。
     */
    public static boolean channelReady(Context c) {
        long t = lastOkAt;
        if (t > 0 && System.currentTimeMillis() - t < 180000L) return true;
        return probeChannel(c);
    }

    /** 真实握手探活：能走到这里的调用必须接受一次网络往返。 */
    public static boolean probeChannel(Context c) {
        try {
            McpClient cli = client(c);
            McpClient.Result init = cli.initialize();
            return init.ok;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 推送一帧：391 个整数。通道不可用时返回失败并给出可执行的下一条路。 */
    public static McpClient client(Context c) {
        Prefs p = new Prefs(c);
        return new McpClient(p.mcpEndpoint, p.mcpKey);
    }

    /** 查背屏是否亮着：用于"被点亮时才推送"的判定。 */
    public static boolean screenIsOn(Context c) {
        try {
            McpClient cli = client(c);
            McpClient.Result init = cli.initialize();
            if (!init.ok) return false;
            McpClient.Result r = cli.displayInfo();
            if (!r.ok) return false;
            return r.text != null && r.text.contains("亮屏");
        } catch (Throwable t) {
            return false;
        }
    }

    /** 推帧：走本机能力通道。没配 key 就直接说清楚，不假装成功。 */
    public static R push(Context c, int[] frame) {
        if (frame == null || frame.length != M.N) {
            return new R(false, Str.t("帧长度不对：需要 ") + M.N + Str.t(" 个整数，实际 ")
                    + (frame == null ? 0 : frame.length));
        }
        Prefs p = new Prefs(c);
        if (p.mcpKey == null || p.mcpKey.trim().isEmpty()) {
            return new R(false, Str.t("能力通道未配置：填上 API key 才能推屏，已复制 BS1 到剪贴板"));
        }
        McpClient cli = new McpClient(p.mcpEndpoint, p.mcpKey);
        // 亮灭交给 FrameService 的 display_mode(auto/always) 与系统智能策略，这里只下发帧。
        // v9.52 曾在此每次 wake_up_back_screen，实测会破坏 auto 的自动熄灭 → 背屏常亮不更新；
        // v9.53 回退为更名前的链路（项目说明 §7.13：推帧本身会点亮，故必须靠模式与朝向闸门约束）。
        // 先直接推帧，省一次 initialize 往返；失败再补握手并重试一次
        McpClient.Result r = cli.pushFrame(frame);
        if (!r.ok) {
            // 401 = key 未登记/被吊销，429 = 平台 120/min 限流：两者重试都没有意义。
            // 旧实现在这里无条件 initialize + 重推，一次失败会放大成 3 个请求，
            // 翻面瞬间多条路径并发时形成 429 风暴，把真正要显示的那一帧冲掉（v9.51 修复）。
            if (r.text != null && (r.text.contains("401") || r.text.contains("429"))) {
                log(c, "push no-retry: " + r.text);
                return new R(false, r.text);
            }
            McpClient.Result init = cli.initialize();
            if (!init.ok) {
                log(c, "init fail: " + init.text);
                return new R(false, init.text);
            }
            r = cli.pushFrame(frame);
        }
        log(c, "push len=" + frame.length + " max=" + maxOf(frame)
                + " ok=" + r.ok + " msg=" + r.text);
        if (r.ok) lastOkAt = System.currentTimeMillis();
        return new R(r.ok, r.ok ? Str.t("已上屏") : r.text);
    }

    private static int maxOf(int[] f) {
        int m = 0;
        for (int v : f) if (v > m) m = v;
        return m;
    }

    /** 推送日志：统一走 LogSink（私有目录即时写 + 下载目录节流镜像）。 */
    public static void log(Context c, String line) {
        LogSink.append(c, line);
    }

    public static void copy(Context c, String text) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("BS1", text));
    }

    public static void share(Context c, String text) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(Intent.createChooser(i, "把这一帧交给可写背屏的应用")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) {
        }
    }

    /** 清除自定义帧：退出自定义帧模式，背屏回到系统 agent 状态显示（内置动画）。 */
    public static McpClient.Result clearFrame(Context c) {
        Prefs p = new Prefs(c);
        if (p.mcpKey == null || p.mcpKey.trim().isEmpty()) {
            return new McpClient.Result(false, Str.t("能力通道未配置：填上 API key 才能推屏，已复制 BS1 到剪贴板"));
        }
        McpClient cli = new McpClient(p.mcpEndpoint, p.mcpKey);
        McpClient.Result r = cli.callTool("clear_back_screen_frame", new org.json.JSONObject());
        if (!r.ok) {
            McpClient.Result init = cli.initialize();
            if (!init.ok) {
                log(c, "clear init fail: " + init.text);
                return new McpClient.Result(false, init.text);
            }
            r = cli.callTool("clear_back_screen_frame", new org.json.JSONObject());
        }
        log(c, "clear ok=" + r.ok);
        return r;
    }

    /** 生成通道诊断 JSON，用于定位第三方应用到底卡在哪一层 */
    public static String diag(Context c) {
        JSONObject root = new JSONObject();
        try {
            root.put("api", Build.VERSION.SDK_INT);
            root.put("model", Build.MODEL);
            root.put("pkg", c.getPackageName());
            try {
                PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                root.put("versionName", pi.versionName);
                root.put("versionCode", pi.versionCode);
            } catch (Throwable ignored) {
            }

            // 1) 关键权限的等级与授予状态
            JSONArray perms = new JSONArray();
            String[] names = {
                    PERM,
                    "com.stepos.ailauncher.permission.VOICE_ASSISTANT",
                    "com.stepos.aiengine.permission.AI_ENGINE_MANAGER_SERVICE"
            };
            for (String pn : names) {
                JSONObject o = new JSONObject();
                o.put("name", pn);
                try {
                    PermissionInfo pi = c.getPackageManager().getPermissionInfo(pn, 0);
                    int base = pi.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE;
                    String lv;
                    if (base == PermissionInfo.PROTECTION_NORMAL) lv = "normal";
                    else if (base == PermissionInfo.PROTECTION_DANGEROUS) lv = "dangerous";
                    else if (base == PermissionInfo.PROTECTION_SIGNATURE) lv = "signature";
                    else lv = String.valueOf(base);
                    o.put("level", lv);
                    o.put("owner", pi.packageName);
                } catch (Throwable t) {
                    o.put("level", "absent");
                }
                try {
                    o.put("granted", c.checkSelfPermission(pn) == PackageManager.PERMISSION_GRANTED);
                } catch (Throwable t) {
                    o.put("granted", false);
                }
                perms.put(o);
            }
            root.put("permissions", perms);

            // 2) 目标包里跟背屏相关的服务与组件
            JSONArray pkgs = new JSONArray();
            String[] targets = {"com.stepos.ailauncher", "com.android.settings", "com.stepos.aiengine"};
            for (String tp : targets) {
                JSONObject box = new JSONObject();
                box.put("pkg", tp);
                try {
                    PackageInfo fpi = c.getPackageManager().getPackageInfo(tp,
                            PackageManager.GET_SERVICES | PackageManager.GET_PROVIDERS);
                    box.put("visible", true);
                    JSONArray svcs = new JSONArray();
                    if (fpi.services != null) {
                        for (ServiceInfo si : fpi.services) {
                            if (si == null || si.name == null) continue;
                            String n = si.name.toLowerCase();
                            if (!(n.contains("back") || n.contains("mcp") || n.contains("ability")
                                    || n.contains("screen") || n.contains("panel"))) continue;
                            svcs.put(si.name + (si.exported ? " [exported]" : "")
                                    + (si.permission == null ? "" : " perm=" + si.permission));
                        }
                    }
                    box.put("services", svcs);
                } catch (Throwable t) {
                    box.put("visible", false);
                }
                pkgs.put(box);
            }
            root.put("packages", pkgs);

            // 3) 真正尝试绑定，看系统是否放行
            JSONArray binds = new JSONArray();
            String[][] pairs = {
                    {"com.android.settings", "com.android.settings.stepos.mcp.McpService"},
                    {"com.stepos.ailauncher", "com.stepos.ailauncher.agent.ability.VoiceAbilityService"}
            };
            for (String[] pr : pairs) {
                JSONObject b = new JSONObject();
                b.put("target", pr[0] + "/" + pr[1].substring(pr[1].lastIndexOf('.') + 1));
                try {
                    Intent it = new Intent();
                    it.setComponent(new ComponentName(pr[0], pr[1]));
                    final CountDownLatch latch = new CountDownLatch(1);
                    final boolean[] connected = {false};
                    ServiceConnection conn = new ServiceConnection() {
                        public void onServiceConnected(ComponentName n, IBinder binder) {
                            connected[0] = true;
                            latch.countDown();
                        }

                        public void onServiceDisconnected(ComponentName n) {
                        }
                    };
                    boolean issued = c.bindService(it, conn, Context.BIND_AUTO_CREATE);
                    b.put("issued", issued);
                    if (issued) {
                        boolean done = latch.await(1200, TimeUnit.MILLISECONDS);
                        b.put("connected", connected[0]);
                        b.put("timeout", !done);
                        try {
                            c.unbindService(conn);
                        } catch (Throwable ignored) {
                        }
                    } else {
                        b.put("connected", false);
                    }
                } catch (SecurityException se) {
                    b.put("connected", false);
                    b.put("error", "SecurityException");
                } catch (Throwable t) {
                    b.put("connected", false);
                    b.put("error", t.getClass().getSimpleName());
                }
                binds.put(b);
            }
            root.put("binds", binds);

            // 4) 是否存在可用的 SDK 类
            JSONArray classes = new JSONArray();
            String[] cls = {
                    "com.stepos.mcp.sdk.McpClient",
                    "com.stepos.mcp.sdk.McpService",
                    "com.stepos.mcp.sdk.IBackScreen",
                    "com.stepos.ailauncher.agent.ability.VoiceAbilityService"
            };
            for (String cn : cls) {
                JSONObject o = new JSONObject();
                o.put("name", cn);
                try {
                    Class.forName(cn);
                    o.put("found", true);
                } catch (Throwable t) {
                    o.put("found", false);
                }
                classes.put(o);
            }
            root.put("classes", classes);

            // 5) 直接向系统能力 provider 发起握手（MCP SDK 用的正是这个入口）
            JSONArray hs = new JSONArray();
            String[] paths = {"handshake", "", "info", "connection"};
            for (String path : paths) {
                android.net.Uri u = android.net.Uri.parse("content://com.stepos.ability.mcp/"
                        + path);
                // 5.1 query
                JSONObject q = new JSONObject();
                q.put("uri", u.toString());
                q.put("mode", "query");
                try {
                    android.database.Cursor cur = c.getContentResolver()
                            .query(u, null, null, null, null);
                    if (cur == null) {
                        q.put("result", "null cursor");
                    } else {
                        JSONArray rows = new JSONArray();
                        String[] cols = cur.getColumnNames();
                        q.put("columns", TextUtils.join(",", cols));
                        int n = 0;
                        while (cur.moveToNext() && n < 5) {
                            JSONObject row = new JSONObject();
                            for (int i = 0; i < cols.length; i++) {
                                row.put(cols[i], cur.getString(i));
                            }
                            rows.put(row);
                            n++;
                        }
                        q.put("rows", rows);
                        q.put("count", cur.getCount());
                        cur.close();
                    }
                } catch (Throwable t) {
                    q.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
                }
                hs.put(q);

                // 5.2 call：逐个试常见方法名
                String[] methods = {"handshake", "getConnectionInfo", "connect", "getInfo"};
                for (String m : methods) {
                    JSONObject o = new JSONObject();
                    o.put("uri", u.toString());
                    o.put("mode", "call:" + m);
                    try {
                        android.os.Bundle b = c.getContentResolver().call(u, m, null, null);
                        if (b == null) {
                            o.put("result", "null bundle");
                        } else {
                            JSONObject kv = new JSONObject();
                            for (String k : b.keySet()) {
                                kv.put(k, String.valueOf(b.get(k)));
                            }
                            o.put("bundle", kv);
                        }
                    } catch (Throwable t) {
                        o.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
                    }
                    hs.put(o);
                }
            }
            root.put("mcpProvider", hs);

            // 6) 枚举 provider 路径：看是否会为调用方签发 key
            JSONArray paths2 = new JSONArray();
            String[] cand = {"handshake", "key", "apikey", "api_key", "apiKey", "token",
                    "tokens", "auth", "credential", "credentials", "app", "apps",
                    "register", "issue", "issueKey", "getKey", "connect", "status",
                    "capabilities", "tools"};
            for (String pth : cand) {
                android.net.Uri u = android.net.Uri.parse("content://com.stepos.ability.mcp/" + pth);
                JSONObject o = new JSONObject();
                o.put("path", pth);
                try {
                    android.database.Cursor cur = c.getContentResolver()
                            .query(u, null, null, null, null);
                    if (cur == null) {
                        o.put("result", "null");
                    } else {
                        String[] cols = cur.getColumnNames();
                        o.put("columns", TextUtils.join(",", cols));
                        JSONArray rows = new JSONArray();
                        int n = 0;
                        while (cur.moveToNext() && n < 3) {
                            JSONObject row = new JSONObject();
                            for (int i = 0; i < cols.length; i++) row.put(cols[i], cur.getString(i));
                            rows.put(row);
                            n++;
                        }
                        o.put("rows", rows);
                        cur.close();
                    }
                } catch (Throwable t) {
                    o.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
                }
                paths2.put(o);
            }
            root.put("mcpPaths", paths2);

            // 7) handshake 带 projection，试试有没有隐藏列
            JSONObject proj = new JSONObject();
            try {
                android.net.Uri u = android.net.Uri.parse("content://com.stepos.ability.mcp/handshake");
                android.database.Cursor cur = c.getContentResolver().query(u,
                        new String[]{"*"}, null, null, null);
                if (cur != null) {
                    proj.put("columns", TextUtils.join(",", cur.getColumnNames()));
                    if (cur.moveToFirst()) {
                        JSONObject row = new JSONObject();
                        for (int i = 0; i < cur.getColumnCount(); i++) {
                            row.put(cur.getColumnName(i), cur.getString(i));
                        }
                        proj.put("row", row);
                    }
                    cur.close();
                }
            } catch (Throwable t) {
                proj.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
            }
            root.put("handshakeStar", proj);

            // 8) 通道实调：初始化 + 读状态 + 真推一帧（写进诊断，便于判定 key 是否自足）
            JSONObject ct = new JSONObject();
            try {
                Prefs cp = new Prefs(c);
                ct.put("hasKey", cp.mcpKey != null && !cp.mcpKey.trim().isEmpty());
                ct.put("endpoint", cp.mcpEndpoint);
                McpClient cli = new McpClient(cp.mcpEndpoint, cp.mcpKey);
                McpClient.Result init = cli.initialize();
                ct.put("initialize", init.ok ? "ok" : init.text);
                if (init.ok) {
                    McpClient.Result di = cli.displayInfo();
                    ct.put("displayInfo", di.ok ? di.text : di.text);
                    int lv = Clock.battery(c);
                    if (lv < 0) lv = 50;
                    Integer tp = cp.weatherTemp == Integer.MIN_VALUE ? null : cp.weatherTemp;
                    int[] f = Engine.clockAuto(cp.clockTemplate, Clock.hhmm(),
                            cp.timeBright, cp.battBright, lv, tp,
                            Engine.kindOf(cp.weatherText), cp.nightMode);
                    McpClient.Result pr = cli.pushFrame(f);
                    ct.put("push", pr.ok ? pr.text : pr.text);
                }
            } catch (Throwable t) {
                ct.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
            }
            root.put("channelTest", ct);

            root.put("keyHostInstalled", KeyHost.installed(c));
            // channelReady 的语义是「最近 3 分钟内有过真实推帧成功」；-1 表示本进程还没推过
            root.put("channelReady", channelReady(c));
            root.put("channelLastOkAgeS",
                    lastOkAt == 0 ? -1 : (System.currentTimeMillis() - lastOkAt) / 1000L);
            root.put("writtenAt", System.currentTimeMillis());
        } catch (Throwable t) {
            try {
                root.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return root.toString();
    }

    /** 把诊断结果落到 Download/backscreen-diag.json，便于外部读取 */
    public static String writeDiag(Context c) {
        String json = diag(c);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Uri col = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                // 先清掉同名旧文件，保证路径稳定
                try {
                    c.getContentResolver().delete(col,
                            MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                            new String[]{"backscreen-diag.json"});
                } catch (Throwable ignored) {
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, "backscreen-diag.json");
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = c.getContentResolver().insert(col, v);
                if (uri != null) {
                    OutputStream os = c.getContentResolver().openOutputStream(uri);
                    if (os != null) {
                        os.write(json.getBytes("UTF-8"));
                        os.close();
                        return "Download/backscreen-diag.json";
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            File dir = c.getExternalFilesDir(null);
            if (dir != null) {
                File out = new File(dir, "backscreen-diag.json");
                FileOutputStream fos = new FileOutputStream(out);
                fos.write(json.getBytes("UTF-8"));
                fos.close();
                return out.getAbsolutePath();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
