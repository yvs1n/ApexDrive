package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WallpaperStoreTest {

    @Test
    public void sampleSizeDownsamplesByPowersOfTwoAndGuardsZeroTargets() {
        assertEquals(1, WallpaperStore.sampleSize(1024, 600, 1024, 600));
        assertEquals(2, WallpaperStore.sampleSize(2048, 1200, 1024, 600));
        assertEquals(4, WallpaperStore.sampleSize(4096, 2400, 1024, 600));
        // Regression: zero or negative target dimensions must not infinite-loop.
        assertEquals(1, WallpaperStore.sampleSize(1024, 600, 0, 600));
        assertEquals(1, WallpaperStore.sampleSize(1024, 600, 1024, -1));
        assertEquals(1, WallpaperStore.sampleSize(0, 0, 1024, 600));
    }
    @Test public void panoramaHasBoundedDecode() {
        assertEquals(4, WallpaperStore.sampleSize(40000, 600, 1024, 600));
    }
}
