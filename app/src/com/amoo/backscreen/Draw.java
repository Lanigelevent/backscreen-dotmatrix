package com.amoo.backscreen;

/** 点阵绘图基元：线、矩形、圆、圆弧、心形。 */
public final class Draw {

    private Draw() {
    }

    public static void line(int[] f, int x0, int y0, int x1, int y1, int v) {
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        while (true) {
            M.or(f, x0, y0, v);
            if (x0 == x1 && y0 == y1) break;
            int e2 = err * 2;
            if (e2 >= dy) {
                err += dy;
                x0 += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y0 += sy;
            }
        }
    }

    public static void hline(int[] f, int x0, int x1, int y, int v) {
        if (x1 < x0) {
            int t = x0;
            x0 = x1;
            x1 = t;
        }
        for (int x = x0; x <= x1; x++) M.or(f, x, y, v);
    }

    public static void vline(int[] f, int x, int y0, int y1, int v) {
        if (y1 < y0) {
            int t = y0;
            y0 = y1;
            y1 = t;
        }
        for (int y = y0; y <= y1; y++) M.or(f, x, y, v);
    }

    public static void rect(int[] f, int x0, int y0, int x1, int y1, int v) {
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) M.or(f, x, y, v);
    }

    public static void frame(int[] f, int x0, int y0, int x1, int y1, int v) {
        hline(f, x0, x1, y0, v);
        hline(f, x0, x1, y1, v);
        vline(f, x0, y0, y1, v);
        vline(f, x1, y0, y1, v);
    }

    public static void disc(int[] f, double cx, double cy, double r, int v) {
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double dx = x - cx, dy = y - cy;
                if (dx * dx + dy * dy <= r * r) M.or(f, x, y, v);
            }
        }
    }

    public static void ring(int[] f, double cx, double cy, double r, double thick, int v) {
        double inner = r - thick;
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double dx = x - cx, dy = y - cy;
                double d2 = dx * dx + dy * dy;
                if (d2 <= r * r && d2 >= inner * inner) M.or(f, x, y, v);
            }
        }
    }

    /** 角度按数学习惯：0 度朝右，逆时针增大，y 轴翻转适配屏幕 */
    public static void arc(int[] f, double cx, double cy, double r, double thick,
                           double fromDeg, double toDeg, int v) {
        double inner = r - thick;
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double dx = x - cx, dy = cy - y;
                double d2 = dx * dx + dy * dy;
                if (d2 > r * r || d2 < inner * inner) continue;
                double a = Math.toDegrees(Math.atan2(dy, dx));
                if (a < 0) a += 360;
                double s = fromDeg, e = toDeg;
                boolean hit;
                if (s <= e) hit = a >= s && a <= e;
                else hit = a >= s || a <= e;
                if (hit) M.or(f, x, y, v);
            }
        }
    }

    /** 心形：经典隐式方程，适配 17×23 画布 */
    public static void heart(int[] f, int v) {
        heart(f, v, 1.0f);
    }

    /** k 为缩放系数：1.0 大爱心，0.62 小爱心 */
    public static void heart(int[] f, int v, float k) {
        double cx = 8.0, cy = 11.5;
        double sx = 7.2 / k, sy = 8.0 / k;
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                double px = (x - cx) / sx;
                double py = (cy - y) / sy;
                double a = px * px + py * py - 0.55;
                if (a * a * a - px * px * py * py * py <= 0) M.or(f, x, y, v);
            }
        }
    }
}
