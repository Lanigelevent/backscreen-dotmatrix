package com.amoo.backscreen;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 时间与电量读取。 */
public final class Clock {

    /** SimpleDateFormat 不是线程安全的：界面线程和常驻服务线程会同时调用，
     *  共用同一个实例会算出错误的字符串（曾导致推送内容里的时间不对）。 */
    private static final ThreadLocal<SimpleDateFormat> F =
            new ThreadLocal<SimpleDateFormat>() {
                protected SimpleDateFormat initialValue() {
                    return new SimpleDateFormat("HH:mm", Locale.CHINA);
                }
            };

    private Clock() {
    }

    public static String hhmm() {
        return F.get().format(new Date());
    }

    public static int battery(Context c) {
        // 路径一：粘性广播（最准，带 scale）
        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent it = c.registerReceiver(null, f);
            if (it != null) {
                int level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) {
                    return Math.round(level * 100f / scale);
                }
            }
        } catch (Throwable ignored) {
        }
        // 路径二：BatteryManager 属性（后台受限时兜底，避免退化成固定值）
        try {
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (cap >= 0 && cap <= 100) return cap;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }
}
