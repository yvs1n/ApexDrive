package com.apexdrive.launcher;

import org.junit.Test;
import static org.junit.Assert.*;

public class WindowFitTest {
    @Test public void preservesBaseline() {
        assertFalse(WindowFit.bottomRail(1024, 600));
        assertEquals(5, WindowFit.columns(896));
        assertEquals(248, WindowFit.rowHeight(520, 2, 24));
    }

    @Test public void narrowAndShortWindowsKeepUsableRows() {
        assertTrue(WindowFit.bottomRail(360, 640));
        assertTrue(WindowFit.stack(352, 500));
        assertEquals(222, WindowFit.rowHeight(500, 4, 12));
        assertEquals(2, WindowFit.columns(352));
        assertFalse(WindowFit.stack(712, 416));
        assertEquals(202, WindowFit.rowHeight(416, 2, 12));
        assertTrue(WindowFit.bottomRail(720, 1200));
        assertTrue(WindowFit.stack(712, 1060));
        assertFalse(WindowFit.bottomRail(800, 480));
    }

    @Test public void ultrawideUsesMoreColumns() {
        assertEquals(10, WindowFit.columns(1792));
        assertFalse(WindowFit.stack(1792, 640));
        assertEquals(308, WindowFit.rowHeight(640, 2, 24));
    }
}
