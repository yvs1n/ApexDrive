package com.apexdrive.launcher.services;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;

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
    private volatile Object tw;
    private volatile Object mWrite1;
    private volatile Object mWrite2;
    private volatile Object mWrite4;
    private volatile Object mWrite5;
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
        String target = normalizeMac(priorityMac);
        if (!autoConnectEnabled || target.isEmpty()) return AutoConnectAction.NONE;

        String current = normalizeMac(currentConnectedMac);
        if (isConnected && !current.isEmpty() && target.equals(current)) {
            return AutoConnectAction.ALREADY_CONNECTED;
        }

        boolean targetKnown = pairedDevices == null || pairedDevices.isEmpty();
        if (!targetKnown) {
            for (Device d : pairedDevices) {
                if (d != null && target.equals(normalizeMac(d.mac))) {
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
                        pairedMap.put(mac, new Device(mac, s4));
                    }
                    logEvent("paired: " + s4 + " (" + mac + ")");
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
                    if (!s4.isEmpty()) connectedName = s4;
                    else if (!connectedMac.isEmpty()) {
                        synchronized (pairedMap) {
                            Device d = pairedMap.get(connectedMac);
                            if (d != null) connectedName = d.name;
                        }
                    }
                    logEvent("connected: " + connectedName + " (" + connectedMac + ") state=" + arg1);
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
                    logEvent("found: " + s4 + " (" + mac + ")");
                }
                notifyListeners();
                break;
            }
            case 0x001f: { // Local BT name
                if (!s3.isEmpty()) localName = s3;
                else if (obj instanceof String) localName = ((String) obj).trim();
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
        final String target = normalizeMac(mac);
        if (target.isEmpty()) return;
        ensureStarted();
        if (handler == null) return;
        handler.post(() -> {
            if (!openOk) return;
            logEvent("connect -> " + target);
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
            if (!openOk) return;
            logEvent("disconnect current");
            write2(0x06, 0);
        });
    }

    /** Disconnects current phone and then connects specifically to {@code mac} after 700 ms. */
    public void switchToDevice(String mac) {
        final String target = normalizeMac(mac);
        if (target.isEmpty()) return;
        ensureStarted();
        if (handler == null) return;
        handler.post(() -> {
            if (!openOk) return;
            logEvent("switch -> " + target);
            write2(0x06, 0);
            handler.postDelayed(() -> {
                if (!openOk) return;
                write5(0x26, 1, 0, target, null);
                write5(0x06, 1, 0, target, null);
            }, 700L);
        });
    }

    /** Removes / unpairs a specific device by MAC address (matches com.tw.bt/z). */
    public void removeDevice(String mac) {
        final String target = normalizeMac(mac);
        if (target.isEmpty()) return;
        ensureStarted();
        synchronized (pairedMap) {
            pairedMap.remove(target);
        }
        notifyListeners();
        if (handler == null) return;
        handler.post(() -> {
            if (!openOk) return;
            logEvent("remove -> " + target);
            write5(0x26, 2, 0, target, null);
            handler.postDelayed(this::refreshPairedDevices, 600L);
        });
    }

    public String getDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("TopwayBt(ch=8): ").append(status);
        if (!localName.isEmpty()) sb.append(" name=").append(localName);
        if (!localPin.isEmpty()) sb.append(" pin=").append(localPin);
        sb.append(" paired=").append(getPairedDevices().size())
                .append(" connected=").append(connected);
        if (connected) sb.append(" (").append(connectedName).append(")");
        sb.append('\n');
        synchronized (eventLog) {
            for (String e : eventLog) sb.append("  ").append(e).append('\n');
        }
        return sb.toString();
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
        Object cached = arity == 1 ? mWrite1 : arity == 2 ? mWrite2 : arity == 4 ? mWrite4 : mWrite5;
        if (cached != null) return cached == MISSING_METHOD ? null : (Method) cached;
        try {
            Method m;
            if (arity == 1) {
                m = inst.getClass().getMethod("write", int.class);
            } else if (arity == 2) {
                m = inst.getClass().getMethod("write", int.class, int.class);
            } else if (arity == 4) {
                m = inst.getClass().getMethod("write", int.class, int.class, int.class, Object.class);
            } else {
                m = inst.getClass().getMethod("write", int.class, int.class, int.class, Object.class, Object.class);
            }
            if (arity == 1) mWrite1 = m;
            else if (arity == 2) mWrite2 = m;
            else if (arity == 4) mWrite4 = m;
            else mWrite5 = m;
            return m;
        } catch (Throwable t) {
            if (arity == 1) mWrite1 = MISSING_METHOD;
            else if (arity == 2) mWrite2 = MISSING_METHOD;
            else if (arity == 4) mWrite4 = MISSING_METHOD;
            else mWrite5 = MISSING_METHOD;
            return null;
        }
    }

    private void write1(int what) {
        Object inst = tw;
        if (inst == null || !openOk) return;
        Method m = cachedWriteMethod(1);
        if (m == null) return;
        try {
            m.invoke(inst, what);
        } catch (Throwable ignored) {}
    }

    private void write2(int what, int arg1) {
        Object inst = tw;
        if (inst == null || !openOk) return;
        Method m = cachedWriteMethod(2);
        if (m == null) return;
        try {
            m.invoke(inst, what, arg1);
        } catch (Throwable ignored) {}
    }

    private void write5(int what, int arg1, int arg2, Object obj3, Object obj4) {
        Object inst = tw;
        if (inst == null || !openOk) return;
        Method m = cachedWriteMethod(5);
        if (m != null) {
            try {
                m.invoke(inst, what, arg1, arg2, obj3, obj4);
                return;
            } catch (Throwable ignored) {}
        }
        Method m4 = cachedWriteMethod(4);
        if (m4 != null) {
            try {
                m4.invoke(inst, what, arg1, arg2, obj3);
            } catch (Throwable ignored) {}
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
