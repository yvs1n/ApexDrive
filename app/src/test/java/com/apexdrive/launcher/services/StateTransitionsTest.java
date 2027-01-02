package com.apexdrive.launcher.services;

import static org.junit.Assert.*;
import static com.apexdrive.launcher.services.GpsTelemetryManager.GpsState.*;
import static com.apexdrive.launcher.services.PlaybackPolicy.Route.*;
import org.junit.Test;

public class StateTransitionsTest {
    @Test public void staleFixCannotReappearOnResumeOrUnitChange() {
        assertTrue(GpsTelemetryManager.fresh(FIX, 9999));
        for (long age : new long[]{-1, 10000, 12000}) assertFalse(GpsTelemetryManager.fresh(FIX, age));
        for (GpsTelemetryManager.GpsState state : new GpsTelemetryManager.GpsState[]{SEARCHING, PROVIDER_OFF, NO_PERMISSION})
            assertFalse(GpsTelemetryManager.fresh(state, 1));
    }

    @Test public void pausedMetadataKeepsRadioUntilPlaybackStarts() {
        assertTrue(PlaybackPolicy.keepRadio(true, false));
        assertFalse(PlaybackPolicy.keepRadio(true, true));
        assertFalse(PlaybackPolicy.keepRadio(false, false));
    }

    @Test public void activeBridgeBeatsIdleSessionAndUsesOnlyOneRoute() {
        assertEquals(TOPWAY, PlaybackPolicy.route("com.tw.bt", "spotify", false, true));
        assertEquals(CONTROLLER, PlaybackPolicy.route("spotify", "spotify", true, true));
        assertEquals(SYSTEM, PlaybackPolicy.route("com.tw.bt", null, false, false));
        assertEquals(CONTROLLER, PlaybackPolicy.route("spotify", "spotify", false, true));
    }

    @Test public void priorityBurstDoesNotSpendRetryBudget() {
        PriorityRetry retry = new PriorityRetry();
        assertTrue(retry.acquire("AA:BB", 0));
        for (int i=1; i<=10; i++) assertFalse(retry.acquire("aabb", i*100));
        assertTrue(retry.acquire("AA-BB", 6000));
        assertTrue(retry.acquire("AA-BB", 12000));
        assertFalse(retry.acquire("AA-BB", 18000));
        assertTrue(retry.acquire("CCDD", 18001));
        retry.reset();
        assertTrue(retry.acquire("CCDD", 18002));
    }

    @Test public void lateWeatherCannotReturnAfterOptOutOrReenable() {
        assertFalse(CarThermometerWatcher.acceptsWeather(1, 1, false));
        assertFalse(CarThermometerWatcher.acceptsWeather(1, 2, true));
        assertTrue(CarThermometerWatcher.acceptsWeather(2, 2, true));
    }

    @Test public void movementHonorsBackoff() {
        assertTrue(CarThermometerWatcher.retryDue(0, 0));
        assertFalse(CarThermometerWatcher.retryDue(1, 29999));
        assertTrue(CarThermometerWatcher.retryDue(1, 30000));
        assertFalse(CarThermometerWatcher.retryDue(2, 59999));
        assertTrue(CarThermometerWatcher.retryDue(2, 60000));
        assertTrue(CarThermometerWatcher.retryDue(90, 600000));
    }

    @Test public void temperatureHiddenAndSettingsRescanStoppedWhenUnavailable() {
        assertFalse(CarThermometerWatcher.shouldDisplayTemperature(true, Float.NaN));
        assertFalse(CarThermometerWatcher.shouldDisplayTemperature(false, 22.5f));
        assertTrue(CarThermometerWatcher.shouldDisplayTemperature(true, 22.5f));
        assertTrue(CarThermometerWatcher.shouldRunPeriodicSettingsScan(false, false));
        assertFalse(CarThermometerWatcher.shouldRunPeriodicSettingsScan(true, false));
        assertTrue(CarThermometerWatcher.shouldRunPeriodicSettingsScan(true, true));
    }
}
