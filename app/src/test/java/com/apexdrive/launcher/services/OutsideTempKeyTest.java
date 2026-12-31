package com.apexdrive.launcher.services;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OutsideTempKeyTest {

    @Test
    public void outsideTemperatureNamesMatch() {
        String[] names = {"out_temp", "outside_temperature", "OutTemp", "car_out_temp", "ext.temp",
                "exterior_temp", "ambient_air_temp", "temp_out", "can_temp_outside", "mcu_out_temp",
                "outdoor_tmp", "canbus.ext_temperature"};
        for (String n : names) assertTrue(n, CarThermometerWatcher.isOutsideTempKey(n));
    }

    @Test
    public void otherTemperaturesDoNotMatch() {
        String[] names = {"cpu_temp", "inside_temp", "cabin_temp", "ac_set_temp", "coolant_temp",
                "out_temp_unit", "temp_unit", "temperature", "screen_brightness", "battery_temp",
                "out_temp_show", null};
        for (String n : names) assertFalse(String.valueOf(n), CarThermometerWatcher.isOutsideTempKey(n));
    }

    @Test
    public void vehicleScanGuardRejectsStaleAndStoppedResults() {
        assertTrue(CarThermometerWatcher.shouldApplyVehicleScan(false, 2, 2, true));
        assertFalse(CarThermometerWatcher.shouldApplyVehicleScan(false, 1, 2, true)); // broadcast won mid-scan
        assertFalse(CarThermometerWatcher.shouldApplyVehicleScan(true, 2, 2, true));  // watcher stopped
        assertFalse(CarThermometerWatcher.shouldApplyVehicleScan(false, 2, 2, false)); // no valid reading
    }

    @Test
    public void parseTempStringCharacterizesValidInvalidAndOutOfRangeValues() {
        org.junit.Assert.assertEquals(22.5f, CarThermometerWatcher.parseTempString("22.5 °C"), 0.001f);
        org.junit.Assert.assertEquals(-5.0f, CarThermometerWatcher.parseTempString("-5C"), 0.001f);
        assertTrue(Float.isNaN(CarThermometerWatcher.parseTempString(null)));
        assertTrue(Float.isNaN(CarThermometerWatcher.parseTempString("abc")));
        assertTrue(Float.isNaN(CarThermometerWatcher.parseTempString("95")));
    }
}
