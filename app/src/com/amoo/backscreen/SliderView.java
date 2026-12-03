package com.amoo.backscreen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * 自绘滑块：与模板一致——4px 轨道 + 18px 圆点，整条可点可拖。
 * 系统 SeekBar 在自定义 drawable 下拖动手感会飘，这里自己算坐标。
 */
public class SliderView extends View {

    public interface OnChange {
        void onChange(int value, boolean fromUser);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int min = 0;
    private int max = 255;
    private int value = 0;
    private boolean enabled = true;
    private OnChange onChange;

    private final float density;

    public SliderView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        trackPaint.setColor(Theme.MUTED);
        fillPaint.setColor(Theme.PRIMARY);
        thumbPaint.setColor(Theme.PRIMARY);
        setFocusable(true);
    }

    private float dp(float v) {
        return v * density;
    }

    public void setRange(int min, int max) {
        this.min = min;
        this.max = Math.max(min + 1, max);
        invalidate();
    }

    public void setValue(int v) {
        value = Math.max(min, Math.min(max, v));
        invalidate();
    }

    public int getValue() {
        return value;
    }

    public void setEnabledState(boolean e) {
        enabled = e;
        setAlpha(e ? 1f : 0.4f);
    }

    public void setOnChange(OnChange l) {
        onChange = l;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, (int) dp(32));
    }

    private float thumbR() {
        return dp(10);
    }

    private float usable() {
        return getWidth() - dp(4) - 2 * thumbR() - dp(4);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float cy = getHeight() / 2f;
        float left = dp(4) + thumbR();
        float right = getWidth() - dp(4) - thumbR();
        float ratio = (value - min) / (float) (max - min);
        float cx = left + (right - left) * ratio;
        float trackH = dp(4);

        RectF bg = new RectF(left, cy - trackH / 2, right, cy + trackH / 2);
        cv.drawRoundRect(bg, trackH / 2, trackH / 2, trackPaint);
        if (cx > left) {
            RectF fg = new RectF(left, cy - trackH / 2, cx, cy + trackH / 2);
            cv.drawRoundRect(fg, trackH / 2, trackH / 2, fillPaint);
        }
        cv.drawCircle(cx, cy, thumbR(), thumbPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                update(e.getX());
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void update(float x) {
        float left = dp(4) + thumbR();
        float right = getWidth() - dp(4) - thumbR();
        float ratio = (x - left) / Math.max(1f, right - left);
        ratio = Math.max(0f, Math.min(1f, ratio));
        int v = Math.round(min + ratio * (max - min));
        if (v != value) {
            value = v;
            invalidate();
            if (onChange != null) onChange.onChange(value, true);
        }
    }
}
