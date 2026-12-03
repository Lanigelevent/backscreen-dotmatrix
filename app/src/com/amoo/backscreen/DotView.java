package com.amoo.backscreen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** 点阵画布：与模板一致的墨黑底 + 青柠亮点，可只读预览，也可手指绘制。 */
public class DotView extends View {

    public interface OnChange {
        void onChanged(int[] frame);
    }

    private int[] frame = M.blank();
    private boolean editable = false;
    private int brush = 1;
    private OnChange onChange;

    private final Paint off = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint on = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float cell;
    private float ox;
    private float oy;
    private boolean paintOn = true;

    public DotView(Context c) {
        super(c);
        bg.setColor(Theme.SURFACE_MUTED);
        off.setColor(Theme.DOT_OFF);
        on.setColor(Theme.DOT_ON);
    }

    public void setEditable(boolean e) {
        editable = e;
        setClickable(e);
    }

    public void setBrush(int b) {
        brush = Math.max(1, Math.min(3, b));
    }

    public void setOnChange(OnChange l) {
        onChange = l;
    }

    public void setFrame(int[] f) {
        frame = f == null ? M.blank() : f;
        invalidate();
    }

    public int[] getFrame() {
        return frame;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        int byH = h > 0 ? (int) (h * M.W / (float) M.H) : w;
        int size = Math.min(w, byH);
        if (size <= 0) size = w;
        setMeasuredDimension(size, (int) (size * M.H / (float) M.W));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        cell = Math.min(w / (float) M.W, h / (float) M.H);
        ox = (w - cell * M.W) / 2f;
        oy = (h - cell * M.H) / 2f;
        android.graphics.RectF rect = new android.graphics.RectF(ox, oy,
                ox + cell * M.W, oy + cell * M.H);
        float radius = cell * 1.2f;
        cv.drawRoundRect(rect, radius, radius, bg);

        float r = Math.max(1.0f, cell * 0.33f);
        for (int y = 0; y < M.H; y++) {
            for (int x = 0; x < M.W; x++) {
                float cx = ox + x * cell + cell / 2f;
                float cy = oy + y * cell + cell / 2f;
                int v = frame[y * M.W + x];
                if (v > 0) {
                    on.setAlpha((int) (60 + 195 * v / 255f));
                    cv.drawCircle(cx, cy, r, on);
                } else {
                    cv.drawCircle(cx, cy, Math.max(0.6f, r * 0.26f), off);
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!editable) return super.onTouchEvent(e);
        int x = (int) ((e.getX() - ox) / cell);
        int y = (int) ((e.getY() - oy) / cell);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (x < 0 || y < 0 || x >= M.W || y >= M.H) return true;
            paintOn = frame[y * M.W + x] == 0;
        }
        int half = brush / 2;
        for (int dy = -half; dy <= half; dy++) {
            for (int dx = -half; dx <= half; dx++) {
                M.set(frame, x + dx, y + dy, paintOn ? 255 : 0);
            }
        }
        invalidate();
        if (onChange != null) onChange.onChanged(frame);
        return true;
    }
}
