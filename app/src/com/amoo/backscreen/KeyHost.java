package com.amoo.backscreen;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

/**
 * 钥匙组件（作品包）的安装与状态检查。
 *
 * 背景：偏屏能力通道只认平台登记过的作品实例签发的 key。登记由系统的包安装流程完成，
 * 与调用方无关。所以分发时把那份作品包内嵌在主程序里，首次启动引导用户装一次，
 * 之后主程序就能用这把 key 直连本机能力通道。
 */
public final class KeyHost {

    /** 提供 key 的作品包。 */
    public static final String PKG = "com.stepx.aiapp.p9c9b09560486";

    public static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 本应用是否被允许安装未知来源应用。 */
    public static boolean canInstall(Context c) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                return c.getPackageManager().canRequestPackageInstalls();
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    public static void openInstallPermission(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    /** 拉起系统安装器安装内嵌的钥匙组件。返回是否成功发起。 */
    public static boolean install(Context c) {
        if (ApkProvider.ensureFile(c) == null) return false;
        // 首选 PackageInstaller 会话：应用自己把 APK 流写进安装会话，
        // 不依赖安装器读取 content://（实测 OEM 安装器对 content APK 会「解析软件包时出现问题」）。
        // 会话提交后系统仍会弹用户确认框；结果由 InstallStatus 接收。
        try {
            if (sessionInstall(c)) return true;
        } catch (Throwable t) {
            BackScreen.log(c, "session install fail: " + t);
        }
        // 兜底：老式 VIEW 意图（部分系统支持 content APK）
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(ApkProvider.uri(), "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** PackageInstaller 会话安装：写流 → fsync → commit（状态回调 InstallStatus）。 */
    private static boolean sessionInstall(Context c) throws Exception {
        java.io.File f = ApkProvider.ensureFile(c);
        if (f == null) return false;
        android.content.pm.PackageInstaller pi =
                c.getPackageManager().getPackageInstaller();
        android.content.pm.PackageInstaller.SessionParams sp =
                new android.content.pm.PackageInstaller.SessionParams(
                        android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int id = pi.createSession(sp);
        android.content.pm.PackageInstaller.Session s = pi.openSession(id);
        try {
            java.io.InputStream in = new java.io.FileInputStream(f);
            java.io.OutputStream out = s.openWrite(ApkProvider.NAME, 0, f.length());
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            s.fsync(out);
            out.close();
            in.close();
        } catch (Throwable t) {
            try { s.abandon(); } catch (Throwable ignored) { }
            throw t instanceof Exception ? (Exception) t : new Exception(t);
        }
        Intent status = new Intent(InstallStatus.ACTION).setPackage(c.getPackageName());
        android.app.PendingIntent p = android.app.PendingIntent.getBroadcast(
                c, 3003, status,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                        | android.app.PendingIntent.FLAG_IMMUTABLE);
        s.commit(p.getIntentSender());
        s.close();
        return true;
    }

    /** 打开钥匙组件一次完成登记。登记发生在「启动」而非「安装」，装完必须拉起一次。 */
    public static boolean launch(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 把内嵌安装包复制到系统「下载」目录，返回 MediaStore URI（供系统安装器直接打开）。
     *  总是 insert 新条目（MediaStore 遇同名会自动改名）——别人名下的旧文件改不动。 */
    public static android.net.Uri exportToDownload(Context c) {
        java.io.InputStream in = null;
        java.io.OutputStream os = null;
        try {
            java.io.File f = ApkProvider.ensureFile(c);
            if (f == null) return null;
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, ApkProvider.NAME);
            v.put(android.provider.MediaStore.Downloads.MIME_TYPE,
                    "application/vnd.android.package-archive");
            android.net.Uri target = c.getContentResolver().insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (target == null) return null;
            in = new java.io.FileInputStream(f);
            os = c.getContentResolver().openOutputStream(target, "wt");
            if (os == null) return null;
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            os.flush();
            return target;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (os != null) os.close(); } catch (Throwable ignored) { }
        }
    }

    /** 用下载目录里的 MediaStore URI 拉系统安装器（从 Activity 上下文调用）。
     *  文件管理器装包走的就是这条路；我们的 ApkProvider 流会被解析失败，故不直供。 */
    public static boolean openDownloadInstaller(Activity a) {
        try {
            android.net.Uri u = exportToDownload(a);
            if (u == null) return false;
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(i);
            return true;
        } catch (Throwable t) {
            BackScreen.log(a, "download installer fail: " + t);
            return false;
        }
    }
}
