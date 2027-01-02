package com.apexdrive.launcher.services;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Native Topway Bluetooth manager talking directly to the car's MCU Bluetooth module via
 * {@code new android.tw.john.TWUtil(8)} at 115200 baud (verified from {@code com.tw.bt.apk}).
 *
 * Commands verified from {@code com.tw.bt.ATBluetoothActivity}, {@code com.tw.bt.b}, {@code u},
 * {@code y}, {@code z}, and {@code q}:
 * - {@code write(0x03, 2)}: request paired devices list (replied on {@code 0x04})
 * - {@code write(0x08)}: query current BT connection state (replied on {@code 0x07}/{@code 0x09})
 * - {@code write(0x1e)} / {@code write(0x20)}: query car BT name ({@code 0x1f}) and PIN ({@code 0x21})
 * - {@code write(0x1c, 0xff)} / {@code write(0x1c, 0)}: start / stop nearby scan ({@code 0x1d})
 * - {@code write(0x26, 1, 0, mac, null)} & {@code write(0x06, 1, 0, mac, null)}: connect to specific MAC
 * - {@code write(0x06, 0)}: disconnect current device
 * - {@code write(0x26, 2, 0, mac, null)}: remove / unpair specific MAC
 */
public final class TopwayBtManager {

    private static final String TAG = "ApexTwBt";
    public static final int BT_CHANNEL = 8;
    public static final int BT_BAUD = 115200;
    private static final String HANDLER_TAG = "apexdrive-bt";
    private static final short[] BT_OPEN_IDS = {
            (short) 0x0201, (short) 0x0301, (short) 0x9e08, (short) 0x9e1d
    };

    public static final class Device {
        public final String mac;
        public final String name;

        public Device(String mac, String name) {
            this.mac = normalizeMac(mac);
            this.name = (name != null && !name.trim().isEmpty()) ? name.trim() : this.mac;
        }
    }

    public enum AutoConnectAction {
        NONE, ALREADY_CONNECTED, CONNECT_PRIORITY, SWITCH_TO_PRIORITY
    }

    public interface Listener {
        void onBtSnapshotChanged();
    }

    private static TopwayBtManager instance;

    private volatile Handler mainHandler;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Device> pairedMap = new LinkedHashMap<>();
    private final Map<String, Device> discoveredMap = new LinkedHashMap<>();
    private final ArrayDeque<String> eventLog = new ArrayDeque<>();

    private HandlerThread thread;
    private Handler handler;
    private Runnable pendingSwitchRunnable;
    private volatile Object tw;
    private final Object[] cachedWrites = new Object[6];
    private static final Object MISSING_METHOD = new Object();
    private volatile boolean started;
    private volatile boolean openOk;
    private volatile String status = "not started";

    private volatile boolean scanning;
    private volatile boolean connected;
    private volatile String connectedMac = "";
    private volatile String connectedName = "";
    private volatile String localName = "";
    private volatile String localPin = "";

    private TopwayBtManager() {}

    public static synchronized TopwayBtManager getInstance() {
        if (instance == null) {
            instance = new TopwayBtManager();
        }
        return instance;
    }

    public static boolean isAvailable() {
        return TwCarData.isAvailable();
    }

    public static String normalizeMac(String mac) {
        return mac == null ? "" : mac.trim().toUpperCase(Locale.US);
    }

