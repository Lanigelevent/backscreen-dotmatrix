package com.amoo.backscreen;

import java.util.HashMap;
import java.util.Map;

/**
 * 3×5 点阵字模：数字、冒号、点、减号、空格、百分号。
 * 排布规则与既有内核一致：字符间距 1 格，冒号宽 1 格。
 */
public final class Font {

    private static final Map<Character, String[]> G = new HashMap<Character, String[]>();

    static {
        put('0', "###", "#.#", "#.#", "#.#", "###");
        put('1', "..#", "..#", "..#", "..#", "..#");
        put('2', "###", "..#", "###", "#..", "###");
        put('3', "###", "..#", "###", "..#", "###");
        put('4', "#.#", "#.#", "###", "..#", "..#");
        put('5', "###", "#..", "###", "..#", "###");
        put('6', "###", "#..", "###", "#.#", "###");
        put('7', "###", "..#", "..#", "..#", "..#");
        put('8', "###", "#.#", "###", "#.#", "###");
        put('9', "###", "#.#", "###", "..#", "###");
        put(':', " ", "#", " ", "#", " ");
        put('.', " ", " ", " ", " ", "#");
        put('-', "   ", "   ", "###", "   ", "   ");
        put(' ', "  ", "  ", "  ", "  ", "  ");
        // 5×5 百分号：两个 2×2 实心小圈 + 一条对角斜杆
        put('%', "##..#", "##.#.", "..#..", ".#.##", "#..##");
    }

    private static void put(char c, String... rows) {
        G.put(c, rows);
    }

    private Font() {
    }

    public static int width(char c) {
        String[] rows = G.get(c);
        if (rows == null) return 0;
        int w = 0;
        for (String r : rows) if (r.length() > w) w = r.length();
        return w;
    }

    public static int measure(String s) {
        if (s == null || s.isEmpty()) return 0;
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            w += width(s.charAt(i));
            if (i < s.length() - 1) w += 1;
        }
        return w;
    }

    /** 在 (x0,y0) 左对齐绘制，返回占宽 */
    public static int draw(int[] f, String s, int x0, int y0, int bright) {
        if (s == null) return 0;
        int cx = x0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String[] rows = G.get(c);
            if (rows != null) {
                for (int y = 0; y < rows.length && y < M.H; y++) {
                    String r = rows[y];
                    for (int x = 0; x < r.length(); x++) {
                        if (r.charAt(x) != ' ' && r.charAt(x) != '.') {
                            M.or(f, cx + x, y0 + y, bright);
                        }
                    }
                }
            }
            cx += width(c) + 1;
        }
        return cx - x0 - 1;
    }

    /** 水平居中绘制 */
    public static void drawCentered(int[] f, String s, int y0, int bright) {
        int w = measure(s);
        int x0 = (M.W - w) / 2;
        if (x0 < 0) x0 = 0;
        draw(f, s, x0, y0, bright);
    }

    /** 居中对齐，但允许指定右边界，避免超宽时溢出 */
    public static void drawCentered(int[] f, String s, int y0, int bright, int maxWidth) {
        int w = measure(s);
        if (w > maxWidth) w = maxWidth;
        int x0 = (M.W - w) / 2;
        if (x0 < 0) x0 = 0;
        draw(f, s, x0, y0, bright);
    }
}
