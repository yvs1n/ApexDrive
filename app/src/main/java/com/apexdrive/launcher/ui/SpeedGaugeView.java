package com.apexdrive.launcher.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.apexdrive.launcher.R;

/**
 * Hardware-friendly 270-degree OEM digital speedometer cluster tuned for 1024x600 / Mali-400.
 *
 * Static dial geometry (background ring, tick marks, scale numerals) is pre-baked into a single
 * offscreen Bitmap only when size, theme palette, or km/h <-> mph units change. Live 1 Hz GPS
 * speed updates perform zero heap allocations inside {@link #onDraw(Canvas)}.
 */
public final class SpeedGaugeView extends View {

    private static final float START_ANGLE = 135f;
    private static final float SWEEP_ANGLE = 270f;
    private static final int MAX_KMH = 220;
    private static final int MAX_MPH = 140;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint majorTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint minorTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scaleLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint speedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint statusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF arcBounds = new RectF();
    private final RectF pillBounds = new RectF();

    private Bitmap dialCache;
    private boolean cacheDirty = true;

    private int speed = 0;
    private String speedText = "0";
    private boolean mph = false;
    private String unitText = "km/h";
    private String statusText = "Acquiring GPS";
    private boolean hasFix = false;

    private int colorAccent;
    private int colorLabel1;
    private int colorLabel2;
    private int colorLabel3;
    private int colorTrack;
    private int colorPillFill;
    private int colorOk;

    private float cx, cy, radius;

    public SpeedGaugeView(Context context) {
        this(context, null);
    }

