package com.amoo.backscreen;

import android.content.Context;

/**
 * 提醒帧构建：按应用分类给角标（字母或图标），标题渲染在下半区。
 *
 * 从 MainActivity 抽出：常驻服务在「新提醒自动显示」开启时也要用它推帧，
 * 与页签内手动生成保持同一条渲染路径。
 */
public final class Remind {

    private Remind() {
    }

    public static int[] frame(Context c, String app, String title) {
        int[] f = M.blank();
        String letter = "MSG";
        String icon = "bubble";
        String a = app == null ? "" : app;
        if (a.equals("微信")) {
            letter = "WX";
            icon = "bubble";
        } else if (a.equals("QQ") || a.equals("TIM")) {
            letter = "QQ";
            icon = "round";
        } else if (a.equals("短信")) {
            letter = "SMS";
            icon = "mail5";
        } else if (a.equals("电话")) {
            letter = "TEL";
            icon = "phone";
        } else if (a.equals("钉钉")) {
            letter = "DD";
            icon = "diamond";
        } else if (a.equals("飞书")) {
            letter = "FS";
            icon = "cross5";
        } else if (a.equals("日程")) {
            letter = "CAL";
            icon = "calendar";
        }
        Prefs prefs = new Prefs(c);
        if ("icon".equals(prefs.badgeStyle)) {
            String[] g = new String[]{".###.", "#...#", "#.#.#", ".###.", "..#.."};
            if (icon.equals("mail5")) g = new String[]{"#####", "#.#.#", "#.#.#", "#...#", "#####"};
            else if (icon.equals("phone")) g = new String[]{"##...", "####.", "..###", "...##", "...##"};
            else if (icon.equals("diamond")) g = new String[]{"..#..", ".###.", "#####", ".###.", "..#.."};
            else if (icon.equals("cross5")) g = new String[]{"#...#", ".#.#.", "..#..", ".#.#.", "#...#"};
            else if (icon.equals("round")) g = new String[]{".###.", "#####", "#####", ".###.", ".#..."};
            else if (icon.equals("calendar")) g = new String[]{"#####", "#.#.#", "#####", "#...#", "#####"};
            Engine.stamp(f, g, 0, (M.W - 5) / 2, 255);
        } else {
            Engine.textCenter(f, letter, 0, 255);
        }
        String t = title == null ? "" : title.trim();
        if (t.length() > 4) t = t.substring(0, 4);
        if (t.isEmpty()) t = Str.t("提醒");
        int[] text = Img.text(t, Engine.sizeLevel(t.length() >= 3 ? 13 : 15), 255);
        for (int r = 6; r < M.H; r++) {
            for (int col = 0; col < M.W; col++) {
                if (text[r * M.W + col] > 0) M.set(f, col, r, 255);
            }
        }
        return f;
    }
}
