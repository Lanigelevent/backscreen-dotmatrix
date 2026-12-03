package com.amoo.backscreen;

import java.util.ArrayList;
import java.util.List;

/**
 * 内置素材库：与模板完全一致——表情 12、图标 18、实用 2，共 32 个。
 * 表情走 ASCII 点阵，图标走几何绘制，实用类为边框与底纹。
 */
public final class Presets {

    public interface Build {
        int[] make(int bright);
    }

    public static class Item {
        public final String id;
        public final String cat;   // emoji / icon / util
        public final String name;
        public final Build build;
        final String[] ascii;

        Item(String id, String cat, String name, String[] ascii) {
            this.id = id;
            this.cat = cat;
            this.name = name;
            this.ascii = ascii;
            this.build = null;
        }

        Item(String id, String cat, String name, Build b) {
            this.id = id;
            this.cat = cat;
            this.name = name;
            this.build = b;
            this.ascii = null;
        }

        public int[] frame() {
            if (build != null) return build.make(255);
            return Engine.ascii(ascii, 255);
        }
    }

    /** 分类：与模板 KN 一致 */
    public static final String[] CATS = {"all", "emoji", "icon", "util", "mine"};
    public static final String[] CAT_LABEL = {"全部", "表情", "图标", "实用", "我的"};

    private static List<Item> CACHE;

