package com.amoo.backscreen;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;

/** 图片 / 文字 → 17×23 点阵。内部按 6 倍超采样再块平均，避免锯齿。 */
public final class Img {

    public static final int SS = 6;

    /** 取景与明暗参数 */
    public static class P {
        public float scale = 1.0f;      // 100% - 300%
        public int dx = 0;              // -100 - 100
        public int dy = 0;
        public int rotate90 = 0;        // 0 / 1 / 2 / 3
        public boolean flipH = false;
        public boolean flipV = false;
        public int threshold = 128;     // 0-255
        public boolean autoThreshold = true;
        public int bright = 0;          // -100 - 100
        public float gamma = 1.0f;      // 0.5 - 2.5
        public boolean dither = true;
        public boolean gray = false;
        public boolean invert = false;
        public boolean sharpen = false;
        public boolean cropFill = true;

        public P copy() {
            P p = new P();
            p.scale = scale;
            p.dx = dx;
            p.dy = dy;
            p.rotate90 = rotate90;
            p.flipH = flipH;
            p.flipV = flipV;
            p.threshold = threshold;
            p.autoThreshold = autoThreshold;
            p.bright = bright;
            p.gamma = gamma;
            p.dither = dither;
            p.gray = gray;
            p.invert = invert;
            p.sharpen = sharpen;
            p.cropFill = cropFill;
            return p;
        }
    }

    private Img() {
    }

    public static int[] convert(Bitmap src, P p) {
        if (src == null) return M.blank();

        Bitmap rot = src;
        if (p.rotate90 % 4 != 0 || p.flipH || p.flipV) {
            Matrix m = new Matrix();
            m.postRotate(90 * (p.rotate90 % 4));
            m.postScale(p.flipH ? -1 : 1, p.flipV ? -1 : 1);
            rot = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
        }

        int gw = M.W * SS, gh = M.H * SS;
        Bitmap canvasBmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(canvasBmp);
        c.drawColor(Color.BLACK);

        float bw = rot.getWidth(), bh = rot.getHeight();
        // cropFill：按铺满画布的最大比例；否则按完整放入的最小比例
        float base = p.cropFill
                ? Math.max(gw / bw, gh / bh)
                : Math.min(gw / bw, gh / bh);
        float k = base * p.scale;
        float tx = (gw - bw * k) / 2f + p.dx * gw / 400f;
        float ty = (gh - bh * k) / 2f + p.dy * gh / 400f;
        Matrix dm = new Matrix();
        dm.postScale(k, k);
        dm.postTranslate(tx, ty);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(rot, dm, paint);

        double[][] cell = sample(canvasBmp);
        if (rot != src) rot.recycle();
        canvasBmp.recycle();

        if (p.sharpen) cell = unsharp(cell);

        int thr = p.autoThreshold ? otsu(cell) : p.threshold;
        return render(cell, p, thr);
    }

    private static double[][] sample(Bitmap bmp) {
        int[] px = new int[bmp.getWidth() * bmp.getHeight()];
        bmp.getPixels(px, 0, bmp.getWidth(), 0, 0, bmp.getWidth(), bmp.getHeight());
        int gw = bmp.getWidth();
        double[][] cell = new double[M.H][M.W];
        for (int cy = 0; cy < M.H; cy++) {
            for (int cx = 0; cx < M.W; cx++) {
                long sum = 0;
                for (int y = 0; y < SS; y++) {
                    int row = (cy * SS + y) * gw + cx * SS;
                    for (int x = 0; x < SS; x++) {
                        int v = px[row + x];
                        int lum = (int) (0.299 * ((v >> 16) & 0xff)
                                + 0.587 * ((v >> 8) & 0xff)
                                + 0.114 * (v & 0xff));
                        sum += lum;
                    }
                }
                cell[cy][cx] = sum / (double) (SS * SS);
            }
        }
        return cell;
    }

