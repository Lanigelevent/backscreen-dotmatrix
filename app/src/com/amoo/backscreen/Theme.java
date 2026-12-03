package com.amoo.backscreen;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;

/** 配色与尺寸：取自模板 CSS 变量（ink / bone / lime 三组）。 */
public final class Theme {

    public static final int BG = Color.rgb(11, 12, 9);          // --background   ink-950
    public static final int SURFACE = Color.rgb(18, 19, 15);     // --surface      ink-900
    public static final int SURFACE_MUTED = Color.rgb(23, 24, 19);// --surface-muted ink-850
    public static final int MUTED = Color.rgb(30, 31, 25);       // --muted        ink-800
    public static final int BORDER = Color.rgb(46, 47, 38);      // --border       ink-700
    public static final int TEXT = Color.rgb(247, 245, 234);      // --foreground   bone-50
    public static final int TEXT_DIM = Color.rgb(160, 158, 141);  // --muted-foreground bone-400
    public static final int PRIMARY = Color.rgb(198, 242, 77);    // --primary      lime-400
    public static final int PRIMARY_FG = Color.rgb(18, 23, 7);    // --primary-foreground
    public static final int PRIMARY_SOFT = Color.rgb(42, 53, 18); // --primary-soft
    public static final int SUCCESS = Color.rgb(111, 227, 164);   // green-400
    public static final int WARNING = Color.rgb(245, 200, 106);   // amber-400
    public static final int DANGER = Color.rgb(255, 122, 110);    // coral-400

    /** 点阵熄灭格颜色（模板 canvas 底色 ink-950 上再压一层） */
    public static final int DOT_OFF = Color.rgb(38, 40, 32);
    /** 点阵点亮格：主色 lime */
    public static final int DOT_ON = Color.rgb(198, 242, 77);

    // 模板 CSS 变量：--text-caption 12px / --text-body 14px / --text-title 16px
    public static final float CAPTION = 12f;
    public static final float BODY = 14f;
    public static final float TITLE = 16f;
    public static final float DISPLAY = 20f;
    // --leading-caption 16px / --leading-body 22px
    public static final float LEADING_CAPTION = 16f;
    public static final float LEADING_BODY = 22f;
    // --radius-lg 14px / --radius-md 10px / --radius-xl 20px
    public static final float RADIUS_LG = 14f;
    public static final float RADIUS_MD = 10f;

    private Theme() {
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    /** rounded-lg 卡片底 */
    public static GradientDrawable card(Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(SURFACE);
        d.setCornerRadius(dp(c, RADIUS_LG));
        return d;
    }

    /** 胶囊：选中用主色，未选中用 surface */
    public static GradientDrawable pill(Context c, boolean active) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(active ? PRIMARY : SURFACE_MUTED);
        d.setCornerRadius(dp(c, 40));
        if (!active) d.setStroke(dp(c, 1), BORDER);
        return d;
    }

    /** 顶部分段控件的「轨道」：整条圆角容器，5 段等分铺满。 */
    public static GradientDrawable segmentTrack(Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(SURFACE_MUTED);
        d.setCornerRadius(dp(c, 12));
        d.setStroke(dp(c, 1), BORDER);
        return d;
    }

    /** 分段控件的单段：选中填主色，未选中透明（让轨道底色透出来）。 */
    public static GradientDrawable segmentItem(Context c, boolean active) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(active ? PRIMARY : Color.TRANSPARENT);
        d.setCornerRadius(dp(c, 9));
        return d;
    }

    /** 正圆背景（浮动按钮用）。 */
    public static GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static GradientDrawable chip(Context c, boolean active) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(active ? PRIMARY_SOFT : MUTED);
        d.setCornerRadius(dp(c, 8));
        d.setStroke(dp(c, 1), active ? PRIMARY : BORDER);
        return d;
    }

    public static GradientDrawable box(Context c, boolean primary) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(primary ? PRIMARY : SURFACE_MUTED);
        d.setCornerRadius(dp(c, 8));
        if (!primary) d.setStroke(dp(c, 1), BORDER);
        return d;
    }

    public static GradientDrawable input(Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(MUTED);
        d.setCornerRadius(dp(c, 8));
        d.setStroke(dp(c, 1), BORDER);
        return d;
    }
}
