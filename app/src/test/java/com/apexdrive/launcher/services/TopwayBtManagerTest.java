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
}
