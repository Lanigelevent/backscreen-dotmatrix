package com.amoo.backscreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 程序化动效生成器：每种动效一个有状态生成器，每帧产出一个 391 格画面。
 *
 * 帧率受平台限流（120 次/分）约束，实际约 1.4 帧/秒，所以动效节奏都按
 * 「慢而稳」设计：呼吸/星空/音浪/生命/烟花。
 */
public final class Anim {

    public static final String[] NAMES = {"breathe", "twinkle", "eq", "life", "fire", "blink", "marquee", "gif"};

    /** 生成器接口：每次 next() 产出一帧（391 个 0-255 亮度）。 */
    public interface Gen {
        int[] next();
    }

    private Anim() {
    }

    public static Gen create(String name, Random rnd) {
        if ("twinkle".equals(name)) return new Twinkle(rnd);
        if ("eq".equals(name)) return new Eq(rnd);
        if ("life".equals(name)) return new Life(rnd);
        if ("fire".equals(name)) return new Fire(rnd);
        return new Breathe(rnd);
    }

    /** 秒跳时钟：正常时钟帧，奇数秒熄灭冒号列（第 8 列），1 秒一帧。 */
    public static Gen blink(final String tpl, final int tB, final int bB, final int level,
                            final Integer temp, final String kind, final boolean night) {
        return new Gen() {
            int tick = 0;

            public int[] next() {
                int[] f = Engine.clockAuto(tpl, Clock.hhmm(), tB, bB, level, temp, kind, night);
                if (!"c6".equals(tpl) && tick % 2 == 1) {
                    for (int y = 0; y < M.H; y++) f[y * M.W + 8] = 0;
                }
                tick++;
                return f;
            }
        };
    }

    /** 横幅：把 Img.textStrip 条带按 2 列/帧横向滚动，循环播放。 */
    public static Gen marquee(final int[] strip, final int cols) {
        if (strip == null || cols < M.W) return new Gen() {
            public int[] next() { return M.blank(); }
        };
        return new Gen() {
            int off = 0;

            public int[] next() {
                int[] f = M.blank();
                for (int x = 0; x < M.W; x++) {
                    int sc = (off + x) % cols;
                    for (int y = 0; y < M.H; y++) {
                        int v = strip[y * cols + sc];
                        if (v > 0) put(f, x, y, v);
                    }
                }
                off = (off + 2) % cols;
                return f;
            }
        };
    }

    private static void put(int[] f, int x, int y, int v) {
        if (x < 0 || y < 0 || x >= M.W || y >= M.H) return;
        int i = y * M.W + x;
        if (v > f[i]) f[i] = v;
    }

    // ---- 呼吸：全部点按正弦统一明暗 ----
    private static class Breathe implements Gen {
        private final Random rnd;
        private int tick = 0;

        Breathe(Random rnd) { this.rnd = rnd; }

        public int[] next() {
            int[] f = M.blank();
            double ph = 2 * Math.PI * (tick % 24) / 24.0;
            int v = (int) (128 - 127 * Math.cos(ph));
            for (int i = 0; i < M.N; i++) f[i] = v;
            tick++;
            return f;
        }
    }

    // ---- 星空：固定星点按各自相位闪烁 ----
    private static class Twinkle implements Gen {
        private final int[] sx = new int[40];
        private final int[] sy = new int[40];
        private final double[] ph = new double[40];
        private final double[] sp = new double[40];
        private int tick = 0;

        Twinkle(Random rnd) {
            for (int i = 0; i < sx.length; i++) {
                sx[i] = rnd.nextInt(M.W);
                sy[i] = rnd.nextInt(M.H);
                ph[i] = rnd.nextDouble() * 2 * Math.PI;
                sp[i] = 0.25 + rnd.nextDouble() * 0.4;
            }
        }

        public int[] next() {
            int[] f = M.blank();
            for (int i = 0; i < sx.length; i++) {
                double s = Math.sin(ph[i] + tick * sp[i]);
                if (s > 0) {
                    int v = (int) (255 * s * s);
                    if (v > 20) put(f, sx[i], sy[i], v);
                }
            }
            tick++;
            return f;
        }
    }

