package com.amoo.backscreen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 自绘开关：40×22 胶囊，主色开 / 墨灰关，比系统 Switch 更贴近模板。 */
public class ToggleView extends View {

    public interface OnToggle {
        void onToggle(boolean on);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean checked;
    private OnToggle listener;
    private final float density;

    public ToggleView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        knob.setColor(Theme.SURFACE);
        setClickable(true);
    }

    private float dp(float v) {
        return v * density;
    }

    public void setChecked(boolean c) {
        checked = c;
        invalidate();
    }

    public boolean isChecked() {
        return checked;
    }

    public void setOnToggle(OnToggle l) {
        listener = l;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension((int) dp(40), (int) dp(22));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float h = getHeight();
        float w = getWidth();
        float r = h / 2f;
        track.setColor(checked ? Theme.PRIMARY : Theme.MUTED);
        cv.drawRoundRect(new RectF(0, 0, w, h), r, r, track);
        float kr = r - dp(3);
        float cx = checked ? w - r : r;
        knob.setColor(checked ? Theme.PRIMARY_FG : Theme.TEXT_DIM);
        cv.drawCircle(cx, h / 2f, kr, knob);
    }

    @Override
    public boolean performClick() {
        checked = !checked;
        invalidate();
        if (listener != null) listener.onToggle(checked);
        return super.performClick();
    }
}
