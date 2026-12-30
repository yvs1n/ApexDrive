package com.apexdrive.launcher.services;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Listens to the car data of TW (Topway) head units via {@code android.tw.john.TWUtil}.
 *
 * IMPORTANT: Topway's native JNI {@code native_open(short[])} only supports a small set of
 * registered message IDs (vendor apps pass 4..29 IDs; passing 65,536 IDs overflows native
 * memory and crashes the process). Always open only the exact known IDs, verify {@code open()}
 * returns {@code 0}, call {@code start()} before {@code addHandler()}, and close cleanly.
 *
 * Verified directly from com.tw.service, com.tw.carinfoservice, com.tw.keypad, com.tw.radio,
 * and com.tw.bt APKs on Allwinner T3 (V8.1.1).
 */
public final class TwCarData {

    public static final String TW_CLASS = "android.tw.john.TWUtil";
    private static final int MAX_VALUES_PER_ID = 8;

    /** Outside temperature message ID (byte[] obj; signed data[1] in -40..+80 C). */
    public static final short ID_OUTSIDE_TEMP = 0x0508;

    /**
     * Exact union of the 28 key Topway TWUtil IDs across com.tw.service, com.tw.carinfoservice,
     * com.tw.keypad, com.tw.radio, and com.tw.bt (strictly <= 29, matching com.tw.service).
     */
    public static final short[] CAPTURE_IDS = {
            // Steering wheel / keypad (com.tw.keypad + com.tw.service)
            (short) 0x0104, (short) 0x010a, (short) 0x010b,
            // Core MCU keys, ACC, reverse, illumination (com.tw.service)
            (short) 0x0201, (short) 0x0202, (short) 0x0204, (short) 0x0205, (short) 0x020c,
            // Audio / volume (com.tw.bt + com.tw.service)
            (short) 0x0301,
            // FM / AM Radio (com.tw.radio)
            (short) 0x0401, (short) 0x0402, (short) 0x0404, (short) 0x0405, (short) 0x0406,
            // CANbus: raw, doors, radar, outside temp, AC/HVAC, car info (com.tw.carinfoservice + service)
            (short) 0x0501, (short) 0x0506, (short) 0x0507, (short) 0x0508,
            (short) 0x0509, (short) 0x050b, (short) 0x050c, (short) 0x050e,
            // Extended CANbus & MCU source/BT events
            (short) 0x8506, (short) 0x8507, (short) 0x9e00, (short) 0x9e08,
            (short) 0x9e1d, (short) 0x9f1c
    };

    /**
     * Focused 20-ID list for live steering-wheel, bezel button, AC, and CAN testing
     * (all 13 com.tw.keypad IDs + core MCU key + CAN raw/AC/temp/source).
     */
    public static final short[] BUTTON_TEST_IDS = {
            (short) 0x0102, (short) 0x0103, (short) 0x0104, (short) 0x0106,
            (short) 0x0107, (short) 0x0108, (short) 0x0109, (short) 0x010a,
            (short) 0x010b, (short) 0x0110, (short) 0x0112,
            (short) 0x0201, (short) 0x0204,
            (short) 0x0501, (short) 0x0507, (short) 0x0508, (short) 0x0509,
            (short) 0x0603, (short) 0x0605, (short) 0x9e00
    };

    /** What one message id carried while listening. */
    private static final class Seen {
        int count;
        final Set<String> values = new LinkedHashSet<>();
    }

    private TwCarData() {}

