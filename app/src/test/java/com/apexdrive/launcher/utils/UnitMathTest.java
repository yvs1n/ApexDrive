package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UnitMathTest {

    @Test
    public void speedForDisplayConvertsDeadbandsAndGuardsNonFinite() {
        assertEquals(0, UnitMath.speedForDisplay(0f, false));
        assertEquals(0, UnitMath.speedForDisplay(0.4f, false)); // < 2 km/h deadband
        assertEquals(100, UnitMath.speedForDisplay(27.7778f, false));
        assertEquals(62, UnitMath.speedForDisplay(27.7778f, true));
        assertEquals(0, UnitMath.speedForDisplay(-5f, false));
        assertEquals(0, UnitMath.speedForDisplay(Float.NaN, false));
        assertEquals(0, UnitMath.speedForDisplay(Float.POSITIVE_INFINITY, true));
    }

    @Test
    public void stepOutsideCelsiusStepsByOneDegreeInEitherUnitAndClamps() {
        // First step from NaN starts at 20 C
        assertEquals(20f, UnitMath.stepOutsideCelsius(Float.NaN, 1, false), 0.001f);
        assertEquals(20f, UnitMath.stepOutsideCelsius(Float.NaN, -1, true), 0.001f);

        // Celsius mode steps by 1.0 C
        assertEquals(21f, UnitMath.stepOutsideCelsius(20f, 1, false), 0.001f);
        assertEquals(19f, UnitMath.stepOutsideCelsius(20f, -1, false), 0.001f);

        // Regression: Fahrenheit mode steps by 1 F (not 1.8 F) so every integer F is reachable
        float c = 20f; // 68 F
        assertEquals(68, Math.round(UnitMath.celsiusToFahrenheit(c)));
        c = UnitMath.stepOutsideCelsius(c, 1, true);
        assertEquals(69, Math.round(UnitMath.celsiusToFahrenheit(c)));
        c = UnitMath.stepOutsideCelsius(c, 1, true);
        assertEquals(70, Math.round(UnitMath.celsiusToFahrenheit(c)));
        c = UnitMath.stepOutsideCelsius(c, -1, true);
        assertEquals(69, Math.round(UnitMath.celsiusToFahrenheit(c)));

        // Clamped to plausible outside-air bounds [-40 C, 60 C]
        assertEquals(UnitMath.MAX_OUTSIDE_C, UnitMath.stepOutsideCelsius(60f, 1, false), 0.001f);
        assertEquals(UnitMath.MIN_OUTSIDE_C, UnitMath.stepOutsideCelsius(-40f, -1, false), 0.001f);
        assertTrue(UnitMath.isPlausibleOutsideCelsius(UnitMath.stepOutsideCelsius(59.9f, 5, false)));
        assertFalse(UnitMath.isPlausibleOutsideCelsius(Float.NaN));
    }

    @Test
    public void formatTempOffsetMatchesActiveUnitAndAvoidsNegativeZero() {
        assertEquals("+1.5°C", UnitMath.formatTempOffset(1.5f, false));
        assertEquals("-2.0°C", UnitMath.formatTempOffset(-2.0f, false));
        assertEquals("+0.0°C", UnitMath.formatTempOffset(-0.01f, false));
        assertEquals("+2°F", UnitMath.formatTempOffset(1.0f, true));
        assertEquals("-2°F", UnitMath.formatTempOffset(-1.0f, true));
        assertEquals("+0°F", UnitMath.formatTempOffset(-0.01f, true));
        assertEquals("+0°F", UnitMath.formatTempOffset(Float.NaN, true));
    }
}