    public static List<Item> all() {
        if (CACHE != null) return CACHE;
        List<Item> l = new ArrayList<Item>();

        l.add(new Item("e1", "emoji", "微笑", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#...........#",
                "#..##...##..#", "#..##...##..#", "#...........#", "#..#.....#..#",
                "#...#####...#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e2", "emoji", "大笑", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#..##...##..#",
                "#..##...##..#", "#...........#", "#..#######..#", "#..#######..#",
                "#...#####...#", "#....###....#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e3", "emoji", "难过", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#...........#",
                "#..##...##..#", "#..##...##..#", "#.........#.#", "#....###..#.#",
                "#..#.....#..#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e4", "emoji", "惊讶", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#..##...##..#",
                "#..##...##..#", "#...........#", "#...........#", "#....###....#",
                "#....#.#....#", "#....###....#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e5", "emoji", "眨眼", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#...........#",
                "#..##...###.#", "#..##.......#", "#...........#", "#..#.....#..#",
                "#...#####...#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e6", "emoji", "爱心眼", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#.#.#...#.#.#",
                "#.###...###.#", "#..#.....#..#", "#...........#", "#..#.....#..#",
                "#...#####...#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e7", "emoji", "困了", new String[]{
                "....#####.###", "..##.....###.", ".#........###", "#...........#",
                "#..###..###.#", "#...........#", "#...........#", "#....###....#",
                "#...........#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e8", "emoji", "生气", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#.#.......#.#",
                "#..#.....#..#", "#..##...##..#", "#..##...##..#", "#...........#",
                "#....###....#", "#..#.....#..#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e9", "emoji", "酷", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#...........#",
                "#.#########.#", "#..##...##..#", "#...........#", "#..#.....#..#",
                "#...#####...#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e10", "emoji", "猫", new String[]{
                "..#.......#..", ".##.......##.", ".###########.", "#...........#",
                "#..##...##..#", "#..##...##..#", "#.....#.....#", "#....#.#....#",
                "#...........#", "#...........#", ".#.........#.", "..##.....##..",
                "....#####...."}));
        l.add(new Item("e11", "emoji", "狗", new String[]{
                "..#########..", "..#.......#..", "###.......###", "###.##.##.###",
                "###.##.##.###", "###.......###", "###...#...###", "###..###..###",
                "###.......###", "..#########.."}));
        l.add(new Item("e12", "emoji", "星星眼", new String[]{
                "....#####....", "..##.....##..", ".#.........#.", "#.#.#...#.#.#",
                "#..#.....#..#", "#.#.#...#.#.#", "#...........#", "#..#######..#",
                "#...#####...#", "#....###....#", ".#.........#.", "..##.....##..",
                "....#####...."}));

        l.add(new Item("i1", "icon", "爱心", new Build() {
            public int[] make(int v) {
                int[] f = Engine.ascii(new String[]{
                        "..####...####..", ".######.######.", "###############",
                        "###############", ".#############.", "..###########..",
                        "...#########...", "....#######....", ".....#####.....",
                        "......###......", ".......#......."}, v);
                return Engine.outline(f);
            }
        }));

        l.add(new Item("i2", "icon", "星星", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                double[][] p = new double[10][2];
                for (int a = 0; a < 10; a++) {
                    double s = Math.toRadians(-90 + 36 * a);
                    double len = (a % 2 == 1) ? 3.4 : 8.2;
                    p[a] = new double[]{11.5 + len * Math.sin(s), 8 + len * Math.cos(s)};
                }
                Engine.poly(f, p, v);
                return Engine.outline(f);
            }
        }));
        l.add(new Item("i3", "icon", "闪电", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.poly(f, new double[][]{{1, 11}, {1, 14}, {9, 5}, {9, 8}}, v);
                Engine.poly(f, new double[][]{{9, 8}, {9, 11}, {18, 2}, {18, 5}}, v);
                return f;
            }
        }));
        l.add(new Item("i4", "icon", "Wi-Fi", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                double[] rs = {3.2, 7, 10.8};
                for (double r : rs) Engine.arc(f, 18, 8, r, 40, 140, v, 1.2);
                Engine.disc(f, 20.5, 8, 1.2, v);
                return f;
            }
        }));
        l.add(new Item("i5", "icon", "音符", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.disc(f, 16.5, 6.2, 2.4, v);
                Engine.line(f, 4, 8.4, 16, 8.4, v, 1);
                Engine.line(f, 4, 8.4, 6.5, 11.5, v, 1.2);
                Engine.line(f, 6.5, 11.5, 10.5, 12.5, v, 1.2);
                return f;
            }
        }));
        l.add(new Item("i6", "icon", "箭头向上", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.poly(f, new double[][]{{2, 8}, {9, 2}, {9, 6}, {19, 6},
                        {19, 10}, {9, 10}, {9, 14}}, v);
                return Engine.outline(f);
            }
        }));
        l.add(new Item("i7", "icon", "对勾", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.line(f, 9, 2, 14, 7, v, 2);
                Engine.line(f, 14, 7, 4, 15, v, 2);
                return f;
            }
        }));
        l.add(new Item("i8", "icon", "叉号", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.line(f, 4, 4, 18, 12, v, 2);
                Engine.line(f, 4, 12, 18, 4, v, 2);
                return f;
            }
        }));
        l.add(new Item("i9", "icon", "月亮", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                for (int r = 2; r <= 20; r++)
                    for (int c = 0; c < 17; c++) {
                        double a = Math.hypot(r - 11, c - 8);
                        double b = Math.hypot(r - 8.8, c - 10.6);
                        if (a <= 7.4 && b >= 6.2) Engine.paint(f, r, c, v);
                    }
                return f;
            }
        }));
        l.add(new Item("i10", "icon", "太阳", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.ring(f, 11, 8, 4.3, 1.3, v);
                for (int n = 0; n < 8; n++) {
                    double a = Math.toRadians(n * 45);
                    Engine.line(f, 11 + 5.8 * Math.sin(a), 8 + 5.8 * Math.cos(a),
                            11 + 8.2 * Math.sin(a), 8 + 8.2 * Math.cos(a), v, 1);
                }
                return f;
            }
        }));
        l.add(new Item("i11", "icon", "咖啡", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.line(f, 9, 2, 9, 10, v, 1);
                Engine.line(f, 17, 2, 17, 10, v, 1);
                Engine.line(f, 9, 2, 17, 2, v, 1);
                Engine.line(f, 9, 10, 17, 10, v, 1);
                Engine.arc(f, 13, 10, 3, -70, 70, v, 1.3);
                Engine.line(f, 3, 5, 5, 4, v, 1);
                Engine.line(f, 5, 4, 7, 5, v, 1);
                Engine.line(f, 3, 8.5, 5, 7.5, v, 1);
                Engine.line(f, 5, 7.5, 7, 8.5, v, 1);
                return f;
            }
        }));
        l.add(new Item("i12", "icon", "骷髅", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.ring(f, 9.5, 8, 6.6, 1, v);
                Engine.disc(f, 9, 5.3, 1.7, v);
                Engine.disc(f, 9, 10.7, 1.7, v);
                Engine.paint(f, 12, 8, v);
                Engine.paint(f, 13, 8, v);
                Engine.line(f, 15, 4, 15, 12, v, 1);
                Engine.line(f, 15, 4, 18, 4, v, 1);
                Engine.line(f, 15, 12, 18, 12, v, 1);
                Engine.line(f, 18, 4, 18, 12, v, 1);
                Engine.line(f, 16, 7, 18, 7, v, 1);
                Engine.line(f, 16, 9, 18, 9, v, 1);
                return f;
            }
        }));
        l.add(new Item("i13", "icon", "唱片", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.ring(f, 11, 8, 7.8, 1, v);
                Engine.ring(f, 11, 8, 4.6, 0.9, v);
                Engine.disc(f, 11, 8, 1.4, v);
                return f;
            }
        }));
        l.add(new Item("i14", "icon", "多云", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.disc(f, 13, 5.5, 3.6, v);
                Engine.disc(f, 11, 8.5, 4.6, v);
                Engine.disc(f, 13, 11.5, 3.4, v);
                Engine.poly(f, new double[][]{{12, 4}, {12, 12}, {16, 12}, {16, 4}}, v);
                return Engine.outline(f);
            }
        }));
        l.add(new Item("i15", "icon", "下雨", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.disc(f, 9, 5.5, 3.4, v);
                Engine.disc(f, 7, 8.5, 4.4, v);
                Engine.disc(f, 9, 11.5, 3.2, v);
                Engine.poly(f, new double[][]{{8, 4}, {8, 12}, {12, 12}, {12, 4}}, v);
                int[] o = Engine.outline(f);
                for (double a : new double[]{4, 7.5, 11}) {
                    Engine.line(o, 15, a, 19, a - 1.5, v, 1);
                }
                return o;
            }
        }));
        l.add(new Item("i16", "icon", "雪花", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.line(f, 3, 8, 19, 8, v, 1);
                Engine.line(f, 4, 3.4, 18, 12.6, v, 1);
                Engine.line(f, 4, 12.6, 18, 3.4, v, 1);
                double[][] pts = {{3, 8}, {19, 8}, {4, 3.4}, {18, 12.6}, {4, 12.6}, {18, 3.4}};
                for (double[] p : pts) Engine.disc(f, p[0], p[1], 1, v);
                return f;
            }
        }));
        l.add(new Item("i17", "icon", "信封", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.line(f, 6, 1, 6, 15, v, 1);
                Engine.line(f, 17, 1, 17, 15, v, 1);
                Engine.line(f, 6, 1, 17, 1, v, 1);
                Engine.line(f, 6, 15, 17, 15, v, 1);
                Engine.line(f, 6, 1, 12, 8, v, 1);
                Engine.line(f, 6, 15, 12, 8, v, 1);
                return f;
            }
        }));
        l.add(new Item("i18", "icon", "播放", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.poly(f, new double[][]{{5, 5}, {17, 5}, {11, 14}}, v);
                return Engine.outline(f);
            }
        }));

        l.add(new Item("u2", "util", "空边框", new Build() {
            public int[] make(int v) {
                int[] f = M.blank();
                Engine.border(f, v);
                return f;
            }
        }));
        l.add(new Item("u3", "util", "点阵底纹", new Build() {
            public int[] make(int v) {
                return Engine.dither(130);
            }
        }));

        CACHE = l;
        return l;
    }

    public static int count(String cat, int mine) {
        if ("all".equals(cat)) return all().size();
        if ("mine".equals(cat)) return mine;
        int n = 0;
        for (Item i : all()) if (i.cat.equals(cat)) n++;
        return n;
    }

    public static List<Item> byCat(String cat) {
        List<Item> out = new ArrayList<Item>();
        for (Item i : all()) if (i.cat.equals(cat)) out.add(i);
        return out;
    }
}
