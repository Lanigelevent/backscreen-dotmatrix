package com.amoo.backscreen;

/** 点阵帧基础操作：17 列 × 23 行 = 391 格，行优先，下标 y*17+x，取值 0-255。 */
public final class M {

    public static final int W = 17;
    public static final int H = 23;
    public static final int N = W * H;

    /** BS1 亮度档位 */
    public static final int[] LEVELS = {0, 36, 72, 108, 144, 180, 216, 255};

    private M() {
    }

    public static int[] blank() {
        return new int[N];
    }

    public static int get(int[] f, int x, int y) {
        if (x < 0 || y < 0 || x >= W || y >= H) return 0;
        return f[y * W + x];
    }

    public static void set(int[] f, int x, int y, int v) {
        if (x < 0 || y < 0 || x >= W || y >= H) return;
        f[y * W + x] = v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    public static void or(int[] f, int x, int y, int v) {
        if (x < 0 || y < 0 || x >= W || y >= H) return;
        int old = f[y * W + x];
        f[y * W + x] = old > v ? old : v;
    }

    public static void fill(int[] f, int v) {
        for (int i = 0; i < N; i++) f[i] = v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    public static void copy(int[] src, int[] dst) {
        System.arraycopy(src, 0, dst, 0, N);
    }

    public static int[] dup(int[] src) {
        int[] d = new int[N];
        System.arraycopy(src, 0, d, 0, N);
        return d;
    }

    public static void scale(int[] f, int pct) {
        for (int i = 0; i < N; i++) f[i] = f[i] * pct / 100;
    }

    public static int litCount(int[] f) {
        int n = 0;
        for (int i = 0; i < N; i++) if (f[i] > 0) n++;
        return n;
    }

    /** 紧凑编码：BS1:17x23: 跟 391 个 0-7 字符 */
    public static String toBs1(int[] f) {
        StringBuilder sb = new StringBuilder(N + 10);
        sb.append("BS1:17x23:");
        for (int i = 0; i < N; i++) {
            int v = f[i];
            int best = 0, bestDiff = 999;
            for (int k = 0; k < LEVELS.length; k++) {
                int d = Math.abs(LEVELS[k] - v);
                if (d < bestDiff) {
                    bestDiff = d;
                    best = k;
                }
            }
            sb.append((char) ('0' + best));
        }
        return sb.toString();
    }

    public static int[] fromBs1(String s) throws IllegalArgumentException {
        if (s == null) throw new IllegalArgumentException("空内容");
        String t = s.trim();
        int p = t.indexOf("BS1:17x23:");
        if (p >= 0) t = t.substring(p + 10);
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '7') digits.append(c);
        }
        if (digits.length() < N) {
            throw new IllegalArgumentException("帧长度不足 " + digits.length() + "/" + N);
        }
        int[] f = new int[N];
        for (int i = 0; i < N; i++) f[i] = LEVELS[digits.charAt(i) - '0'];
        return f;
    }

    /** 点阵文本导入：# ■ ● 1 * X 为亮，其余为灭 */
    public static int[] fromText(String text) throws IllegalArgumentException {
        if (text == null) throw new IllegalArgumentException("空内容");
        String[] lines = text.replace("\r", "").split("\n", -1);
        int rows = 0;
        for (String l : lines) if (!l.trim().isEmpty()) rows++;
        if (rows > H) throw new IllegalArgumentException("行数超过 23 行");
        int[] f = blank();
        int w = 0;
        for (String l : lines) {
            if (l.length() > w) w = l.length();
        }
        if (w > W) throw new IllegalArgumentException("单行超过 17 格");
        int oy = 0;
        int filled = 0;
        for (String l : lines) {
            if (l.trim().isEmpty() && filled == 0) {
                continue;
            }
            int ox = (W - l.length()) / 2;
            if (ox < 0) ox = 0;
            for (int x = 0; x < l.length(); x++) {
                char c = l.charAt(x);
                boolean on = c == '#' || c == '■' || c == '●' || c == '1' || c == 'X' || c == 'x' || c == '*';
                if (on) set(f, ox + x, oy, 255);
            }
            oy++;
            filled++;
            if (oy >= H) break;
        }
        return f;
    }

    public static String toText(int[] f) {
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) sb.append(f[y * W + x] > 0 ? '#' : '.');
            if (y < H - 1) sb.append('\n');
        }
        return sb.toString();
    }
}
