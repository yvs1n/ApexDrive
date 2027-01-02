package com.apexdrive.launcher;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Give fixed-height controls room to scroll only when they cannot fit the viewport. */
@android.annotation.SuppressLint("ViewConstructor") // Created only by inflatePage, never inflated from XML.
final class LauncherPage extends ScrollView {
    private final LinearLayout page;
    private final int layout;
    private final float density;
    private int contentHeight;
    private float speedSize;
    private HorizontalScrollView categories;
    private ScrollView sidebar;

    static View inflatePage(LayoutInflater inflater, int layout, ViewGroup parent) {
        return new LauncherPage(inflater, layout, parent);
    }

    private LauncherPage(LayoutInflater inflater, int layout, ViewGroup parent) {
        super(parent.getContext());
        this.layout = layout;
        density = getResources().getDisplayMetrics().density;
        page = (LinearLayout) inflater.inflate(layout, this, false);
        addView(page);
        if (layout == R.layout.view_audio) {
            for (int id : new int[]{R.id.btnSrcRadio, R.id.btnSrcBluetooth, R.id.btnSrcSpotify, R.id.btnSrcUsb}) {
                android.widget.TextView button = page.findViewById(id);
                button.setSingleLine();
                button.setPadding(px(2), 0, px(2), 0);
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        button, 12, 22, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
            }
        }
        setOverScrollMode(OVER_SCROLL_NEVER);
        if (layout == R.layout.view_setup) {
            sidebar = (ScrollView) page.getChildAt(0);
            categories = new HorizontalScrollView(getContext());
            categories.setBackgroundResource(R.drawable.ad_bg_tile);
        }
    }

    private int px(int dp) { return Math.round(dp * density); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = Math.round(MeasureSpec.getSize(widthSpec) / density);
        int h = Math.round(MeasureSpec.getSize(heightSpec) / density);
        contentHeight = MeasureSpec.getSize(heightSpec);
        if (layout == R.layout.view_dashboard) home(w, h);
        else if (layout == R.layout.view_setup) settings(w < 810);
        else if (layout == R.layout.view_apps) {
            GridView grid = findViewById(R.id.gvApps);
            int columns = WindowFit.columns(w);
            if (grid.getNumColumns() != columns) grid.setNumColumns(columns);
            findViewById(R.id.fieldSearchApps).getLayoutParams().width = px(Math.min(420, w));
        } else panels(w, h);
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void measureChildWithMargins(View child, int widthSpec, int usedWidth,
                                                     int heightSpec, int usedHeight) {
        child.measure(widthSpec, MeasureSpec.makeMeasureSpec(contentHeight, MeasureSpec.EXACTLY));
    }

    private void home(int w, int h) {
        boolean stack = WindowFit.stack(w, h);
        int gap = w < 820 ? 12 : 24;
        int count = 0;
        for (int i = 0; i < 2; i++) {
            LinearLayout row = (LinearLayout) page.getChildAt(i);
            if (row.getVisibility() != GONE) count += stack ? row.getChildCount() : 1;
        }
        int height = WindowFit.rowHeight(h, count, gap);
        android.widget.TextView speed = findViewById(R.id.tvSpeed);
        if (speed != null) {
            if (speedSize == 0) speedSize = speed.getTextSize();
            speed.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(speedSize, px(height - 128)));
        }
        for (int i = 0; i < 2; i++) {
            LinearLayout row = (LinearLayout) page.getChildAt(i);
            row.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = (LinearLayout.LayoutParams) row.getLayoutParams();
            int n = row.getChildCount();
            rp.topMargin = i * px(gap);
            rp.height = px(stack ? Math.max(0, n * height + (n - 1) * gap) : height);
            rp.weight = 0;
            for (int k = 0; k < n; k++) {
                View tile = row.getChildAt(k);
                boolean primary = tile.getId() == R.id.tileDrive || tile.getId() == R.id.tileNowPlaying;
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tile.getLayoutParams();
                lp.width = stack ? MATCH_PARENT : 0;
                lp.height = stack ? px(height) : MATCH_PARENT;
                lp.weight = stack ? 0 : primary ? (w < 820 ? 1.25f : 544f / 328) : 1;
                lp.setMarginStart(k == 0 || stack ? 0 : px(gap));
                lp.resolveLayoutDirection(getLayoutDirection());
                lp.topMargin = k > 0 && stack ? px(gap) : 0;
                if (tile.getId() != R.id.tileNowPlaying) {
                    int pad = px(height < 222 ? 8 : 16);
                    tile.setPadding(pad, pad, pad, pad);
                }
                if (tile.getId() == R.id.tileNowPlaying) {
                    float share = !secondary(row) ? .5f : w < 820 ? .55f : .62f;
                    int width = stack || n == 1 ? w : Math.round((w - gap) * share);
                    art(((LinearLayout) tile).getChildAt(0), width - 258, false);
                }
            }
        }
        contentHeight = Math.max(contentHeight, px(count * height + (count - 1) * gap));
    }

