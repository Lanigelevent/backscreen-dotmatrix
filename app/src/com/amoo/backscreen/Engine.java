package com.amoo.backscreen;

import java.util.HashMap;
import java.util.Map;

/**
 * 点阵绘制引擎：与模板同构。
 * 坐标系一致——下标 row*17+col，paint 时四舍五入并夹取边界；合并取较大亮度。
 */
public final class Engine {

    public static final int ROWS = M.H;   // 23
    public static final int COLS = M.W;   // 17

    private Engine() {
    }

    // ---------------- 基本像素与图形 ----------------

    public static void paint(int[] f, double row, double col, int v) {
        int r = (int) Math.round(row);
        int c = (int) Math.round(col);
        if (r < 0 || r >= ROWS || c < 0 || c >= COLS) return;
        int i = r * COLS + c;
        if (v > f[i]) f[i] = v;
    }

    public static void line(int[] f, double r0, double c0, double r1, double c1, int v, double thick) {
        double steps = Math.max(Math.max(Math.abs(r1 - r0), Math.abs(c1 - c0)), 1);
        double half = (thick - 1) / 2.0;
        int hr = (int) Math.ceil(half);
        for (double t = 0; t <= steps; t++) {
            double r = r0 + (r1 - r0) * t / steps;
            double c = c0 + (c1 - c0) * t / steps;
            for (int dr = -hr; dr <= hr; dr++)
                for (int dc = -hr; dc <= hr; dc++)
                    paint(f, r + dr, c + dc, v);
        }
    }

    public static void disc(int[] f, double cr, double cc, double rad, int v) {
        for (int r = (int) Math.floor(cr - rad) - 1; r <= (int) Math.ceil(cr + rad) + 1; r++)
            for (int c = (int) Math.floor(cc - rad) - 1; c <= (int) Math.ceil(cc + rad) + 1; c++)
                if (Math.hypot(r - cr, c - cc) <= rad + 0.4) paint(f, r, c, v);
    }

    public static void ring(int[] f, double cr, double cc, double rad, double thick, int v) {
        for (int r = (int) Math.floor(cr - rad) - 2; r <= (int) Math.ceil(cr + rad) + 2; r++)
            for (int c = (int) Math.floor(cc - rad) - 2; c <= (int) Math.ceil(cc + rad) + 2; c++)
                if (Math.abs(Math.hypot(r - cr, c - cc) - rad) <= thick / 2 + 0.35) paint(f, r, c, v);
    }

    public static void arc(int[] f, double cr, double cc, double rad,
                           double fromDeg, double toDeg, int v, double thick) {
        for (double d = fromDeg; d <= toDeg; d += 0.02) {
            double a = Math.toRadians(d);
            double r = cr + rad * Math.sin(a);
            double c = cc + rad * Math.cos(a);
            int half = (int) Math.ceil(thick / 2);
            for (int dr = -half; dr <= half; dr++)
                for (int dc = -half; dc <= half; dc++)
                    if (Math.hypot(dr, dc) <= thick / 2 + 0.3) paint(f, r + dr, c + dc, v);
        }
    }

