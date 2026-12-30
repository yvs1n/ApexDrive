package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BootGuardTest {

    @Test
    public void healthyLaunchStartsWithZeroFailures() {
        BootGuard.Decision d = BootGuard.evaluate(false, 2, 1000L, 5000L);
        assertFalse(d.safeMode);
        assertEquals(0, d.failures);
        assertEquals(5000L, d.windowStartMs);
    }

    @Test
    public void entersSafeModeOnThirdConsecutiveCrashWithinWindow() {
        // Crash 1 -> next start sees inProgress=true (failure 1)
        BootGuard.Decision d1 = BootGuard.evaluate(true, 0, 10_000L, 12_000L);
        assertFalse(d1.safeMode);
        assertEquals(1, d1.failures);
        assertEquals(10_000L, d1.windowStartMs);

        // Crash 2 -> next start (failure 2)
        BootGuard.Decision d2 = BootGuard.evaluate(true, d1.failures, d1.windowStartMs, 20_000L);
        assertFalse(d2.safeMode);
        assertEquals(2, d2.failures);

        // Crash 3 -> next start (failure 3 -> Safe Mode)
        BootGuard.Decision d3 = BootGuard.evaluate(true, d2.failures, d2.windowStartMs, 35_000L);
        assertTrue(d3.safeMode);
        assertEquals(3, d3.failures);
    }

    @Test
    public void resetsWindowWhenCrashesAreOlderThanOneMinute() {
        BootGuard.Decision d = BootGuard.evaluate(true, 2, 10_000L, 10_000L + BootGuard.WINDOW_MS + 1L);
        assertFalse(d.safeMode);
        assertEquals(1, d.failures);
        assertEquals(10_000L + BootGuard.WINDOW_MS + 1L, d.windowStartMs);
    }

    @Test
    public void handlesRebootClockResetCleanly() {
        // elapsedRealtime resets after reboot so nowMs < windowStartMs
        BootGuard.Decision d = BootGuard.evaluate(true, 2, 500_000L, 2_000L);
        assertFalse(d.safeMode);
        assertEquals(1, d.failures);
        assertEquals(2_000L, d.windowStartMs);
    }
}