    private boolean secondary(LinearLayout row) {
        return row.findViewById(R.id.tileSpeed) != null || row.findViewById(R.id.cardBluetooth) != null;
    }

    private void art(View frame, int space, boolean square) {
        int size = px(Math.min(248, Math.max(0, space)));
        frame.setVisibility(size < px(78) ? GONE : VISIBLE);
        frame.getLayoutParams().width = size;
        if (square) frame.getLayoutParams().height = size;
    }

    private void panels(int w, int h) {
        boolean stack = w < 690 || h > w;
        boolean audio = layout == R.layout.view_audio;
        int first = audio ? 410 : stack ? 490 : 448;
        int second = audio ? 420 : 350;
        int gap = w < 820 ? 12 : 24;
        page.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        for (int i = 0; i < 2; i++) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) page.getChildAt(i).getLayoutParams();
            lp.width = stack ? MATCH_PARENT : 0;
            lp.height = stack ? px(i == 0 ? first : second) : MATCH_PARENT;
            lp.weight = stack ? 1 : i == 0 ? 544 : 328;
            lp.setMarginStart(stack ? 0 : px(i * gap));
            lp.resolveLayoutDirection(getLayoutDirection());
            lp.topMargin = stack ? px(i * gap) : 0;
        }
        contentHeight = Math.max(contentHeight, px(stack ? first + second + gap : first));
        if (audio) art(findViewById(R.id.audioArtFrame), (stack ? w : (w-gap)*544/872) - 289, true);
    }

    private void settings(boolean compact) {
        if (compact == (categories.getParent() == page)) return;
        ScrollView detail = findViewById(R.id.settingsContentScroll);
        ViewGroup from = compact ? sidebar : categories;
        ViewGroup to = compact ? categories : sidebar;
        LinearLayout list = (LinearLayout) from.getChildAt(0);
        from.removeView(list);
        page.removeView(from);
        page.setOrientation(compact ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        list.setOrientation(compact ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int inset = px(compact ? 4 : 16);
        list.setPadding(inset, inset, inset, inset);
        for (int i = 0; i < list.getChildCount(); i++) {
            list.getChildAt(i).getLayoutParams().width = compact ? px(245) : MATCH_PARENT;
        }
        to.addView(list, compact ? WRAP_CONTENT : MATCH_PARENT, WRAP_CONTENT);
        page.addView(to, 0, new LinearLayout.LayoutParams(compact ? MATCH_PARENT : px(280),
                compact ? px(76) : MATCH_PARENT));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) detail.getLayoutParams();
        lp.width = compact ? MATCH_PARENT : 0;
        lp.height = compact ? 0 : MATCH_PARENT;
        lp.setMarginStart(compact ? 0 : px(24));
        lp.resolveLayoutDirection(getLayoutDirection());
        lp.topMargin = compact ? px(8) : 0;
    }
}
