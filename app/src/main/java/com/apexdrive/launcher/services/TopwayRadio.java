package com.apexdrive.launcher.services;

import java.util.Locale;

/**
 * Native Topway FM radio bridge over the shared {@link TwBus} ({@code android.tw.john.TWUtil}).
 *
 * Protocol verified directly from {@code com.tw.radio.apk} ({@code RadioActivity} & {@code q}):
 * - {@code 0x9e00}: audio source mux ({@code 1} = activate FM radio audio, {@code 0x81} = release/pause)
 * - {@code 0x0401}: radio state / commands:
 *   - write {@code (0x0401, 0xff)}: query current frequency & status
 *   - write {@code (0x0401, 1, 0/1)}: seek prev/next station
 *   - write {@code (0x0401, 2, 0/1)}: manual step down/up
 *   - receive {@code arg1 == 2, arg2 == freq10kHz} (e.g. {@code 8750} = {@code 87.5 MHz})
 * - {@code 0x0402}: direct tune: write {@code (0x0402, 0xff, freq10kHz)}
 * - {@code 0x0404}: RDS station text (write {@code 0xff} to query; receive {@code String} obj)
 */
public final class TopwayRadio {

    public static final int ID_AUDIO_MUX = 0x9e00;
    public static final int ID_RADIO_STATE = 0x0401;
    public static final int ID_RADIO_FREQ = 0x0402;
    public static final int ID_RADIO_RDS = 0x0404;

    public static final int FM_MIN_10KHZ = 8750;
    public static final int FM_MAX_10KHZ = 10800;

    public interface Listener {
        void onFrequencyChanged(int freq10kHz, String formattedMhz);
        void onRdsStationChanged(String stationName);
    }

    private final Listener listener;
    private TwBus.Listener busListener;
    private volatile int lastFreq10kHz = FM_MIN_10KHZ;
    private volatile String lastRds = "";

    public TopwayRadio(Listener listener) {
        this.listener = listener;
    }

    public static boolean isAvailable() {
        return TwCarData.isAvailable();
    }

    public static boolean isValidFmTenKhz(int freq10kHz) {
        return freq10kHz >= 6500 && freq10kHz <= 10850;
    }

    /** Parses a display string like "98.3" into 10 kHz integer units (9830), or -1 if invalid. */
    public static int parseMhzToTenKhz(String mhzText) {
        if (mhzText == null) return -1;
        try {
            double mhz = Double.parseDouble(mhzText.trim());
            int tenKhz = (int) Math.round(mhz * 100.0);
            return isValidFmTenKhz(tenKhz) ? tenKhz : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Formats 10 kHz integer units (e.g. 9830) as "98.3" (or "98.35" when 50 kHz step). */
    public static String formatTenKhzToMhz(int freq10kHz) {
        int clamped = Math.max(FM_MIN_10KHZ, Math.min(FM_MAX_10KHZ, freq10kHz));
        if (clamped % 10 == 0) {
            return String.format(Locale.US, "%.1f", clamped / 100.0);
        }
        return String.format(Locale.US, "%.2f", clamped / 100.0);
    }

    public void start() {
        if (busListener != null || !isAvailable()) return;
        busListener = (id, arg1, arg2, obj) -> {
            if (id == ID_RADIO_STATE && arg1 == 2 && isValidFmTenKhz(arg2)) {
                lastFreq10kHz = arg2;
                if (listener != null) {
                    listener.onFrequencyChanged(arg2, formatTenKhzToMhz(arg2));
                }
            } else if (id == ID_RADIO_RDS && obj instanceof String) {
                String ps = ((String) obj).trim();
                if (!ps.equals(lastRds)) {
                    lastRds = ps;
                    if (listener != null) {
                        listener.onRdsStationChanged(ps);
                    }
                }
            }
        };
        TwBus.getInstance().addListener(busListener);
    }

    public void stop() {
        if (busListener != null) {
            TwBus.getInstance().removeListener(busListener);
            busListener = null;
        }
    }

    public int getLastFreq10kHz() {
        return lastFreq10kHz;
    }

    public String getLastRds() {
        return lastRds;
    }

    /** Activates hardware FM audio routing and tunes to the requested frequency (in 10 kHz units). */
    public boolean play(int freq10kHz) {
        if (!isAvailable()) return false;
        TwBus bus = TwBus.getInstance();
        bus.ensureStarted();
        int muxRc = bus.write(ID_AUDIO_MUX, 1);
        if (isValidFmTenKhz(freq10kHz)) {
            lastFreq10kHz = freq10kHz;
            bus.write(ID_RADIO_FREQ, 0xff, freq10kHz);
        }
        bus.write(ID_RADIO_STATE, 0xff);
        bus.write(ID_RADIO_RDS, 0xff);
        return muxRc >= 0;
    }

    /** Releases hardware FM audio routing (matches com.tw.radio.RadioActivity.onPause). */
    public boolean pause() {
        if (!isAvailable()) return false;
        return TwBus.getInstance().write(ID_AUDIO_MUX, 0x81) >= 0;
    }

    /** Tunes directly to a frequency in 10 kHz units (e.g. 10430 for 104.3 MHz). */
    public boolean tune(int freq10kHz) {
        if (!isAvailable() || !isValidFmTenKhz(freq10kHz)) return false;
        lastFreq10kHz = freq10kHz;
        return TwBus.getInstance().write(ID_RADIO_FREQ, 0xff, freq10kHz) >= 0;
    }

    /** Steps frequency manually by one tuner increment (matches com.tw.radio.RadioActivity). */
    public boolean step(boolean up) {
        if (!isAvailable()) return false;
        return TwBus.getInstance().write(ID_RADIO_STATE, 2, up ? 1 : 0) >= 0;
    }

    /** Seeks to the next/previous strong station (matches com.tw.radio.RadioActivity). */
    public boolean seek(boolean up) {
        if (!isAvailable()) return false;
        return TwBus.getInstance().write(ID_RADIO_STATE, 1, up ? 1 : 0) >= 0;
    }
}