    /** 多边形填充：pts 每项 {row, col}，按行扫描 */
    public static void poly(int[] f, double[][] pts, int v) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (double[] p : pts) {
            min = Math.min(min, p[0]);
            max = Math.max(max, p[0]);
        }
        for (int r = (int) Math.floor(min); r <= (int) Math.ceil(max); r++) {
            double[] cross = new double[pts.length];
            int n = 0;
            for (int i = 0; i < pts.length; i++) {
                double[] a = pts[i];
                double[] b = pts[(i + 1) % pts.length];
                if ((a[0] <= r && b[0] > r) || (b[0] <= r && a[0] > r)) {
                    cross[n++] = a[1] + (b[1] - a[1]) * (r - a[0]) / (b[0] - a[0]);
                }
            }
            if (n < 2) continue;
            double[] sorted = new double[n];
            System.arraycopy(cross, 0, sorted, 0, n);
            java.util.Arrays.sort(sorted);
            for (int i = 0; i + 1 < n; i += 2)
                for (int c = (int) Math.round(sorted[i]); c <= (int) Math.round(sorted[i + 1]); c++)
                    paint(f, r, c, v);
        }
    }

    /** 只保留轮廓（模板里的「描边」） */
    public static int[] outline(int[] f) {
        int[] o = M.blank();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int i = r * COLS + c;
                if (f[i] == 0) continue;
                boolean edge = r == 0 || c == 0 || r == ROWS - 1 || c == COLS - 1
                        || f[i - COLS] == 0 || f[i + COLS] == 0
                        || f[i - 1] == 0 || f[i + 1] == 0;
                if (edge) o[i] = f[i];
            }
        }
        return o;
    }

    // ---------------- 字模 ----------------

    private static final Map<Character, String[]> DIGIT = new HashMap<Character, String[]>();
    public static final String[] PCT = {"##..#", "##.#.", "..#..", ".#.##", "#..##"};
    private static final String[] DEG = {".#.", "#.#", ".#."};

    public static final Map<String, String[]> WEATHER = new HashMap<String, String[]>();

    static {
        put('0', "###", "#.#", "#.#", "#.#", "###");
        put('1', ".#.", "##.", ".#.", ".#.", "###");
        put('2', "###", "..#", "###", "#..", "###");
        put('3', "###", "..#", "###", "..#", "###");
        put('4', "#.#", "#.#", "###", "..#", "..#");
        put('5', "###", "#..", "###", "..#", "###");
        put('6', "###", "#..", "###", "#.#", "###");
        put('7', "###", "..#", "..#", "..#", "..#");
        put('8', "###", "#.#", "###", "#.#", "###");
        put('9', "###", "#.#", "###", "..#", "###");
        put(':', ".", "#", ".", "#", ".");
        put('.', ".", ".", ".", ".", "#");
        put('-', "...", "...", "###", "...", "...");
        put(' ', "..", "..", "..", "..", "..");
        put('W', "#.#", "#.#", "#.#", "###", "#.#");
        put('X', "#.#", "#.#", ".#.", "#.#", "#.#");
        put('Q', "###", "#.#", "#.#", "###", "..#");
        put('T', "###", ".#.", ".#.", ".#.", ".#.");
        put('I', "###", ".#.", ".#.", ".#.", "###");
        put('M', "#.#", "###", "#.#", "#.#", "#.#");
        put('S', "###", "#..", "###", "..#", "###");
        put('E', "###", "#..", "##.", "#..", "###");
        put('L', "#..", "#..", "#..", "#..", "###");
        put('D', "##.", "#.#", "#.#", "#.#", "##.");
        put('F', "###", "#..", "##.", "#..", "#..");

        WEATHER.put("sun", new String[]{"..#..", "#####", "#####", "#####", "..#.."});
        WEATHER.put("cloud", new String[]{".....", ".###.", "#####", "#####", "....."});
        WEATHER.put("overcast", new String[]{".###.", "#####", "#####", "#####", "....."});
        WEATHER.put("rain", new String[]{".###.", "#####", "#####", ".#.#.", ".#.#."});
        WEATHER.put("snow", new String[]{".###.", "#####", "#.#.#", ".#.#.", "#.#.#"});
        WEATHER.put("thunder", new String[]{".###.", "#####", "..#..", ".##..", ".#..."});
        WEATHER.put("fog", new String[]{".....", "#####", ".....", "#####", "....."});
    }

    private static void put(char c, String... rows) {
        DIGIT.put(c, rows);
    }

    public static int glyphWidth(char c) {
        String[] g = DIGIT.get(c);
        return g == null ? 3 : g[0].length();
    }

    /** 直接落字模（覆盖写，不取大） */
    public static void stamp(int[] f, String[] glyph, int row, int col, int v) {
        for (int r = 0; r < glyph.length; r++) {
            for (int c = 0; c < glyph[r].length(); c++) {
                if (glyph[r].charAt(c) != '#') continue;
                int rr = row + r, cc = col + c;
                if (rr < 0 || rr >= ROWS || cc < 0 || cc >= COLS) continue;
                f[rr * COLS + cc] = v;
            }
        }
    }

    public static void stampCenter(int[] f, String[] glyph, int row, int v) {
        stamp(f, glyph, row, (COLS - glyph[0].length()) / 2, v);
    }

    /** 时间列位：与模板一致，落在第 0、4、8、10、14 列 */
    public static final int[] TIME_COLS = {0, 4, 8, 10, 14};

    public static void time(int[] f, String hhmm, int row, int v) {
        String s = hhmm.length() >= 5 ? hhmm.substring(0, 5) : "00:00";
        char[] seq = {s.charAt(0), s.charAt(1), ':', s.charAt(3), s.charAt(4)};
        for (int i = 0; i < 5; i++) {
            String[] g = DIGIT.get(seq[i]);
            if (g != null) stamp(f, g, row, TIME_COLS[i], v);
        }
    }

    /** 电量文本：满电显示 100（不带百分号），其余为 NN%；电量未知（负）返回空串避免误导为 0% */
    public static String batteryText(int level) {
        if (level < 0) return "";   // 电量读不到：不显示数字，背屏该区域留空（不破坏布局）
        int b = Math.max(0, Math.min(100, level));
        return b >= 100 ? "100" : b + "%";
    }

    /** 电量整行居中 */
    public static void battery(int[] f, int level, int row, int v) {
        String s = batteryText(level);
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            w += (ch == '%' ? 5 : glyphWidth(ch)) + 1;
        }
        w -= 1;
        int col = (COLS - w) / 2;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            String[] g = ch == '%' ? PCT : DIGIT.get(ch);
            if (g != null) stamp(f, g, row, col, v);
            col += (ch == '%' ? 5 : glyphWidth(ch)) + 1;
        }
    }

    /** 字母/数字文本落字（间距 1 格），返回占宽 */
    public static int text(int[] f, String s, int row, int col, int v) {
        int c = col;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            String[] g = DIGIT.get(ch);
            if (g == null) {
                c += 4;
                continue;
            }
            stamp(f, g, row, c, v);
            c += g[0].length() + 1;
        }
        return c - 1 - col;
    }

    /** 文本水平居中 */
    public static void textCenter(int[] f, String s, int row, int v) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += glyphWidth(s.charAt(i)) + 1;
        w -= 1;
        text(f, s, row, Math.max(0, (COLS - w) / 2), v);
    }

    /** 字号像素 → 模板的三档（10 / 13 / 15） */
    public static int sizeLevel(int px) {
        if (px <= 10) return 0;
        if (px >= 15) return 2;
        return 1;
    }

    /** 天气文案 → 图标类别 */
    public static String kindOf(String text) {
        if (text == null) return "cloud";
        if (text.contains("雷")) return "thunder";
        if (text.contains("雪") || text.contains("冰雹")) return "snow";
        if (text.contains("雨")) return "rain";
        if (text.contains("雾") || text.contains("霾") || text.contains("沙") || text.contains("尘")) return "fog";
        if (text.contains("阴")) return "overcast";
        if (text.contains("云")) return "cloud";
        if (text.contains("晴")) return "sun";
        return "cloud";
    }

    /** 温度：3×5 数字 + 度符号 */
    public static void temperature(int[] f, int temp, int row, int v) {
        String s = String.valueOf(temp);
        int w = s.length() * 4 - 1 + 2 + 3;
        int col = (COLS - w) / 2;
        for (int i = 0; i < s.length(); i++) {
            String[] g = DIGIT.get(s.charAt(i));
            if (g != null) stamp(f, g, row, col, v);
            col += 4;
        }
        stamp(f, DEG, row, col + 1, v);
    }

    // ---------------- 时钟模板 ----------------

    /** 夜间时段：22 点后到 7 点前 */
    public static boolean isNight() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 22 || h < 7;
    }

    public static final double NIGHT_FACTOR = 0.35;

    /** c1 时间 + 电量；c2 只显示时间；c6 电量单显；c7 时间 + 天气 */
    public static int[] clock(String tpl, String hhmm, int timeV, int battV,
                              int level, Integer temp, String kind) {
        int[] f = M.blank();
        if ("c2".equals(tpl)) {
            time(f, hhmm, 9, timeV);
            return f;
        }
        if ("c6".equals(tpl)) {
            battery(f, level, 9, battV);
            return f;
        }
        if ("c7".equals(tpl)) {
            int info = (int) Math.round(battV * 0.85);
            time(f, hhmm, 2, timeV);
            String[] g = WEATHER.get(kind == null ? "cloud" : kind);
            stampCenter(f, g == null ? WEATHER.get("cloud") : g, 8, info);
            if (temp != null) temperature(f, temp, 15, info);
            int sep = (int) Math.round(info * 0.25);
            for (int c = 3; c < COLS - 3; c++) f[7 * COLS + c] = sep;
            return f;
        }
        // c1 默认
        time(f, hhmm, 4, timeV);
        battery(f, level, 13, battV);
        return f;
    }

    /** 夜间自动降亮：整体亮度按 0.35 折算 */
    public static int[] clockAuto(String tpl, String hhmm, int timeV, int battV, int level,
                                  Integer temp, String kind, boolean nightMode) {
        double k = (nightMode && isNight()) ? NIGHT_FACTOR : 1.0;
        return clock(tpl, hhmm,
                (int) Math.round(timeV * k),
                (int) Math.round(battV * k),
                level, temp, kind);
    }

    // ---------------- 文本/ASCII ----------------

    /** ASCII 点阵居中铺入画布 */
    public static int[] ascii(String[] rows, int v) {
        int[] f = M.blank();
        int wid = 0;
        for (String r : rows) wid = Math.max(wid, r.length());
        int or = (ROWS - rows.length) / 2;
        int oc = (COLS - wid) / 2;
        for (int i = 0; i < rows.length; i++) {
            for (int j = 0; j < rows[i].length(); j++) {
                if (rows[i].charAt(j) == '#') paint(f, or + i, oc + j, v);
            }
        }
        return f;
    }

    public static void border(int[] f, int v) {
        for (int c = 0; c < COLS; c++) {
            f[c] = v;
            f[(ROWS - 1) * COLS + c] = v;
        }
        for (int r = 0; r < ROWS; r++) {
            f[r * COLS] = v;
            f[r * COLS + COLS - 1] = v;
        }
    }

    public static int[] dither(int v) {
        int[] f = M.blank();
        for (int r = 0; r < ROWS; r += 2)
            for (int c = 0; c < COLS; c += 2) f[r * COLS + c] = 130;
        return f;
    }

    /** 画布 ↔ 文本（# 为亮） */
    public static String toAscii(int[] f) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) sb.append(f[r * COLS + c] > 0 ? '#' : '.');
            if (r < ROWS - 1) sb.append('\n');
        }
        return sb.toString();
    }

    /** 水平镜像 / 垂直镜像 / 旋转 180° */
    public static int[] mirrorH(int[] src) {
        int[] d = M.blank();
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) d[r * COLS + c] = src[r * COLS + (COLS - 1 - c)];
        return d;
    }

    public static int[] mirrorV(int[] src) {
        int[] d = M.blank();
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) d[r * COLS + c] = src[(ROWS - 1 - r) * COLS + c];
        return d;
    }

    public static int[] rotate180(int[] src) {
        int[] d = M.blank();
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++)
                d[r * COLS + c] = src[(ROWS - 1 - r) * COLS + (COLS - 1 - c)];
        return d;
    }

    /** 整帧亮度折算 */
    public static int[] dim(int[] src, int pct) {
        int[] d = M.blank();
        for (int i = 0; i < d.length; i++) d[i] = src[i] * pct / 100;
        return d;
    }

    /** 爱心（大小两档），沿用模板 17 列宽的爱心比例 */
    public static int[] heart(boolean big, int v) {
        String[] s = big
                ? new String[]{"..####...####..", ".######.######.", "###############",
                "###############", ".#############.", "..###########..", "...#########...",
                "....#######....", ".....#####.....", "......###......", ".......#......."}
                : new String[]{"..##...##..", ".####.####.", "###########", "###########",
                ".#########.", "..#######..", "...#####...", "....###....", ".....#....."};
        return ascii(s, v);
    }
}
