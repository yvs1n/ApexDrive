package com.apexdrive.launcher.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GeoFormatTest {

    @Test
    public void formatsAllHemispheresWithoutDoubleNegative() {
        assertEquals("25.2048° N, 55.2708° E", GeoFormat.formatPair(25.2048, 55.2708, 4));
        assertEquals("33.8688° S, 151.2093° E", GeoFormat.formatPair(-33.8688, 151.2093, 4));
        assertEquals("37.7749° N, 122.4194° W", GeoFormat.formatPair(37.7749, -122.4194, 4));
        assertEquals("34.6037° S, 58.3816° W", GeoFormat.formatPair(-34.6037, -58.3816, 4));
    }
}
