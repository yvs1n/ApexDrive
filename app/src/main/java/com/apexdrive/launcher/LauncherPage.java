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

/**
 * Lightweight adaptive page wrapper.
 *
 * Caches last measured (w, h) so 1024x600 never mutates LayoutParams repeatedly on steady-state
 * frames. On standard landscape (1024x600, 800x480, ultrawide), pages fit directly in one pass;
 * on portrait or narrow windows, columns stack cleanly and become vertically scrollable.
 */
@android.annotation.SuppressLint("ViewConstructor") // Created only by inflatePage, never inflated from XML.
final class LauncherPage extends ScrollView {
    private final LinearLayout page;
    private final int layout;
    private final float density;
    private int lastW = -1, lastH = -1;
    private int contentHeight;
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
                if (button != null) {
                    button.setSingleLine();
                    button.setPadding(px(2), 0, px(2), 0);
                }
            }
        }
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
        if (layout == R.layout.view_setup) {
            sidebar = (ScrollView) page.getChildAt(0);
            categories = new HorizontalScrollView(getContext());
            categories.setHorizontalScrollBarEnabled(false);
            categories.setBackgroundResource(R.drawable.ad_bg_tile);
        }
    }

    private int px(int dp) {
        return Math.round(dp * density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int rawW = MeasureSpec.getSize(widthSpec);
        int rawH = MeasureSpec.getSize(heightSpec);
        if (rawW != lastW || rawH != lastH) {
            lastW = rawW;
            lastH = rawH;
            int w = Math.round(rawW / density);
            int h = Math.round(rawH / density);
            contentHeight = rawH;
            if (layout == R.layout.view_dashboard) {
                home(w, h);
            } else if (layout == R.layout.view_setup) {
                settings(w < 780);
            } else if (layout == R.layout.view_apps) {
                GridView grid = findViewById(R.id.gvApps);
                int cols = WindowFit.columns(w);
                if (grid != null && grid.getNumColumns() != cols) grid.setNumColumns(cols);
                View search = findViewById(R.id.fieldSearchApps);
                if (search != null) search.getLayoutParams().width = px(Math.min(420, Math.max(200, w - 32)));
            } else {
                panels(w, h);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void measureChildWithMargins(View child, int widthSpec, int usedWidth,
                                           int heightSpec, int usedHeight) {
        child.measure(widthSpec, MeasureSpec.makeMeasureSpec(contentHeight, MeasureSpec.EXACTLY));
    }

    /** Edge-to-edge 2-column OEM Home cockpit on landscape; clean vertical stack on portrait/narrow. */
    private void home(int w, int h) {
        boolean stack = WindowFit.stack(w, h);
        View leftCol = page.findViewById(R.id.tileSpeed);
        View divider = page.findViewById(R.id.homeColumnDivider);
        View rightCol = page.findViewById(R.id.homeRightColumn);
        if (leftCol == null || rightCol == null) return;

        page.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        boolean compact = w < 900 || h < 440;

        LinearLayout.LayoutParams lpLeft = (LinearLayout.LayoutParams) leftCol.getLayoutParams();
        LinearLayout.LayoutParams lpRight = (LinearLayout.LayoutParams) rightCol.getLayoutParams();
        if (stack) {
            int gaugeH = Math.max(340, Math.min(440, Math.round(h * 0.44f)));
            int rightH = 468;
            lpLeft.width = MATCH_PARENT;
            lpLeft.height = px(gaugeH);
            lpLeft.weight = 0;
            lpRight.width = MATCH_PARENT;
            lpRight.height = px(rightH);
            lpRight.weight = 0;
            if (divider != null) {
                LinearLayout.LayoutParams dlp = (LinearLayout.LayoutParams) divider.getLayoutParams();
                dlp.width = MATCH_PARENT;
                dlp.height = px(1);
            }
            contentHeight = Math.max(contentHeight, px(gaugeH + 1 + rightH));
        } else {
            lpLeft.width = 0;
            lpLeft.height = MATCH_PARENT;
            lpLeft.weight = compact ? 340 : 408;
            lpRight.width = 0;
            lpRight.height = MATCH_PARENT;
            lpRight.weight = compact ? 460 : 615;
            if (divider != null) {
                LinearLayout.LayoutParams dlp = (LinearLayout.LayoutParams) divider.getLayoutParams();
                dlp.width = px(1);
                dlp.height = MATCH_PARENT;
            }
            contentHeight = Math.max(contentHeight, px(Math.min(h, 420)));
        }

        // Adapt compact media art & coffee preset on very tight widths
        View art = page.findViewById(R.id.homeArtFrame);
        if (art != null) {
            int artDp = (w < 420) ? 0 : (compact && !stack ? 72 : 92);
            art.setVisibility(artDp == 0 ? GONE : VISIBLE);
            if (artDp > 0) {
                art.getLayoutParams().width = px(artDp);
                art.getLayoutParams().height = px(artDp);
            }
        }
        View coffee = page.findViewById(R.id.btnPlaceCoffee);
        if (coffee != null) {
            coffee.setVisibility(w < 460 ? GONE : VISIBLE);
        }
        int padH = px(w < 540 ? 12 : (compact ? 16 : 24));
        for (int id : new int[]{R.id.tileDrive, R.id.tileNowPlaying, R.id.cardBluetooth}) {
            View band = page.findViewById(id);
            if (band != null) band.setPadding(padH, px(compact ? 10 : 14), padH, px(compact ? 10 : 14));
        }
    }

    private void panels(int w, int h) {
        boolean stack = WindowFit.stack(w, h);
        boolean audio = layout == R.layout.view_audio;
        int pad = w < 600 ? 8 : 16;
        int gap = w < 820 ? 12 : 16;
        page.setPadding(px(pad), px(pad), px(pad), px(pad));
        int first = audio ? 380 : stack ? 450 : 440;
        int second = audio ? 390 : 340;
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
        contentHeight = Math.max(contentHeight, px(stack ? first + second + gap + pad * 2 : h));
        if (audio) {
            View art = findViewById(R.id.audioArtFrame);
            if (art != null) {
                int avail = (stack ? w - pad * 2 : (w - pad * 2 - gap) * 544 / 872) - 240;
                int size = px(Math.min(160, Math.max(0, avail)));
                art.setVisibility(size < px(72) ? GONE : VISIBLE);
                if (size >= px(72)) {
                    art.getLayoutParams().width = size;
                    art.getLayoutParams().height = size;
                }
            }
        }
    }

    private void settings(boolean compact) {
        int pad = compact ? 8 : 16;
        page.setPadding(px(pad), px(pad), px(pad), px(pad));
        if (compact == (categories.getParent() == page)) return;
        ScrollView detail = findViewById(R.id.settingsContentScroll);
        ViewGroup from = compact ? sidebar : categories;
        ViewGroup to = compact ? categories : sidebar;
        LinearLayout list = (LinearLayout) from.getChildAt(0);
        from.removeView(list);
        page.removeView(from);
        page.setOrientation(compact ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        list.setOrientation(compact ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int inset = px(compact ? 4 : 14);
        list.setPadding(inset, inset, inset, inset);
        for (int i = 0; i < list.getChildCount(); i++) {
            list.getChildAt(i).getLayoutParams().width = compact ? px(210) : MATCH_PARENT;
        }
        to.addView(list, compact ? WRAP_CONTENT : MATCH_PARENT, WRAP_CONTENT);
        page.addView(to, 0, new LinearLayout.LayoutParams(
                compact ? MATCH_PARENT : px(260),
                compact ? px(72) : MATCH_PARENT));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) detail.getLayoutParams();
        lp.width = compact ? MATCH_PARENT : 0;
        lp.height = compact ? 0 : MATCH_PARENT;
        lp.setMarginStart(compact ? 0 : px(16));
        lp.resolveLayoutDirection(getLayoutDirection());
        lp.topMargin = compact ? px(8) : 0;
    }
}
