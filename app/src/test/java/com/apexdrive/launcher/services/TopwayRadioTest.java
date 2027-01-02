package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.media.AudioManager;

import org.junit.Test;

public class TopwayRadioTest {

    @Test
    public void parsesAndFormatsFmFrequencies() {
        assertEquals(8750, TopwayRadio.parseMhzToTenKhz("87.5"));
        assertEquals(10440, TopwayRadio.parseMhzToTenKhz("104.4"));
        assertEquals(10800, TopwayRadio.parseMhzToTenKhz("108.0"));
        assertEquals("87.5", TopwayRadio.formatTenKhzToMhz(8750));
        assertEquals("104.4", TopwayRadio.formatTenKhzToMhz(10440));
        assertEquals("98.35", TopwayRadio.formatTenKhzToMhz(9835));
    }

    @Test
    public void parsesLiveCaptured0x0401StatePacket() {
        // Real packet captured from head unit: 00 f8 28 c8 00 "VIRGIN  " (104.4 MHz)
        byte[] raw = {0x00, (byte) 0xf8, 0x28, (byte) 0xc8, 0x00,
                0x56, 0x49, 0x52, 0x47, 0x49, 0x4e, 0x20, 0x20};
        TopwayRadio.StatePacket pkt = TopwayRadio.parseStatePacket(raw);
        assertNotNull(pkt);
        assertEquals(10440, pkt.freq10kHz);
        assertEquals("104.4", TopwayRadio.formatTenKhzToMhz(pkt.freq10kHz));
        assertEquals("VIRGIN", pkt.stationName);
    }

    @Test
    public void rejectsInvalidFmFrequenciesAndPackets() {
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz(null));
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz("abc"));
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz("50.0"));
        assertEquals(-1, TopwayRadio.parseMhzToTenKhz("200.0"));
        assertFalse(TopwayRadio.isValidFmTenKhz(0));
        assertFalse(TopwayRadio.isValidFmTenKhz(5000));
        assertTrue(TopwayRadio.isValidFmTenKhz(8750));
        assertTrue(TopwayRadio.isValidFmTenKhz(10800));
        assertNull(TopwayRadio.parseStatePacket(null));
        assertNull(TopwayRadio.parseStatePacket(new byte[]{0, 0}));
        assertNull(TopwayRadio.parseStatePacket(new byte[]{0, 0, 0, 0}));
    }

    @Test
    public void clampsOutOfRangeDisplayFrequencies() {
        assertEquals("87.5", TopwayRadio.formatTenKhzToMhz(7000));
        assertEquals("108.0", TopwayRadio.formatTenKhzToMhz(12000));
    }

    @Test
    public void stepDirectionMatchesComTwRadio() {
        assertEquals(0, TopwayRadio.stepArg(false));
        assertEquals(1, TopwayRadio.stepArg(true));
    }

    @Test
    public void classifiesTransientAndPermanentAudioFocus() {
        assertEquals(TopwayRadio.FocusAction.PAUSE_TRANSIENT,
                TopwayRadio.classifyFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, false));
        assertEquals(TopwayRadio.FocusAction.RESUME_TRANSIENT,
                TopwayRadio.classifyFocusChange(AudioManager.AUDIOFOCUS_GAIN, true));
        assertEquals(TopwayRadio.FocusAction.NONE,
                TopwayRadio.classifyFocusChange(AudioManager.AUDIOFOCUS_GAIN, false));
        assertEquals(TopwayRadio.FocusAction.NONE,
                TopwayRadio.classifyFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK, false));
        assertEquals(TopwayRadio.FocusAction.STOP_PERMANENT,
                TopwayRadio.classifyFocusChange(AudioManager.AUDIOFOCUS_LOSS, false));
        assertEquals(TopwayRadio.FocusAction.STOP_PERMANENT,
                TopwayRadio.classifyFocusChange(AudioManager.AUDIOFOCUS_LOSS, true));
    }
}