    public static boolean isAvailable() {
        try {
            Class.forName(TW_CLASS);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Human-readable tag for known Topway TWUtil message IDs (0..0xFFFF). */
    public static String labelForId(int id) {
        switch (id & 0xFFFF) {
            case 0x0201: return "MCU_KEY";
            case 0x0202: return "MCU_POWER";
            case 0x0204: return "MCU_CAR_STATE";
            case 0x0205: return "MCU_REVERSE_ILL";
            case 0x0301: return "AUDIO_VOL";
            case 0x0401: return "RADIO_STATE";
            case 0x0402: return "RADIO_FREQ";
            case 0x0404: return "RADIO_RDS";
            case 0x0501: return "CAN_RAW";
            case 0x0506: return "CAN_DOORS";
            case 0x0507: return "CAN_RADAR";
            case 0x0508: return "CAN_EXT_TEMP";
            case 0x0509: return "CAN_AC_HVAC";
            case 0x050b: return "CAN_SPEED_INFO";
            case 0x050c: return "CAN_VOLTAGE";
            case 0x050e: return "CAN_RADAR_EXT";
            case 0x0102: case 0x0103: case 0x0104: case 0x0106:
            case 0x0108: case 0x0109: case 0x010a: case 0x010b:
            case 0x0110: case 0x0112: case 0x0603: case 0x0605:
                return "SWC_KEYPAD";
            case 0x9e00: return "AUDIO_SOURCE";
            default: return "";
        }
    }

    /**
     * Parses a Topway {@code 0x0508} outside-temperature message payload.
     * Verified from {@code com.tw.carinfoservice}: {@code byte[] data = (byte[]) msg.obj},
     * signed {@code data[1]} in {@code -40..+80} degrees Celsius.
     *
     * @return outside temperature in Celsius, or {@link Float#NaN} if missing/out of range.
     */
    public static float parseOutsideTempCelsius(Object msgObj) {
        if (!(msgObj instanceof byte[])) return Float.NaN;
        byte[] data = (byte[]) msgObj;
        if (data.length < 2) return Float.NaN;
        int tempC = data[1]; // signed byte (-128..127), matches Dalvik aget-byte
        if (tempC < -40 || tempC > 80) return Float.NaN;
        return (float) tempC;
    }

    /**
     * Records the verified Topway TWUtil message IDs for {@code millis} and returns a text
     * summary plus a baseline-filtered timeline. Blocks; call from a worker thread.
     */
    public static String capture(long millis) {
        StringBuilder sb = new StringBuilder();
        final Map<Integer, Seen> seen = new TreeMap<>();
        final List<String> timeline = new ArrayList<>();
        final long startMs = SystemClock.elapsedRealtime();
        final CarButtonMonitor.BaselineFilter filter = new CarButtonMonitor.BaselineFilter(startMs, CarButtonMonitor.BASELINE_MS);
        HandlerThread thread = new HandlerThread("TwCarData");
        thread.start();
        Handler handler = new Handler(thread.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                int id = msg.what & 0xFFFF;
                String payload = msg.arg1 + "," + msg.arg2 + (msg.obj != null ? "," + describe(msg.obj) : "");
                synchronized (seen) {
                    Seen s = seen.get(id);
                    if (s == null) {
                        s = new Seen();
                        seen.put(id, s);
                    }
                    s.count++;
                    if (s.values.size() < MAX_VALUES_PER_ID) {
                        s.values.add(payload);
                    }
                }
                String delta = filter.accept(id, payload, SystemClock.elapsedRealtime());
                if (delta != null) {
                    synchronized (timeline) {
                        if (timeline.size() < 200) timeline.add(delta);
                    }
                }
            }
        };

        Object tw = null;
        boolean openedOk = false;
        try {
            Class<?> c = Class.forName(TW_CLASS);
            tw = c.getConstructor().newInstance();
            Object opened = c.getMethod("open", short[].class).invoke(tw, (Object) CAPTURE_IDS.clone());
            sb.append("open=").append(opened).append(" (ids=").append(CAPTURE_IDS.length).append(")\n");
            if (opened instanceof Integer && ((Integer) opened) == 0) {
                openedOk = true;
                // Follow exact vendor sequence: open -> start -> addHandler
                c.getMethod("start").invoke(tw);
                c.getMethod("addHandler", String.class, Handler.class).invoke(tw, "apexdrive-capture", handler);
                long end = SystemClock.elapsedRealtime() + millis;
                while (SystemClock.elapsedRealtime() < end) {
                    SystemClock.sleep(200);
                }
            } else {
                sb.append("TWUtil open returned non-zero; skipped start/close.\n");
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            sb.append("TWUtil failed: ").append(cause.getClass().getSimpleName())
                    .append(": ").append(cause.getMessage()).append('\n');
        } finally {
            if (tw != null && openedOk) {
                invokeQuietly(tw, "removeHandler", new Class<?>[]{String.class}, "apexdrive-capture");
                invokeQuietly(tw, "stop", new Class<?>[0]);
                invokeQuietly(tw, "close", new Class<?>[0]);
            }
            thread.quitSafely();
        }

        List<String> lines = new ArrayList<>();
        synchronized (seen) {
            for (Map.Entry<Integer, Seen> e : seen.entrySet()) {
                String tag = labelForId(e.getKey());
                lines.add(String.format(Locale.US, "0x%04x%s x%d %s",
                        e.getKey(), tag.isEmpty() ? "" : " [" + tag + "]",
                        e.getValue().count, e.getValue().values));
            }
        }
        sb.append(lines.size()).append(" message ids in ").append(millis / 1000).append(" s\n");
        for (String l : lines) sb.append(l).append('\n');
        sb.append("\n-- Changes after 3s idle baseline (press buttons/AC controls during seconds 4-20) --\n");
        synchronized (timeline) {
            if (timeline.isEmpty()) {
                sb.append("(no new or changed TWUtil frames after baseline)\n");
            } else {
                for (String t : timeline) sb.append(t).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Lightweight, crash-safe live listener for a single small list of TWUtil IDs (e.g. 0x0508
     * outside temperature). Used by {@link CarThermometerWatcher}.
     */
    public static final class LiveListener {
        public interface Callback {
            void onMessage(int id, int arg1, int arg2, Object obj);
        }

        private final String tag;
        private final short[] ids;
        private final Callback callback;
        private HandlerThread thread;
        private volatile Object tw;
        private volatile boolean active;

        public LiveListener(String tag, short[] ids, Callback callback) {
            this.tag = tag;
            this.ids = ids.clone();
            this.callback = callback;
        }

        public void start() {
            if (active || !isAvailable()) return;
            active = true;
            thread = new HandlerThread("TW-" + tag);
            thread.start();
            final Handler h = new Handler(thread.getLooper()) {
                @Override
                public void handleMessage(Message msg) {
                    if (!active || callback == null) return;
                    callback.onMessage(msg.what & 0xFFFF, msg.arg1, msg.arg2, msg.obj);
                }
            };
            h.post(() -> {
                if (!active) return;
                try {
                    Class<?> c = Class.forName(TW_CLASS);
                    Object inst = c.getConstructor().newInstance();
                    Object rc = c.getMethod("open", short[].class).invoke(inst, (Object) ids.clone());
                    if (!(rc instanceof Integer) || ((Integer) rc) != 0) return;
                    if (!active) {
                        invokeQuietly(inst, "close", new Class<?>[0]);
                        return;
                    }
                    c.getMethod("start").invoke(inst);
                    c.getMethod("addHandler", String.class, Handler.class).invoke(inst, tag, h);
                    if (!active) {
                        invokeQuietly(inst, "removeHandler", new Class<?>[]{String.class}, tag);
                        invokeQuietly(inst, "stop", new Class<?>[0]);
                        invokeQuietly(inst, "close", new Class<?>[0]);
                        return;
                    }
                    tw = inst;
                } catch (Throwable ignored) {}
            });
        }

        public void stop() {
            active = false;
            Object inst = tw;
            tw = null;
            if (inst != null) {
                invokeQuietly(inst, "removeHandler", new Class<?>[]{String.class}, tag);
                invokeQuietly(inst, "stop", new Class<?>[0]);
                invokeQuietly(inst, "close", new Class<?>[0]);
            }
            if (thread != null) {
                thread.quitSafely();
                thread = null;
            }
        }
    }

    static void invokeQuietly(Object target, String name, Class<?>[] types, Object... args) {
        try {
            Method m = target.getClass().getMethod(name, types);
            m.invoke(target, args);
        } catch (Throwable ignored) {}
    }

    static String describe(Object o) {
        if (o == null) return "null";
        if (o instanceof byte[]) {
            byte[] b = (byte[]) o;
            StringBuilder hex = new StringBuilder("bytes[");
            for (int i = 0; i < b.length && i < 32; i++) {
                if (i > 0) hex.append(' ');
                hex.append(String.format(Locale.US, "%02x", b[i] & 0xff));
            }
            if (b.length > 32) hex.append(" …");
            return hex.append(']').toString();
        }
        if (o instanceof int[]) return java.util.Arrays.toString((int[]) o);
        // Unpack android.tw.john.TWUtil$TWObject (used by Topway BT/service messages)
        if ("android.tw.john.TWUtil$TWObject".equals(o.getClass().getName())) {
            try {
                Field f3 = o.getClass().getField("obj3");
                Field f4 = o.getClass().getField("obj4");
                return "TWObject{obj3=" + describe(f3.get(o)) + ", obj4=" + describe(f4.get(o)) + "}";
            } catch (Throwable ignored) {}
        }
        String s = String.valueOf(o);
        return s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }
}
