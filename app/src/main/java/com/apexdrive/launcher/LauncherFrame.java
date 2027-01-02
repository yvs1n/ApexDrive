package com.apexdrive.launcher;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Edge-to-edge OEM shell frame tuned for 1024x600 first (52dp top bar, 480dp canvas, 68dp bottom dock),
 * adapting cleanly to compact, portrait, and ultrawide windows without restarting activities.
 */
public final class LauncherFrame extends FrameLayout {
    private int lastWidth, lastHeight;

    public LauncherFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private int px(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        if (w != lastWidth || h != lastHeight) {
            lastWidth = w;
            lastHeight = h;
            float d = getResources().getDisplayMetrics().density;
            fit(Math.round(w / d), Math.round(h / d));
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void fit(int w, int h) {
        boolean bottom = WindowFit.bottomRail(w, h);
        boolean horizItems = WindowFit.horizontalDockItems(w, h);
        int barH = h < 440 ? 44 : 52;
        int dockSize = bottom ? (h < 440 ? 56 : 68) : 96;

        LinearLayout rail = findViewById(R.id.driverRail);
        LayoutParams railLp = (LayoutParams) rail.getLayoutParams();
        railLp.gravity = bottom ? Gravity.BOTTOM : Gravity.START;
        railLp.width = bottom ? LayoutParams.MATCH_PARENT : px(dockSize);
        railLp.height = bottom ? px(dockSize) : LayoutParams.MATCH_PARENT;
        railLp.setMargins(0, 0, 0, 0);
        rail.setOrientation(bottom ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        for (int i = 0; i < rail.getChildCount(); i++) {
            View child = rail.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            LinearLayout item = (LinearLayout) child;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) item.getLayoutParams();
            lp.width = bottom ? 0 : LayoutParams.MATCH_PARENT;
            lp.height = bottom ? LayoutParams.MATCH_PARENT : 0;
            lp.weight = 1f;
            item.setOrientation(horizItems ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

            View icon = item.getChildAt(0);
            int iconDp = horizItems ? 24 : (w < 420 ? 20 : 24);
            icon.getLayoutParams().width = px(iconDp);
            icon.getLayoutParams().height = px(iconDp);

            if (item.getChildCount() > 1 && item.getChildAt(1) instanceof TextView) {
                TextView label = (TextView) item.getChildAt(1);
                LinearLayout.LayoutParams tlp = (LinearLayout.LayoutParams) label.getLayoutParams();
                tlp.setMarginStart(horizItems ? px(8) : 0);
                tlp.topMargin = horizItems ? 0 : px(2);
                tlp.resolveLayoutDirection(getLayoutDirection());
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, horizItems ? 16f : (w < 420 ? 11f : 13f));
            }
        }

        int start = bottom ? 0 : dockSize + 1;
        View header = findViewById(R.id.headerBar);
        LayoutParams headerLp = (LayoutParams) header.getLayoutParams();
        headerLp.height = px(barH);
        headerLp.setMarginStart(px(start));
        headerLp.resolveLayoutDirection(getLayoutDirection());
        int hPad = px(w < 540 ? 10 : 20);
        header.setPadding(hPad, 0, hPad, 0);

        View headerDiv = findViewById(R.id.headerDivider);
        if (headerDiv != null) {
            LayoutParams hdl = (LayoutParams) headerDiv.getLayoutParams();
            hdl.topMargin = px(barH);
            hdl.setMarginStart(px(start));
            hdl.resolveLayoutDirection(getLayoutDirection());
        }

        View railDiv = findViewById(R.id.railDivider);
        if (railDiv != null) {
            LayoutParams rdl = (LayoutParams) railDiv.getLayoutParams();
            rdl.gravity = bottom ? Gravity.BOTTOM : Gravity.START;
            rdl.width = bottom ? LayoutParams.MATCH_PARENT : px(1);
            rdl.height = bottom ? px(1) : LayoutParams.MATCH_PARENT;
            rdl.setMarginStart(bottom ? 0 : px(dockSize));
            rdl.bottomMargin = bottom ? px(dockSize) : 0;
            rdl.resolveLayoutDirection(getLayoutDirection());
        }

        LayoutParams bodyLp = (LayoutParams) findViewById(R.id.viewContainer).getLayoutParams();
        bodyLp.setMarginStart(px(start));
        bodyLp.setMarginEnd(0);
        bodyLp.topMargin = px(barH + 1);
        bodyLp.bottomMargin = bottom ? px(dockSize + 1) : 0;
        bodyLp.resolveLayoutDirection(getLayoutDirection());

        int available = w - start;
        View brandName = findViewById(R.id.tvBrandName);
        if (brandName != null) brandName.setVisibility(available < 700 ? GONE : VISIBLE);

        TextView weather = findViewById(R.id.tvWeatherText);
        if (weather != null) {
            weather.setMaxWidth(px(available < 540 ? 64 : available < 760 ? 78 : 220));
            Object fullObj = weather.getTag();
            if (fullObj instanceof String) {
                String full = (String) fullObj;
                if (!full.isEmpty()) {
                    weather.setText(available < 760 ? full.split(" · ", 2)[0] : full);
                }
            }
        }

        View gpsText = findViewById(R.id.tvGps);
        if (gpsText != null) gpsText.setVisibility(available < 420 ? GONE : VISIBLE);

        TextView phone = findViewById(R.id.tvHeaderBluetooth);
        if (phone != null) {
            int phoneMax = available < 540 ? 0 : Math.min(168, Math.max(88, available - 490));
            phone.setMaxWidth(px(phoneMax));
            phone.setVisibility(phoneMax == 0 ? GONE : VISIBLE);
        }

        TextView clock = findViewById(R.id.tvClock);
        if (clock != null) {
            clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, available < 420 ? 18f : (barH < 52 ? 20f : 24f));
        }
    }
}
