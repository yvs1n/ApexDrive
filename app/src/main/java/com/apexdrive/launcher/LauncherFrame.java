package com.apexdrive.launcher;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Keep one hierarchy so a size change never restarts a trip or a phone session. */
public final class LauncherFrame extends FrameLayout {
    private int lastWidth, lastHeight;
    public LauncherFrame(Context context, AttributeSet attrs) { super(context, attrs); }

    private int px(int dp) { return Math.round(dp * getResources().getDisplayMetrics().density); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        if (w != lastWidth || h != lastHeight) {
            lastWidth = w;
            lastHeight = h;
            fit(Math.round(w / getResources().getDisplayMetrics().density),
                    Math.round(h / getResources().getDisplayMetrics().density));
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void fit(int w, int h) {
        boolean bottom = WindowFit.bottomRail(w, h);
        boolean compact = w < 960 || h < 520;
        int pad = compact ? 4 : 8;
        int railSize = bottom ? 72 : compact ? 72 : 96;
        LinearLayout rail = findViewById(R.id.driverRail);
        LayoutParams bounds = (LayoutParams) rail.getLayoutParams();
        bounds.gravity = Gravity.START | Gravity.BOTTOM;
        bounds.width = bottom ? -1 : px(railSize);
        bounds.height = bottom ? px(railSize) : -1;
        bounds.setMargins(px(pad), px(pad), px(pad), px(pad));
        rail.setOrientation(bottom ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        rail.setPadding(px(pad), px(pad), px(pad), px(pad));
        for (int i = 0; i < rail.getChildCount(); i++) {
            View item = rail.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) item.getLayoutParams();
            if (!(item instanceof LinearLayout)) {
                item.setVisibility(bottom ? GONE : VISIBLE);
                continue;
            }
            lp.width = bottom ? 0 : -1;
            lp.height = bottom ? -1 : px(Math.min(76, (h - 4 * pad - 16) / 6));
            lp.weight = bottom ? 1 : 0;
            lp.topMargin = !bottom && i > 0 && i < 5 ? px(4) : 0;
            View icon = ((LinearLayout) item).getChildAt(0);
            icon.getLayoutParams().width = icon.getLayoutParams().height = px(h < 395 && !bottom ? 22 : 32);
        }
        int start = bottom ? pad : railSize + 3 * pad;
        LayoutParams body = (LayoutParams) findViewById(R.id.viewContainer).getLayoutParams();
        body.setMarginStart(px(start));
        body.setMarginEnd(px(pad));
        body.topMargin = px(52 + pad * 2 + (compact ? 0 : 4));
        body.bottomMargin = px(bottom ? railSize + pad * 2 : pad);
        LinearLayout bar = findViewById(R.id.headerBar);
        LayoutParams header = (LayoutParams) bar.getLayoutParams();
        header.setMarginStart(px(start));
        header.setMarginEnd(px(pad));
        header.topMargin = px(pad);
        int available = w - start - pad;
        int inset = px(available < 540 ? 6 : 24);
        bar.setPadding(inset, 0, inset, 0);
        header.resolveLayoutDirection(getLayoutDirection());
        body.resolveLayoutDirection(getLayoutDirection());
        TextView weather = findViewById(R.id.tvWeatherText);
        weather.setHorizontallyScrolling(true);
        weather.setMaxLines(1);
        weather.setEllipsize(android.text.TextUtils.TruncateAt.END);
        weather.setMaxWidth(px(available < 540 ? 86 : available < 670 ? 125 : 240));
        TextView phone = findViewById(R.id.tvHeaderBluetooth);
        int phoneMax = available < 540 ? 0 : Math.min(220, available - 470);
        phone.setMaxWidth(px(phoneMax));
        phone.setVisibility(phoneMax == 0 ? GONE : VISIBLE);
        findViewById(R.id.pillHeaderBluetooth).setMinimumWidth(px(48));
        findViewById(R.id.tvGps).setVisibility(available < 410 ? GONE : VISIBLE);
        TextView clock = findViewById(R.id.tvClock);
        clock.setSingleLine();
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                clock, 14, 32, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
    }
}