    private static double[][] unsharp(double[][] cell) {
        double[][] out = new double[M.H][M.W];
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double s = 0;
                int n = 0;
                for (int j = -1; j <= 1; j++) {
                    for (int i = -1; i <= 1; i++) {
                        int yy = y + j, xx = x + i;
                        if (yy < 0 || xx < 0 || yy >= M.H || xx >= M.W) continue;
                        s += cell[yy][xx];
                        n++;
                    }
                }
                double blur = s / n;
                double v = cell[y][x] + (cell[y][x] - blur) * 1.2;
                out[y][x] = v < 0 ? 0 : (v > 255 ? 255 : v);
            }
        }
        return out;
    }

    private static int otsu(double[][] cell) {
        int[] hist = new int[256];
        int total = 0;
        for (double[] row : cell)
            for (double v : row) {
                int b = (int) Math.max(0, Math.min(255, Math.round(v)));
                hist[b]++;
                total++;
            }
        double sum = 0;
        for (int i = 0; i < 256; i++) sum += i * (double) hist[i];
        double sumB = 0;
        int wB = 0;
        double best = -1;
        int bestT = 128;
        for (int t = 0; t < 256; t++) {
            wB += hist[t];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;
            sumB += t * (double) hist[t];
            double mB = sumB / wB;
            double mF = (sum - sumB) / wF;
            double between = (double) wB * wF * (mB - mF) * (mB - mF);
            if (between > best) {
                best = between;
                bestT = t;
            }
        }
        return bestT;
    }

    private static int[] render(double[][] cell, P p, int thr) {
        double[][] work = new double[M.H][M.W];
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double v = cell[y][x];
                v = (v - 128) * p.gamma + 128 + p.bright;
                if (p.invert) v = 255 - v;
                work[y][x] = v < 0 ? 0 : (v > 255 ? 255 : v);
            }
        }
        int[] f = M.blank();
        if (p.gray) {
            for (int y = 0; y < M.H; y++)
                for (int x = 0; x < M.W; x++) {
                    double v = work[y][x];
                    int best = 0, bd = 999;
                    for (int k = 0; k < M.LEVELS.length; k++) {
                        int d = (int) Math.abs(M.LEVELS[k] - v);
                        if (d < bd) {
                            bd = d;
                            best = k;
                        }
                    }
                    f[y * M.W + x] = M.LEVELS[best];
                }
            return f;
        }
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double v = work[y][x];
                int val = v >= thr ? 255 : 0;
                if (p.dither) {
                    double err = v - (val == 255 ? 255 : 0);
                    spread(work, x, y, err);
                }
                f[y * M.W + x] = val;
            }
        }
        return f;
    }

    private static void spread(double[][] w, int x, int y, double err) {
        if (x + 1 < M.W) w[y][x + 1] += err * 7 / 16;
        if (y + 1 < M.H) {
            if (x > 0) w[y + 1][x - 1] += err * 3 / 16;
            w[y + 1][x] += err * 5 / 16;
            if (x + 1 < M.W) w[y + 1][x + 1] += err * 1 / 16;
        }
    }

    /** 文字横幅条带：把文本栅格化成「高 23 行 × 可变宽」的 0/255 条带，供横幅动效横向滚动。
     *  宽度上限 240 列（超长文本截断）。返回 [strip, width]，strip 长 width*M.H。 */
    public static Object[] textStrip(String text, int bright) {
        if (text == null || text.trim().isEmpty()) text = " ";
        int gh = M.H * SS;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(46f);
        float tw = paint.measureText(text);
        int w = (int) Math.ceil(tw) + SS * 2;
        if (w > 240 * SS) w = 240 * SS;
        Bitmap bmp = Bitmap.createBitmap(w, gh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseY = gh / 2f - (fm.ascent + fm.descent) / 2f;
        c.drawText(text, SS, baseY, paint);

        int[] px = new int[w * gh];
        bmp.getPixels(px, 0, w, 0, 0, w, gh);
        int cols = w / SS;
        int[] strip = new int[cols * M.H];
        for (int cy = 0; cy < M.H; cy++) {
            for (int cx = 0; cx < cols; cx++) {
                long sum = 0;
                for (int y = 0; y < SS; y++) {
                    int row = (cy * SS + y) * w + cx * SS;
                    for (int x = 0; x < SS; x++) sum += (px[row + x] >> 16) & 0xff;
                }
                strip[cy * cols + cx] = sum / (double) (SS * SS) >= 110 ? bright : 0;
            }
        }
        bmp.recycle();
        return new Object[]{strip, cols};
    }

    /** 文字栅格化：中文直接走系统字体绘制再采样 */
    public static int[] text(String text, int sizeLevel, int bright) {
        if (text == null || text.trim().isEmpty()) return M.blank();
        int gw = M.W * SS, gh = M.H * SS;
        Bitmap bmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        float[] sizes = {34f, 46f, 60f};
        float size = sizes[Math.max(0, Math.min(2, sizeLevel))];
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        while (paint.measureText(text) > gw - 6 && size > 10f) {
            size -= 2f;
            paint.setTextSize(size);
        }
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseY = gh / 2f - (fm.ascent + fm.descent) / 2f;
        c.drawText(text, gw / 2f, baseY, paint);

        double[][] cell = new double[M.H][M.W];
        int[] px = new int[gw * gh];
        bmp.getPixels(px, 0, gw, 0, 0, gw, gh);
        for (int cy = 0; cy < M.H; cy++) {
            for (int cx = 0; cx < M.W; cx++) {
                long sum = 0;
                for (int y = 0; y < SS; y++) {
                    int row = (cy * SS + y) * gw + cx * SS;
                    for (int x = 0; x < SS; x++) {
                        int v = px[row + x];
                        sum += (v >> 16) & 0xff;
                    }
                }
                cell[cy][cx] = sum / (double) (SS * SS);
            }
        }
        bmp.recycle();
        int[] f = M.blank();
        for (int y = 0; y < M.H; y++)
            for (int x = 0; x < M.W; x++) {
                if (cell[y][x] >= 110) f[y * M.W + x] = bright;
            }
        return f;
    }
}
