package com.apexdrive.launcher.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;

import com.apexdrive.launcher.utils.HeadUnitReport;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Live diagnostic monitor to determine once and for all whether steering-wheel and dash media
 * buttons reach Android (KeyEvents / broadcasts / AudioManager) or the Topway MCU (TWUtil CAN
 * or KEY1/KEY2 frames), or are physically disconnected.
 *
 * Captures all 4 input paths simultaneously and filters out periodic idle CANbus heartbeats
 * learned during an initial 3-second baseline window so button presses stand out immediately.
 */
public final class CarButtonMonitor {

    public static final String REPORT_FILE_NAME = "button-test-report.txt";
    public static final long BASELINE_MS = 3_000L;

    private static final String TW_CLASS = "android.tw.john.TWUtil";
    private static final String HANDLER_TAG = "apexdrive-btn-test";

    private static final String[] WATCHED_BROADCASTS = {
            Intent.ACTION_MEDIA_BUTTON,
            "android.media.VOLUME_CHANGED_ACTION",
            "com.tw.key",
            "com.tw.keycode",
            "com.tw.mcu.key",
            "com.tw.canbus.key",
            "com.android.music.musicservicecommand",
            "com.microntek.irkeyDown",
            "com.microntek.irkeyUp",
            "com.microntek.media.key",
            "action.hct.media.key",
            "com.syu.key",
            "com.ts.key"
    };

    private static final int[] WATCHED_STREAMS = {
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_VOICE_CALL,
            AudioManager.STREAM_RING,
            AudioManager.STREAM_SYSTEM
    };
    private static final String[] STREAM_NAMES = {"MUSIC", "VOICE_CALL", "RING", "SYSTEM"};

    public interface Listener {
        void onStateUpdated(String statusLine, String liveLog);
    }

    /**
     * Pure-Java baseline filter for TWUtil traffic, unit-testable without Android.
     * Learns idle (id, payload) pairs during the first {@link #BASELINE_MS} ms, then surfaces
     * any new message ID or changed payload while suppressing repeated late-starting heartbeats.
     */
    public static final class BaselineFilter {
        private static final int FLOOD_WINDOW_COUNT = 5;
        private static final long FLOOD_WINDOW_MS = 2_000L;

        private long baselineStartMs;
        private final long baselineDurationMs;
        private final Map<Integer, Set<String>> idleById = new TreeMap<>();
        private final Map<Integer, Integer> idleCounts = new TreeMap<>();
        private final Map<String, long[]> recentPairHits = new HashMap<>();
        private final Set<String> autoMutedPairs = new HashSet<>();
        private int mutedCount;
        private int emittedCount;

        public BaselineFilter(long startMs, long baselineDurationMs) {
            this.baselineStartMs = startMs;
            this.baselineDurationMs = baselineDurationMs;
        }

        public synchronized void reset(long nowMs) {
            baselineStartMs = nowMs;
            idleById.clear();
            idleCounts.clear();
            recentPairHits.clear();
            autoMutedPairs.clear();
            mutedCount = 0;
            emittedCount = 0;
        }

        public synchronized boolean isLearning(long nowMs) {
            return (nowMs - baselineStartMs) < baselineDurationMs;
        }

        public synchronized long remainingLearningMs(long nowMs) {
            long rem = baselineDurationMs - (nowMs - baselineStartMs);
            return Math.max(0L, rem);
        }

        /**
         * Processes one TWUtil message. Returns a formatted delta line when the message is a
         * candidate button/user event, or {@code null} when it was learned/muted as idle traffic.
         */
        public synchronized String accept(int id, String payload, long nowMs) {
            if (isLearning(nowMs)) {
                Set<String> vals = idleById.get(id);
                if (vals == null) {
                    vals = new LinkedHashSet<>();
                    idleById.put(id, vals);
                }
                if (vals.size() < 16) vals.add(payload);
                Integer c = idleCounts.get(id);
                idleCounts.put(id, c == null ? 1 : c + 1);
                mutedCount++;
                return null;
            }

            Set<String> idleVals = idleById.get(id);
            if (idleVals != null && idleVals.contains(payload)) {
                mutedCount++;
                return null;
            }

            String pairKey = id + "|" + payload;
            if (autoMutedPairs.contains(pairKey)) {
                mutedCount++;
                return null;
            }

            // Guard against a periodic CAN frame that starts arriving after the 3s baseline.
            long[] window = recentPairHits.get(pairKey);
            if (window == null || (nowMs - window[0]) > FLOOD_WINDOW_MS) {
                recentPairHits.put(pairKey, new long[]{nowMs, 1L});
            } else {
                window[1]++;
                if (window[1] >= FLOOD_WINDOW_COUNT) {
                    autoMutedPairs.add(pairKey);
                    mutedCount++;
                    return String.format(Locale.US, "[+%05.2fs] TWUtil 0x%04x %s (auto-muted: periodic)",
                            (nowMs - baselineStartMs) / 1000.0, id, payload);
                }
            }

            emittedCount++;
            boolean brandNewId = (idleVals == null);
            String tag = TwCarData.labelForId(id);
            String tagPart = tag.isEmpty() ? "" : " [" + tag + "]";
            return String.format(Locale.US, "[+%05.2fs] TWUtil 0x%04x%s%s %s",
                    (nowMs - baselineStartMs) / 1000.0, id & 0xFFFF, tagPart,
                    brandNewId ? " (NEW ID)" : " (CHANGED)", payload);
        }

