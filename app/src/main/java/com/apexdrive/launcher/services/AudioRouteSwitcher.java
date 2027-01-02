package com.apexdrive.launcher.services;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

import java.util.concurrent.ExecutorService;

/**
 * Switches phone audio cleanly between Bluetooth Audio ({@code com.tw.bt} / A2DP) and
 * CarPlay Audio (ZLink / TLINK5).
 *
 * Switching to Bluetooth sends ZLink disconnect/stop commands, tears down ZLink's background
 * projection process, reconnects Topway MCU Bluetooth if needed, opens BT Music, and checks
 * {@link CarPlayLink#isActive()} afterwards so the driver gets an honest status if TLINK5's
 * native wireless daemon stayed linked. Switching back to CarPlay pauses BT music, ensures the
 * BT handshake is up, wakes ZLink, and opens the configured CarPlay app.
 */
public final class AudioRouteSwitcher {

    public enum Route {
        BLUETOOTH, CARPLAY
    }

    public interface Callback {
        void onSwitchStatus(Route target, String title, String detail, boolean warning);
        void onCarPlayStillLinked();
    }

    private static final String ACTION_ZLINK_CMD = "com.zjinnova.zlink";
    private static final String ACTION_ZLINK_DISCONNECT = "com.zjinnova.zlink.action.DISCONNECT";
    private static final String ACTION_ZLINK_START_SERVICE = "zjinnova.intent.action.START_ZLINK_SERVICE";
    private static final String DEFAULT_ZLINK_PKG = "com.zjinnova.zlink";

    private static final long DELAY_BT_CONNECT_MS = 650L;
    private static final long DELAY_BT_PLAY_MS = 1400L;
    private static final long DELAY_VERIFY_DISCONNECT_MS = 2600L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int generation = 0;

    /**
     * Pure route highlight rule: an active CarPlay link always shows CarPlay; active Topway BT
     * playback shows Bluetooth; otherwise keep the driver's chosen route.
     */
    public static Route resolveActiveRoute(Route preferred, boolean carPlayLinked, boolean btMusicActive) {
        if (carPlayLinked) return Route.CARPLAY;
        if (btMusicActive) return Route.BLUETOOTH;
        return preferred != null ? preferred : Route.BLUETOOTH;
    }

    /** Suppresses auto-opening CarPlay while the driver explicitly chose Bluetooth Audio. */
    public static boolean shouldSuppressAutoOpenCarPlay(Route preferred) {
        return preferred == Route.BLUETOOTH;
    }

    public void cancel() {
        generation++;
        mainHandler.removeCallbacksAndMessages(null);
    }

    /**
     * Disconnects CarPlay projection (best-effort without root), reconnects Topway Bluetooth
     * audio, starts BT playback, and verifies whether CarPlay actually dropped.
     */
    public void switchToBluetooth(
            Context context,
            ExecutorService bgExecutor,
            String carPlayPkg,
            String driverMac,
            BluetoothWatcher btWatcher,
            Callback callback) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        final int gen = ++generation;
        mainHandler.removeCallbacksAndMessages(null);

        final String pkg = (carPlayPkg != null && !carPlayPkg.trim().isEmpty())
                ? carPlayPkg.trim() : DEFAULT_ZLINK_PKG;

        // Step 1: Request ZLink/TLINK5 exit + audio stop, pause playback, drop background process.
        MediaSyncService.pauseAllMedia(appCtx);
        requestCarPlayDisconnect(appCtx, pkg);
        pulseAudioFocus(appCtx);

        if (callback != null) {
            callback.onSwitchStatus(Route.BLUETOOTH, "Switching to Bluetooth audio",
                    "Disconnecting CarPlay and starting phone Bluetooth", false);
        }

        // Step 2: Reconnect Topway MCU Bluetooth (if not already connected) and open BT Music.
        mainHandler.postDelayed(() -> {
            if (gen != generation) return;
            if (TopwayBtManager.isAvailable()) {
                TopwayBtManager btMgr = TopwayBtManager.getInstance();
                btMgr.ensureStarted();
                if (!btMgr.isConnected()) {
                    if (driverMac != null && !driverMac.trim().isEmpty()) {
                        btMgr.connectDevice(driverMac);
                    } else if (btWatcher != null) {
                        btWatcher.requestTopwayReconnect();
                    }
                }
                MediaSyncService.openTopwayBtMusic(appCtx);
            }
        }, DELAY_BT_CONNECT_MS);

        // Step 3: Start Bluetooth audio playback once the A2DP/MCU mux settles.
        mainHandler.postDelayed(() -> {
            if (gen != generation) return;
            if (TwCarData.isAvailable()) {
                MediaSyncService.openTopwayBtMusic(appCtx);
                MediaSyncService.playTopwayBtMusic(appCtx);
            } else {
                MediaSyncService.sendMediaKey(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY);
            }
        }, DELAY_BT_PLAY_MS);

