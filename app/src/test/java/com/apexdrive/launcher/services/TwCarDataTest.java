package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TwCarDataTest {

    @Test
    public void idArraysStayWithinNativeTopwayLimit() {
        // com.tw.service opens 29 IDs; opening 65536 overflows Topway's native JNI buffer.
        assertTrue(TwCarData.CAPTURE_IDS.length > 0 && TwCarData.CAPTURE_IDS.length <= 29);
        assertTrue(TwCarData.BUTTON_TEST_IDS.length > 0 && TwCarData.BUTTON_TEST_IDS.length <= 29);
    }

    @Test
    public void parsesOutsideTempFrom0x0508SignedByte() {
        assertEquals(25.0f, TwCarData.parseOutsideTempCelsius(new byte[]{0x00, 25}), 0.01f);
        assertEquals(-12.0f, TwCarData.parseOutsideTempCelsius(new byte[]{0x00, (byte) -12}), 0.01f);
        assertEquals(0.0f, TwCarData.parseOutsideTempCelsius(new byte[]{0x01, 0}), 0.01f);
        assertEquals(80.0f, TwCarData.parseOutsideTempCelsius(new byte[]{0x00, 80}), 0.01f);
        assertEquals(-40.0f, TwCarData.parseOutsideTempCelsius(new byte[]{0x00, -40}), 0.01f);
    }

    @Test
    public void rejectsOutOfRangeOrMalformedOutsideTemp() {
        assertTrue(Float.isNaN(TwCarData.parseOutsideTempCelsius(null)));
        assertTrue(Float.isNaN(TwCarData.parseOutsideTempCelsius("25")));
        assertTrue(Float.isNaN(TwCarData.parseOutsideTempCelsius(new byte[]{25})));
        assertTrue(Float.isNaN(TwCarData.parseOutsideTempCelsius(new byte[]{0, 81})));
        assertTrue(Float.isNaN(TwCarData.parseOutsideTempCelsius(new byte[]{0, -41})));
        assertTrue(Float.isNaN(TwCarData.parseOutsideTempCelsius(new byte[]{0, (byte) 0x7f})));
    }

    @Test
    public void labelsKnownTopwayIds() {
        assertEquals("MCU_KEY", TwCarData.labelForId(0x0201));
        assertEquals("CAN_EXT_TEMP", TwCarData.labelForId(0x0508));
        assertEquals("CAN_AC_HVAC", TwCarData.labelForId(0x0509));
        assertEquals("SWC_KEYPAD", TwCarData.labelForId(0x0104));
        assertEquals("AUDIO_SOURCE", TwCarData.labelForId((short) 0x9e00));
    }
}