        public synchronized int getIdleIdCount() {
            return idleById.size();
        }

        public synchronized int getMutedCount() {
            return mutedCount;
        }

        public synchronized int getEmittedCount() {
            return emittedCount;
        }

        public synchronized String summarizeIdle() {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Integer, Set<String>> e : idleById.entrySet()) {
                int count = idleCounts.containsKey(e.getKey()) ? idleCounts.get(e.getKey()) : 0;
                sb.append(String.format(Locale.US, "0x%04x x%d %s\n", e.getKey(), count, e.getValue()));
            }
            return sb.toString();
        }
    }

    private final Context appContext;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final long startMs = SystemClock.elapsedRealtime();
    private final BaselineFilter twFilter = new BaselineFilter(startMs, BASELINE_MS);

    private volatile boolean running;
    private boolean twAvailable;
    private volatile boolean twOpenOk;
    private volatile String twOpenStatus = "not available";

    private volatile int keyEventCount;
    private volatile int broadcastCount;
    private volatile int volumeChangeCount;

    private BroadcastReceiver broadcastReceiver;
    private AudioManager audioManager;
    private final int[] lastVolumes = new int[WATCHED_STREAMS.length];

    private HandlerThread twThread;
    private volatile Object twInstance;

    private final Runnable pollTicker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            checkVolumeChanges();
            notifyUi();
            mainHandler.postDelayed(this, 250L);
        }
    };

    public CarButtonMonitor(Context context, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.listener = listener;
        this.twAvailable = TwCarData.isAvailable();
        this.audioManager = (AudioManager) appContext.getSystemService(Context.AUDIO_SERVICE);
    }

    public void start() {
        if (running) return;
        running = true;
        snapshotVolumes();
        registerBroadcasts();
        if (twAvailable) {
            startTwListener();
        }
        mainHandler.post(pollTicker);
        notifyUi();
    }

    public void stop() {
        if (!running) return;
        running = false;
        mainHandler.removeCallbacks(pollTicker);
        if (broadcastReceiver != null) {
            try {
                appContext.unregisterReceiver(broadcastReceiver);
            } catch (Exception ignored) {}
            broadcastReceiver = null;
        }
        stopTwListener();
    }

    public void resetBaseline() {
        long now = SystemClock.elapsedRealtime();
        twFilter.reset(now);
        appendEvent(formatTime(now) + " --- Baseline reset (hold still 3s) ---");
        notifyUi();
    }

    /** Records an Android KeyEvent intercepted by the test dialog's Window.Callback. */
    public void recordKeyEvent(KeyEvent event) {
        if (!running || event == null) return;
        keyEventCount++;
        String action = event.getAction() == KeyEvent.ACTION_DOWN ? "DOWN"
                : event.getAction() == KeyEvent.ACTION_UP ? "UP" : "ACT=" + event.getAction();
        String devName = "";
        try {
            InputDevice dev = InputDevice.getDevice(event.getDeviceId());
            if (dev != null) devName = " dev=\"" + dev.getName() + "\"";
        } catch (Exception ignored) {}
        String line = formatTime(SystemClock.elapsedRealtime())
                + " KEY " + action
                + " " + KeyEvent.keyCodeToString(event.getKeyCode())
                + " (code=" + event.getKeyCode() + ", scan=" + event.getScanCode()
                + ", rep=" + event.getRepeatCount() + ", devId=" + event.getDeviceId() + ")"
                + devName;
        appendEvent(line);
        notifyUi();
    }

    private void registerBroadcasts() {
        IntentFilter filter = new IntentFilter();
        for (String action : WATCHED_BROADCASTS) {
            filter.addAction(action);
        }
        filter.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY - 1);
        broadcastReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (!running || intent == null) return;
                broadcastCount++;
                StringBuilder sb = new StringBuilder();
                sb.append(formatTime(SystemClock.elapsedRealtime()))
                        .append(" BCAST ").append(intent.getAction());
                Bundle extras = intent.getExtras();
                if (extras != null && !extras.isEmpty()) {
                    sb.append(" {");
                    boolean first = true;
                    for (String k : extras.keySet()) {
                        if (!first) sb.append(", ");
                        first = false;
                        Object v = extras.get(k);
                        if (v instanceof KeyEvent) {
                            KeyEvent ke = (KeyEvent) v;
                            sb.append(k).append("=").append(KeyEvent.keyCodeToString(ke.getKeyCode()))
                                    .append("(scan=").append(ke.getScanCode()).append(")");
                        } else {
                            sb.append(k).append("=").append(TwCarData.describe(v));
                        }
                    }
                    sb.append('}');
                }
                appendEvent(sb.toString());
                notifyUi();
            }
        };
        try {
            appContext.registerReceiver(broadcastReceiver, filter);
        } catch (Exception e) {
            appendEvent(formatTime(SystemClock.elapsedRealtime()) + " Broadcast listener error: " + e.getClass().getSimpleName());
        }
    }

    private void snapshotVolumes() {
        if (audioManager == null) return;
        for (int i = 0; i < WATCHED_STREAMS.length; i++) {
            try {
                lastVolumes[i] = audioManager.getStreamVolume(WATCHED_STREAMS[i]);
            } catch (Exception ignored) {
                lastVolumes[i] = -1;
            }
        }
    }

    private void checkVolumeChanges() {
        if (audioManager == null) return;
        for (int i = 0; i < WATCHED_STREAMS.length; i++) {
            try {
                int v = audioManager.getStreamVolume(WATCHED_STREAMS[i]);
                if (lastVolumes[i] >= 0 && v != lastVolumes[i]) {
                    volumeChangeCount++;
                    appendEvent(formatTime(SystemClock.elapsedRealtime())
                            + " VOLUME " + STREAM_NAMES[i] + " " + lastVolumes[i] + " -> " + v);
                    lastVolumes[i] = v;
                }
            } catch (Exception ignored) {}
        }
    }

    private void startTwListener() {
        twThread = new HandlerThread("CarButtonMonitorTW");
        twThread.start();
        final Handler twHandler = new Handler(twThread.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                if (!running) return;
                int id = msg.what & 0xFFFF;
                String payload = msg.arg1 + "," + msg.arg2
                        + (msg.obj != null ? "," + TwCarData.describe(msg.obj) : "");
                String delta = twFilter.accept(id, payload, SystemClock.elapsedRealtime());
                if (delta != null) {
                    appendEvent(delta);
                    mainHandler.post(CarButtonMonitor.this::notifyUi);
                }
            }
        };
        twHandler.post(() -> {
            try {
                Class<?> c = Class.forName(TW_CLASS);
                Object tw = c.getConstructor().newInstance();
                // Use the exact 20 verified Topway IDs (passing 65536 overflows native JNI!).
                Object opened = c.getMethod("open", short[].class).invoke(tw, (Object) TwCarData.BUTTON_TEST_IDS.clone());
                if (!(opened instanceof Integer) || ((Integer) opened) != 0) {
                    twOpenOk = false;
                    twOpenStatus = "open returned " + opened;
                    appendEvent(formatTime(SystemClock.elapsedRealtime()) + " TWUtil " + twOpenStatus);
                    mainHandler.post(this::notifyUi);
                    return;
                }
                if (!running) {
                    invokeQuietly(tw, "close", new Class<?>[0]);
                    return;
                }
                // Follow exact vendor sequence: open -> start -> addHandler
                c.getMethod("start").invoke(tw);
                c.getMethod("addHandler", String.class, Handler.class).invoke(tw, HANDLER_TAG, twHandler);
                if (!running) {
                    invokeQuietly(tw, "removeHandler", new Class<?>[]{String.class}, HANDLER_TAG);
                    invokeQuietly(tw, "stop", new Class<?>[0]);
                    invokeQuietly(tw, "close", new Class<?>[0]);
                    return;
                }
                twInstance = tw;
                twOpenOk = true;
                twOpenStatus = "open=0 (ids=" + TwCarData.BUTTON_TEST_IDS.length + ")";
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                twOpenOk = false;
                twOpenStatus = "failed: " + cause.getClass().getSimpleName() + ": " + cause.getMessage();
                appendEvent(formatTime(SystemClock.elapsedRealtime()) + " TWUtil " + twOpenStatus);
            }
            mainHandler.post(this::notifyUi);
        });
    }

    private void stopTwListener() {
        final Object tw = twInstance;
        twInstance = null;
        if (tw != null) {
            invokeQuietly(tw, "removeHandler", new Class<?>[]{String.class}, HANDLER_TAG);
            invokeQuietly(tw, "stop", new Class<?>[0]);
            invokeQuietly(tw, "close", new Class<?>[0]);
        }
        if (twThread != null) {
            twThread.quitSafely();
            twThread = null;
        }
    }

    private static void invokeQuietly(Object target, String name, Class<?>[] types, Object... args) {
        try {
            Method m = target.getClass().getMethod(name, types);
            m.invoke(target, args);
        } catch (Throwable ignored) {}
    }

    private void appendEvent(String line) {
        events.add(line);
        if (events.size() > 400) {
            events.remove(0);
        }
    }

    private String formatTime(long nowMs) {
        return String.format(Locale.US, "[+%05.2fs]", (nowMs - startMs) / 1000.0);
    }

    private void notifyUi() {
        if (listener == null) return;
        long now = SystemClock.elapsedRealtime();
        String phase;
        if (twAvailable && twFilter.isLearning(now)) {
            long sec = (twFilter.remainingLearningMs(now) + 999) / 1000;
            phase = "Hold still — learning idle car traffic (" + sec + "s)...";
        } else {
            phase = "READY — press every steering wheel & bezel media button now";
        }
        String counts = String.format(Locale.US,
                "Keys: %d  |  Broadcasts: %d  |  Vol: %d  |  MCU/CAN changes: %d  (idle IDs muted: %d)",
                keyEventCount, broadcastCount, volumeChangeCount,
                twFilter.getEmittedCount(), twFilter.getIdleIdCount());
        String status = phase + "\n" + counts;

        StringBuilder log = new StringBuilder();
        synchronized (events) {
            if (events.isEmpty()) {
                log.append("(No button events detected yet. Press Volume+, Volume-, Next, Prev, Mode, Phone, or bezel buttons.)");
            } else {
                // Newest first in the live view so the driver sees each press without scrolling.
                for (int i = events.size() - 1; i >= 0; i--) {
                    log.append(events.get(i)).append('\n');
                }
            }
        }
        listener.onStateUpdated(status, log.toString());
    }

    /** Builds the full diagnostic report to save alongside headunit-report.txt. */
    public String buildReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("== ApexDrive Car Button Diagnostic ==\n");
        sb.append("duration_s=").append(String.format(Locale.US, "%.1f", (SystemClock.elapsedRealtime() - startMs) / 1000.0)).append('\n');
        sb.append("twutil_available=").append(twAvailable).append(" status=").append(twOpenStatus).append('\n');
        sb.append("key_events=").append(keyEventCount)
                .append(" broadcasts=").append(broadcastCount)
                .append(" volume_changes=").append(volumeChangeCount)
                .append(" twutil_changes=").append(twFilter.getEmittedCount())
                .append(" twutil_idle_ids=").append(twFilter.getIdleIdCount())
                .append(" twutil_muted_msgs=").append(twFilter.getMutedCount()).append('\n');

        sb.append("\n== Verdict hint ==\n");
        if (keyEventCount > 0 || broadcastCount > 0 || volumeChangeCount > 0 || twFilter.getEmittedCount() > 0) {
            sb.append("SIGNAL DETECTED: buttons reached Android and/or TWUtil MCU.\n");
        } else if (twAvailable && twOpenOk && twFilter.getIdleIdCount() > 0) {
            sb.append("NO BUTTON SIGNAL: CANbus/MCU is alive (")
                    .append(twFilter.getIdleIdCount())
                    .append(" idle IDs received), but zero button events arrived. Check KEY1/KEY2 wiring or CAN decoder profile.\n");
        } else if (twAvailable) {
            sb.append("NO BUTTON SIGNAL AND NO IDLE TWUTIL TRAFFIC: check CAN decoder power/RX wiring or TWUtil permissions.\n");
        } else {
            sb.append("NO BUTTON SIGNAL: zero KeyEvents, broadcasts, or volume changes detected.\n");
        }

        sb.append("\n== Captured events (chronological) ==\n");
        synchronized (events) {
            if (events.isEmpty()) {
                sb.append("(none)\n");
            } else {
                for (String e : events) sb.append(e).append('\n');
            }
        }

        if (twAvailable) {
            sb.append("\n== TWUtil idle baseline IDs ==\n");
            String idle = twFilter.summarizeIdle();
            sb.append(idle.isEmpty() ? "(none)\n" : idle);
        }

        sb.append("\n== Linux input devices ==\n");
        sb.append(HeadUnitReport.readInputDevices());
        return sb.toString();
    }

    /** Saves {@link #buildReport()} to the app's external files dir; returns the file or null. */
    public File saveReport() {
        File dir = appContext.getExternalFilesDir(null);
        if (dir == null) dir = appContext.getFilesDir();
        File file = new File(dir, REPORT_FILE_NAME);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file), "UTF-8")) {
            w.write(buildReport());
            return file;
        } catch (Exception e) {
            return null;
        }
    }
}
