package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CarButtonMonitorTest {

    @Test
    public void suppressesIdleBaselineAndHighlightsButtonPressChanges() {
        CarButtonMonitor.BaselineFilter filter = new CarButtonMonitor.BaselineFilter(1_000L, 3_000L);

        assertTrue(filter.isLearning(1_500L));
        assertNull(filter.accept(0x0102, "0,0", 1_500L));
        assertNull(filter.accept(0x0205, "24,0", 2_500L));
        assertEquals(2, filter.getIdleIdCount());

        // After 3s baseline, identical idle heartbeat frames stay muted
        assertFalse(filter.isLearning(4_100L));
        assertNull(filter.accept(0x0102, "0,0", 4_100L));
        assertNull(filter.accept(0x0205, "24,0", 4_200L));
        assertEquals(0, filter.getEmittedCount());

        // Pressing a button changes payload on an existing ID -> surfaced immediately
        String changed = filter.accept(0x0102, "1,0", 4_500L);
        assertNotNull(changed);
        assertTrue(changed.contains("0x0102"));
        assertTrue(changed.contains("CHANGED"));
        assertTrue(changed.contains("1,0"));

        // Pressing another button emits a brand-new ID -> surfaced immediately
        String brandNew = filter.accept(0x0333, "87,1", 5_000L);
        assertNotNull(brandNew);
        assertTrue(brandNew.contains("0x0333"));
        assertTrue(brandNew.contains("NEW ID"));
        assertEquals(2, filter.getEmittedCount());
    }

    @Test
    public void autoMutesLateStartingPeriodicFlood() {
        CarButtonMonitor.BaselineFilter filter = new CarButtonMonitor.BaselineFilter(0L, 3_000L);

        // 4 hits within 2s emit normally; 5th hit auto-mutes as periodic; 6th+ returns null
        assertNotNull(filter.accept(0x0500, "10,0", 3_100L));
        assertNotNull(filter.accept(0x0500, "10,0", 3_300L));
        assertNotNull(filter.accept(0x0500, "10,0", 3_500L));
        assertNotNull(filter.accept(0x0500, "10,0", 3_700L));
        String autoMuted = filter.accept(0x0500, "10,0", 3_900L);
        assertNotNull(autoMuted);
        assertTrue(autoMuted.contains("auto-muted"));
        assertNull(filter.accept(0x0500, "10,0", 4_100L));
    }

    @Test
    public void resetBaselineClearsLearnedState() {
        CarButtonMonitor.BaselineFilter filter = new CarButtonMonitor.BaselineFilter(0L, 3_000L);
        filter.accept(0x0100, "0,0", 500L);
        assertEquals(1, filter.getIdleIdCount());

        filter.reset(10_000L);
        assertTrue(filter.isLearning(10_500L));
        assertEquals(0, filter.getIdleIdCount());
        assertEquals(0, filter.getEmittedCount());
    }
}
