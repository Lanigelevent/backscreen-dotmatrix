package com.amoo.backscreen;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

/** 崩溃记录：把未捕获异常写进应用专属外部目录，便于外部读取定位。 */
public final class Crash {

    private static volatile boolean installed = false;

    public static void install(final Context c) {
        if (installed) return;
        installed = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    File dir = c.getExternalFilesDir(null);
                    if (dir == null) dir = c.getCacheDir();
                    File f = new File(dir, "crash.log");
                    FileOutputStream out = new FileOutputStream(f, false);
                    // 头部带版本号：多版本排查时不用再猜装的是哪一版
                    String ver = "";
                    try {
                        android.content.pm.PackageInfo pi = c.getPackageManager()
                                .getPackageInfo(c.getPackageName(), 0);
                        ver = "v" + pi.versionName + "(" + pi.versionCode + ") ";
                    } catch (Throwable ignored) {
                    }
                    String head = ver + "thread=" + t.getName() + " time=" + System.currentTimeMillis() + "\n";
                    out.write((head + sw.toString()).getBytes("UTF-8"));
                    out.close();
                } catch (Throwable ignored) {
                }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }
}
