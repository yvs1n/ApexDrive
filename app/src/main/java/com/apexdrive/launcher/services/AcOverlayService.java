package com.apexdrive.launcher.services;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.apexdrive.launcher.R;
import com.apexdrive.launcher.utils.Look;
import com.apexdrive.launcher.utils.PreferenceHelper;
import com.apexdrive.launcher.utils.ThemeMode;

import java.util.Calendar;

/**
 * Persistent foreground service that displays ApexDrive's sleek AC Climate HUD over ALL apps
 * (including CarPlay / TLINK5, Maps, Spotify, and Android Settings) whenever a live CANbus
 * {@code 0x0509} climate packet arrives on {@link TwBus}.
 *
 * Uses {@code TYPE_APPLICATION_OVERLAY} on Android 8.0+ (API 26+) and {@code TYPE_PHONE} on
 * older APIs, with a silent {@code IMPORTANCE_MIN} foreground notification so Android Oreo+
 * never kills the listener during long CarPlay drives.
 */
public final class AcOverlayService extends Service {

    public static final int[] FAN_BAR_IDS = {
            R.id.acFanBar1, R.id.acFanBar2, R.id.acFanBar3, R.id.acFanBar4,
            R.id.acFanBar5, R.id.acFanBar6, R.id.acFanBar7, R.id.acFanBar8
    };
    private static final String TAG = "ApexAcHud";
    private static final String CHANNEL_ID = "apexdrive_ac_hud";
    private static final int NOTIFICATION_ID = 5609;
    private static final long AUTO_HIDE_MS = 3200L;

    private static final String ACTION_TEST_PREVIEW = "com.apexdrive.launcher.ACTION_TEST_AC_PREVIEW";
    private static volatile boolean sRunning = false;
    private static volatile boolean sAttachFailed = false;
    private static volatile int sFramesSeen = 0;
    private static volatile String sLastError = "";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private PreferenceHelper prefHelper;
    private TwBus.Listener busListener;
    private SantaFeAcDecoder.AcState lastState;
    private View hudView;
    private TextView tvDriver, tvPass, tvModes, tvAirflow;
    private View driverZone, passZone, fanRow;
    private final GradientDrawable[] fanBarDrawables = new GradientDrawable[8];
    private GradientDrawable sheetDrawable;
    private Look lastStyledLook;
    private boolean attached = false;
    private int hudGeneration = 0;

    private final Runnable hideRunnable = this::hideHud;

