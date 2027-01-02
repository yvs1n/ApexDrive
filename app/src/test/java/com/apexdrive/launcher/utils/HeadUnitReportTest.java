package com.apexdrive.launcher.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class HeadUnitReportTest {
    @Test public void summaryAcceptsOnlyMeasurements() {
        String text = HeadUnitReport.summary(27, 59, true, true, 2, false, true);
        assertEquals("ApexDrive diagnostics\nAndroid API 27\nBuild 59\nVehicle interface available true"
                + "\nBluetooth connected true\nPaired device count 2\nOverlay allowed false"
                + "\nTemperature reading available true\n", text);
        for (String secret : new String[]{"Alex", "1234", "AABBCCDDEEFF", "AA:BB:CC:DD:EE:FF",
                "AA-BB-CC-DD-EE-FF", "AA BB CC DD EE FF", "TWObject"}) assertFalse(text.contains(secret));
    }

    @Test public void noFreeTextCanEnterSummary() throws Exception {
        for (java.lang.reflect.Method method : HeadUnitReport.class.getDeclaredMethods()) {
            if (method.getName().equals("summary")) {
                for (Class<?> type : method.getParameterTypes()) assertTrue(type.isPrimitive());
            }
        }
    }
}
