package com.apexdrive.launcher.utils;

import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * Single source of truth for resolving Day / Night / Automatic solar theme mode.
 * Shared by {@code MainActivity} and {@code AcOverlayService} so the floating climate HUD
 * always matches the active launcher theme, including in Automatic sunrise/sunset mode.
 */
public final class ThemeMode {

    public static final String PREF_NAME = "ad_display";
    public static final String KEY_MODE = "theme_mode";
    public static final String KEY_LEGACY_NIGHT = "night";
    public static final String KEY_SUN_LAT = "sun_lat";
    public static final String KEY_SUN_LON = "sun_lon";

    public static final String AUTO = "auto";
    public static final String DAY = "day";
    public static final String NIGHT = "night";

    private ThemeMode() {}

    /** Pure mode resolution: explicit mode wins, else legacy boolean, else Automatic. */
    public static String resolveMode(String savedMode, boolean hasLegacyNight, boolean legacyNight) {
        if (DAY.equals(savedMode) || NIGHT.equals(savedMode) || AUTO.equals(savedMode)) {
            return savedMode;
        }
        return hasLegacyNight ? (legacyNight ? NIGHT : DAY) : AUTO;
    }

    /** Reads the saved mode from {@code ad_display} SharedPreferences. */
    public static String fromPrefs(SharedPreferences prefs) {
        if (prefs == null) return AUTO;
        return resolveMode(
                prefs.getString(KEY_MODE, null),
                prefs.contains(KEY_LEGACY_NIGHT),
                prefs.getBoolean(KEY_LEGACY_NIGHT, true));
    }

    /** Pure evaluation of whether the UI should render in Night mode right now. */
    public static boolean isNight(String mode, double lat, double lon, Calendar now) {
        if (DAY.equals(mode)) return false;
        if (NIGHT.equals(mode)) return true;
        return SunTimes.isNight(lat, lon, now);
    }

    /** Evaluates Day/Night directly from {@code ad_display} preferences using saved solar coords. */
    public static boolean isNightFromPrefs(SharedPreferences prefs, Calendar now) {
        String mode = fromPrefs(prefs);
        if (DAY.equals(mode)) return false;
        if (NIGHT.equals(mode)) return true;
        double lat = prefs != null ? prefs.getFloat(KEY_SUN_LAT, Float.NaN) : Double.NaN;
        double lon = prefs != null ? prefs.getFloat(KEY_SUN_LON, Float.NaN) : Double.NaN;
        return SunTimes.isNight(lat, lon, now);
    }
}
