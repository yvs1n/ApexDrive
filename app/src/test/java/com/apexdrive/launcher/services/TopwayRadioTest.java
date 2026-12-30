package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TopwayRadioTest {

    @Test
    public void parsesAndFormatsFmFrequencies() {
        assertEquals(8750, TopwayRadio.parseMhzToTenKhz("87.5"));
        assertEquals(10430, TopwayRadio.parseMhzToTenKhz("104.3"));
        assertEquals(10800, TopwayRadio.parseMhzToTenKhz("108.0"));
        assertEquals("87.5", TopwayRadio.formatTenKhzToMhz(8750));
        assertEquals("104.3", TopwayRadio.formatTenKhzToMhz(10430));
        assertEquals("98.35", TopwayRadio.formatTenKhzToMhz(9835));
    }

    @Test
    public void rejectsInvalidFmFrequencies() {
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz(null));
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz("abc"));
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz("50.0"));
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz("200.0"));
        assertFalse(TopwayRadio.isValidFmTenKhz(0));
        assertFalse(TopwayRadio.isValidFmTenKhz(5000));
        assertTrue(TopwayRadio.isValidFmTenKhz(8750));
        assertTrue(TopwayRadio.isValidFmTenKhz(10800));
    }

    @Test
    public void clampsOutOfRangeDisplayFrequencies() {
        assertEquals("87.5", TopwayRadio.formatTenKhzToMhz(7000));
        assertEquals("108.0", TopwayRadio.formatTenKhzToMhz(12000));
    }
}