        // Step 4: Verify off the main thread whether CarPlay actually disconnected.
        mainHandler.postDelayed(() -> {
            if (gen != generation || callback == null) return;
            Runnable verify = () -> {
                final boolean stillLinked = CarPlayLink.isActive();
                mainHandler.post(() -> {
                    if (gen != generation) return;
                    if (stillLinked) {
                        callback.onCarPlayStillLinked();
                    } else {
                        callback.onSwitchStatus(Route.BLUETOOTH, "Bluetooth audio active",
                                "Playing phone audio over Bluetooth", false);
                    }
                });
            };
            if (bgExecutor != null && !bgExecutor.isShutdown()) {
                bgExecutor.execute(verify);
            } else {
                verify.run();
            }
        }, DELAY_VERIFY_DISCONNECT_MS);
    }

    /**
     * Pauses Bluetooth music, ensures the BT handshake is ready for Wireless CarPlay, wakes
     * ZLink/TLINK5, and launches the configured CarPlay app to reconnect CarPlay audio.
     */
    public void switchToCarPlay(
            Context context,
            String carPlayPkg,
            String driverMac,
            BluetoothWatcher btWatcher,
            Runnable launchCarPlayAction,
            Callback callback) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        final int gen = ++generation;
        mainHandler.removeCallbacksAndMessages(null);

        final String pkg = (carPlayPkg != null && !carPlayPkg.trim().isEmpty())
                ? carPlayPkg.trim() : DEFAULT_ZLINK_PKG;

        // Step 1: Pause BT music cleanly so CarPlay takes audio cleanly.
        if (TwCarData.isAvailable()) {
            MediaSyncService.pauseTopwayBtMusic(appCtx);
        }
        MediaSyncService.pauseAllMedia(appCtx);

        // Step 2: Wireless CarPlay (TLINK5) initiates over Bluetooth if not yet linked.
        if (TopwayBtManager.isAvailable()) {
            TopwayBtManager btMgr = TopwayBtManager.getInstance();
            btMgr.ensureStarted();
            if (!btMgr.isConnected()) {
                if (driverMac != null && !driverMac.trim().isEmpty()) {
                    btMgr.connectDevice(driverMac);
                } else if (btWatcher != null) {
                    btWatcher.requestTopwayReconnect();
                }
            }
        }

        // Step 3: Wake ZLink service and open CarPlay.
        sendZlinkCommand(appCtx, pkg, "ACTION_ENTER");
        try {
            Intent wake = new Intent(ACTION_ZLINK_START_SERVICE);
            wake.setPackage(pkg);
            appCtx.sendBroadcast(wake);
        } catch (Exception ignored) {}

        if (callback != null) {
            callback.onSwitchStatus(Route.CARPLAY, "Switching to CarPlay audio",
                    "Reconnecting CarPlay", false);
        }

        mainHandler.postDelayed(() -> {
            if (gen != generation) return;
            if (launchCarPlayAction != null) {
                launchCarPlayAction.run();
            }
        }, 300L);
    }

    private static void requestCarPlayDisconnect(Context ctx, String pkg) {
        sendZlinkCommand(ctx, pkg, "MAIN_AUDIO_STOP");
        sendZlinkCommand(ctx, pkg, "ACTION_EXIT");
        try {
            Intent disc = new Intent(ACTION_ZLINK_DISCONNECT);
            disc.setPackage(pkg);
            ctx.sendBroadcast(disc);
        } catch (Exception ignored) {}
        try {
            ctx.sendBroadcast(new Intent(ACTION_ZLINK_DISCONNECT));
        } catch (Exception ignored) {}

        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                am.killBackgroundProcesses(pkg);
                if (!DEFAULT_ZLINK_PKG.equals(pkg)) {
                    am.killBackgroundProcesses(DEFAULT_ZLINK_PKG);
                }
            }
        } catch (Exception ignored) {}
    }

    private static void sendZlinkCommand(Context ctx, String pkg, String command) {
        try {
            Intent targeted = new Intent(ACTION_ZLINK_CMD);
            targeted.setPackage(pkg);
            targeted.putExtra("command", command);
            ctx.sendBroadcast(targeted);
        } catch (Exception ignored) {}
        try {
            Intent global = new Intent(ACTION_ZLINK_CMD);
            global.putExtra("command", command);
            ctx.sendBroadcast(global);
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("deprecation")
    private static void pulseAudioFocus(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            AudioManager.OnAudioFocusChangeListener dummy = c -> {};
            am.requestAudioFocus(dummy, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            am.abandonAudioFocus(dummy);
        } catch (Exception ignored) {}
    }
}
