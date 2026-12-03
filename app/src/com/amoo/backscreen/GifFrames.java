package com.amoo.backscreen;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * GIF → 17×23 帧序列。
 *
 * 自带纯 Java GIF 解码（LZW + 透明色 + 延迟 + disposal），不依赖
 * android.graphics.Movie —— 该 API 在 Android 14+ 已废弃，Android 16 上
 * 实测只渲染首帧。块平均缩放到 17×23 后阈值二值化，连续相同帧去重。
 * 帧率上限由播放引擎统一约束（平台限流 120 次/分）。
 */
public final class GifFrames {

    public final List<int[]> frames = new ArrayList<int[]>();
    public final List<Long> durMs = new ArrayList<Long>();

    /** PC 测试调试：每个图像块的 LZW 索引流 */
    public static List<int[]> debugSeq = new ArrayList<int[]>();
    /** PC 测试调试：最后一帧的阈值前亮度格 */
    public static int[] debugLum = null;

    private GifFrames() {
    }

    /** 解码 GIF；失败返回 null。maxFrames 防止超长 GIF 撑爆内存。 */
    public static GifFrames decode(Context c, Uri uri, int maxFrames) {
        byte[] all = null;
        InputStream in = null;
        try {
            in = c.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream(16384);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            all = bo.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
        return decodeBytes(all, maxFrames, false);
    }

    /** 解码 assets 内的预制动画（灰度模式：亮度直出，不做二值化）。 */
    public static GifFrames decodeAsset(Context c, String assetPath, int maxFrames) {
        byte[] all = null;
        InputStream in = null;
        try {
            in = c.getAssets().open(assetPath);
            if (in == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream(8192);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            all = bo.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
        return decodeBytes(all, maxFrames, true);
    }

    /** 包内可见：供 PC 端往返测试直接调用（不依赖 Android 运行时）。 */
    static GifFrames decodeBytes(byte[] b, int maxFrames) {
        return decodeBytes(b, maxFrames, false);
    }

    /** gray=true：每格亮度直出（预制灰度动画用）；false：阈值二值化 + 抖动。 */
    private static GifFrames decodeBytes(byte[] b, int maxFrames, boolean gray) {
        try {
            if (b.length < 14 || b[0] != 'G' || b[1] != 'I' || b[2] != 'F') return null;
            int p = 6;
            int sw = u16(b, p), sh = u16(b, p + 2);
            int flags = b[p + 4] & 0xff;
            p += 7;
            int[] gct = null;
            if ((flags & 0x80) != 0) {
                int n = 2 << (flags & 7);
                gct = new int[n];
                for (int i = 0; i < n; i++) gct[i] = rgb(b, p + i * 3);
                p += n * 3;
            }
            GifFrames out = new GifFrames();
            int[] canvas = new int[sw * sh];          // 当前画布（ARGB）
            int prevLeft = 0, prevTop = 0, prevW = 0, prevH = 0, prevDisposal = 0;
            boolean hasPrev = false;
            int transparent = -1, disposal = 0;
            long delay = 100;
            long lastSig = -1;

            while (p < b.length && out.frames.size() < maxFrames) {
                int blk = b[p++] & 0xff;
                if (blk == 0x3B) break;
                if (blk == 0x21) {
                    int label = b[p++] & 0xff;
                    if (label == 0xF9) {
                        int sz = b[p++] & 0xff;
                        int packed = b[p] & 0xff;
                        transparent = ((packed & 1) != 0) ? (b[p + 3] & 0xff) : -1;
                        disposal = (packed >> 1) & 7;
                        delay = Math.max(20, u16(b, p + 1) * 10L);
                        p += sz;
                        p++;    // 子块终止符
                    } else {
                        while (p < b.length) {
                            int sz = b[p++] & 0xff;
                            if (sz == 0) break;
                            p += sz;
                        }
                    }
                } else if (blk == 0x2C) {
                    int ix = u16(b, p), iy = u16(b, p + 2);
                    int iw = u16(b, p + 4), ih = u16(b, p + 6);
                    int pf = b[p + 6] & 0xff;
                    p += 9;
                    int[] pal = gct;
                    if ((pf & 0x80) != 0) {
                        int n = 2 << (pf & 7);
                        pal = new int[n];
                        for (int i = 0; i < n; i++) pal[i] = rgb(b, p + i * 3);
                        p += n * 3;
                    }
                    int minCode = b[p++] & 0xff;
                    ByteArrayOutputStream lzw = new ByteArrayOutputStream();
                    while (p < b.length) {
                        int sz = b[p++] & 0xff;
                        if (sz == 0) break;
                        lzw.write(b, p, sz);
                        p += sz;
                    }
                    // 上一帧 disposal=2：渲染新帧前先把旧帧区域抹成黑
                    if (hasPrev && prevDisposal == 2) {
                        for (int y = prevTop; y < prevTop + prevH && y < sh; y++)
                            for (int x = prevLeft; x < prevLeft + prevW && x < sw; x++)
                                canvas[y * sw + x] = 0;
                    }
                    int[] idx = lzwDecode(lzw.toByteArray(), minCode, iw * ih);
                    boolean interlaced = (pf & 0x40) != 0;
                    for (int row = 0; row < ih; row++) {
                        int dy = interlaced ? deinterlaceRow(row, ih) : row;
                        int y = iy + dy;
                        if (y < 0 || y >= sh) continue;
                        for (int x = 0; x < iw; x++) {
                            int v = idx[row * iw + x];
                            int xx = ix + x;
                            if (xx < 0 || xx >= sw) continue;
                            if (v == transparent || v >= pal.length) continue;
                            canvas[y * sw + xx] = pal[v];
                        }
                    }
                    int[] f = gray ? sampleGray(canvas, sw, sh)
                            : sampleThreshold(canvas, sw, sh, 128);
                    debugSeq.add(idx.clone());   // PC 测试调试用
                    long sig = sigOf(f);
                    if (sig != lastSig) {
                        out.frames.add(f);
                        out.durMs.add(Math.max(500, delay));
                        lastSig = sig;
                    }
                    hasPrev = true;
                    prevLeft = ix; prevTop = iy; prevW = iw; prevH = ih;
                    prevDisposal = disposal;
                }
                // 其余块类型（0x00 等）直接跳过
            }
            if (out.frames.isEmpty()) return null;
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int deinterlaceRow(int row, int h) {
        int[] pass = {0, 4, 2, 1};
        int[] step = {8, 8, 4, 2};
        int acc = 0;
        for (int i = 0; i < 4; i++) {
            int rows = (h - pass[i] + step[i] - 1) / step[i];
            if (rows < 0) rows = 0;
            if (row < acc + rows) return pass[i] + (row - acc) * step[i];
            acc += rows;
        }
        return row;
    }

    // ---- LZW 解码 ----

    /** 包内可见：供 PC 端 LZW 隔离测试。 */
    static int[] lzwDecode(byte[] data, int minCode, int maxPixels) {
        int clear = 1 << minCode;
        int eoi = clear + 1;
        int[] prefix = new int[4096];
        byte[] suffix = new byte[4096];
        int next = eoi + 1;
        int codeSize = minCode + 1;
        int[] out = new int[maxPixels];
        int op = 0;
        int prev = -1;
        int bitPos = 0;
        byte[] stack = new byte[4096];
        int totalBits = data.length * 8;

        while (op < maxPixels) {
            if (bitPos + codeSize > totalBits) break;
            int code = 0;
            for (int i = 0; i < codeSize; i++) {
                int byi = bitPos >> 3;
                code |= ((data[byi] >> (bitPos & 7)) & 1) << i;
                bitPos++;
            }
            if (code == clear) {
                next = eoi + 1;
                codeSize = minCode + 1;
                prev = -1;
                continue;
            }
            if (code == eoi) break;
            if (code > next) break;   // 损坏流保护

            int sp = 0;
            int first;
            if (code == next && prev >= 0) {
                // KwKwK：串 = 前一串 + 前一串首字符；先写全前一串，再补首字符
                int t = prev;
                while (t >= clear + 2) {
                    stack[sp++] = suffix[t];
                    t = prefix[t];
                    if (sp >= 4090) break;
                }
                stack[sp++] = (byte) t;          // 前一串首字符（栈顶）
                first = t;
                for (int i = sp - 1; i >= 0 && op < maxPixels; i--) out[op++] = stack[i] & 0xff;
                if (op < maxPixels) out[op++] = first & 0xff;
            } else {
                int t = code;
                while (t >= clear + 2) {
                    stack[sp++] = suffix[t];
                    t = prefix[t];
                    if (sp >= 4090) break;
                }
                stack[sp++] = (byte) t;
                first = t;
                for (int i = sp - 1; i >= 0 && op < maxPixels; i--) out[op++] = stack[i] & 0xff;
            }
            if (prev >= 0 && next < 4096) {
                prefix[next] = prev;
                suffix[next] = (byte) first;
                next++;
                if (next == (1 << codeSize) && codeSize < 12) codeSize++;
            }
            prev = code;
        }
        return out;
    }

    private static int u16(byte[] b, int p) {
        return (b[p] & 0xff) | ((b[p + 1] & 0xff) << 8);
    }

    private static int rgb(byte[] b, int p) {
        return 0xFF000000 | ((b[p] & 0xff) << 16) | ((b[p + 1] & 0xff) << 8) | (b[p + 2] & 0xff);
    }

    /** 灰度模式：块平均亮度直出（0-255），供预制灰度动画。 */
    private static int[] sampleGray(int[] px, int sw, int sh) {
        int[] f = M.blank();
        int sx = Math.max(1, sw / M.W), sy = Math.max(1, sh / M.H);
        for (int cy = 0; cy < M.H; cy++) {
            for (int cx = 0; cx < M.W; cx++) {
                long sum = 0;
                int n = 0;
                int x0 = cx * sx, y0 = cy * sy;
                for (int y = y0; y < y0 + sy && y < sh; y++) {
                    int row = y * sw;
                    for (int x = x0; x < x0 + sx && x < sw; x++) {
                        int v = px[row + x];
                        sum += 0.299 * ((v >> 16) & 0xff) + 0.587 * ((v >> 8) & 0xff) + 0.114 * (v & 0xff);
                        n++;
                    }
                }
                f[cy * M.W + cx] = n > 0 ? (int) (sum / n) : 0;
            }
        }
        return f;
    }

    /** 任意尺寸 ARGB 画布 → 17×23 块平均 + Bayer 4×4 有序抖动二值化（渐变更自然）。 */
    private static int[] sampleThreshold(int[] px, int sw, int sh, int thr) {
        int[][] bayer = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
        int[] f = M.blank();
        int sx = Math.max(1, sw / M.W), sy = Math.max(1, sh / M.H);
        int[] lum = new int[M.N];
        for (int cy = 0; cy < M.H; cy++) {
            for (int cx = 0; cx < M.W; cx++) {
                long sum = 0;
                int n = 0;
                int x0 = cx * sx, y0 = cy * sy;
                for (int y = y0; y < y0 + sy && y < sh; y++) {
                    int row = y * sw;
                    for (int x = x0; x < x0 + sx && x < sw; x++) {
                        int v = px[row + x];
                        sum += 0.299 * ((v >> 16) & 0xff) + 0.587 * ((v >> 8) & 0xff) + 0.114 * (v & 0xff);
                        n++;
                    }
                }
                int v = n > 0 ? (int) (sum / n) : 0;
                lum[cy * M.W + cx] = v;
                int dv = (bayer[cy & 3][cx & 3] - 7) * 6;
                f[cy * M.W + cx] = (v + dv) >= thr ? 255 : 0;
            }
        }
        debugLum = lum;
        return f;
    }

    private static long sigOf(int[] f) {
        long h = 17;
        for (int v : f) h = h * 31 + v;
        return h;
    }
}
