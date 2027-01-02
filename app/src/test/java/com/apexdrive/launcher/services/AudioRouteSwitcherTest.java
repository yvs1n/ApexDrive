package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AudioRouteSwitcherTest {

    @Test
    public void activeCarPlayLinkAlwaysResolvesToCarPlay() {
        assertEquals(AudioRouteSwitcher.Route.CARPLAY,
                AudioRouteSwitcher.resolveActiveRoute(AudioRouteSwitcher.Route.BLUETOOTH, true, false));
        assertEquals(AudioRouteSwitcher.Route.CARPLAY,
                AudioRouteSwitcher.resolveActiveRoute(AudioRouteSwitcher.Route.BLUETOOTH, true, true));
    }

    @Test
    public void activeBluetoothMusicResolvesToBluetoothWhenCarPlayNotLinked() {
        assertEquals(AudioRouteSwitcher.Route.BLUETOOTH,
                AudioRouteSwitcher.resolveActiveRoute(AudioRouteSwitcher.Route.CARPLAY, false, true));
    }

    @Test
    public void idleStateKeepsPreferredRouteOrDefaultsToBluetooth() {
        assertEquals(AudioRouteSwitcher.Route.CARPLAY,
                AudioRouteSwitcher.resolveActiveRoute(AudioRouteSwitcher.Route.CARPLAY, false, false));
        assertEquals(AudioRouteSwitcher.Route.BLUETOOTH,
                AudioRouteSwitcher.resolveActiveRoute(AudioRouteSwitcher.Route.BLUETOOTH, false, false));
        assertEquals(AudioRouteSwitcher.Route.BLUETOOTH,
                AudioRouteSwitcher.resolveActiveRoute(null, false, false));
    }

    @Test
    public void bluetoothSelectionSuppressesAutoOpenCarPlay() {
        assertTrue(AudioRouteSwitcher.shouldSuppressAutoOpenCarPlay(AudioRouteSwitcher.Route.BLUETOOTH));
        assertFalse(AudioRouteSwitcher.shouldSuppressAutoOpenCarPlay(AudioRouteSwitcher.Route.CARPLAY));
        assertFalse(AudioRouteSwitcher.shouldSuppressAutoOpenCarPlay(null));
    }
}