    public SpeedGaugeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context ctx) {
        Typeface semibold = loadFont(ctx, R.font.atkinson_next_semibold);
        Typeface medium = loadFont(ctx, R.font.atkinson_next_medium);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);

        majorTickPaint.setStyle(Paint.Style.STROKE);
        majorTickPaint.setStrokeCap(Paint.Cap.BUTT);

        minorTickPaint.setStyle(Paint.Style.STROKE);
        minorTickPaint.setStrokeCap(Paint.Cap.BUTT);

        needlePaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStrokeCap(Paint.Cap.ROUND);

        scaleLabelPaint.setTextAlign(Paint.Align.CENTER);
        scaleLabelPaint.setTypeface(medium);

        speedPaint.setTextAlign(Paint.Align.CENTER);
        speedPaint.setTypeface(semibold);
        speedPaint.setFontFeatureSettings("tnum");

        unitPaint.setTextAlign(Paint.Align.CENTER);
        unitPaint.setTypeface(medium);

        statusPaint.setTextAlign(Paint.Align.LEFT);
        statusPaint.setTypeface(medium);

        dotPaint.setStyle(Paint.Style.FILL);
        pillPaint.setStyle(Paint.Style.FILL);

        setPalette(
                ContextCompat.getColor(ctx, R.color.ad_accent),
                ContextCompat.getColor(ctx, R.color.ad_label_1),
                ContextCompat.getColor(ctx, R.color.ad_label_2),
                ContextCompat.getColor(ctx, R.color.ad_label_3),
                ContextCompat.getColor(ctx, R.color.ad_separator),
                ContextCompat.getColor(ctx, R.color.ad_surface_2),
                ContextCompat.getColor(ctx, R.color.ad_ok)
        );
    }

    private static Typeface loadFont(Context ctx, int res) {
        try {
            Typeface tf = ResourcesCompat.getFont(ctx, res);
            return tf != null ? tf : Typeface.DEFAULT;
        } catch (Throwable ignored) {
            return Typeface.DEFAULT;
        }
    }

    public void setPalette(int accent, int label1, int label2, int label3,
                           int track, int pillFill, int okColor) {
        if (colorAccent == accent && colorLabel1 == label1 && colorLabel2 == label2
                && colorLabel3 == label3 && colorTrack == track
                && colorPillFill == pillFill && colorOk == okColor) {
            return;
        }
        colorAccent = accent;
        colorLabel1 = label1;
        colorLabel2 = label2;
        colorLabel3 = label3;
        colorTrack = track;
        colorPillFill = pillFill;
        colorOk = okColor;

        trackPaint.setColor(track);
        arcPaint.setColor(accent);
        needlePaint.setColor(accent);
        majorTickPaint.setColor(label2);
        minorTickPaint.setColor(track);
        scaleLabelPaint.setColor(label2);
        speedPaint.setColor(label1);
        unitPaint.setColor(label2);
        pillPaint.setColor(pillFill);

        cacheDirty = true;
        invalidate();
    }

    public void setSpeed(int value, boolean isMph) {
        int clamped = Math.max(0, value);
        boolean unitChanged = this.mph != isMph;
        if (this.speed == clamped && !unitChanged) return;
        this.speed = clamped;
        this.speedText = Integer.toString(clamped);
        if (unitChanged) {
            this.mph = isMph;
            this.unitText = isMph ? "mph" : "km/h";
            cacheDirty = true;
        }
        invalidate();
    }

    public void setUnit(boolean isMph) {
        if (this.mph == isMph) return;
        this.mph = isMph;
        this.unitText = isMph ? "mph" : "km/h";
        cacheDirty = true;
        invalidate();
    }

    public void setGpsBanner(boolean hasFix, String text) {
        String safe = text != null ? text : "";
        if (this.hasFix == hasFix && safe.equals(this.statusText)) return;
        this.hasFix = hasFix;
        this.statusText = safe;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        recycleCache();
        cacheDirty = true;
    }

    @Override
    protected void onDetachedFromWindow() {
        recycleCache();
        super.onDetachedFromWindow();
    }

    private void recycleCache() {
        if (dialCache != null) {
            dialCache.recycle();
            dialCache = null;
        }
    }

    private void ensureDialCache(int w, int h) {
        if (!cacheDirty && dialCache != null && dialCache.getWidth() == w && dialCache.getHeight() == h) {
            return;
        }
        recycleCache();
        cacheDirty = false;
        if (w <= 0 || h <= 0) return;

        float pad = Math.max(10f, Math.min(w, h) * 0.045f);
        float availW = w - pad * 2f;
        float availH = h - pad * 2f;
        // 270-degree dial sits taller than wide if centered; slightly shift center down for optical balance.
        radius = Math.min(availW, availH) * 0.485f;
        cx = w * 0.5f;
        cy = h * 0.515f;

        float stroke = Math.max(4f, radius * 0.036f);
        trackPaint.setStrokeWidth(stroke);
        arcPaint.setStrokeWidth(stroke * 1.35f);
        majorTickPaint.setStrokeWidth(Math.max(2f, radius * 0.014f));
        minorTickPaint.setStrokeWidth(Math.max(1.2f, radius * 0.008f));
        needlePaint.setStrokeWidth(Math.max(3.5f, radius * 0.026f));

        scaleLabelPaint.setTextSize(Math.max(12f, radius * 0.118f));
        speedPaint.setTextSize(Math.max(36f, radius * 0.62f));
        unitPaint.setTextSize(Math.max(14f, radius * 0.135f));
        statusPaint.setTextSize(Math.max(12f, radius * 0.105f));

        float arcR = radius * 0.96f;
        arcBounds.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR);

        dialCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(dialCache);

        // Outer quiet track arc
        c.drawArc(arcBounds, START_ANGLE, SWEEP_ANGLE, false, trackPaint);

        int maxVal = mph ? MAX_MPH : MAX_KMH;
        int majorStep = 20;
        int minorStep = mph ? 5 : 5;
        float outerTickR = radius * 0.92f;
        float majorInnerR = radius * 0.82f;
        float midInnerR = radius * 0.855f;
        float minorInnerR = radius * 0.88f;
        float labelR = radius * 0.715f;
        Paint.FontMetrics fm = scaleLabelPaint.getFontMetrics();
        float labelVOffset = -(fm.ascent + fm.descent) * 0.5f;

        for (int v = 0; v <= maxVal; v += minorStep) {
            double rad = Math.toRadians(START_ANGLE + (SWEEP_ANGLE * v / (float) maxVal));
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            boolean isMajor = (v % majorStep == 0);
            boolean isMid = !isMajor && (v % 10 == 0);
            float innerR = isMajor ? majorInnerR : (isMid ? midInnerR : minorInnerR);
            Paint p = isMajor ? majorTickPaint : minorTickPaint;
            c.drawLine(cx + innerR * cos, cy + innerR * sin,
                    cx + outerTickR * cos, cy + outerTickR * sin, p);
            if (isMajor) {
                c.drawText(Integer.toString(v),
                        cx + labelR * cos,
                        cy + labelR * sin + labelVOffset,
                        scaleLabelPaint);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        ensureDialCache(w, h);
        if (dialCache != null) {
            canvas.drawBitmap(dialCache, 0f, 0f, null);
        }

        int maxVal = mph ? MAX_MPH : MAX_KMH;
        float fraction = Math.min(1f, speed / (float) maxVal);
        if (fraction > 0.002f) {
            float sweep = SWEEP_ANGLE * fraction;
            canvas.drawArc(arcBounds, START_ANGLE, sweep, false, arcPaint);

            // Crisp needle pip along outer scale ring
            double rad = Math.toRadians(START_ANGLE + sweep);
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            float rIn = radius * 0.78f;
            float rOut = radius * 0.99f;
            canvas.drawLine(cx + rIn * cos, cy + rIn * sin,
                    cx + rOut * cos, cy + rOut * sin, needlePaint);
        }

        // Centered digital speed + unit
        Paint.FontMetrics sfm = speedPaint.getFontMetrics();
        float speedBaseline = cy - (sfm.ascent + sfm.descent) * 0.36f;
        canvas.drawText(speedText, cx, speedBaseline, speedPaint);

        float unitBaseline = speedBaseline + unitPaint.getTextSize() * 1.48f;
        canvas.drawText(unitText, cx, unitBaseline, unitPaint);

        // Status pill anchored cleanly in the bottom 90-degree dial opening
        if (!statusText.isEmpty()) {
            float pillCy = cy + radius * 0.74f;
            float dotR = Math.max(4f, statusPaint.getTextSize() * 0.28f);
            float gap = dotR * 2.2f;
            float textW = statusPaint.measureText(statusText);
            float padH = statusPaint.getTextSize() * 0.85f;
            float padV = statusPaint.getTextSize() * 0.48f;
            float contentW = dotR * 2f + gap + textW;
            float pillW = contentW + padH * 2f;
            float pillH = statusPaint.getTextSize() + padV * 2f;
            pillBounds.set(cx - pillW * 0.5f, pillCy - pillH * 0.5f,
                    cx + pillW * 0.5f, pillCy + pillH * 0.5f);
            canvas.drawRoundRect(pillBounds, pillH * 0.5f, pillH * 0.5f, pillPaint);

            dotPaint.setColor(hasFix ? colorOk : colorLabel3);
            float dotCx = pillBounds.left + padH + dotR;
            canvas.drawCircle(dotCx, pillCy, dotR, dotPaint);

            statusPaint.setColor(hasFix ? colorLabel1 : colorLabel2);
            Paint.FontMetrics pfm = statusPaint.getFontMetrics();
            float textBase = pillCy - (pfm.ascent + pfm.descent) * 0.5f;
            canvas.drawText(statusText, dotCx + dotR + gap, textBase, statusPaint);
        }
    }
}
