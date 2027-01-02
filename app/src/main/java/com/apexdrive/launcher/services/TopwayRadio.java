package com.apexdrive.launcher.services;

import android.content.Context;
import android.media.AudioManager;

import java.util.Locale;

/**
 * Native Topway FM radio bridge over the shared {@link TwBus} ({@code android.tw.john.TWUtil}).
 *
 * Protocol verified from {@code com.tw.radio.apk} ({@code RadioActivity}) and live car captures:
 * - {@code 0x9e00}: audio source mux ({@code 1} = Radio active, {@code 0x81} = release/pause)
 * - {@code 0x9e11}: MCU audio gate ({@code 0xc0, 1} = unmute Radio audio; {@code 0xc0, 0x81} = mute/release)
 * - {@code 0x0401}: radio state / commands:
 *   - write {@code (0x0401, 0xff)}: query current frequency & status
 *   - write {@code (0x0401, 1, 0/1)}: seek prev/next station
 *   - write {@code (0x0401, 2, 0/1)}: manual step down/up
 *   - receive {@code byte[] obj}: {@code b[2..3]} big-endian 10 kHz freq (e.g. {@code 0x28c8} = 10440 = 104.4 MHz)
 *     and {@code b[5..]} ASCII RDS station name (e.g. "VIRGIN  ")
 *   - or receive {@code arg1 == 2, arg2 == freq10kHz}
 * - {@code 0x0402}: direct tune: write {@code (0x0402, 0xff, freq10kHz)}
 * - {@code 0x0404}: RDS station text (write {@code 0xff} to query; receive {@code String} obj)
 */
public final class TopwayRadio {

    public static final int ID_AUDIO_MUX = 0x9e00;
    public static final int ID_AUDIO_GATE = 0x9e11;
    public static final int AUDIO_GATE_CMD = 0xc0;
    public static final int ID_RADIO_STATE = 0x0401;
    public static final int ID_RADIO_FREQ = 0x0402;
    public static final int ID_RADIO_RDS = 0x0404;
    public static final int ID_RADIO_BAND = 0x0406;

    public static final int FM_MIN_10KHZ = 8750;
    public static final int FM_MAX_10KHZ = 10800;

    public enum FocusAction {
        NONE, PAUSE_TRANSIENT, RESUME_TRANSIENT, STOP_PERMANENT
    }

    public interface Listener {
        void onFrequencyChanged(int freq10kHz, String formattedMhz);
        void onRdsStationChanged(String stationName);
        void onFocusLost();
        void onTransientPauseChanged(boolean paused);
    }

    public static final class StatePacket {
        public final int freq10kHz;
        public final String stationName;

        StatePacket(int freq10kHz, String stationName) {
            this.freq10kHz = freq10kHz;
            this.stationName = stationName;
        }
    }

    private final Listener listener;
    private TwBus.Listener busListener;
    private volatile int lastFreq10kHz = FM_MIN_10KHZ;
    private volatile boolean hasHardwareFreq = false;
    private volatile String lastRds = "";
    private volatile boolean activePlayback = false;
    private volatile boolean pausedByTransientFocus = false;
    private AudioManager.OnAudioFocusChangeListener focusListener;

