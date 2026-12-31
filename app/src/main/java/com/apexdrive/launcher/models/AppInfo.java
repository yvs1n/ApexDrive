package com.apexdrive.launcher.models;

import android.graphics.drawable.Drawable;

import java.util.Locale;

public class AppInfo {
    private final String label;
    private final String lowerLabel;
    private final String packageName;
    private final String activityName;
    private final String stableKey;
    private final Drawable icon;

    public AppInfo(String label, String packageName, Drawable icon) {
        this(label, packageName, null, icon);
    }

    public AppInfo(String label, String packageName, String activityName, Drawable icon) {
        this.label = label != null ? label : "";
        this.lowerLabel = this.label.toLowerCase(Locale.US);
        this.packageName = packageName != null ? packageName : "";
        this.activityName = activityName;
        this.stableKey = this.packageName + "/" + (activityName != null ? activityName : "");
        this.icon = icon;
    }

    public String getLabel() {
        return label;
    }

    public String getLowerLabel() {
        return lowerLabel;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getActivityName() {
        return activityName;
    }

    public String getStableKey() {
        return stableKey;
    }

    public Drawable getIcon() {
        return icon;
    }
}
