package com.amoo.backscreen;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 只读内容提供者：把内嵌钥匙组件（作品包）以 content:// 形式交给系统安装器。
 *
 * 为什么不直接用 file:// —— Android 7 起禁止跨应用暴露 file URI；
 * 这里自带一个极简 provider，避免为一个功能引入整套 support 库。
 */
public class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "com.amoo.backscreen.apk";
    public static final String NAME = "keyhost.apk";

    /** 定位钥匙组件文件：优先内嵌资源（分发包形态），其次本应用专属外部目录（开发期旁路）。 */
    public static java.io.File locate(Context c) {
        // 1) assets 内嵌
        try {
            InputStream in = c.getAssets().open(NAME);
            java.io.File f = new java.io.File(c.getCacheDir(), NAME);
            if (!f.exists() || f.length() < 1024 * 1024) {
                FileOutputStream out = new FileOutputStream(f);
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.close();
            }
            in.close();
            if (f.length() > 1024 * 1024) return f;
        } catch (Throwable ignored) {
        }
        // 2) 应用专属外部目录
        try {
            java.io.File ext = new java.io.File(c.getExternalFilesDir(null), NAME);
            if (ext.exists() && ext.length() > 1024 * 1024) return ext;
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static java.io.File ensureFile(Context c) {
        return locate(c);
    }

    public static Uri uri() {
        return Uri.parse("content://" + AUTHORITY + "/" + NAME);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) {
        File f = ensureFile(getContext());
        if (f == null || !f.exists()) return null;
        try {
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public String getType(Uri u) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri u, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) {
        return 0;
    }
}