    /**
     * Pure audio-focus transition rule: transient interruptions (reversing chimes, parking
     * sensors, nav voice prompts) pause the MCU gate briefly and resume automatically on
     * {@code AUDIOFOCUS_GAIN}; ducking leaves FM running; permanent loss stops FM cleanly.
     */
    public static FocusAction classifyFocusChange(int focusChange, boolean pausedByTransient) {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                return FocusAction.PAUSE_TRANSIENT;
            case AudioManager.AUDIOFOCUS_GAIN:
                return pausedByTransient ? FocusAction.RESUME_TRANSIENT : FocusAction.NONE;
            case AudioManager.AUDIOFOCUS_LOSS:
                return FocusAction.STOP_PERMANENT;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
            default:
                return FocusAction.NONE;
        }
    }

    public TopwayRadio(Listener listener) {
        this.listener = listener;
    }

    public static boolean isAvailable() {
        return TwCarData.isAvailable();
    }

    public static boolean isValidFmTenKhz(int freq10kHz) {
        return freq10kHz >= 6500 && freq10kHz <= 10850;
    }

    /**
     * Parses a live Topway {@code 0x0401} {@code byte[]} payload such as
     * {@code [00 f8 28 c8 00 56 49 52 47 49 4e 20 20]} -> {@code 10440} (104.4 MHz) + {@code "VIRGIN"}.
     */
    public static StatePacket parseStatePacket(Object msgObj) {
        if (!(msgObj instanceof byte[])) return null;
        byte[] b = (byte[]) msgObj;
        if (b.length < 4) return null;
        int freq = ((b[2] & 0xFF) << 8) | (b[3] & 0xFF);
        if (!isValidFmTenKhz(freq)) return null;
        String station = "";
        if (b.length > 5) {
            StringBuilder sb = new StringBuilder();
            for (int i = 5; i < b.length; i++) {
                int ch = b[i] & 0xFF;
                if (ch == 0) break;
                if (ch >= 0x20 && ch <= 0x7E) sb.append((char) ch);
            }
            station = sb.toString().trim();
        }
        return new StatePacket(freq, station);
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
            if (id == ID_RADIO_STATE) {
                StatePacket pkt = parseStatePacket(obj);
                if (pkt != null) {
                    lastFreq10kHz = pkt.freq10kHz;
                    hasHardwareFreq = true;
                    if (listener != null) {
                        listener.onFrequencyChanged(pkt.freq10kHz, formatTenKhzToMhz(pkt.freq10kHz));
                    }
                    if (!pkt.stationName.isEmpty() && !pkt.stationName.equals(lastRds)) {
                        lastRds = pkt.stationName;
                        if (listener != null) listener.onRdsStationChanged(pkt.stationName);
                    }
                } else if (arg1 == 2 && isValidFmTenKhz(arg2)) {
                    lastFreq10kHz = arg2;
                    hasHardwareFreq = true;
                    if (listener != null) {
                        listener.onFrequencyChanged(arg2, formatTenKhzToMhz(arg2));
                    }
                }
            } else if (id == ID_RADIO_RDS && obj instanceof String) {
                String ps = ((String) obj).trim();
                if (!ps.isEmpty() && !ps.equals(lastRds)) {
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

    public boolean hasHardwareFreq() {
        return hasHardwareFreq;
    }

    public int getLastFreq10kHz() {
        return lastFreq10kHz;
    }

    public String getLastRds() {
        return lastRds;
    }

    /**
     * Activates hardware FM audio routing and unmutes the MCU radio gate, matching
     * {@code com.tw.radio.RadioActivity.onResume()} ({@code 0x9e00 -> 1} + {@code 0x9e11 -> 0xc0, 1}).
     */
    @SuppressWarnings("deprecation")
    public boolean play(Context context, int freq10kHz) {
        if (!isAvailable()) return false;
        if (context != null) {
            // Pause competing BT/Android sessions so they yield cleanly before FM opens.
            MediaSyncService.pauseAllMedia(context);
            try {
                AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    if (focusListener == null) {
                        focusListener = change -> handleFocusChange(change);
                    }
                    // Request Android audio focus best-effort; on Topway T3L the MCU audio mux
                    // can switch to FM even when CarPlay/ZLink refuses to yield Android focus.
                    am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
                }
            } catch (RuntimeException ignored) {}
        }
        TwBus bus = TwBus.getInstance();
        bus.awaitOpen(250L);
        int muxRc = bus.write(ID_AUDIO_MUX, 1);
        if (muxRc < 0) {
            return false;
        }
        // Best-effort MCU gate unmute: some firmware builds return <0 on 0x9e11 even when
        // 0x9e00 already switched the hardware mux, so never abort/mute on gate return code.
        bus.write(ID_AUDIO_GATE, AUDIO_GATE_CMD, 1);
        bus.write(ID_RADIO_BAND, 0);
        bus.write(ID_RADIO_STATE, 0xff);
        bus.write(ID_RADIO_RDS, 0xff);
        activePlayback = true;
        pausedByTransientFocus = false;
        // Match com.tw.radio.RadioActivity.onResume(): only send 0x0402 on explicit tune(),
        // never override the tuner IC's current frequency with a stale cached value on play().
        if (isValidFmTenKhz(freq10kHz) && !hasHardwareFreq) {
            lastFreq10kHz = freq10kHz;
        }
        return true;
    }

    private void handleFocusChange(int change) {
        if (!activePlayback) return;
        FocusAction action = classifyFocusChange(change, pausedByTransientFocus);
        TwBus bus = TwBus.getInstance();
        switch (action) {
            case PAUSE_TRANSIENT:
                pausedByTransientFocus = true;
                bus.write(ID_AUDIO_GATE, AUDIO_GATE_CMD, 0x81);
                bus.write(ID_AUDIO_MUX, 0x81);
                if (listener != null) listener.onTransientPauseChanged(true);
                break;
            case RESUME_TRANSIENT:
                pausedByTransientFocus = false;
                bus.write(ID_AUDIO_MUX, 1);
                bus.write(ID_AUDIO_GATE, AUDIO_GATE_CMD, 1);
                bus.write(ID_RADIO_STATE, 0xff);
                if (listener != null) listener.onTransientPauseChanged(false);
                break;
            case STOP_PERMANENT:
                pausedByTransientFocus = false;
                activePlayback = false;
                if (listener != null) listener.onFocusLost();
                break;
            case NONE:
            default:
                break;
        }
    }

    /** Releases hardware FM audio gate & mux (matches {@code com.tw.radio.RadioActivity.onPause()}). */
    @SuppressWarnings("deprecation")
    public boolean pause(Context context) {
        activePlayback = false;
        pausedByTransientFocus = false;
        if (!isAvailable()) return false;
        TwBus bus = TwBus.getInstance();
        bus.write(ID_AUDIO_GATE, AUDIO_GATE_CMD, 0x81);
        int rc = bus.write(ID_AUDIO_MUX, 0x81);
        if (context != null && focusListener != null) {
            try {
                AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) am.abandonAudioFocus(focusListener);
            } catch (Exception ignored) {}
        }
        return rc >= 0;
    }

    /** Tunes directly to a frequency in 10 kHz units (e.g. 10440 for 104.4 MHz). */
    public boolean tune(int freq10kHz) {
        if (!isAvailable() || !isValidFmTenKhz(freq10kHz)) return false;
        lastFreq10kHz = freq10kHz;
        TwBus bus = TwBus.getInstance();
        int rc = bus.write(ID_RADIO_FREQ, 0xff, freq10kHz);
        bus.write(ID_RADIO_STATE, 0xff);
        return rc >= 0;
    }

    /** Direction argument for manual step {@code write(0x0401, 2, dir)} matching com.tw.radio. */
    public static int stepArg(boolean up) {
        return up ? 1 : 0;
    }

    /** Manual step down/up (matches com.tw.radio.RadioActivity.onClick: write(0x0401, 2, 0/1)). */
    public boolean step(boolean up) {
        if (!isAvailable()) return false;
        TwBus bus = TwBus.getInstance();
        int rc = bus.write(ID_RADIO_STATE, 2, stepArg(up));
        bus.write(ID_RADIO_STATE, 0xff);
        return rc >= 0;
    }

    /** Seeks to the next/previous strong station. */
    public boolean seek(boolean up) {
        if (!isAvailable()) return false;
        return TwBus.getInstance().write(ID_RADIO_STATE, 1, stepArg(up)) >= 0;
    }
}
