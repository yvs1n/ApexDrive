package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TopwayBtManagerTest {

    @Test
    public void connectsPriorityPhoneWhenDisconnected() {
        List<TopwayBtManager.Device> paired = Arrays.asList(
                new TopwayBtManager.Device("AA:BB:CC:11:22:33", "Yassin iPhone"),
                new TopwayBtManager.Device("DD:EE:FF:44:55:66", "Passenger Phone")
        );

        assertEquals(
                TopwayBtManager.AutoConnectAction.CONNECT_PRIORITY,
                TopwayBtManager.decideAutoConnect("aa:bb:cc:11:22:33", true, false, false, "", paired)
        );
    }

    @Test
    public void doesNothingWhenPriorityAlreadyConnectedOrDisabled() {
        List<TopwayBtManager.Device> paired = Collections.singletonList(
                new TopwayBtManager.Device("AA:BB:CC:11:22:33", "Yassin iPhone")
        );

        assertEquals(
                TopwayBtManager.AutoConnectAction.ALREADY_CONNECTED,
                TopwayBtManager.decideAutoConnect("AA:BB:CC:11:22:33", true, true, true, "aa:bb:cc:11:22:33", paired)
        );
        assertEquals(
                TopwayBtManager.AutoConnectAction.NONE,
                TopwayBtManager.decideAutoConnect("AA:BB:CC:11:22:33", false, true, false, "", paired)
        );
    }

    @Test
    public void switchesFromOtherPhoneOnlyWhenExclusiveModeEnabled() {
        List<TopwayBtManager.Device> paired = Arrays.asList(
                new TopwayBtManager.Device("AA:BB:CC:11:22:33", "Yassin iPhone"),
                new TopwayBtManager.Device("DD:EE:FF:44:55:66", "Passenger Phone")
        );

        assertEquals(
                TopwayBtManager.AutoConnectAction.NONE,
                TopwayBtManager.decideAutoConnect("AA:BB:CC:11:22:33", true, false, true, "DD:EE:FF:44:55:66", paired)
        );
        assertEquals(
                TopwayBtManager.AutoConnectAction.SWITCH_TO_PRIORITY,
                TopwayBtManager.decideAutoConnect("AA:BB:CC:11:22:33", true, true, true, "DD:EE:FF:44:55:66", paired)
        );
    }

    @Test
    public void canonicalMacMatchesColonAndColonlessFormats() {
        assertEquals("DC9E8F65D6C8", TopwayBtManager.canonicalMac("DC:9E:8F:65:D6:C8"));
        assertEquals("DC9E8F65D6C8", TopwayBtManager.canonicalMac("dc9e8f65d6c8"));
        assertEquals("DC9E8F65D6C8", TopwayBtManager.canonicalMac(" dc-9e-8f-65-d6-c8 "));
        List<TopwayBtManager.Device> paired = Collections.singletonList(
                new TopwayBtManager.Device("DC9E8F65D6C8", "Mohamed's iPhone")
        );
        assertEquals(
                TopwayBtManager.AutoConnectAction.ALREADY_CONNECTED,
                TopwayBtManager.decideAutoConnect("DC:9E:8F:65:D6:C8", true, true, true, "dc9e8f65d6c8", paired)
        );
    }

    @Test
    public void sanitizeConnectedNameBlocksHeadUnitSelfName() {
        assertEquals("Mohamed's iPhone",
                TopwayBtManager.sanitizeConnectedName("SantafemR", "SantafemR", "Mohamed's iPhone"));
        assertEquals("Connected phone",
                TopwayBtManager.sanitizeConnectedName("santafemr", "SantafemR", ""));
        assertEquals("Connected phone",
                TopwayBtManager.sanitizeConnectedName("", "SantafemR", "SantafemR"));
        assertEquals("Yassin's iPhone",
                TopwayBtManager.sanitizeConnectedName("Yassin's iPhone", "SantafemR", "Fallback"));
    }

    @Test
    public void sameMacAndMaskMacHandleBothFormatsAndProtectPrivacy() {
        org.junit.Assert.assertTrue(TopwayBtManager.sameMac("DC:9E:8F:65:D6:C8", "dc9e8f65d6c8"));
        org.junit.Assert.assertFalse(TopwayBtManager.sameMac("", ""));
        org.junit.Assert.assertFalse(TopwayBtManager.sameMac("DC9E8F65D6C8", null));
        assertEquals("xx:xx:xx:xx:D6:C8", TopwayBtManager.maskMac("DC:9E:8F:65:D6:C8"));
        assertEquals("xx:xx:xx:xx:D6:C8", TopwayBtManager.maskMac("dc9e8f65d6c8"));
        assertEquals("??", TopwayBtManager.maskMac(""));
        assertEquals("??", TopwayBtManager.maskMac(null));
    }
}
