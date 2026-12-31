package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SantaFeAcDecoderTest {

    @Test
    public void decodesCapturedSantaFeAcOnPacket() {
        // Real packet captured from 2015 Santa Fe: c4 51 11 11 00 00 (22.0C, Fan 1, AC + DUAL, Face)
        SantaFeAcDecoder.AcState s = SantaFeAcDecoder.decode(new byte[]{
                (byte) 0xc4, 0x51, 0x11, 0x11, 0x00, 0x00
        });
        assertNotNull(s);
        assertTrue(s.powerOn);
        assertTrue(s.acOn);
        assertTrue(s.dualOn);
        assertFalse(s.recircOn);
        assertFalse(s.autoOn);
        assertTrue(s.windFace);
        assertFalse(s.windUp);
        assertFalse(s.windFeet);
        assertEquals(1, s.fanLevel);
        assertEquals("22.0°C", s.formatDriverTemp(false));
        assertEquals("22.0°C", s.formatPassengerTemp(false));
        assertEquals("Face", s.formatAirflow());
    }

    @Test
    public void decodesCapturedPassengerTempAndVentAndRecircChanges() {
        // c4 b2 11 11 00 00 -> Fan 2, Windshield + Feet
        SantaFeAcDecoder.AcState vents = SantaFeAcDecoder.decode(new byte[]{
                (byte) 0xc4, (byte) 0xb2, 0x11, 0x11, 0x00, 0x00
        });
        assertNotNull(vents);
        assertEquals(2, vents.fanLevel);
        assertTrue(vents.windUp);
        assertTrue(vents.windFeet);
        assertFalse(vents.windFace);
        assertEquals("Windshield · Feet", vents.formatAirflow());

        // c4 51 11 10 00 00 -> Passenger 21.5C
        SantaFeAcDecoder.AcState passDown = SantaFeAcDecoder.decode(new byte[]{
                (byte) 0xc4, 0x51, 0x11, 0x10, 0x00, 0x00
        });
        assertNotNull(passDown);
        assertEquals("22.0°C", passDown.formatDriverTemp(false));
        assertEquals("21.5°C", passDown.formatPassengerTemp(false));

        // e4 51 11 11 00 00 -> Recirc ON
        SantaFeAcDecoder.AcState recirc = SantaFeAcDecoder.decode(new byte[]{
                (byte) 0xe4, 0x51, 0x11, 0x11, 0x00, 0x00
        });
        assertNotNull(recirc);
        assertTrue(recirc.recircOn);

        // cc 52 11 11 00 00 -> AUTO ON
        SantaFeAcDecoder.AcState auto = SantaFeAcDecoder.decode(new byte[]{
                (byte) 0xcc, 0x52, 0x11, 0x11, 0x00, 0x00
        });
        assertNotNull(auto);
        assertTrue(auto.autoOn);
    }

    @Test
    public void decodesCapturedClimateOffPacket() {
        // 04 50 00 00 00 00 -> Climate OFF
        SantaFeAcDecoder.AcState off = SantaFeAcDecoder.decode(new byte[]{
                0x04, 0x50, 0x00, 0x00, 0x00, 0x00
        });
        assertNotNull(off);
        assertFalse(off.powerOn);
        assertEquals(0, off.fanLevel);
        assertEquals("Off", off.formatAirflow());
    }

    @Test
    public void formatsLoHiFahrenheitAndRejectsMalformed() {
        assertEquals("LO", SantaFeAcDecoder.formatTempRaw(0, false));
        assertEquals("HI", SantaFeAcDecoder.formatTempRaw(47, false));
        assertEquals("72°F", SantaFeAcDecoder.formatTempRaw(0x11, true));
        assertNull(SantaFeAcDecoder.decode(null));
        assertNull(SantaFeAcDecoder.decode(new byte[]{0x01, 0x02}));
    }

    @Test
    public void activeBadgesCharacterizesOnEmptyAndOffStates() {
        SantaFeAcDecoder.AcState on = SantaFeAcDecoder.decode(new byte[]{(byte) 0xc4, 0x51, 0x11, 0x11, 0x00, 0x00});
        assertEquals(java.util.Arrays.asList("A/C", "DUAL"), on.activeBadges());
        assertEquals("A/C · DUAL", on.formatModes());
        assertEquals("Face · Fan 1/8", on.formatAirflowAndFan());
        SantaFeAcDecoder.AcState bare = SantaFeAcDecoder.decode(new byte[]{(byte) 0x80, 0x51, 0x11, 0x11, 0x00, 0x00});
        assertTrue(bare.activeBadges().isEmpty());
        assertEquals("CLIMATE", bare.formatModes());
        SantaFeAcDecoder.AcState off = SantaFeAcDecoder.decode(new byte[]{0x04, 0x50, 0x00, 0x00, 0x00, 0x00});
        assertEquals(java.util.Collections.singletonList("OFF"), off.activeBadges());
        assertEquals("CLIMATE OFF", off.formatModes());
        assertEquals("A/C system turned off", off.formatAirflowAndFan());
    }
}