    public static boolean canDrawOverlays(Context context) {
        if (context == null) return false;
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context);
    }

    public static boolean isActiveOverAllApps(Context context) {
        return sRunning && !sAttachFailed && canDrawOverlays(context);
    }

    public static String getLastError() {
        return sLastError;
    }

    public static String getDiagnostics(Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("AcOverlayService: running=").append(sRunning)
                .append(" canDrawOverlays=").append(canDrawOverlays(context))
                .append(" twAvailable=").append(TwCarData.isAvailable())
                .append(" attachFailed=").append(sAttachFailed)
                .append(" frames0x0509=").append(sFramesSeen);
        if (context != null) {
            sb.append(" enabled=").append(new PreferenceHelper(context).isAcHudEnabled());
        }
        if (!sLastError.isEmpty()) {
            sb.append(" lastError=").append(sLastError);
        }
        sb.append('\n');
        return sb.toString();
    }

    public static void start(Context context) {
        if (context == null) return;
        if (!TwCarData.isAvailable()) {
            sLastError = "TWUtil unavailable";
            Log.w(TAG, "skip start: TWUtil unavailable");
            return;
        }
        if (!canDrawOverlays(context)) {
            sLastError = "SYSTEM_ALERT_WINDOW not granted";
            Log.w(TAG, "skip start: overlay permission not granted");
            return;
        }
        PreferenceHelper prefs = new PreferenceHelper(context);
        if (!prefs.isAcHudEnabled()) return;
        Intent intent = new Intent(context.getApplicationContext(), AcOverlayService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getApplicationContext().startForegroundService(intent);
            } else {
                context.getApplicationContext().startService(intent);
            }
        } catch (Throwable t) {
            sLastError = "startService: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.w(TAG, "startService failed", t);
        }
    }

    public static boolean showTestPreview(Context context) {
        if (context == null || !canDrawOverlays(context)) return false;
        Intent intent = new Intent(context.getApplicationContext(), AcOverlayService.class);
        intent.setAction(ACTION_TEST_PREVIEW);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getApplicationContext().startForegroundService(intent);
            } else {
                context.getApplicationContext().startService(intent);
            }
            return true;
        } catch (Throwable t) {
            sLastError = "preview: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            return false;
        }
    }

    public static void stop(Context context) {
        if (context == null) return;
        try {
            context.getApplicationContext().stopService(new Intent(context.getApplicationContext(), AcOverlayService.class));
        } catch (Throwable ignored) {}
    }

    public static Intent createOverlayPermissionIntent(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + context.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(context.getPackageManager()) != null) return i;
        }
        Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.getPackageName()));
        details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return details.resolveActivity(context.getPackageManager()) != null ? details : null;
    }

    public static String adbGrantCommand(Context context) {
        return "adb shell appops set " + context.getPackageName() + " SYSTEM_ALERT_WINDOW allow";
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefHelper = new PreferenceHelper(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        sAttachFailed = false;
        sLastError = "";
        sRunning = startForegroundSilent();
        if (!sRunning) {
            stopSelf();
            return;
        }

        busListener = (id, arg1, arg2, obj) -> {
            if (id != SantaFeAcDecoder.ID_CAN_AC) return;
            final SantaFeAcDecoder.AcState state = SantaFeAcDecoder.decode(obj);
            if (state == null) return;
            sFramesSeen++;
            mainHandler.post(() -> onAcState(state));
        };
        TwBus.getInstance().addListener(busListener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_TEST_PREVIEW.equals(intent.getAction())) {
            if (!sRunning || !canDrawOverlays(this)) {
                stopSelf();
                return START_NOT_STICKY;
            }
            // Sample 2015 Santa Fe 0x0509 frame: Power+A/C+Dual, Face+Feet fan 4, 21.5C / 22.0C
            SantaFeAcDecoder.AcState sample = SantaFeAcDecoder.decode(new byte[]{(byte) 0xC4, (byte) 0x64, 16, 17, 0, 0});
            if (sample != null) {
                mainHandler.post(() -> showHud(sample));
            }
            if (!prefHelper.isAcHudEnabled()) {
                mainHandler.postDelayed(this::stopSelf, AUTO_HIDE_MS + 400L);
                return START_NOT_STICKY;
            }
            return START_STICKY;
        }
        if (!sRunning || !canDrawOverlays(this) || !prefHelper.isAcHudEnabled()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        mainHandler.removeCallbacksAndMessages(null);
        if (busListener != null) {
            TwBus.getInstance().removeListener(busListener);
            busListener = null;
        }
        detachHudImmediate();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @SuppressWarnings("deprecation")
    private boolean startForegroundSilent() {
        try {
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) {
                    NotificationChannel ch = new NotificationChannel(
                            CHANNEL_ID, "Climate HUD", NotificationManager.IMPORTANCE_MIN);
                    ch.setShowBadge(false);
                    ch.setSound(null, null);
                    ch.enableLights(false);
                    ch.enableVibration(false);
                    nm.createNotificationChannel(ch);
                }
                nb = new Notification.Builder(this, CHANNEL_ID);
            } else {
                nb = new Notification.Builder(this);
                nb.setPriority(Notification.PRIORITY_MIN);
            }
            Notification n = nb
                    .setSmallIcon(R.drawable.ic_sym_thermostat)
                    .setContentTitle("ApexDrive Climate HUD")
                    .setContentText("Showing A/C controls over all apps")
                    .setOngoing(true)
                    .build();
            startForeground(NOTIFICATION_ID, n);
            return true;
        } catch (Throwable t) {
            sLastError = "startForeground: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.w(TAG, "startForeground failed", t);
            return false;
        }
    }

    private void onAcState(SantaFeAcDecoder.AcState state) {
        if (!prefHelper.isAcHudEnabled() || !canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        if (lastState != null && state.sameRaw(lastState)) return;
        lastState = state;
        showHud(state);
    }

    private void showHud(SantaFeAcDecoder.AcState s) {
        if (windowManager == null) return;
        if (hudView == null) {
            Context themed = new ContextThemeWrapper(this, R.style.Theme_ApexDrive);
            hudView = LayoutInflater.from(themed).inflate(R.layout.overlay_ac_hud, null);
            hudView.setOnClickListener(v -> hideHud());
            tvDriver = hudView.findViewById(R.id.tvAcDriverTemp);
            tvPass = hudView.findViewById(R.id.tvAcPassengerTemp);
            tvModes = hudView.findViewById(R.id.tvAcModes);
            tvAirflow = hudView.findViewById(R.id.tvAcAirflow);
            driverZone = hudView.findViewById(R.id.acHudDriverZone);
            passZone = hudView.findViewById(R.id.acHudPassengerZone);
            fanRow = hudView.findViewById(R.id.llAcFanBars);
            sheetDrawable = new GradientDrawable();
            hudView.setBackground(sheetDrawable);
            float barRadius = dp(6);
            for (int i = 0; i < FAN_BAR_IDS.length; i++) {
                View bar = hudView.findViewById(FAN_BAR_IDS[i]);
                GradientDrawable gd = new GradientDrawable();
                gd.setCornerRadius(barRadius);
                fanBarDrawables[i] = gd;
                if (bar != null) bar.setBackground(gd);
            }
        }

        // Style dynamically from the user's saved ApexDrive Look (only when Look changes)
        boolean night = isNightSaved();
        Look look = prefHelper.getLook(night);
        int accent = look.color(Look.Token.ACCENT);
        int separator = look.color(Look.Token.SEPARATOR);
        if (!look.sameSkin(lastStyledLook)) {
            lastStyledLook = look;
            int bgFill = look.color(Look.Token.GLASS);
            int border = look.color(Look.Token.GLASS_EDGE);
            int label1 = look.color(Look.Token.LABEL_1);
            int label2 = look.color(Look.Token.LABEL_2);
            int accentText = look.color(Look.Token.ACCENT_TEXT);
            float radius = getResources().getDimension(R.dimen.ad_radius_tile) * look.radiusScale();
            sheetDrawable.setCornerRadius(radius);
            sheetDrawable.setColor(bgFill);
            sheetDrawable.setStroke(Math.max(1, dp(1)), border);
            if (tvDriver != null) tvDriver.setTextColor(label1);
            if (tvPass != null) tvPass.setTextColor(label1);
            if (tvModes != null) tvModes.setTextColor(accentText);
            if (tvAirflow != null) tvAirflow.setTextColor(label2);
        }

        boolean fahr = prefHelper.isTempFahrenheitSet()
                ? prefHelper.isTempFahrenheit()
                : PreferenceHelper.UNIT_MPH.equals(prefHelper.getSpeedUnit());

        if (tvModes != null) tvModes.setText(s.formatModes());
        if (tvAirflow != null) tvAirflow.setText(s.formatAirflowAndFan());
        if (s.powerOn) {
            if (driverZone != null) driverZone.setVisibility(View.VISIBLE);
            if (passZone != null) passZone.setVisibility(View.VISIBLE);
            if (fanRow != null) fanRow.setVisibility(View.VISIBLE);
            if (tvDriver != null) tvDriver.setText(s.formatDriverTemp(fahr));
            if (tvPass != null) tvPass.setText(s.formatPassengerTemp(fahr));
            for (int i = 0; i < fanBarDrawables.length; i++) {
                fanBarDrawables[i].setColor(i < s.fanLevel ? accent : separator);
            }
        } else {
            if (driverZone != null) driverZone.setVisibility(View.GONE);
            if (passZone != null) passZone.setVisibility(View.GONE);
            if (fanRow != null) fanRow.setVisibility(View.GONE);
        }

        mainHandler.removeCallbacks(hideRunnable);
        hudGeneration++;
        hudView.animate().cancel();

        if (!attached) {
            try {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                int width = Math.min(dp(760), Math.max(dp(320), dm.widthPixels - dp(32)));
                int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        width,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                );
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(20);

                hudView.setVisibility(View.VISIBLE);
                hudView.setAlpha(0f);
                hudView.setTranslationY(dp(20));
                windowManager.addView(hudView, lp);
                attached = true;
                sAttachFailed = false;
                if (sLastError.startsWith("addView:")) sLastError = "";
                hudView.animate().alpha(1f).translationY(0f).setDuration(160L).start();
            } catch (Throwable t) {
                attached = false;
                sAttachFailed = true;
                sLastError = "addView: " + t.getClass().getSimpleName() + ": " + t.getMessage();
                Log.w(TAG, "windowManager.addView failed", t);
                return;
            }
        } else {
            hudView.setAlpha(1f);
            hudView.setTranslationY(0f);
            hudView.setVisibility(View.VISIBLE);
        }

        mainHandler.postDelayed(hideRunnable, AUTO_HIDE_MS);
    }

    private void hideHud() {
        mainHandler.removeCallbacks(hideRunnable);
        if (!attached || hudView == null) return;
        final int gen = hudGeneration;
        hudView.animate().alpha(0f).translationY(dp(12)).setDuration(180L)
                .withEndAction(() -> {
                    if (hudGeneration == gen) detachHudImmediate();
                })
                .start();
    }

    private void detachHudImmediate() {
        if (attached && hudView != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(hudView);
            } catch (Throwable ignored) {}
        }
        attached = false;
    }

    private boolean isNightSaved() {
        return ThemeMode.isNightFromPrefs(getSharedPreferences(ThemeMode.PREF_NAME, MODE_PRIVATE), Calendar.getInstance());
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