    // ---- 音浪：17 根随机游走的柱状条，自底部向上渐亮 ----
    private static class Eq implements Gen {
        private final double[] cur = new double[M.W];
        private final double[] tgt = new double[M.W];
        private final Random rnd;

        Eq(Random rnd) {
            this.rnd = rnd;
            for (int i = 0; i < M.W; i++) {
                cur[i] = rnd.nextInt(M.H);
                tgt[i] = 4 + rnd.nextInt(M.H - 6);
            }
        }

        public int[] next() {
            int[] f = M.blank();
            for (int i = 0; i < M.W; i++) {
                if (rnd.nextDouble() < 0.25) {
                    tgt[i] = Math.max(2, Math.min(M.H - 1, tgt[i] + (rnd.nextDouble() - 0.45) * 10));
                }
                cur[i] += (tgt[i] - cur[i]) * 0.45;
                int h = Math.max(1, Math.min(M.H, (int) Math.round(cur[i])));
                for (int k = 0; k < h; k++) {
                    int y = M.H - 1 - k;
                    int v = 255 - k * 5;
                    put(f, i, y, Math.max(120, v));
                }
            }
            return f;
        }
    }

    // ---- 生命：17×23 环面康威生命游戏 ----
    private static class Life implements Gen {
        private final Random rnd;
        private boolean[][] g = new boolean[M.H][M.W];

        Life(Random rnd) {
            this.rnd = rnd;
            seed();
        }

        private void seed() {
            for (int y = 0; y < M.H; y++)
                for (int x = 0; x < M.W; x++)
                    g[y][x] = rnd.nextDouble() < 0.28;
        }

        public int[] next() {
            boolean[][] n = new boolean[M.H][M.W];
            int alive = 0;
            for (int y = 0; y < M.H; y++) {
                for (int x = 0; x < M.W; x++) {
                    int nb = 0;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            int yy = (y + dy + M.H) % M.H;
                            int xx = (x + dx + M.W) % M.W;
                            if (g[yy][xx]) nb++;
                        }
                    n[y][x] = g[y][x] ? (nb == 2 || nb == 3) : (nb == 3);
                    if (n[y][x]) alive++;
                }
            }
            g = n;
            if (alive < 12 || alive > M.N * 7 / 10) seed();
            int[] f = M.blank();
            for (int y = 0; y < M.H; y++)
                for (int x = 0; x < M.W; x++)
                    if (g[y][x]) put(f, x, y, 255);
            return f;
        }
    }

    // ---- 烟花：随机爆裂 + 带重力衰减的火花 ----
    private static class Fire implements Gen {
        private static class Spark {
            double x, y, vx, vy, age, life;
        }

        private final List<Spark> sparks = new ArrayList<Spark>();
        private final Random rnd;

        Fire(Random rnd) { this.rnd = rnd; }

        public int[] next() {
            List<Spark> keep = new ArrayList<Spark>();
            for (Spark s : sparks) {
                s.age += 1;
                s.x += s.vx;
                s.y += s.vy;
                s.vy += 0.16;
                if (s.age < s.life && s.x >= 0 && s.x < M.W && s.y >= 0 && s.y < M.H) keep.add(s);
            }
            sparks.clear();
            sparks.addAll(keep);
            if (sparks.size() < 30 && rnd.nextDouble() < 0.55) {
                double cx = 2 + rnd.nextDouble() * (M.W - 4);
                double cy = 3 + rnd.nextDouble() * 8;
                int n = 12 + rnd.nextInt(8);
                for (int i = 0; i < n; i++) {
                    Spark s = new Spark();
                    double a = 2 * Math.PI * i / n + rnd.nextDouble() * 0.5;
                    double sp = 0.5 + rnd.nextDouble() * 0.9;
                    s.x = cx; s.y = cy;
                    s.vx = Math.cos(a) * sp;
                    s.vy = Math.sin(a) * sp;
                    s.age = 0;
                    s.life = 7 + rnd.nextInt(7);
                    sparks.add(s);
                }
            }
            int[] f = M.blank();
            for (Spark s : sparks) {
                int v = (int) (255 * (1 - s.age / s.life));
                if (v > 30) put(f, (int) Math.round(s.x), (int) Math.round(s.y), v);
            }
            return f;
        }
    }
}
