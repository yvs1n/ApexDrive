package com.apexdrive.launcher.services;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Decodes Topway CANbus {@code 0x0509} HVAC / Climate frames verified from {@code com.tw.service.p}
 * ({@code AirPanel}) and live 2015 Hyundai Santa Fe (Simple Soft XP 03-61-01) captures.
 *
 * Frame layout (6 bytes):
 * - {@code b[0]} flags: 0x80=Power, 0x40=A/C, 0x20=Recirc, 0x10=AutoHigh, 0x08=Auto,
 *   0x04=Dual, 0x02=FrontDefrost, 0x01=RearDefrost
 * - {@code b[1]} airflow & fan: 0x80=Windshield, 0x40=Face, 0x20=Feet, 0x0F=Fan level (0..8)
 * - {@code b[2]} driver temp raw: 0=LO, 47=HI, 1..46 => 14.0 + (raw - 1) * 0.5 C
 * - {@code b[3]} passenger temp raw: same formula
 */
public final class SantaFeAcDecoder {

    public static final int ID_CAN_AC = 0x0509;

    public static final class AcState {
        public final boolean powerOn;
        public final boolean acOn;
        public final boolean recircOn;
        public final boolean autoOn;
        public final boolean dualOn;
        public final boolean frontDefrost;
        public final boolean rearDefrost;
        public final boolean windUp;
        public final boolean windFace;
        public final boolean windFeet;
        public final int fanLevel;
        public final int driverTempRaw;
        public final int passengerTempRaw;
        public final byte[] raw;

        AcState(boolean powerOn, boolean acOn, boolean recircOn, boolean autoOn,
                boolean dualOn, boolean frontDefrost, boolean rearDefrost,
                boolean windUp, boolean windFace, boolean windFeet,
                int fanLevel, int driverTempRaw, int passengerTempRaw, byte[] raw) {
            this.powerOn = powerOn;
            this.acOn = acOn;
            this.recircOn = recircOn;
            this.autoOn = autoOn;
            this.dualOn = dualOn;
            this.frontDefrost = frontDefrost;
            this.rearDefrost = rearDefrost;
            this.windUp = windUp;
            this.windFace = windFace;
            this.windFeet = windFeet;
            this.fanLevel = fanLevel;
            this.driverTempRaw = driverTempRaw;
            this.passengerTempRaw = passengerTempRaw;
            this.raw = raw;
        }

        public String formatDriverTemp(boolean fahrenheit) {
            return formatTempRaw(driverTempRaw, fahrenheit);
        }

        public String formatPassengerTemp(boolean fahrenheit) {
            return formatTempRaw(passengerTempRaw, fahrenheit);
        }

        public String formatAirflow() {
            if (!powerOn) return "Off";
            List<String> dirs = new ArrayList<>();
            if (windUp) dirs.add("Windshield");
            if (windFace) dirs.add("Face");
            if (windFeet) dirs.add("Feet");
            if (dirs.isEmpty()) return "Auto vent";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < dirs.size(); i++) {
                if (i > 0) sb.append(" · ");
                sb.append(dirs.get(i));
            }
            return sb.toString();
        }

        public List<String> activeBadges() {
            List<String> badges = new ArrayList<>();
            if (!powerOn) {
                badges.add("OFF");
                return badges;
            }
            if (acOn) badges.add("A/C");
            if (dualOn) badges.add("DUAL");
            if (autoOn) badges.add("AUTO");
            if (recircOn) badges.add("RECIRC");
            if (frontDefrost) badges.add("FRONT");
            if (rearDefrost) badges.add("REAR");
            return badges;
        }

        public String formatModes() {
            if (!powerOn) return "CLIMATE OFF";
            List<String> badges = activeBadges();
            if (badges.isEmpty()) return "CLIMATE";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < badges.size(); i++) {
                if (i > 0) sb.append(" · ");
                sb.append(badges.get(i));
            }
            return sb.toString();
        }

        public String formatAirflowAndFan() {
            return powerOn ? formatAirflow() + " · Fan " + fanLevel + "/8" : "A/C system turned off";
        }

        public boolean sameRaw(AcState other) {
            return other != null && Arrays.equals(this.raw, other.raw);
        }
    }

    private SantaFeAcDecoder() {}

    /** Decodes a {@code 0x0509} payload object into an {@link AcState}, or {@code null} if invalid. */
    public static AcState decode(Object msgObj) {
        if (!(msgObj instanceof byte[])) return null;
        byte[] b = (byte[]) msgObj;
        if (b.length < 4) return null;

        int b0 = b[0] & 0xFF;
        int b1 = b[1] & 0xFF;
        int b2 = b[2] & 0xFF;
        int b3 = b[3] & 0xFF;

        boolean powerOn = (b0 & 0x80) != 0;
        boolean acOn = (b0 & 0x40) != 0;
        boolean recircOn = (b0 & 0x20) != 0;
        boolean autoOn = (b0 & 0x18) != 0;
        boolean dualOn = (b0 & 0x04) != 0;
        boolean frontDefrost = (b0 & 0x02) != 0;
        boolean rearDefrost = (b0 & 0x01) != 0;

        boolean windUp = (b1 & 0x80) != 0;
        boolean windFace = (b1 & 0x40) != 0;
        boolean windFeet = (b1 & 0x20) != 0;
        int fanLevel = Math.max(0, Math.min(8, b1 & 0x0F));
        if (!powerOn) fanLevel = 0;

        return new AcState(
                powerOn, acOn, recircOn, autoOn, dualOn, frontDefrost, rearDefrost,
                windUp, windFace, windFeet, fanLevel, b2, b3, b.clone()
        );
    }

    /**
     * Exact formula verified from {@code com.tw.service.p.jz}:
     * {@code 0 -> "LO"}, {@code 47 (0x2f) -> "HI"}, {@code 1..46 -> 14.0 + (raw - 1) * 0.5 C}.
     */
    public static String formatTempRaw(int raw, boolean fahrenheit) {
        if (raw == 0) return "LO";
        if (raw == 47 || raw == 0xFF) return "HI";
        if (raw < 1 || raw > 46) return "--";
        float celsius = 14.0f + (raw - 1) * 0.5f;
        if (fahrenheit) {
            float f = celsius * 9f / 5f + 32f;
            return String.format(Locale.US, "%.0f°F", f);
        }
        return String.format(Locale.US, "%.1f°C", celsius);
    }
}
