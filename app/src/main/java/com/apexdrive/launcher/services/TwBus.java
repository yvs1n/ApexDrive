package com.apexdrive.launcher.services;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Single process-wide {@code android.tw.john.TWUtil} hub.
 *
 * Every Topway vendor app (com.tw.service, com.tw.carinfoservice, com.tw.radio, com.tw.bt,
 * com.tw.keypad) keeps exactly ONE static TWUtil instance per process and fans messages out
 * to listeners. Opening multiple TWUtil objects inside the same process can drop IDs or
 * tear down the active listener when a short-lived capture closes.
 */
public final class TwBus {

    public interface Listener {
        void onTwMessage(int id, int arg1, int arg2, Object obj);
    }

    private static final String HANDLER_TAG = "apexdrive-bus";
    private static final int MAX_SESSION_VALUES_PER_ID = 8;
    private static final TwBus INSTANCE = new TwBus();

    private static final class Seen {
        int count;
        final Set<String> values = new LinkedHashSet<>();
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<Integer, Seen> sessionSeen = new TreeMap<>();

    private HandlerThread thread;
    private Handler handler;
    private volatile Object tw;
    private final Object[] cachedWrites = new Object[5];
    private static final Object MISSING_METHOD = new Object();
    private volatile boolean started;
    private volatile boolean openOk;
    private volatile String status = "not started";
    private final CountDownLatch openLatch = new CountDownLatch(1);

    private TwBus() {}

    public static TwBus getInstance() {
        return INSTANCE;
    }

    public boolean isOpen() {
        return openOk;
    }

    public String getStatus() {
        return status;
    }

    /** Starts the single shared TWUtil handle if available and not yet started. */
    public synchronized void ensureStarted() {
        if (started) return;
        if (!TwCarData.isAvailable()) {
            status = "TWUtil class not available";
            openLatch.countDown();
            return;
        }
        started = true;
        thread = new HandlerThread("ApexTwBus");
        thread.start();
        handler = new Handler(thread.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                int id = msg.what & 0xFFFF;
                recordSession(id, msg.arg1, msg.arg2, msg.obj);
                for (Listener l : listeners) {
                    try {
                        l.onTwMessage(id, msg.arg1, msg.arg2, msg.obj);
                    } catch (Throwable ignored) {}
                }
            }
        };
        handler.post(() -> {
            try {
                Class<?> c = Class.forName(TwCarData.TW_CLASS);
                Object inst = c.getConstructor().newInstance();
                Object rc = c.getMethod("open", short[].class).invoke(inst, (Object) TwCarData.CAPTURE_IDS.clone());
                if (!(rc instanceof Integer) || ((Integer) rc) != 0) {
                    openOk = false;
                    status = "open returned " + rc;
                    return;
                }
                // Exact vendor order verified from com.tw.carinfoservice: open -> start -> addHandler
                c.getMethod("start").invoke(inst);
                c.getMethod("addHandler", String.class, Handler.class).invoke(inst, HANDLER_TAG, handler);
                tw = inst;
                openOk = true;
                status = "open=0 (shared ids=" + TwCarData.CAPTURE_IDS.length + ")";
                // Safe read-only startup queries matching com.tw.carinfoservice & com.tw.radio:
                // verifies round-trip MCU/CAN communication and syncs CAN profile, state, and radio freq.
                write(0x010a, 0xff, 0);
                write(0x0508, 0xff); // Matches com.android.systemui StatusBar outside-temp query
                write(0x050c, 0xff);
                write(0x0204, 0xff);
                write(0x0401, 0xff);
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                openOk = false;
                status = "failed: " + cause.getClass().getSimpleName() + ": " + cause.getMessage();
            } finally {
                openLatch.countDown();
            }
        });
    }

    /** Waits briefly for the async startup open() to finish before a user-triggered write. */
    public boolean awaitOpen(long timeoutMs) {
        if (openOk) return true;
        ensureStarted();
        try {
            openLatch.await(Math.max(0L, timeoutMs), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return openOk;
    }

    public void addListener(Listener listener) {
        if (listener == null) return;
        ensureStarted();
        listeners.addIfAbsent(listener);
    }

    public void removeListener(Listener listener) {
        if (listener == null) return;
        listeners.remove(listener);
    }

    private void recordSession(int id, int arg1, int arg2, Object obj) {
        String payload = arg1 + "," + arg2 + (obj != null ? "," + TwCarData.describe(obj) : "");
        synchronized (sessionSeen) {
            Seen s = sessionSeen.get(id);
            if (s == null) {
                s = new Seen();
                sessionSeen.put(id, s);
            }
            s.count++;
            if (s.values.size() < MAX_SESSION_VALUES_PER_ID) {
                s.values.add(payload);
            }
        }
    }

    /** Summary of every TWUtil ID observed since ApexDrive started. */
    public String getSessionSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("status=").append(status).append('\n');
        synchronized (sessionSeen) {
            sb.append(sessionSeen.size()).append(" message ids seen since app start\n");
            for (Map.Entry<Integer, Seen> e : sessionSeen.entrySet()) {
                String tag = TwCarData.labelForId(e.getKey());
                sb.append(String.format(Locale.US, "0x%04x%s x%d %s\n",
                        e.getKey(), tag.isEmpty() ? "" : " [" + tag + "]",
                        e.getValue().count, e.getValue().values));
            }
        }
        return sb.toString();
    }

    private Method cachedWriteMethod(int arity) {
        Object inst = tw;
        if (inst == null) return null;
        synchronized (cachedWrites) {
            Object cached = cachedWrites[arity];
            if (cached != null) return cached == MISSING_METHOD ? null : (Method) cached;
            try {
                Class<?>[] params = new Class<?>[arity];
                for (int i = 0; i < arity; i++) params[i] = (i == 3) ? Object.class : int.class;
                Method m = inst.getClass().getMethod("write", params);
                cachedWrites[arity] = m;
                return m;
            } catch (Throwable t) {
                cachedWrites[arity] = MISSING_METHOD;
                return null;
            }
        }
    }

    /** Sends a TWUtil write(int, int) on the shared handle when open. */
    public int write(int what, int arg1) {
        Object inst = tw;
        if (inst == null || !openOk) return -1;
        Method m = cachedWriteMethod(2);
        if (m == null) return -1;
        try {
            Object r = m.invoke(inst, what, arg1);
            return (r instanceof Integer) ? (Integer) r : 0;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Sends a TWUtil write(int, int, int) on the shared handle when open. */
    public int write(int what, int arg1, int arg2) {
        Object inst = tw;
        if (inst == null || !openOk) return -1;
        Method m = cachedWriteMethod(3);
        if (m == null) return -1;
        try {
            Object r = m.invoke(inst, what, arg1, arg2);
            return (r instanceof Integer) ? (Integer) r : 0;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Sends a TWUtil write(int, int, int, Object) on the shared handle when open. */
    public int write(int what, int arg1, int arg2, Object obj) {
        Object inst = tw;
        if (inst == null || !openOk) return -1;
        Method m = cachedWriteMethod(4);
        if (m == null) return -1;
        try {
            Object r = m.invoke(inst, what, arg1, arg2, obj);
            return (r instanceof Integer) ? (Integer) r : 0;
        } catch (Throwable t) {
            return -1;
        }
    }
}
