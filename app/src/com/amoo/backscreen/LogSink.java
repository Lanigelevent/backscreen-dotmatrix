package com.amoo.backscreen;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 日志落盘：除了应用专属目录，再镜像一份到系统「下载」目录。
 *
 * 专属目录对普通文件管理器不可见，出问题时外部无法取到；下载目录里的这份
 * 是为了排查能拿到现场（只保留最近若干行，不含任何用户内容）。
 */
public final class LogSink {

    // 下载目录镜像文件名必须与 MediaStore 实际落盘名一致：MIME 为 text/plain 时
    // MediaStore 会把 `.log` 改成 `.txt`，若仍按旧名查询就永远查不到 → 每次镜像都新建一份
    // （实测 Download 里堆出 `backscreen-push.log (1).txt`）。故直接用 `.txt`（v9.61）。
    private static final String NAME = "backscreen-push.txt";
    private static final int KEEP = 120;
    /** 下载目录镜像的最小间隔：高频推送时不每条都写下载目录 */
    private static final long MIRROR_MIN_GAP = 20000L;
    private static final List<String> BUF = new ArrayList<String>();
    private static long lastMirrorAt = 0L;

    public static synchronized void append(Context c, String line) {
        String ts = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
                .format(new java.util.Date());
        String full = ts + " " + line;
        BUF.add(full);
        while (BUF.size() > KEEP) BUF.remove(0);

        // 1) 应用专属外部目录
        try {
            File dir = c.getExternalFilesDir(null);
            if (dir != null) {
                File f = new File(dir, "push.log");
                java.io.FileOutputStream out = new java.io.FileOutputStream(f, false);
                StringBuilder sb = new StringBuilder();
                for (String s : BUF) sb.append(s).append("\n");
                out.write(sb.toString().getBytes(java.nio.charset.Charset.forName("UTF-8")));
                out.close();
            }
        } catch (Throwable ignored) {
        }

        // 2) 系统下载目录（MediaStore，无需存储权限）：节流镜像；
        //    仅真正的失败行强制镜像。注意不能用中文关键词"错误/失败"——
        //    每条 MCP 成功响应都带 "errorMsg":null，会导致每帧都镜像、刷爆系统日志
        boolean force = line != null
                && (line.contains("ok=false") || line.contains("Exception")
                || line.contains("HTTP 4") || line.contains("HTTP 5")
                || line.contains("\"error\":{"));
        long now = System.currentTimeMillis();
        if (force || now - lastMirrorAt >= MIRROR_MIN_GAP) {
            lastMirrorAt = now;
            try {
                mirror(c);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void mirror(Context c) throws java.io.IOException {
        if (Build.VERSION.SDK_INT < 29) return;
        StringBuilder sb = new StringBuilder();
        for (String s : BUF) sb.append(s).append("\n");
        byte[] data = sb.toString().getBytes(java.nio.charset.Charset.forName("UTF-8"));

        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        Uri target = null;
        android.database.Cursor cur = c.getContentResolver().query(collection,
                new String[]{MediaStore.Downloads._ID},
                MediaStore.Downloads.DISPLAY_NAME + "=?", new String[]{NAME}, null);
        if (cur != null) {
            if (cur.moveToFirst()) {
                target = android.content.ContentUris.withAppendedId(collection, cur.getLong(0));
            }
            cur.close();
        }
        if (target == null) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, NAME);
            v.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
            target = c.getContentResolver().insert(collection, v);
        }
        if (target == null) return;
        OutputStream os = c.getContentResolver().openOutputStream(target, "wt");
        if (os == null) return;
        os.write(data);
        os.close();
    }
}