    /** Uppercase MAC with ':'/'-'/space removed so Topway and Android addresses match. */
    public static String canonicalMac(String mac) {
        if (mac == null) return "";
        String s = mac.trim().toUpperCase(Locale.US);
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != ':' && ch != '-' && ch != ' ') sb.append(ch);
        }
        return sb.toString();
    }

    /** True when two MAC strings represent the same address regardless of ':'/'-' formatting. */
    public static boolean sameMac(String a, String b) {
        String ca = canonicalMac(a);
        return !ca.isEmpty() && ca.equals(canonicalMac(b));
    }

    /** Masks all but the last two bytes (4 hex chars) of either colon or colonless MACs. */
    public static String maskMac(String mac) {
        String c = canonicalMac(mac);
        if (c.length() < 4) return "??";
        String tail = c.substring(c.length() - 4);
        return "xx:xx:xx:xx:" + tail.substring(0, 2) + ":" + tail.substring(2);
    }

    /** Guards against the head unit's own BT name (e.g. "SantafemR") leaking as a phone name. */
    public static String sanitizeConnectedName(String candidate, String localBtName, String pairedFallback) {
        String c = candidate == null ? "" : candidate.trim();
        String self = localBtName == null ? "" : localBtName.trim();
        if (!c.isEmpty() && !self.isEmpty() && c.equalsIgnoreCase(self)) {
            c = "";
        }
        if (!c.isEmpty()) return c;
        String fb = pairedFallback == null ? "" : pairedFallback.trim();
        if (!fb.isEmpty() && (self.isEmpty() || !fb.equalsIgnoreCase(self))) {
            return fb;
        }
        return "Connected phone";
    }

    /**
     * Pure-Java priority auto-connect decision so phones do not fight over the head unit.
     */
    public static AutoConnectAction decideAutoConnect(
            String priorityMac,
            boolean autoConnectEnabled,
            boolean exclusiveMode,
            boolean isConnected,
            String currentConnectedMac,
            List<Device> pairedDevices) {
        String target = canonicalMac(priorityMac);
        if (!autoConnectEnabled || target.isEmpty()) return AutoConnectAction.NONE;

        String current = canonicalMac(currentConnectedMac);
        if (isConnected && !current.isEmpty() && target.equals(current)) {
            return AutoConnectAction.ALREADY_CONNECTED;
        }

        boolean targetKnown = pairedDevices == null || pairedDevices.isEmpty();
        if (!targetKnown) {
            for (Device d : pairedDevices) {
                if (d != null && target.equals(canonicalMac(d.mac))) {
                    targetKnown = true;
                    break;
                }
            }
        }
        if (!targetKnown) return AutoConnectAction.NONE;

        if (isConnected) {
            return exclusiveMode ? AutoConnectAction.SWITCH_TO_PRIORITY : AutoConnectAction.NONE;
        }
        return AutoConnectAction.CONNECT_PRIORITY;
    }

    public boolean isOpen() {
        return openOk;
    }

    public String getStatus() {
        return status;
    }

    public boolean isConnected() {
        return connected;
    }

    public String getConnectedMac() {
        return connectedMac;
    }

    public String getConnectedName() {
        return connectedName;
    }

    public String getLocalName() {
        return localName;
    }

    public String getLocalPin() {
        return localPin;
    }

    public boolean isScanning() {
        return scanning;
    }

    public List<Device> getPairedDevices() {
        synchronized (pairedMap) {
            return new ArrayList<>(pairedMap.values());
        }
    }

    public List<Device> getDiscoveredDevices() {
        synchronized (discoveredMap) {
            return new ArrayList<>(discoveredMap.values());
        }
    }

    public void addListener(Listener l) {
        if (l == null) return;
        ensureStarted();
        listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        if (l == null) return;
        listeners.remove(l);
    }

    public synchronized void ensureStarted() {
        if (started) return;
        if (!isAvailable()) {
            status = "TWUtil unavailable";
            return;
        }
        started = true;
        thread = new HandlerThread("ApexTwBt");
        thread.start();
        handler = new Handler(thread.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                handleTwBtMessage(msg.what & 0xFFFF, msg.arg1, msg.arg2, msg.obj);
            }
        };
        handler.post(() -> {
            try {
                Class<?> c = Class.forName(TwCarData.TW_CLASS);
                Object inst = c.getConstructor(int.class).newInstance(BT_CHANNEL);
                Object rc = c.getMethod("open", short[].class, int.class)
                        .invoke(inst, BT_OPEN_IDS.clone(), BT_BAUD);
                if (!(rc instanceof Integer) || ((Integer) rc) != 0) {
                    openOk = false;
                    status = "open(8,115200) returned " + rc;
                    Log.w(TAG, status);
                    logEvent(status);
                    notifyListeners();
                    return;
                }
                c.getMethod("start").invoke(inst);
                c.getMethod("addHandler", String.class, Handler.class).invoke(inst, HANDLER_TAG, handler);
                tw = inst;
                openOk = true;
                status = "open=0 (ch=8 baud=115200)";
                logEvent(status);
                refreshPairedDevices();
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                openOk = false;
                status = "failed: " + cause.getClass().getSimpleName() + ": " + cause.getMessage();
                Log.w(TAG, status, cause);
                logEvent(status);
                notifyListeners();
            }
        });
    }

    private void handleTwBtMessage(int id, int arg1, int arg2, Object obj) {
        String[] pair = unpackTwObjectStrings(obj);
        String s3 = pair[0];
        String s4 = pair[1];

        switch (id) {
            case 0x0004: { // Paired device item (or list clear)
                if (arg1 == 0 && s3.isEmpty() && s4.isEmpty()) {
                    synchronized (pairedMap) { pairedMap.clear(); }
                } else if (!s3.isEmpty()) {
                    String mac = normalizeMac(s3);
                    synchronized (pairedMap) {
                        removeByCanonicalLocked(mac);
                        pairedMap.put(mac, new Device(mac, s4));
                    }
                    logEvent("paired: " + maskMac(mac));
                }
                notifyListeners();
                break;
            }
            case 0x0007:
            case 0x0009: { // Connection state update
                boolean nowConn = arg1 >= 2;
                connected = nowConn;
                if (nowConn) {
                    if (!s3.isEmpty()) connectedMac = normalizeMac(s3);
                    String fallback = findPairedNameLocked(connectedMac);
                    connectedName = sanitizeConnectedName(s4, localName, fallback);
                    logEvent("connected: " + maskMac(connectedMac) + " state=" + arg1);
                } else {
                    connectedMac = "";
                    connectedName = "";
                    logEvent("disconnected state=" + arg1);
                }
                notifyListeners();
                break;
            }
            case 0x001d: { // Discovery / scan result
                if (s3.isEmpty() && s4.isEmpty()) {
                    scanning = false;
                    logEvent("scan finished");
                } else if (!s3.isEmpty()) {
                    String mac = normalizeMac(s3);
                    synchronized (discoveredMap) {
                        discoveredMap.put(mac, new Device(mac, s4));
                    }
                    logEvent("found: " + maskMac(mac));
                }
                notifyListeners();
                break;
            }
            case 0x001f: { // Local BT name
                if (!s3.isEmpty()) localName = s3;
                else if (obj instanceof String) localName = ((String) obj).trim();
                if (connected && !localName.isEmpty() && connectedName.equalsIgnoreCase(localName)) {
                    connectedName = sanitizeConnectedName(connectedName, localName, findPairedNameLocked(connectedMac));
                }
                notifyListeners();
                break;
            }
            case 0x0021: { // Local BT PIN
                if (!s3.isEmpty()) localPin = s3;
                else if (obj instanceof String) localPin = ((String) obj).trim();
                notifyListeners();
                break;
            }
            default:
                break;
        }
    }

    /** Queries paired devices, current connection status, local BT name, and PIN from MCU. */
    public void refreshPairedDevices() {
        ensureStarted();
        if (handler == null) return;
        handler.post(() -> {
            if (!openOk) return;
            write1(0x08);
            write2(0x03, 2);
            write1(0x1e);
            write1(0x20);
        });
    }

    /** Starts scanning for nearby Bluetooth devices (results delivered on 0x1d). */
    public void startScan() {
        ensureStarted();
        synchronized (discoveredMap) { discoveredMap.clear(); }
        scanning = true;
        notifyListeners();
        if (handler == null) return;
        handler.post(() -> {
            if (!openOk) {
                scanning = false;
                notifyListeners();
                return;
            }
            logEvent("start scan");
            write2(0x1c, 0xff);
        });
    }

    /** Stops an active nearby Bluetooth scan. */
    public void stopScan() {
        scanning = false;
        notifyListeners();
        if (handler == null) return;
        handler.post(() -> {
            if (!openOk) return;
            write2(0x1c, 0);
        });
    }

    /** Connects specifically to the given MAC address (matches com.tw.bt/y & com.tw.bt/u). */
    public void connectDevice(String mac) {
        final String target = resolveWireMac(mac);
        if (target.isEmpty()) return;
        ensureStarted();
        if (handler == null) return;
        handler.post(() -> {
            cancelPendingSwitchLocked();
            if (!openOk) return;
            logEvent("connect -> " + maskMac(target));
            write2(0x1c, 0); // stop scan before connecting
            scanning = false;
            write5(0x26, 1, 0, target, null);
            write5(0x06, 1, 0, target, null);
        });
    }

    /** Disconnects the currently connected phone (matches com.tw.bt/a/a). */
    public void disconnect() {
        ensureStarted();
        if (handler == null) return;
        handler.post(() -> {
            cancelPendingSwitchLocked();
            if (!openOk) return;
            logEvent("disconnect current");
            write2(0x06, 0);
        });
    }

    /** Disconnects current phone and then connects specifically to {@code mac} after 700 ms. */
    public void switchToDevice(String mac) {
        final String target = resolveWireMac(mac);
        if (target.isEmpty()) return;
        ensureStarted();
        if (handler == null) return;
        handler.post(() -> {
            cancelPendingSwitchLocked();
            if (!openOk) return;
            logEvent("switch -> " + maskMac(target));
            write2(0x06, 0);
            Runnable delayed = () -> {
                pendingSwitchRunnable = null;
                if (!openOk) return;
                write5(0x26, 1, 0, target, null);
                write5(0x06, 1, 0, target, null);
            };
            pendingSwitchRunnable = delayed;
            handler.postDelayed(delayed, 700L);
        });
    }

    /** Removes / unpairs a specific device by MAC address (matches com.tw.bt/z). */
    public void removeDevice(String mac) {
        final String wireTarget = resolveWireMac(mac);
        if (wireTarget.isEmpty()) return;
        ensureStarted();
        synchronized (pairedMap) {
            removeByCanonicalLocked(wireTarget);
        }
        notifyListeners();
        if (handler == null) return;
        handler.post(() -> {
            cancelPendingSwitchLocked();
            if (!openOk) return;
            logEvent("remove -> " + maskMac(wireTarget));
            write5(0x26, 2, 0, wireTarget, null);
            handler.postDelayed(this::refreshPairedDevices, 600L);
        });
    }

    public void cancelPendingSwitch() {
        if (handler != null) handler.post(this::cancelPendingSwitchLocked);
    }

    private void cancelPendingSwitchLocked() {
        if (pendingSwitchRunnable != null && handler != null) {
            handler.removeCallbacks(pendingSwitchRunnable);
            pendingSwitchRunnable = null;
        }
    }

    private String resolveWireMac(String mac) {
        String norm = normalizeMac(mac);
        String key = canonicalMac(norm);
        if (key.isEmpty()) return "";
        synchronized (pairedMap) {
            for (Device d : pairedMap.values()) {
                if (d != null && key.equals(canonicalMac(d.mac))) {
                    return d.mac;
                }
            }
        }
        return norm;
    }

    private void removeByCanonicalLocked(String mac) {
        String key = canonicalMac(mac);
        if (key.isEmpty()) return;
        java.util.Iterator<Map.Entry<String, Device>> it = pairedMap.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Device> e = it.next();
            if (key.equals(canonicalMac(e.getKey()))) {
                it.remove();
            }
        }
    }

    public String getDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("TopwayBt(ch=8): ").append(status);
        if (!localName.isEmpty()) sb.append(" name=set");
        if (!localPin.isEmpty()) sb.append(" pin=set");
        sb.append(" paired=").append(getPairedDevices().size())
                .append(" connected=").append(connected);
        if (connected && !connectedMac.isEmpty()) sb.append(" (").append(maskMac(connectedMac)).append(')');
        sb.append('\n');
        synchronized (eventLog) {
            for (String e : eventLog) sb.append("  ").append(e).append('\n');
        }
        return sb.toString();
    }

    private String findPairedNameLocked(String mac) {
        String key = canonicalMac(mac);
        if (key.isEmpty()) return "";
        synchronized (pairedMap) {
            for (Device d : pairedMap.values()) {
                if (d != null && key.equals(canonicalMac(d.mac))) {
                    return d.name;
                }
            }
        }
        return "";
    }

    private void logEvent(String line) {
        synchronized (eventLog) {
            if (eventLog.size() >= 12) eventLog.removeFirst();
            eventLog.addLast(line);
        }
    }

    private void notifyListeners() {
        Handler mh = mainHandler;
        if (mh == null) {
            mh = new Handler(Looper.getMainLooper());
            mainHandler = mh;
        }
        mh.post(() -> {
            for (Listener l : listeners) {
                try {
                    l.onBtSnapshotChanged();
                } catch (Throwable ignored) {}
            }
        });
    }

    private Method cachedWriteMethod(int arity) {
        Object inst = tw;
        if (inst == null) return null;
        synchronized (cachedWrites) {
            Object cached = cachedWrites[arity];
            if (cached != null) return cached == MISSING_METHOD ? null : (Method) cached;
            try {
                Class<?>[] params = new Class<?>[arity];
                for (int i = 0; i < arity; i++) params[i] = (i >= 3) ? Object.class : int.class;
                Method m = inst.getClass().getMethod("write", params);
                cachedWrites[arity] = m;
                return m;
            } catch (Throwable t) {
                cachedWrites[arity] = MISSING_METHOD;
                return null;
            }
        }
    }

    private void write1(int what) {
        Object inst = tw;
        if (inst == null || !openOk) return;
        Method m = cachedWriteMethod(1);
        if (m == null) return;
        try {
            m.invoke(inst, what);
        } catch (Throwable t) {
            Log.w(TAG, "write1 failed for 0x" + Integer.toHexString(what), t);
        }
    }

    private void write2(int what, int arg1) {
        Object inst = tw;
        if (inst == null || !openOk) return;
        Method m = cachedWriteMethod(2);
        if (m == null) return;
        try {
            m.invoke(inst, what, arg1);
        } catch (Throwable t) {
            Log.w(TAG, "write2 failed for 0x" + Integer.toHexString(what), t);
        }
    }

    private void write5(int what, int arg1, int arg2, Object obj3, Object obj4) {
        Object inst = tw;
        if (inst == null || !openOk) return;
        Method m = cachedWriteMethod(5);
        if (m != null) {
            try {
                m.invoke(inst, what, arg1, arg2, obj3, obj4);
                return;
            } catch (Throwable t) {
                Log.w(TAG, "write5 failed for 0x" + Integer.toHexString(what), t);
            }
        }
        Method m4 = cachedWriteMethod(4);
        if (m4 != null) {
            try {
                m4.invoke(inst, what, arg1, arg2, obj3);
            } catch (Throwable t) {
                Log.w(TAG, "write4 failed for 0x" + Integer.toHexString(what), t);
            }
        }
    }

    private static String[] unpackTwObjectStrings(Object obj) {
        String s3 = "";
        String s4 = "";
        if (obj == null) return new String[]{s3, s4};
        if ("android.tw.john.TWUtil$TWObject".equals(obj.getClass().getName())) {
            try {
                Field f3 = obj.getClass().getField("obj3");
                Field f4 = obj.getClass().getField("obj4");
                Object o3 = f3.get(obj);
                Object o4 = f4.get(obj);
                if (o3 != null) s3 = String.valueOf(o3).trim();
                if (o4 != null) s4 = String.valueOf(o4).trim();
            } catch (Throwable ignored) {}
        } else if (obj instanceof String) {
            s3 = ((String) obj).trim();
        }
        return new String[]{s3, s4};
    }
}
