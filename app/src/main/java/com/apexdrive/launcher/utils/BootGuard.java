package com.apexdrive.launcher.utils;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Protects a HOME launcher from bricking the head unit in a startup crash loop (B-02 / P-54).
 *
 * Each {@code onCreate()} calls {@link #onLaunchStart(long)} before inflating the UI or applying
 * Look/wallpaper state, writing synchronously with {@code commit()} so the flag survives an
 * immediate crash. Once the first frame is drawn, {@link #onLaunchStable()} clears the flag.
 *
 * If {@link #CRASH_THRESHOLD} consecutive launches fail to reach the first frame within
 * {@link #WINDOW_MS}, the next launch enters safe mode so the driver can reset settings or
 * switch Home apps.
 */
public final class BootGuard {

    public static final int CRASH_THRESHOLD = 3;
    public static final long WINDOW_MS = 60_000L;

    private static final String PREF_NAME = "ad_boot_guard";
    private static final String KEY_IN_PROGRESS = "boot_in_progress";
    private static final String KEY_FAILURES = "boot_failures";
    private static final String KEY_WINDOW_START = "boot_window_start";
    private static final String KEY_LAST_ERROR = "boot_last_error";

    /** Pure decision result for a launch attempt, unit-testable without Android. */
    public static final class Decision {
        public final boolean safeMode;
        public final int failures;
        public final long windowStartMs;

        public Decision(boolean safeMode, int failures, long windowStartMs) {
            this.safeMode = safeMode;
            this.failures = failures;
            this.windowStartMs = windowStartMs;
        }
    }

    private final SharedPreferences prefs;

    public BootGuard(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Pure state transition for a new launch attempt.
     *
     * @param previousInProgress true when the previous launch never reached {@link #onLaunchStable()}
     * @param priorFailures      consecutive failed launches already recorded in the current window
     * @param windowStartMs      timestamp (ms) of the first failed launch in the window, or 0
     * @param nowMs              current wall/monotonic timestamp (ms)
     */
    public static Decision evaluate(boolean previousInProgress, int priorFailures, long windowStartMs, long nowMs) {
        if (!previousInProgress) {
            return new Decision(false, 0, nowMs);
        }
        boolean withinWindow = windowStartMs > 0 && nowMs >= windowStartMs && (nowMs - windowStartMs) <= WINDOW_MS;
        int failures = withinWindow ? priorFailures + 1 : 1;
        long start = withinWindow ? windowStartMs : nowMs;
        boolean safe = failures >= CRASH_THRESHOLD;
        return new Decision(safe, failures, start);
    }

    /**
     * Marks a launch attempt as started and returns {@code true} when the launcher should open
     * its minimal Safe Mode recovery screen instead of the full UI.
     */
    public boolean onLaunchStart(long nowMs) {
        boolean inProgress = prefs.getBoolean(KEY_IN_PROGRESS, false);
        int priorFailures = prefs.getInt(KEY_FAILURES, 0);
        long windowStart = prefs.getLong(KEY_WINDOW_START, 0L);

        Decision d = evaluate(inProgress, priorFailures, windowStart, nowMs);
        prefs.edit()
                .putBoolean(KEY_IN_PROGRESS, !d.safeMode)
                .putInt(KEY_FAILURES, d.failures)
                .putLong(KEY_WINDOW_START, d.windowStartMs)
                .commit();
        return d.safeMode;
    }

    /** Records an exception message caught during startup so Safe Mode can display it. */
    public void recordStartupError(Throwable t) {
        if (t == null) return;
        String msg = t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "");
        prefs.edit().putString(KEY_LAST_ERROR, msg).commit();
    }

    /** Last recorded startup error message, or "" when none was captured. */
    public String getLastError() {
        return prefs.getString(KEY_LAST_ERROR, "");
    }

    /** Marks the launch as healthy after the first frame is posted. */
    public void onLaunchStable() {
        prefs.edit()
                .putBoolean(KEY_IN_PROGRESS, false)
                .putInt(KEY_FAILURES, 0)
                .putLong(KEY_WINDOW_START, 0L)
                .remove(KEY_LAST_ERROR)
                .apply();
    }

    /** Clears all crash-loop counters (e.g. when the driver taps Restart from Safe Mode). */
    public void reset() {
        prefs.edit()
                .putBoolean(KEY_IN_PROGRESS, false)
                .putInt(KEY_FAILURES, 0)
                .putLong(KEY_WINDOW_START, 0L)
                .remove(KEY_LAST_ERROR)
                .commit();
    }
}
