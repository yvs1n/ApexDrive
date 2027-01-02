package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TripAccumulatorTest {

    @Test
    public void accumulatesPlausibleSegmentsAndIgnoresJitterAndTeleports() {
        TripAccumulator trip = new TripAccumulator();
        // Stationary jitter (< 1 m/s) ignored
        assertFalse(trip.addSegment(0.5, 1_000L, 0.5));
        // Normal highway segment (20 m/s for 60 s = 1200 m)
        assertTrue(trip.addSegment(1200.0, 60_000L, 20.0));
        assertEquals(1200.0, trip.getDistanceMeters(), 0.01);
        assertEquals(1L, trip.getMovingMinutes());
        // Teleport (> 70 m/s) rejected
        assertFalse(trip.addSegment(500.0, 1_000L, 20.0));
        // Gap > 10 min rejected
        assertFalse(trip.addSegment(500.0, TripAccumulator.MAX_GAP_MS + 1L, 10.0));
        assertEquals(1200.0, trip.getDistanceMeters(), 0.01);
    }

    @Test
    public void guardsAgainstNaNAndInfinityPoisoning() {
        TripAccumulator corrupt = new TripAccumulator(Double.NaN, -500L);
        assertEquals(0.0, corrupt.getDistanceMeters(), 0.0);
        assertEquals(0L, corrupt.getMovingMillis());

        assertFalse(corrupt.addSegment(Double.NaN, 1_000L, 10.0));
        assertFalse(corrupt.addSegment(Double.POSITIVE_INFINITY, 1_000L, 10.0));
        // Valid segment with NaN speed falls back to implied speed (10 m/s)
        assertTrue(corrupt.addSegment(10.0, 1_000L, Double.NaN));
        assertEquals(10.0, corrupt.getDistanceMeters(), 0.01);
    }

    @Test
    public void resetAndRestoreSupportsUndo() {
        TripAccumulator trip = new TripAccumulator(12_345.6, 15 * 60_000L);
        double savedDist = trip.getDistanceMeters();
        long savedMs = trip.getMovingMillis();
        trip.reset();
        assertEquals(0.0, trip.getDistanceMeters(), 0.0);
        assertEquals(0L, trip.getMovingMillis());

        trip.restore(savedDist, savedMs);
        assertEquals(12_345.6, trip.getDistanceMeters(), 0.01);
        assertEquals(15L, trip.getMovingMinutes());
    }
    @Test public void undoPreservesMovementSinceReset() {
        TripAccumulator trip = new TripAccumulator();
        trip.addSegment(20, 2000, 10);
        trip.undoReset(1500, 65000);
        assertEquals(1520, trip.getDistanceMeters(), 0.001);
        assertEquals(67000, trip.getMovingMillis());
    }
}
