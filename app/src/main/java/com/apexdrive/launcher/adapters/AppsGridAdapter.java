package com.apexdrive.launcher.adapters;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.apexdrive.launcher.R;
import com.apexdrive.launcher.models.AppInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

public class AppsGridAdapter extends BaseAdapter {
    public interface OnAppClickListener {
        void onAppClick(AppInfo app);
    }

    private static final int MAX_ICON_CACHE_BYTES = 2 * 1024 * 1024;
    private static final int ICON_SIZE_DP = 72;

    private final Context appContext;
    private final PackageManager packageManager;
    private final List<AppInfo> fullList;
    private final List<AppInfo> filteredList;
    private final Map<String, Long> stableIds = new HashMap<>();
    private long nextStableId = 1L;
    private final LayoutInflater inflater;
    private final ExecutorService iconExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> iconCache;
    private final Set<String> inFlightKeys = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private boolean refreshScheduled = false;
    private final Runnable refreshRunnable = () -> {
        refreshScheduled = false;
        notifyDataSetChanged();
    };
    private final int iconPx;
    private OnAppClickListener clickListener;
    private String currentQuery = "";

    public AppsGridAdapter(Context context, List<AppInfo> apps, ExecutorService iconExecutor) {
        this.appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        this.packageManager = appContext.getPackageManager();
        this.fullList = new ArrayList<>(apps);
        this.filteredList = new ArrayList<>(apps);
        this.inflater = LayoutInflater.from(context);
        this.iconExecutor = iconExecutor;
        float density = context.getResources().getDisplayMetrics().density;
        this.iconPx = Math.max(1, Math.round(ICON_SIZE_DP * density));
        int budget = (int) Math.min(MAX_ICON_CACHE_BYTES, Math.max(512 * 1024L, Runtime.getRuntime().maxMemory() / 32L));
        this.iconCache = new LruCache<String, Bitmap>(budget) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value != null ? value.getByteCount() : 0;
            }
        };
        assignStableIds(apps);
    }

    public void setOnAppClickListener(OnAppClickListener listener) {
        this.clickListener = listener;
    }

    public void updateData(List<AppInfo> apps) {
        this.fullList.clear();
        this.fullList.addAll(apps);
        assignStableIds(apps);
        filter(currentQuery);
    }

    public void clearIconCache() {
        iconCache.evictAll();
    }

    public void invalidatePackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            iconCache.evictAll();
            return;
        }
        String prefix = packageName + "/";
        for (String key : new ArrayList<>(iconCache.snapshot().keySet())) {
            if (key.startsWith(prefix)) {
                iconCache.remove(key);
            }
        }
    }

    private void assignStableIds(List<AppInfo> apps) {
        for (AppInfo app : apps) {
            String key = app.getStableKey();
            if (!stableIds.containsKey(key)) {
                stableIds.put(key, nextStableId++);
            }
        }
    }

    @Override
    public boolean hasStableIds() {
        return true;
    }

    @Override
    public int getCount() {
        return filteredList.size();
    }

    @Override
    public AppInfo getItem(int position) {
        return filteredList.get(position);
    }

    @Override
    public long getItemId(int position) {
        AppInfo app = getItem(position);
        Long id = app != null ? stableIds.get(app.getStableKey()) : null;
        return id != null ? id : position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_app_tile, parent, false);
            holder = new ViewHolder();
            holder.ivIcon = convertView.findViewById(R.id.ivAppIcon);
            holder.tvName = convertView.findViewById(R.id.tvAppName);
            final ViewHolder h = holder;
            convertView.setOnClickListener(v -> {
                if (clickListener != null && h.app != null) {
                    clickListener.onAppClick(h.app);
                }
            });
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final AppInfo app = getItem(position);
        holder.app = app;
        final String key = app.getStableKey();
        holder.boundKey = key;
        holder.tvName.setText(app.getLabel());

        if (app.getIcon() != null) {
            holder.ivIcon.setImageDrawable(app.getIcon());
            return convertView;
        }

        Bitmap cached = iconCache.get(key);
        if (cached != null) {
            holder.ivIcon.setImageBitmap(cached);
        } else {
            holder.ivIcon.setImageDrawable(null);
            requestIconLoad(app, key, holder);
        }

        return convertView;
    }

    private void requestIconLoad(final AppInfo app, final String key, final ViewHolder holder) {
        if (iconExecutor == null || iconExecutor.isShutdown() || !inFlightKeys.add(key)) return;
        try {
            iconExecutor.execute(() -> {
                Bitmap bmp = null;
                try {
                    Drawable drawable = loadDrawable(app);
                    if (drawable != null) {
                        bmp = rasterize(drawable, iconPx);
                        if (bmp != null) iconCache.put(key, bmp);
                    }
                } catch (Throwable ignored) {
                } finally {
                    inFlightKeys.remove(key);
                }
                final Bitmap result = bmp;
                if (result == null) return;
                mainHandler.post(() -> {
                    if (key.equals(holder.boundKey)) {
                        holder.ivIcon.setImageBitmap(result);
                    } else if (!refreshScheduled) {
                        // A recycled cell may have picked up this key while it was in flight.
                        refreshScheduled = true;
                        mainHandler.postDelayed(refreshRunnable, 16L);
                    }
                });
            });
        } catch (Exception ignored) {
            inFlightKeys.remove(key);
        }
    }

    private Drawable loadDrawable(AppInfo app) {
        try {
            if (app.getActivityName() != null && !app.getActivityName().isEmpty()) {
                return packageManager.getActivityIcon(new ComponentName(app.getPackageName(), app.getActivityName()));
            }
        } catch (Exception ignored) {}
        try {
            return packageManager.getApplicationIcon(app.getPackageName());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Bitmap rasterize(Drawable drawable, int targetPx) {
        try {
            Drawable d = drawable.mutate();
            int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : targetPx;
            int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : targetPx;
            float scale = Math.min(1f, (float) targetPx / Math.max(w, h));
            int outW = Math.max(1, Math.round(w * scale));
            int outH = Math.max(1, Math.round(h * scale));
            Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, outW, outH);
            d.draw(canvas);
            return bmp;
        } catch (OutOfMemoryError | Exception e) {
            return null;
        }
    }

    public void filter(String query) {
        this.currentQuery = (query != null) ? query : "";
        filteredList.clear();
        String lower = currentQuery.toLowerCase(Locale.US).trim();
        if (lower.isEmpty()) {
            filteredList.addAll(fullList);
        } else {
            for (AppInfo app : fullList) {
                if (app.getLowerLabel().contains(lower)) {
                    filteredList.add(app);
                }
            }
        }
        notifyDataSetChanged();
    }

    private static class ViewHolder {
        ImageView ivIcon;
        TextView tvName;
        AppInfo app;
        String boundKey;
    }
}
