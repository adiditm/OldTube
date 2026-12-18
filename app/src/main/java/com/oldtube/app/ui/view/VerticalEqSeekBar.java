package com.oldtube.app.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.Nullable;

/**
 * Lightweight vertical slider for a single equalizer frequency band (-12.0 dB to +12.0 dB).
 */
public class VerticalEqSeekBar extends View {

    public interface OnValueChangeListener {
        void onValueChanged(int tenthDb, boolean fromUser);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zeroTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbOuterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbInnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    private int minVal = -120;
    private int maxVal = 120;
    private int value = 0;
    private boolean eqEnabled = true;
    private OnValueChangeListener listener;

    private final float density;

    public VerticalEqSeekBar(Context context) {
        this(context, null);
    }

    public VerticalEqSeekBar(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public VerticalEqSeekBar(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = context.getResources().getDisplayMetrics().density;

        trackPaint.setColor(0xFF3A3A40);
        trackPaint.setStyle(Paint.Style.FILL);

        activePaint.setColor(0xFFFF2D2D);
        activePaint.setStyle(Paint.Style.FILL);

        zeroTickPaint.setColor(0x88FFFFFF);
        zeroTickPaint.setStrokeWidth(1.5f * density);

        thumbOuterPaint.setColor(Color.WHITE);
        thumbOuterPaint.setStyle(Paint.Style.FILL);

        thumbInnerPaint.setColor(0xFFFF2D2D);
        thumbInnerPaint.setStyle(Paint.Style.FILL);
    }

    public void setOnValueChangeListener(OnValueChangeListener listener) {
        this.listener = listener;
    }

    public void setRange(int minVal, int maxVal) {
        this.minVal = minVal;
        this.maxVal = maxVal;
        invalidate();
    }

    public void setValue(int tenthDb) {
        int clamped = Math.max(minVal, Math.min(maxVal, tenthDb));
        if (this.value != clamped) {
            this.value = clamped;
            invalidate();
        }
    }

    public int getValue() {
        return value;
    }

    public void setEqEnabled(boolean enabled) {
        this.eqEnabled = enabled;
        int accent = enabled ? 0xFFFF2D2D : 0xFF6B6B73;
        activePaint.setColor(accent);
        thumbInnerPaint.setColor(accent);
        thumbOuterPaint.setColor(enabled ? Color.WHITE : 0xFFB0B0B8);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w * 0.5f;
        float padV = 12f * density;
        float top = padV;
        float bottom = h - padV;
        if (bottom <= top) return;

        float trackHalfW = 2.5f * density;
        float corner = trackHalfW;

        // Background groove
        trackRect.set(cx - trackHalfW, top, cx + trackHalfW, bottom);
        canvas.drawRoundRect(trackRect, corner, corner, trackPaint);

        // Zero dB midpoint tick
        float midY = valueToY(0, top, bottom);
        float tickHalf = 9f * density;
        canvas.drawLine(cx - tickHalf, midY, cx + tickHalf, midY, zeroTickPaint);

        // Active fill between 0 dB and current value
        float thumbY = valueToY(value, top, bottom);
        float activeTop = Math.min(midY, thumbY);
        float activeBottom = Math.max(midY, thumbY);
        if (activeBottom - activeTop > 1f) {
            trackRect.set(cx - trackHalfW, activeTop, cx + trackHalfW, activeBottom);
            canvas.drawRoundRect(trackRect, corner, corner, activePaint);
        }

        // Thumb circle
        float radius = 8.5f * density;
        canvas.drawCircle(cx, thumbY, radius, thumbOuterPaint);
        canvas.drawCircle(cx, thumbY, 4f * density, thumbInnerPaint);
    }

    private float valueToY(int val, float top, float bottom) {
        float fraction = (float) (val - minVal) / (float) Math.max(1, maxVal - minVal);
        return bottom - fraction * (bottom - top);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            ViewParent p = getParent();
            if (p != null) p.requestDisallowInterceptTouchEvent(true);
            updateFromTouch(event.getY());
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            updateFromTouch(event.getY());
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            updateFromTouch(event.getY());
            ViewParent p = getParent();
            if (p != null) p.requestDisallowInterceptTouchEvent(false);
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromTouch(float y) {
        float padV = 12f * density;
        float top = padV;
        float bottom = getHeight() - padV;
        if (bottom <= top) return;

        float clampedY = Math.max(top, Math.min(bottom, y));
        float fraction = (bottom - clampedY) / (bottom - top);
        int raw = Math.round(minVal + fraction * (maxVal - minVal));
        // Snap to 0.5 dB steps and snap cleanly to 0 dB near center
        int snapped = Math.round(raw / 5.0f) * 5;
        if (Math.abs(snapped) <= 5) {
            snapped = 0;
        }
        snapped = Math.max(minVal, Math.min(maxVal, snapped));
        if (snapped != this.value) {
            this.value = snapped;
            invalidate();
            if (listener != null) {
                listener.onValueChanged(snapped, true);
            }
        }
    }
}
