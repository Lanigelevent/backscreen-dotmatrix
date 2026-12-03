package com.amoo.backscreen;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 通知监听：抓取微信 / QQ / 短信等应用的通知，供点阵屏做提醒。
 *
 * 说明：只读取通知的标题与正文，不读取聊天数据库；需要用户在系统设置里
 * 手动开启「通知使用权」才会生效，未授权时本服务不会被启动。
 */
public class NotificationWatcher extends NotificationListenerService {

    public static final int MAX_EVENTS = 30;

    public static class Event {
        public long at;
        public String pkg = "";
        public String app = "";
        public String title = "";
        public String text = "";
    }

    private static final List<Event> EVENTS = Collections.synchronizedList(new ArrayList<Event>());
    private static long seq = 0;

    /** 需要抓取的应用包名 -> 显示名 */
    private static String appLabelOf(String pkg) {
        if (pkg == null) return "";
        if (pkg.equals("com.tencent.mm")) return "微信";
        if (pkg.equals("com.tencent.mobileqq")) return "QQ";
        if (pkg.equals("com.tencent.tim")) return "TIM";
        if (pkg.equals("com.android.mms") || pkg.contains("messaging") || pkg.contains("sms")) return "短信";
        if (pkg.contains("dialer") || pkg.contains("incallui") || pkg.contains("telecom")) return "电话";
        if (pkg.contains("dingtalk")) return "钉钉";
        if (pkg.contains("feishu") || pkg.contains("lark")) return "飞书";
        if (pkg.contains("wecom") || pkg.contains("work") && pkg.contains("weixin")) return "企业微信";
        int dot = pkg.lastIndexOf('.');
        return dot >= 0 && dot + 1 < pkg.length() ? pkg.substring(dot + 1) : pkg;
    }

    private static boolean shouldCapture(String pkg) {
        if (pkg == null) return false;
        String label = appLabelOf(pkg);
        return label.equals("微信") || label.equals("QQ") || label.equals("TIM")
                || label.equals("短信") || label.equals("电话") || label.equals("钉钉")
                || label.equals("飞书") || label.equals("企业微信");
    }

    public static void addEvent(String pkg, String title, String text) {
        Event e = new Event();
        e.at = System.currentTimeMillis();
        e.pkg = pkg == null ? "" : pkg;
        e.app = appLabelOf(pkg);
        e.title = title == null ? "" : title.trim();
        e.text = text == null ? "" : text.trim();
        if (e.title.isEmpty() && e.text.isEmpty()) return;
        EVENTS.add(0, e);
        while (EVENTS.size() > MAX_EVENTS) EVENTS.remove(EVENTS.size() - 1);
        seq++;
    }

    /** 供界面读取的只读快照 */
    public static List<Event> snapshot() {
        List<Event> out;
        synchronized (EVENTS) {
            out = new ArrayList<Event>(EVENTS);
        }
        return out;
    }

    public static void clear() {
        EVENTS.clear();
    }

    public static String eventsJson() {
        JSONArray arr = new JSONArray();
        synchronized (EVENTS) {
            for (Event e : EVENTS) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("at", e.at);
                    o.put("pkg", e.pkg);
                    o.put("app", e.app);
                    o.put("title", e.title);
                    o.put("text", e.text);
                    arr.put(o);
                } catch (Exception ignored) { }
            }
        }
        JSONObject root = new JSONObject();
        try {
            root.put("seq", seq);
            root.put("events", arr);
        } catch (Exception ignored) { }
        return root.toString();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            String pkg = sbn.getPackageName();
            if (!shouldCapture(pkg)) return;
            Notification n = sbn.getNotification();
            if (n == null) return;
            Bundle ex = n.extras;
            if (ex == null) return;
            CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence c = ex.getCharSequence(Notification.EXTRA_TEXT);
            if (c == null) c = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
            addEvent(pkg, t == null ? "" : t.toString(), c == null ? "" : c.toString());
            // 通知往往会点亮背屏，此时补推一帧；带上事件信息，
            // 服务在「新提醒自动显示」开启时改为推送这条提醒的提醒帧
            try {
                android.content.Intent i = new android.content.Intent(FrameService.ACTION_PUSH_NOW)
                        .setPackage(getPackageName());
                i.putExtra("app", appLabelOf(pkg));
                i.putExtra("title", t == null ? "" : t.toString());
                sendBroadcast(i);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) { }
    }
}
