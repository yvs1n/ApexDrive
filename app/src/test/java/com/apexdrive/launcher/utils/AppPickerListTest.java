package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class AppPickerListTest {

    @Test
    public void preservesParenthesesInCleanAppNames() {
        List<AppPickerList.Entry> known = Arrays.asList(
                new AppPickerList.Entry("DiPlay (Open-Source)", "com.shihab.diplay"),
                new AppPickerList.Entry("TLink / Zlink 5.3 (Factory)", "com.zjinnova.zlink")
        );
        List<AppPickerList.Entry> installed = Arrays.asList(
                new AppPickerList.Entry("Zlink5", "com.zjinnova.zlink"),
                new AppPickerList.Entry("Maps (Go)", "com.google.android.apps.mapslite")
        );

        List<AppPickerList.Item> items = AppPickerList.build(known, installed);
        assertEquals(3, items.size());

        // 1. Installed known preset first, keeping full clean name with parentheses
        assertEquals("com.zjinnova.zlink", items.get(0).packageName);
        assertEquals("TLink / Zlink 5.3 (Factory)", items.get(0).cleanName);
        assertTrue(items.get(0).installed);

        // 2. Other installed apps next, keeping "(Go)" intact
        assertEquals("com.google.android.apps.mapslite", items.get(1).packageName);
        assertEquals("Maps (Go)", items.get(1).cleanName);
        assertEquals("Maps (Go) (com.google.android.apps.mapslite)", items.get(1).displayLabel);
        assertTrue(items.get(1).installed);

        // 3. Uninstalled known preset last, clearly tagged
        assertEquals("com.shihab.diplay", items.get(2).packageName);
        assertEquals("DiPlay (Open-Source)", items.get(2).cleanName);
        assertEquals("DiPlay (Open-Source) (not installed)", items.get(2).displayLabel);
        assertFalse(items.get(2).installed);
    }

    @Test
    public void deduplicatesAndSortsOtherInstalledAlphabetically() {
        List<AppPickerList.Entry> known = Arrays.asList(
                new AppPickerList.Entry("Radio", "com.tw.radio")
        );
        List<AppPickerList.Entry> installed = Arrays.asList(
                new AppPickerList.Entry("Waze", "com.waze"),
                new AppPickerList.Entry("FM Radio", "com.tw.radio"),
                new AppPickerList.Entry("Apple Music", "com.apple.android.music"),
                new AppPickerList.Entry("Waze Duplicate", "com.waze")
        );

        List<AppPickerList.Item> items = AppPickerList.build(known, installed);
        assertEquals(3, items.size());
        assertEquals("com.tw.radio", items.get(0).packageName);
        assertEquals("com.apple.android.music", items.get(1).packageName);
        assertEquals("com.waze", items.get(2).packageName);
    }
}
