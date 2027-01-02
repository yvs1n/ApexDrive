package com.apexdrive.launcher.utils;

import java.util.Locale;

/** Unit conversion and sanity checks for speed and temperature. */
public final class UnitMath {

    /** Plausible range for an outside air temperature reading, in degrees Celsius. */
    public static final float MIN_OUTSIDE_C = -40f;
    public static final float MAX_OUTSIDE_C = 60f;
    public static final float DEFAULT_MANUAL_C = 20f;

    private UnitMath() {}

    public static int speedForDisplay(float speedMps, boolean mph) {
        if (!Float.isFinite(speedMps) || speedMps < 0f) return 0;
        int v = Math.round(speedMps * (mph ? 2.23694f : 3.6f));
        return v < 2 ? 0 : v;
    }

    public static float celsiusToFahrenheit(float c) {
        return c * 9f / 5f + 32f;
    }

    public static boolean isPlausibleOutsideCelsius(float c) {
        return !Float.isNaN(c) && c >= MIN_OUTSIDE_C && c <= MAX_OUTSIDE_C;
    }

    /** Offset is applied exactly once, on top of the raw reading of the active source. */
    public static float applyOffset(float rawC, float offsetC) {
        return rawC + offsetC;
    }

    /**
     * Adjusts a Celsius temperature by {@code steps} single-degree increments in the active
     * display unit (1 °C in Celsius mode, 1 °F = 5/9 °C in Fahrenheit mode), clamped to the
     * plausible outside-air range. Starts from {@link #DEFAULT_MANUAL_C} when no reading exists.
     */
    public static float stepOutsideCelsius(float currentC, int steps, boolean fahrenheit) {
        if (!Float.isFinite(currentC)) return DEFAULT_MANUAL_C;
        float deltaC = fahrenheit ? (steps * (5f / 9f)) : (float) steps;
        float next = currentC + deltaC;
        return Math.max(MIN_OUTSIDE_C, Math.min(MAX_OUTSIDE_C, next));
    }

    /** Formats a calibration offset in the driver's chosen unit (e.g. "+1.0°C" or "+2°F"). */
    public static String formatTempOffset(float offsetC, boolean fahrenheit) {
        if (!Float.isFinite(offsetC)) return fahrenheit ? "+0°F" : "+0.0°C";
        if (fahrenheit) {
            float f = Math.round(offsetC * 9f / 5f);
            if (f == 0f) f = 0f; // avoid "-0°F"
            return String.format(Locale.US, "%+.0f°F", f);
        }
        float c = Math.abs(offsetC) < 0.05f ? 0f : offsetC;
        return String.format(Locale.US, "%+.1f°C", c);
    }
}
