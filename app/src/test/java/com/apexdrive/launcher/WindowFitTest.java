package com.apexdrive.launcher;

import org.junit.Test;
import static org.junit.Assert.*;

public class WindowFitTest {
    @Test public void preserves1024x600CockpitDefaults() {
        assertTrue(WindowFit.bottomRail(1024, 600));
        assertTrue(WindowFit.horizontalDockItems(1024, 600));
        assertFalse(WindowFit.stack(1024, 600));
        assertEquals(5, WindowFit.columns(1024));
    }

    @Test public void narrowCompactAndPortraitAdaptCleanly() {
        assertTrue(WindowFit.bottomRail(800, 480));
        assertTrue(WindowFit.horizontalDockItems(800, 480));
        assertFalse(WindowFit.stack(800, 480));

        assertTrue(WindowFit.bottomRail(720, 1200));
        assertTrue(WindowFit.horizontalDockItems(720, 1200));
        assertTrue(WindowFit.stack(720, 1200));

        assertTrue(WindowFit.bottomRail(600, 1024));
        assertFalse(WindowFit.horizontalDockItems(600, 1024));
        assertTrue(WindowFit.stack(600, 1024));

        assertTrue(WindowFit.bottomRail(360, 640));
        assertFalse(WindowFit.horizontalDockItems(360, 640));
        assertTrue(WindowFit.stack(360, 640));
        assertEquals(1, WindowFit.columns(360));
    }

    @Test public void ultrawideUsesSideRailAndExtraColumns() {
        assertFalse(WindowFit.bottomRail(1900, 720));
        assertFalse(WindowFit.horizontalDockItems(1900, 720));
        assertFalse(WindowFit.stack(1900, 720));
        assertEquals(9, WindowFit.columns(1800));
    }
}
