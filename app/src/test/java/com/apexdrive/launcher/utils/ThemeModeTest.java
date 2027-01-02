package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

public class ThemeModeTest {

    private static Calendar dubai(int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Dubai"));
        c.clear();
        c.set(2026, month, day, hour, minute);
        return c;
    }

    @Test
    public void resolvesExplicitLegacyAndDefaultModes() {
        assertEquals(ThemeMode.DAY, ThemeMode.resolveMode("day", true, true));
        assertEquals(ThemeMode.NIGHT, ThemeMode.resolveMode("night", true, false));
        assertEquals(ThemeMode.AUTO, ThemeMode.resolveMode("auto", true, true));
        assertEquals(ThemeMode.NIGHT, ThemeMode.resolveMode(null, true, true));
        assertEquals(ThemeMode.DAY, ThemeMode.resolveMode(null, true, false));
        assertEquals(ThemeMode.AUTO, ThemeMode.resolveMode(null, false, false));
        assertEquals(ThemeMode.AUTO, ThemeMode.resolveMode("unknown", false, false));
    }

    @Test
    public void autoModeEvaluatesDayAtNoonAndNightAfterSunset() {
        Calendar noon = dubai(Calendar.OCTOBER, 23, 12, 0);
        Calendar night = dubai(Calendar.OCTOBER, 23, 21, 0);

        // Regression: AcOverlayService previously treated "auto" as always night.
        assertFalse(ThemeMode.isNight(ThemeMode.AUTO, 25.20, 55.27, noon));
        assertTrue(ThemeMode.isNight(ThemeMode.AUTO, 25.20, 55.27, night));
        assertFalse(ThemeMode.isNight(ThemeMode.DAY, 25.20, 55.27, night));
        assertTrue(ThemeMode.isNight(ThemeMode.NIGHT, 25.20, 55.27, noon));
    }
}
