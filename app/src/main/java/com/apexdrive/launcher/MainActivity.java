package com.apexdrive.launcher;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import com.apexdrive.launcher.ui.Skin;
import com.apexdrive.launcher.ui.SpeedGaugeView;
import com.apexdrive.launcher.utils.AboutInfo;
import com.apexdrive.launcher.utils.AppPickerList;
import com.apexdrive.launcher.utils.BootGuard;
import com.apexdrive.launcher.utils.HomeTiles;
import com.apexdrive.launcher.utils.Look;
import com.apexdrive.launcher.utils.WallpaperStore;

import com.apexdrive.launcher.adapters.AppsGridAdapter;
import com.apexdrive.launcher.models.AppInfo;
import com.apexdrive.launcher.services.AcOverlayService;
import com.apexdrive.launcher.services.AudioRouteSwitcher;
import com.apexdrive.launcher.services.BluetoothWatcher;
import com.apexdrive.launcher.services.CarButtonMonitor;
import com.apexdrive.launcher.services.CarPlayLink;
import com.apexdrive.launcher.services.CarThermometerWatcher;
import com.apexdrive.launcher.services.SantaFeAcDecoder;
import com.apexdrive.launcher.services.TopwayBtManager;
import com.apexdrive.launcher.services.TopwayRadio;
import com.apexdrive.launcher.services.PlaybackPolicy;
import com.apexdrive.launcher.services.PriorityRetry;
import com.apexdrive.launcher.services.TwBus;
import com.apexdrive.launcher.services.TwCarData;
import com.apexdrive.launcher.services.GpsTelemetryManager;
import com.apexdrive.launcher.services.MediaStateHolder;
import com.apexdrive.launcher.services.MediaSyncService;
import com.apexdrive.launcher.services.NotificationAccess;
import com.apexdrive.launcher.utils.GeoFormat;
import com.apexdrive.launcher.utils.Notifier;
import com.apexdrive.launcher.utils.PreferenceHelper;
import com.apexdrive.launcher.utils.SunTimes;
import com.apexdrive.launcher.utils.ThemeMode;
import com.apexdrive.launcher.utils.UnitMath;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int PERMISSION_REQ_CODE = 1001;

    private PreferenceHelper prefHelper;
    private Skin skin;
    private android.graphics.Bitmap wallpaperImage;
    private boolean clockSeconds;
    private static final int REQ_WALLPAPER = 1002;
    private GpsTelemetryManager gpsManager;
    private BluetoothWatcher btWatcher;
    private CarThermometerWatcher thermometerWatcher;
    private TopwayRadio topwayRadio;
    private TwBus.Listener acBusListener;
    private SantaFeAcDecoder.AcState lastAcState;
    private View acHudOverlay;
    private TextView tvAcDriverTemp, tvAcPassengerTemp, tvAcModes, tvAcAirflow;
    private View acDriverZone, acPassengerZone, acFanRow;
    private final android.graphics.drawable.GradientDrawable[] acFanBarDrawables = new android.graphics.drawable.GradientDrawable[8];
    private int acHudGeneration = 0;
    private Typeface cachedFontMedium, cachedFontSemibold;
    private final Runnable hideAcHudRunnable = this::hideAcHud;

    private Typeface fontMedium() {
        if (cachedFontMedium == null) {
            cachedFontMedium = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.atkinson_next_medium);
        }
        return cachedFontMedium;
    }

    private Typeface fontSemibold() {
        if (cachedFontSemibold == null) {
            cachedFontSemibold = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.atkinson_next_semibold);
        }
        return cachedFontSemibold;
    }

    private TopwayBtManager.Listener topwayBtListener;
    private AlertDialog addBtDeviceDialog;
    private LinearLayout activeTopwayDialogList;
    private TextView activeBtManagerInfo;
    private LinearLayout activeScanList;
    private TextView activeScanHeader;
    private final PriorityRetry priorityRetry = new PriorityRetry();
    private boolean userManuallyChoseBt = false;
    private final Runnable priorityConnectRetry = this::maybeAutoConnectPriorityPhone;

    private AlertDialog deviceSelectorDialog;
    private boolean isBtConnecting = false;
    private volatile boolean isCarPlayConnected = false;
    private AppsGridAdapter appsAdapter;

    private FrameLayout viewContainer;
    private TextView tvClock, tvHeaderBluetooth, tvWeatherText, tvWeatherIcon;
    private View pillHeaderWeather;
    private ImageView ivHeaderBtIcon;
    private View pillHeaderBluetooth;

    private View railBtnDash, railBtnCarPlay, railBtnMaps, railBtnAudio, railBtnApps, railBtnSetup;
    private ImageView ivDashIcon, ivCarPlayIcon, ivMapsIcon, ivAudioIcon, ivAppsIcon, ivSetupIcon;
    private TextView tvDashLabel, tvCarPlayLabel, tvMapsLabel, tvAudioLabel, tvAppsLabel, tvSetupLabel;
    private View currentActiveRailBtn;

    private View viewDash, viewCarPlay, viewMaps, viewAudio, viewApps, viewSetup;

    private TextView tvSpeed, tvSpeedUnit, tvHeading, tvTripDistance, tvTripTime, tvHomeHeadingBadge;
    private SpeedGaugeView speedGauge;
    private android.widget.ImageButton btnHeaderTheme;
    private TextView tvBtDeviceName, tvBtProfileDetail, tvBtStatusBadge;
    private TextView tvTrackTitle, tvTrackArtist, tvCarPlayProtocol;
    private android.widget.ImageButton btnMediaPlayPause;
    private TextView btnSelectCarPlayApp;
    private TextView btnSelectRadioApp;
    private TextView btnSelectMapApp;
    private Button btnOpenOsmAnd;
    private Button btnChooseMapApp;
    private TextView btnSelectDriverPhone;
    private String settingsGroup = "Phone";
    private boolean isRadioPlaying = false;
    private boolean lastMediaWasRadio = false;
    private long radioStartGraceUntilMs = 0L;
    private final AudioRouteSwitcher audioRouteSwitcher = new AudioRouteSwitcher();
    private AudioRouteSwitcher.Route preferredAudioRoute = AudioRouteSwitcher.Route.CARPLAY;
    private boolean appsLoaded = false;
    private ReportController reportController;

    private TextView tvNavHeadingBig, tvNavAccuracy, tvNavTripDist, tvNavTripDuration;
    private String lastHeadingText = "–";
    private String lastGpsAccuracyText = "GPS none";
    private int lastGpsDotColor = R.color.ad_label_3;
    private String lastTripDistText;
    private String lastTripDurationText = "0 min";

    private Notifier notifier;
    private BootGuard bootGuard;
    private boolean inSafeMode = false;
    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private Runnable clockTick;
    private CarButtonMonitor activeButtonMonitor;
    private final java.util.concurrent.ExecutorService bgExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();

    private BroadcastReceiver dialogBtReceiver;
    private final Handler dialogPollHandler = new Handler(Looper.getMainLooper());
    private Runnable dialogPollRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        bootGuard = new BootGuard(this);
        if (bootGuard.onLaunchStart(android.os.SystemClock.elapsedRealtime())) {
            super.onCreate(savedInstanceState);
            inSafeMode = true;
            try {
                new PreferenceHelper(this).resetLook();
                WallpaperStore.delete(this);
            } catch (Throwable ignored) {}
            showSafeModeScreen();
            return;
        }

        try {
            appliedNight = isNightTheme();
            AppCompatDelegate.setDefaultNightMode(appliedNight ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
            prefHelper = new PreferenceHelper(this);
            // Installed before AppCompat's own factory, which it wraps: views follow Settings > Look as they are inflated.
            skin = new Skin(this, getDelegate(), prefHelper.getLook(isNightTheme()));
            androidx.core.view.LayoutInflaterCompat.setFactory2(getLayoutInflater(), skin);
            super.onCreate(savedInstanceState);
            makeFullScreen();

            setContentView(R.layout.activity_main);
            notifier = new Notifier(this);
            notifier.setSkin(skin);
            reportController = new ReportController(this, notifier);
            initViews();
            applyLook(false);
            // appRoot paints the full canvas/wallpaper; drop windowBackground to avoid 1x full-screen Mali-400 overdraw.
            getWindow().setBackgroundDrawable(null);
            initNavigation();
            initClock();
            checkPermissions();
            initTelemetry();
            initBluetooth();
            registerPackageReceiver();
            initCarThermometer();
            initMediaReceiver();
            initTopwayRadio();
            initAcHud();
            initTopwayBt();

            android.content.SharedPreferences display = getSharedPreferences("ad_display", MODE_PRIVATE);
            int restoreTab = display.getInt("reopen_tab", savedInstanceState == null ? -1 : savedInstanceState.getInt("active_tab", -1));
            if (display.getBoolean("reopen_settings", false)) {
                restoreTab = SCREEN_SETUP;
            }
            display.edit().remove("reopen_settings").remove("reopen_tab").apply();
            if (restoreTab >= SCREEN_DASH && restoreTab <= SCREEN_SETUP && restoreTab != SCREEN_DASH) {
                showView(screen(restoreTab), railButtonFor(restoreTab));
            } else {
                showView(viewDash, railBtnDash);
            }
            buildRemainingScreensWhenIdle();
            getWindow().getDecorView().post(() -> {
                if (!isFinishing() && !inSafeMode && bootGuard != null) {
                    bootGuard.onLaunchStable();
                }
            });
        } catch (Throwable t) {
            bootGuard.recordStartupError(t);
            throw t;
        }
    }

    /**
     * Minimal dependency-free recovery UI shown if ApexDrive crashes 3 times in 60 seconds while
     * starting as the HOME launcher, so the head unit can never be locked in a crash loop (B-02).
     */
    private void showSafeModeScreen() {
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setBackgroundColor(0xFF0B0E12);
        root.setPadding(pad * 2, pad, pad * 2, pad);

        TextView title = new TextView(this);
        title.setText("ApexDrive Safe Mode");
        title.setTextColor(0xFF45C4D8);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        String lastErr = bootGuard != null ? bootGuard.getLastError() : "";
        TextView msg = new TextView(this);
        msg.setText("ApexDrive crashed " + BootGuard.CRASH_THRESHOLD
                + " times while starting. Look and custom wallpaper settings have been reset to defaults."
                + (!lastErr.isEmpty() ? "\n\nLast error: " + lastErr : ""));
        msg.setTextColor(0xFFE4E8EC);
        msg.setTextSize(18);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = pad / 2;
        msgLp.bottomMargin = pad;
        root.addView(msg, msgLp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        Button btnRestart = safeModeButton("Restart ApexDrive", 0xFF45C4D8, 0xFF03181C);
        btnRestart.setOnClickListener(v -> {
            if (bootGuard != null) bootGuard.reset();
            recreate();
        });
        buttons.addView(btnRestart, safeModeBtnLp(0));

        Button btnSettings = safeModeButton("Open Android Settings", 0xFF1E232B, 0xFFFFFFFF);
        btnSettings.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
        });
        buttons.addView(btnSettings, safeModeBtnLp(pad / 2));

        Button btnHome = safeModeButton("Switch Home App", 0xFF1E232B, 0xFFFFFFFF);
        btnHome.setOnClickListener(v -> {
            List<Intent> fallbacks = new ArrayList<>();
            fallbacks.add(new Intent(Settings.ACTION_HOME_SETTINGS));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                fallbacks.add(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
            }
            fallbacks.add(new Intent(Settings.ACTION_SETTINGS));
            for (Intent intent : fallbacks) {
                try {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (intent.resolveActivity(getPackageManager()) != null) {
                        startActivity(intent);
                        return;
                    }
                } catch (Exception ignored) {}
            }
        });
        buttons.addView(btnHome, safeModeBtnLp(pad / 2));

        root.addView(buttons);
        setContentView(root);
    }

    private Button safeModeButton(String label, int bgColor, int fgColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(fgColor);
        b.setTextSize(18);
        b.setAllCaps(false);
        b.setBackgroundColor(bgColor);
        int hp = Math.round(16 * getResources().getDisplayMetrics().density);
        b.setPadding(hp, hp, hp, hp);
        return b;
    }

    private LinearLayout.LayoutParams safeModeBtnLp(int startMargin) {
        int h = Math.round(64 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, 1f);
        lp.setMarginStart(startMargin);
        return lp;
    }

    private void makeFullScreen() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !inSafeMode) {
            makeFullScreen();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (inSafeMode) return;
        makeFullScreen();
        if (currentActiveRailBtn != railBtnDash) {
            showView(viewDash, railBtnDash);
        }
    }

    @Override
    public void onBackPressed() {
        if (inSafeMode) return;
        if (currentActiveRailBtn != railBtnDash) {
            showView(viewDash, railBtnDash);
        }
    }

    private void initViews() {
        viewContainer = findViewById(R.id.viewContainer);

        tvClock = findViewById(R.id.tvClock);
        tvHeaderBluetooth = findViewById(R.id.tvHeaderBluetooth);
        ivHeaderBtIcon = findViewById(R.id.ivHeaderBtIcon);
        pillHeaderBluetooth = findViewById(R.id.pillHeaderBluetooth);
        tvWeatherText = findViewById(R.id.tvWeatherText);
        tvWeatherIcon = findViewById(R.id.tvWeatherIcon);
        pillHeaderWeather = findViewById(R.id.pillHeaderWeather);
        if (pillHeaderWeather != null) {
            pillHeaderWeather.setOnClickListener(v -> cycleWeatherState());
        }
        btnHeaderTheme = findViewById(R.id.btnHeaderTheme);
        if (btnHeaderTheme != null) {
            btnHeaderTheme.setOnClickListener(v -> toggleTheme());
            btnHeaderTheme.setImageResource(isNightTheme() ? R.drawable.ic_sym_light_mode : R.drawable.ic_sym_dark_mode);
        }

        railBtnDash = findViewById(R.id.railBtnDash);
        railBtnCarPlay = findViewById(R.id.railBtnCarPlay);
        railBtnMaps = findViewById(R.id.railBtnMaps);
        railBtnAudio = findViewById(R.id.railBtnAudio);
        railBtnApps = findViewById(R.id.railBtnApps);
        railBtnSetup = findViewById(R.id.railBtnSetup);

        ivDashIcon = findViewById(R.id.ivDashIcon);
        ivCarPlayIcon = findViewById(R.id.ivCarPlayIcon);
        ivMapsIcon = findViewById(R.id.ivMapsIcon);
        ivAudioIcon = findViewById(R.id.ivAudioIcon);
        ivAppsIcon = findViewById(R.id.ivAppsIcon);
        ivSetupIcon = findViewById(R.id.ivSetupIcon);

        tvDashLabel = findViewById(R.id.tvDashLabel);
        tvCarPlayLabel = findViewById(R.id.tvCarPlayLabel);
        tvMapsLabel = findViewById(R.id.tvMapsLabel);
        tvAudioLabel = findViewById(R.id.tvAudioLabel);
        tvAppsLabel = findViewById(R.id.tvAppsLabel);
        tvSetupLabel = findViewById(R.id.tvSetupLabel);

        // Only Home is built here; the other screens are built after the first frame (see screen()).
        screen(SCREEN_DASH);

        if (pillHeaderBluetooth != null) {
            pillHeaderBluetooth.setOnClickListener(v -> {
                if (isPhoneLinkActive()) {
                    launchCarPlay();
                } else {
                    showDeviceSelectorDialog(false);
                }
            });
            pillHeaderBluetooth.setOnLongClickListener(v -> {
                showDeviceSelectorDialog(false);
                return true;
            });
        }
    }

    private boolean isPhoneLinkActive() {
        return isCarPlayConnected || carPlayLinked || (btWatcher != null && btWatcher.getConnectedDevice() != null);
    }

    private void setupDashWidgets() {
        speedGauge = viewDash.findViewById(R.id.speedGauge);
        tvSpeed = viewDash.findViewById(R.id.tvSpeed);
        tvSpeedUnit = viewDash.findViewById(R.id.tvSpeedUnit);
        tvHeading = viewDash.findViewById(R.id.tvHeading);
        tvTripDistance = viewDash.findViewById(R.id.tvTripDistance);
        tvTripTime = viewDash.findViewById(R.id.tvTripTime);
        tvHomeHeadingBadge = viewDash.findViewById(R.id.tvHomeHeadingBadge);
        tvCarPlayProtocol = viewDash.findViewById(R.id.tvCarPlayProtocol);

        if (speedGauge != null) {
            speedGauge.setOnClickListener(v -> toggleSpeedUnit());
        }
        View homeArtFrame = viewDash.findViewById(R.id.homeArtFrame);
        if (homeArtFrame != null) {
            homeArtFrame.setClipToOutline(true);
            homeArtFrame.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        }
        View placeHome = viewDash.findViewById(R.id.btnPlaceHome);
        if (placeHome != null) placeHome.setOnClickListener(v -> launchPoiSearch("Home"));
        View placeWork = viewDash.findViewById(R.id.btnPlaceWork);
        if (placeWork != null) placeWork.setOnClickListener(v -> launchPoiSearch("Work"));
        View placeFuel = viewDash.findViewById(R.id.btnPlaceFuel);
        if (placeFuel != null) placeFuel.setOnClickListener(v -> launchPoiSearch("fuel"));
        View placeCoffee = viewDash.findViewById(R.id.btnPlaceCoffee);
        if (placeCoffee != null) placeCoffee.setOnClickListener(v -> launchPoiSearch("coffee"));
        View btnOpenMapsHome = viewDash.findViewById(R.id.btnOpenMapsHome);
        if (btnOpenMapsHome != null) {
            btnOpenMapsHome.setOnClickListener(v -> launchOfflineMap());
        }

        if (tvCarPlayProtocol != null) {
            tvCarPlayProtocol.setText(carPlayAppName());
        }

        // Apply saved speed unit immediately before first GPS fix arrives.
        boolean isMph = isMph();
        if (speedGauge != null) {
            speedGauge.setUnit(isMph);
            syncSpeedGaugePalette();
        }
        if (tvSpeedUnit != null) {
            tvSpeedUnit.setText(isMph ? "mph" : "km/h");
        }
        if (tvTripDistance != null) {
            tvTripDistance.setText(isMph ? "0.0 mi" : "0.0 km");
        }
        refreshHomeLastRoute();

        if (tvSpeed != null) {
            tvSpeed.setOnClickListener(v -> checkAndOpenLocationSettings());
        }

        if (tvHeading != null) {
            tvHeading.setOnClickListener(v -> checkAndOpenLocationSettings());
        }

        if (tvSpeedUnit != null) {
            tvSpeedUnit.setOnClickListener(v -> toggleSpeedUnit());
        }

        View rowTripContainer = viewDash.findViewById(R.id.rowTripContainer);
        if (rowTripContainer != null) {
            rowTripContainer.setOnClickListener(v -> resetTrip());
        }

        View cardBluetooth = viewDash.findViewById(R.id.cardBluetooth);
        tvBtDeviceName = viewDash.findViewById(R.id.tvBtDeviceName);
        tvBtProfileDetail = viewDash.findViewById(R.id.tvBtProfileDetail);
        tvBtStatusBadge = viewDash.findViewById(R.id.tvBtStatusBadge);

        if (cardBluetooth != null) {
            cardBluetooth.setOnClickListener(v -> {
                if (isPhoneLinkActive()) {
                    launchCarPlay();
                } else {
                    showDeviceSelectorDialog(false);
                }
            });
            cardBluetooth.setOnLongClickListener(v -> {
                showDeviceSelectorDialog(false);
                return true;
            });
        }

        Button btnCarPlay = viewDash.findViewById(R.id.btnLaunchCarPlay);
        if (btnCarPlay != null) {
            btnCarPlay.setOnClickListener(v -> launchCarPlay());
        }

        tvTrackTitle = viewDash.findViewById(R.id.tvTrackTitle);
        tvTrackArtist = viewDash.findViewById(R.id.tvTrackArtist);
        btnMediaPlayPause = viewDash.findViewById(R.id.btnMediaPlayPause);

        viewDash.findViewById(R.id.btnMediaPrev).setOnClickListener(v -> {
            if (lastMediaWasRadio && topwayRadio != null && TopwayRadio.isAvailable()) {
                topwayRadio.seek(false);
            } else {
                MediaSyncService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            }
        });

        btnMediaPlayPause.setOnClickListener(v -> {
            if (lastMediaWasRadio) toggleRadio();
            else MediaSyncService.togglePlayPause(this);
        });

        btnMediaPlayPause.setOnLongClickListener(v -> {
            if (isRadioPlaying) toggleRadio();
            else if (!lastMediaWasRadio) MediaSyncService.pauseAllMedia(this);
            return true;
        });

        viewDash.findViewById(R.id.btnMediaNext).setOnClickListener(v -> {
            if (lastMediaWasRadio && topwayRadio != null && TopwayRadio.isAvailable()) {
                topwayRadio.seek(true);
            } else {
                MediaSyncService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_NEXT);
            }
        });
    }

    private void setupCarPlayWidgets() {
        Button btnLaunch = viewCarPlay.findViewById(R.id.btnLaunchCarPlayFull);
        if (btnLaunch != null) {
            btnLaunch.setOnClickListener(v -> launchCarPlay());
        }
        View btnPhoneBt = viewCarPlay.findViewById(R.id.btnPhoneRouteBluetooth);
        if (btnPhoneBt != null) {
            btnPhoneBt.setOnClickListener(v -> switchAudioRoute(AudioRouteSwitcher.Route.BLUETOOTH));
        }
        View btnPhoneCp = viewCarPlay.findViewById(R.id.btnPhoneRouteCarPlay);
        if (btnPhoneCp != null) {
            btnPhoneCp.setOnClickListener(v -> switchAudioRoute(AudioRouteSwitcher.Route.CARPLAY));
        }
        View rowAuto = viewCarPlay.findViewById(R.id.rowAutoOpen);
        androidx.appcompat.widget.SwitchCompat swAuto = viewCarPlay.findViewById(R.id.switchAutoOpen);
        if (swAuto != null) swAuto.setChecked(isAutoOpenCarPlay());
        if (rowAuto != null) {
            rowAuto.setOnClickListener(v -> {
                boolean next = !isAutoOpenCarPlay();
                getSharedPreferences("ad_display", MODE_PRIVATE).edit().putBoolean("auto_carplay", next).apply();
                if (swAuto != null) swAuto.setChecked(next);
            });
        }
        View rowSettings = viewCarPlay.findViewById(R.id.rowPhoneSettings);
        if (rowSettings != null) rowSettings.setOnClickListener(v -> showDeviceSelectorDialog(false));
        View rowPair = viewCarPlay.findViewById(R.id.rowPairPhone);
        if (rowPair != null) {
            rowPair.setOnClickListener(v -> {
                if (TopwayBtManager.isAvailable()) {
                    showAddBluetoothDeviceDialog();
                } else {
                    openBluetoothManager();
                }
            });
        }
        View steps = viewCarPlay.findViewById(R.id.btnShowSteps);
        if (steps != null) steps.setOnClickListener(v -> showCarPlaySteps());
        syncAudioRouteUi();
        refreshOtherPhones();
    }

    private boolean isAutoOpenCarPlay() {
        return getSharedPreferences("ad_display", MODE_PRIVATE).getBoolean("auto_carplay", false);
    }

    private void showCarPlaySteps() {
        String linkName = CarPlayLink.bluetoothName();
        String car = linkName.isEmpty() ? "this car" : "\"" + linkName + "\"";
        new AlertDialog.Builder(this)
                .setTitle("CarPlay not starting?")
                .setMessage("1. Unlock your iPhone and turn on Bluetooth and Wi-Fi.\n"
                        + "2. On the iPhone, open Settings > General > CarPlay and choose " + car + ".\n"
                        + "3. If CarPlay uses a cable, plug it in again.\n"
                        + "4. Choose your CarPlay app in Settings, then try Open CarPlay.")
                .setPositiveButton("Done", null)
                .show();
    }

    /** Lists paired phones other than the current one in the Phone screen. */
    @SuppressLint("MissingPermission")
    private void refreshOtherPhones() {
        if (viewCarPlay == null) return;
        LinearLayout list = viewCarPlay.findViewById(R.id.llOtherPhones);
        if (list == null) return;
        list.removeAllViews();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        java.util.Set<String> shownMacs = new java.util.HashSet<>();
        int shown = 0;
        // Topway units manage paired phones exclusively on the MCU (TWUtil ch=8), matching com.tw.bt.
        boolean topwayActive = TopwayBtManager.isAvailable();
        boolean topwayAuthoritative = false;
        if (topwayActive) {
            TopwayBtManager mgr = TopwayBtManager.getInstance();
            topwayAuthoritative = mgr.isOpen();
            String priorityMac = TopwayBtManager.canonicalMac(prefHelper.getSelectedDriverDevice());
            String activeMac = TopwayBtManager.canonicalMac(mgr.getConnectedMac());
            List<TopwayBtManager.Device> paired = mgr.getPairedDevices();
            for (TopwayBtManager.Device dev : paired) {
                shownMacs.add(TopwayBtManager.canonicalMac(dev.mac));
                View row = getLayoutInflater().inflate(R.layout.item_phone_row, list, false);
                boolean isConn = mgr.isConnected() && TopwayBtManager.canonicalMac(dev.mac).equals(activeMac);
                boolean isPrio = !priorityMac.isEmpty() && TopwayBtManager.canonicalMac(dev.mac).equals(priorityMac);
                ((TextView) row.findViewById(R.id.tvPhoneRowName)).setText((isPrio ? "★ " : "") + dev.name);
                String sub = isConn ? "Connected" : (isPrio ? "Priority auto-connect" : "Paired · tap for options");
                ((TextView) row.findViewById(R.id.tvPhoneRowDetail)).setText(sub);
                View btnDel = row.findViewById(R.id.btnDeletePhoneRow);
                if (btnDel != null) {
                    btnDel.setVisibility(View.VISIBLE);
                    btnDel.setOnClickListener(v -> confirmDeleteTopwayDevice(dev));
                }
                row.setOnClickListener(v -> showTopwayDeviceOptionsDialog(dev));
                list.addView(row);
                shown++;
            }
        }
        // Only fall back to Android's separate bonded list when Topway MCU BT is unavailable/closed.
        if (!topwayAuthoritative && adapter != null && adapter.isEnabled()) {
            String current = TopwayBtManager.canonicalMac(prefHelper.getSelectedDriverDevice());
            try {
                for (BluetoothDevice dev : adapter.getBondedDevices()) {
                    if (shown >= 4) break;
                    String mac = TopwayBtManager.canonicalMac(dev.getAddress());
                    if (shownMacs.contains(mac) || (!current.isEmpty() && current.equals(mac))) continue;
                    String name = dev.getName();
                    if (name == null || name.isEmpty()) continue;
                    View row = getLayoutInflater().inflate(R.layout.item_phone_row, list, false);
                    ((TextView) row.findViewById(R.id.tvPhoneRowName)).setText(name);
                    ((TextView) row.findViewById(R.id.tvPhoneRowDetail)).setText("Paired");
                    View btnDel = row.findViewById(R.id.btnDeletePhoneRow);
                    if (btnDel != null) {
                        btnDel.setVisibility(View.VISIBLE);
                        btnDel.setOnClickListener(v -> confirmDeleteAndroidDevice(dev, name, null, null));
                    }
                    row.setOnClickListener(v -> showDeviceSelectorDialog(false));
                    list.addView(row);
                    shown++;
                }
            } catch (Exception ignored) {}
        }
        if (TopwayBtManager.isAvailable()) {
            TopwayBtManager mgr = TopwayBtManager.getInstance();
            if (shown == 0) {
                View row = getLayoutInflater().inflate(R.layout.item_phone_row, list, false);
                ((TextView) row.findViewById(R.id.tvPhoneRowName)).setText("Refresh paired devices");
                ((TextView) row.findViewById(R.id.tvPhoneRowDetail)).setText(
                        mgr.isOpen() ? "Tap to query car Bluetooth" : mgr.getStatus());
                row.setOnClickListener(v -> {
                    mgr.refreshPairedDevices();
                    if (btWatcher != null) btWatcher.requestTopwayReconnect();
                    notifier.show(Notifier.Kind.INFO, "Refreshing car Bluetooth");
                });
                list.addView(row);
            }
            // Exclusive priority toggle so phones don't fight over the head unit.
            View prioRow = getLayoutInflater().inflate(R.layout.item_phone_row, list, false);
            boolean excl = prefHelper.isBtPriorityExclusive();
            ((TextView) prioRow.findViewById(R.id.tvPhoneRowName)).setText(
                    excl ? "Priority lock: ON" : "Priority lock: OFF");
            ((TextView) prioRow.findViewById(R.id.tvPhoneRowDetail)).setText(
                    excl ? "Only your ★ priority phone connects" : "Tap to stop other phones taking over");
            prioRow.setOnClickListener(v -> {
                boolean next = !prefHelper.isBtPriorityExclusive();
                prefHelper.setBtPriorityExclusive(next);
                if (!next) cancelPrioritySwitch();
                refreshOtherPhones();
                if (next) {
                    userManuallyChoseBt = false;
                    priorityRetry.reset();
                    maybeAutoConnectPriorityPhone();
                }
                notifier.show(Notifier.Kind.OK, next ? "Priority lock enabled" : "Priority lock off",
                        next ? "Car will prefer your ★ priority phone" : "Any paired phone may connect");
            });
            list.addView(prioRow);
        }
    }

    private void setupMapsWidgets() {
        tvNavHeadingBig = viewMaps.findViewById(R.id.tvNavHeadingBig);
        tvNavAccuracy = viewMaps.findViewById(R.id.tvNavAccuracy);
        tvNavTripDist = viewMaps.findViewById(R.id.tvNavTripDist);
        tvNavTripDuration = viewMaps.findViewById(R.id.tvNavTripDuration);

        if (tvNavAccuracy != null) {
            tvNavAccuracy.setOnClickListener(v -> checkAndOpenLocationSettings());
        }

        viewMaps.findViewById(R.id.btnNavHome).setOnClickListener(v -> launchPoiSearch("Home"));
        viewMaps.findViewById(R.id.btnNavWork).setOnClickListener(v -> launchPoiSearch("Work"));
        viewMaps.findViewById(R.id.btnNavFuel).setOnClickListener(v -> launchPoiSearch("gas station"));
        viewMaps.findViewById(R.id.btnNavParking).setOnClickListener(v -> launchPoiSearch("parking"));
        viewMaps.findViewById(R.id.btnNavCoffee).setOnClickListener(v -> launchPoiSearch("coffee"));
        viewMaps.findViewById(R.id.btnNavHospital).setOnClickListener(v -> launchPoiSearch("hospital"));

        btnOpenOsmAnd = viewMaps.findViewById(R.id.btnOpenOsmAnd);
        if (btnOpenOsmAnd != null) {
            btnOpenOsmAnd.setOnClickListener(v -> launchOfflineMap());
        }
        TextView mapBadge = viewMaps.findViewById(R.id.tvMapStatusBadge);
        if (mapBadge != null) {
            String mapName = prefHelper.getMapName();
            mapBadge.setText(mapName != null && !mapName.isEmpty() ? mapName : "No map app chosen");
        }

        btnChooseMapApp = viewMaps.findViewById(R.id.btnChooseMapApp);
        if (btnChooseMapApp != null) {
            btnChooseMapApp.setOnClickListener(v -> showMapPicker());
        }

        // Sync live GPS state immediately so lazy inflation never shows stale placeholders.
        boolean isMph = isMph();
        if (tvNavHeadingBig != null) tvNavHeadingBig.setText(lastHeadingText);
        if (tvNavAccuracy != null) tvNavAccuracy.setText(lastGpsAccuracyText);
        setDot(viewMaps.findViewById(R.id.ivNavGpsDot), lastGpsDotColor);
        if (tvNavTripDist != null) {
            tvNavTripDist.setText(lastTripDistText != null ? lastTripDistText : (isMph ? "Trip 0.0 mi" : "Trip 0.0 km"));
        }
        if (tvNavTripDuration != null) tvNavTripDuration.setText(lastTripDurationText);
        refreshRecentPlaces();
    }

    private void recordRecentPlace(String query) {
        String label = normalizePlaceLabel(query);
        prefHelper.addRecentPlace(label);
        refreshHomeLastRoute();
        refreshRecentPlaces();
    }

    private static String normalizePlaceLabel(String query) {
        if (query == null) return "";
        String q = query.trim();
        if ("gas station".equalsIgnoreCase(q) || "fuel".equalsIgnoreCase(q)) return "Fuel";
        if (q.isEmpty()) return "";
        return Character.toUpperCase(q.charAt(0)) + q.substring(1);
    }

    private void refreshHomeLastRoute() {
        if (viewDash == null) return;
        TextView tvLast = viewDash.findViewById(R.id.tvLastRoute);
        if (tvLast == null) return;
        List<String> recent = prefHelper.getRecentPlaces();
        if (recent.isEmpty()) {
            tvLast.setVisibility(View.INVISIBLE);
        } else {
            tvLast.setText("Last: " + recent.get(0));
            tvLast.setVisibility(View.VISIBLE);
        }
    }

    private void refreshRecentPlaces() {
        if (viewMaps == null) return;
        LinearLayout container = viewMaps.findViewById(R.id.llRecentPlaces);
        TextView empty = viewMaps.findViewById(R.id.tvRecentEmpty);
        if (container == null) return;
        container.removeAllViews();
        List<String> recent = prefHelper.getRecentPlaces();
        if (recent.isEmpty()) {
            container.setVisibility(View.GONE);
            if (empty != null) empty.setVisibility(View.VISIBLE);
            return;
        }
        container.setVisibility(View.VISIBLE);
        if (empty != null) empty.setVisibility(View.GONE);
        int gap = dp(12);
        int targetH = getResources().getDimensionPixelSize(R.dimen.ad_target);
        for (int i = 0; i < recent.size(); i++) {
            final String place = recent.get(i);
            Button btn = new Button(this);
            btn.setText(place);
            btn.setAllCaps(false);
            btn.setSingleLine(true);
            btn.setTextColor(color(R.color.ad_label_1));
            btn.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    getResources().getDimension(R.dimen.ad_text_label));
            btn.setTypeface(fontMedium());
            btn.setBackground(skinBackground(R.drawable.ad_bg_btn_secondary));
            btn.setPadding(dp(16), 0, dp(16), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, targetH, 1f);
            if (i > 0) lp.setMarginStart(gap);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(v -> launchPoiSearch(place));
            container.addView(btn);
        }
    }

    private void checkAndOpenLocationSettings() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null && !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                notifier.show(Notifier.Kind.CAUTION, "GPS is off", "Opening location settings");
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                notifier.show(Notifier.Kind.OK, "GPS is on");
            }
        } catch (Exception e) {
            notifier.show(Notifier.Kind.ALERT, "Can't open location settings");
        }
    }

    private void launchOfflineMap() {
        // 1. Try configured package
        String configuredPkg = prefHelper.getMapPackage();
        if (configuredPkg != null && !configuredPkg.isEmpty()) {
            if (launchAppPackage(configuredPkg)) return;
        }

        // 2. Try known OsmAnd variants (Full/Plus or standard)
        if (launchAppPackage("net.osmand.plus")) {
            prefHelper.setMapPackage("net.osmand.plus");
            prefHelper.setMapName("OsmAnd+");
            return;
        }
        if (launchAppPackage("net.osmand")) {
            prefHelper.setMapPackage("net.osmand");
            prefHelper.setMapName("OsmAnd");
            return;
        }

        // 3. Fallbacks to other offline navigators if installed
        if (launchAppPackage("app.organicmaps")) return;
        if (launchAppPackage("com.mapswithme.maps.pro")) return;
        if (launchAppPackage("com.here.app.maps")) return;
        if (launchAppPackage("ru.dublgis.dgismobile")) return;
        if (launchAppPackage("com.google.android.apps.maps")) return;
        if (launchAppPackage("com.waze")) return;

        // 4. OsmAnd not found - show clear dialog guiding user to install from USB
        new AlertDialog.Builder(this)
                .setTitle("No map app installed")
                .setMessage("Install OsmAnd for offline maps:\n"
                        + "1. Copy the OsmAnd APK and your region's .obf map file to a USB drive.\n"
                        + "2. Plug the USB drive into the head unit.\n"
                        + "3. Open the file manager and install the APK.")
                .setPositiveButton("Open file manager", (dialog, which) -> {
                    String[] fmPackages = {
                            "com.android.rk", "com.mediatek.filemanager", "com.estrongs.android.pop",
                            "com.android.documentsui", "com.google.android.documentsui", "com.sec.android.app.myfiles"
                    };
                    for (String fm : fmPackages) {
                        if (launchAppPackage(fm)) return;
                    }
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW).setType("*/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception e) {
                        notifier.show(Notifier.Kind.INFO, "Open your car's file manager from Apps");
                    }
                })
                .setNeutralButton("Choose map app", (dialog, which) -> showMapPicker())
                .setNegativeButton("Close", null)
                .show();
    }

    private void launchPoiSearch(String query) {
        recordRecentPlace(query);
        String mapPkg = prefHelper.getMapPackage();
        try {
            Uri gmmIntentUri = Uri.parse("geo:0,0?q=" + Uri.encode(query));
            Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
            mapIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (mapPkg != null && !mapPkg.isEmpty()) {
                mapIntent.setPackage(mapPkg);
                if (mapIntent.resolveActivity(getPackageManager()) != null) {
                    startActivity(mapIntent);
                    return;
                }
            }
            mapIntent.setPackage("net.osmand.plus");
            if (mapIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(mapIntent);
                return;
            }
            mapIntent.setPackage("net.osmand");
            if (mapIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(mapIntent);
                return;
            }
            mapIntent.setPackage(null);
            if (mapIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(mapIntent);
                return;
            }
        } catch (Exception ignored) {}

        if (mapPkg != null && launchAppPackage(mapPkg)) return;
        if (launchAppPackage("net.osmand.plus")) return;
        if (launchAppPackage("net.osmand")) return;
        if (launchAppPackage("app.organicmaps")) return;
        if (launchAppPackage("com.mapswithme.maps.pro")) return;
        if (launchAppPackage("ru.dublgis.dgismobile")) return;
        if (launchAppPackage("com.google.android.apps.maps")) return;
        if (launchAppPackage("com.waze")) return;

        new AlertDialog.Builder(this)
                .setTitle("No map app found")
                .setMessage("Install a map app such as OsmAnd to search for \"" + query + "\", or use maps in CarPlay.")
                .setPositiveButton("Open CarPlay", (d, w) -> launchCarPlay())
                .setNeutralButton("Map setup", (d, w) -> launchOfflineMap())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setupAudioWidgets() {
        final TextView tvActive = viewAudio.findViewById(R.id.tvAudioActiveSource);
        final TextView tvFreq = viewAudio.findViewById(R.id.tvRadioFreq);
        final TextView tvPreset = viewAudio.findViewById(R.id.tvAudioPresetBadge);
        final Button btnSrcRadio = viewAudio.findViewById(R.id.btnSrcRadio);
        final Button btnSrcSpotify = viewAudio.findViewById(R.id.btnSrcSpotify);
        final Button btnSrcBluetooth = viewAudio.findViewById(R.id.btnSrcBluetooth);
        final Button btnSrcUsb = viewAudio.findViewById(R.id.btnSrcUsb);
        final Button btnRadioPlay = viewAudio.findViewById(R.id.btnRadioPlay);

        View audioArtFrame = viewAudio.findViewById(R.id.audioArtFrame);
        if (audioArtFrame != null) {
            audioArtFrame.setClipToOutline(true);
            audioArtFrame.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        }


        if (tvFreq != null) {
            int savedTenKhz = prefHelper.getRadioFreqTenKhz();
            if (topwayRadio != null && topwayRadio.hasHardwareFreq()) {
                savedTenKhz = topwayRadio.getLastFreq10kHz();
            }
            tvFreq.setText(TopwayRadio.formatTenKhzToMhz(savedTenKhz));
        }
        if (tvPreset != null && !isRadioPlaying && topwayRadio != null && !topwayRadio.getLastRds().isEmpty()) {
            tvPreset.setText("Standby · " + topwayRadio.getLastRds());
        }

        btnSrcRadio.setOnClickListener(v -> {
            tvActive.setText("FM radio");
            selectAudioSource(btnSrcRadio);
            lastMediaWasRadio = true;
            if (!isRadioPlaying) {
                toggleRadio();
            } else if (tvPreset != null) {
                tvPreset.setText("Active tuner");
            }
        });

        View btnRouteBt = viewAudio.findViewById(R.id.btnAudioRouteBluetooth);
        if (btnRouteBt != null) {
            btnRouteBt.setOnClickListener(v -> switchAudioRoute(AudioRouteSwitcher.Route.BLUETOOTH));
        }
        View btnRouteCp = viewAudio.findViewById(R.id.btnAudioRouteCarPlay);
        if (btnRouteCp != null) {
            btnRouteCp.setOnClickListener(v -> switchAudioRoute(AudioRouteSwitcher.Route.CARPLAY));
        }
        syncAudioRouteUi();

        if (btnRadioPlay != null) {
            btnRadioPlay.setOnClickListener(v -> toggleRadio());

            // Long press to open full tuner app if user explicitly wants full-screen controls
            btnRadioPlay.setOnLongClickListener(v -> {
                launchRadioApp();
                return true;
            });
        }

        // Tap frequency readout to open full tuner app
        if (tvFreq != null) {
            tvFreq.setOnClickListener(v -> launchRadioApp());
        }
        View openRadio = viewAudio.findViewById(R.id.btnOpenRadioApp);
        if (openRadio != null) openRadio.setOnClickListener(v -> launchRadioApp());

        // Transport mirrors the Home now-playing tile.
        viewAudio.findViewById(R.id.btnAudioPrev).setOnClickListener(v -> {
            if (lastMediaWasRadio && topwayRadio != null && TopwayRadio.isAvailable()) {
                topwayRadio.seek(false);
            } else {
                MediaSyncService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            }
        });
        viewAudio.findViewById(R.id.btnAudioNext).setOnClickListener(v -> {
            if (lastMediaWasRadio && topwayRadio != null && TopwayRadio.isAvailable()) {
                topwayRadio.seek(true);
            } else {
                MediaSyncService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_NEXT);
            }
        });
        viewAudio.findViewById(R.id.btnAudioPlayPause).setOnClickListener(v -> {
            if (btnMediaPlayPause != null) btnMediaPlayPause.performClick();
        });

        viewAudio.findViewById(R.id.btnSrcSpotify).setOnClickListener(v -> {
            tvActive.setText("Spotify");
            selectAudioSource(btnSrcSpotify);
            if (!launchAppPackage("com.spotify.music")) {
                try {
                    Intent musicIntent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC);
                    musicIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(musicIntent);
                    notifier.show(Notifier.Kind.CAUTION, "Spotify isn't installed", "Opened the media player");
                } catch (Exception e) {
                    notifier.show(Notifier.Kind.CAUTION, "Spotify isn't installed", "Open Apps to choose an audio player");
                }
            }
        });

        viewAudio.findViewById(R.id.btnSrcBluetooth).setOnClickListener(v -> {
            tvActive.setText("Phone · Bluetooth");
            selectAudioSource(btnSrcBluetooth);
            if (!isPhoneLinkActive()) {
                notifier.show(Notifier.Kind.CAUTION, "No phone connected", "Pair or reconnect a phone to stream audio");
                showDeviceSelectorDialog(false);
            } else if (carPlayLinked) {
                switchAudioRoute(AudioRouteSwitcher.Route.BLUETOOTH);
            } else if (TwCarData.isAvailable()) {
                lastMediaWasRadio = false;
                stopRadioSilently();
                MediaSyncService.openTopwayBtMusic(this);
                notifier.show(Notifier.Kind.INFO, "Bluetooth audio");
            } else {
                lastMediaWasRadio = false;
                notifier.show(Notifier.Kind.INFO, "Bluetooth audio");
            }
        });

        viewAudio.findViewById(R.id.btnSrcUsb).setOnClickListener(v -> {
            tvActive.setText("USB");
            selectAudioSource(btnSrcUsb);
            String[] usbPackages = {"com.tw.music", "com.ts.music", "com.microntek.music", "com.syu.music", "com.android.music", "com.android.musicfx"};
            for (String pkg : usbPackages) {
                if (launchAppPackage(pkg)) return;
            }
            try {
                Intent musicIntent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC);
                musicIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(musicIntent);
                notifier.show(Notifier.Kind.CAUTION, "USB player not found", "Opened the default music app");
            } catch (Exception e) {
                notifier.show(Notifier.Kind.CAUTION, "No USB music player found");
            }
        });

        View btnScanDown = viewAudio.findViewById(R.id.btnRadioScanDown);
        btnScanDown.setOnClickListener(v -> {
            try {
                if (isRadioPlaying && topwayRadio != null && TopwayRadio.isAvailable()) {
                    topwayRadio.step(false);
                    return;
                }
                int current = TopwayRadio.parseMhzToTenKhz(tvFreq.getText().toString());
                if (current < 0) current = prefHelper.getRadioFreqTenKhz();
                int next = Math.max(TopwayRadio.FM_MIN_10KHZ, current - 10);
                prefHelper.setRadioFreqTenKhz(next);
                String freqStr = TopwayRadio.formatTenKhzToMhz(next);
                tvFreq.setText(freqStr);
            } catch (Exception ignored) {}
        });
        btnScanDown.setOnLongClickListener(v -> {
            if (topwayRadio != null && TopwayRadio.isAvailable()) {
                topwayRadio.seek(false);
                notifier.show(Notifier.Kind.INFO, "Seeking previous station");
                return true;
            }
            return false;
        });

        View btnScanUp = viewAudio.findViewById(R.id.btnRadioScanUp);
        btnScanUp.setOnClickListener(v -> {
            try {
                if (isRadioPlaying && topwayRadio != null && TopwayRadio.isAvailable()) {
                    topwayRadio.step(true);
                    return;
                }
                int current = TopwayRadio.parseMhzToTenKhz(tvFreq.getText().toString());
                if (current < 0) current = prefHelper.getRadioFreqTenKhz();
                int next = Math.min(TopwayRadio.FM_MAX_10KHZ, current + 10);
                prefHelper.setRadioFreqTenKhz(next);
                String freqStr = TopwayRadio.formatTenKhzToMhz(next);
                tvFreq.setText(freqStr);
            } catch (Exception ignored) {}
        });
        btnScanUp.setOnLongClickListener(v -> {
            if (topwayRadio != null && TopwayRadio.isAvailable()) {
                topwayRadio.seek(true);
                notifier.show(Notifier.Kind.INFO, "Seeking next station");
                return true;
            }
            return false;
        });
    }

    private void setupAppsWidgets() {
        GridView gvApps = viewApps.findViewById(R.id.gvApps);
        EditText etSearch = viewApps.findViewById(R.id.etSearchApps);
        View btnClear = viewApps.findViewById(R.id.btnClearAppSearch);
        View btnReset = viewApps.findViewById(R.id.btnResetAppSearch);

        appsAdapter = new AppsGridAdapter(this, new ArrayList<>(), bgExecutor);
        gvApps.setAdapter(appsAdapter);

        appsAdapter.setOnAppClickListener(this::onAppItemClicked);
        gvApps.setOnItemClickListener((parent, view, position, id) -> onAppItemClicked(appsAdapter.getItem(position)));

        View.OnClickListener clearAction = v -> {
            if (etSearch != null) etSearch.setText("");
        };
        if (btnClear != null) btnClear.setOnClickListener(clearAction);
        if (btnReset != null) btnReset.setOnClickListener(clearAction);

        appsLoaded = false;
        updateAppsEmptyState("");
        loadInstalledAppsAsync();

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s != null ? s.toString() : "";
                if (btnClear != null) btnClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (appsAdapter != null) {
                    appsAdapter.filter(q);
                }
                updateAppsEmptyState(q);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void updateAppsEmptyState(String query) {
        if (viewApps == null) return;
        View emptyBox = viewApps.findViewById(R.id.appsEmptyState);
        TextView tvTitle = viewApps.findViewById(R.id.tvAppsEmptyTitle);
        View btnReset = viewApps.findViewById(R.id.btnResetAppSearch);
        if (emptyBox == null) return;
        int count = appsAdapter != null ? appsAdapter.getCount() : 0;
        if (count > 0) {
            emptyBox.setVisibility(View.GONE);
            return;
        }
        emptyBox.setVisibility(View.VISIBLE);
        String trimmed = query != null ? query.trim() : "";
        if (!appsLoaded) {
            if (tvTitle != null) tvTitle.setText("Loading apps…");
            if (btnReset != null) btnReset.setVisibility(View.GONE);
        } else if (!trimmed.isEmpty()) {
            if (tvTitle != null) tvTitle.setText("No apps match \"" + trimmed + "\"");
            if (btnReset != null) btnReset.setVisibility(View.VISIBLE);
        } else {
            if (tvTitle != null) tvTitle.setText("No installed apps found");
            if (btnReset != null) btnReset.setVisibility(View.GONE);
        }
    }

    private void onAppItemClicked(AppInfo app) {
        if (app == null) return;
        boolean launched = launchApp(app);
        if (!launched) {
            notifier.show(Notifier.Kind.ALERT, "Can't open " + app.getLabel(), "The app may be disabled or uninstalled");
            loadInstalledAppsAsync();
        }
    }

    private BroadcastReceiver packageReceiver;
    private final java.util.concurrent.ConcurrentHashMap<String, String> appLabelCache = new java.util.concurrent.ConcurrentHashMap<>();
    private static final String MISSING_LABEL = "";
    private final Runnable reloadAppsDebounced = this::loadInstalledAppsAsync;

    /** Invalidates label/icon caches and reloads the app grid (debounced) when packages change. */
    private void registerPackageReceiver() {
        if (packageReceiver != null) return;
        packageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String pkg = intent != null && intent.getData() != null ? intent.getData().getSchemeSpecificPart() : null;
                if (pkg != null && !pkg.isEmpty()) {
                    appLabelCache.remove(pkg);
                } else {
                    appLabelCache.clear();
                }
                if (appsAdapter != null) {
                    appsAdapter.invalidatePackage(pkg);
                    clockHandler.removeCallbacks(reloadAppsDebounced);
                    clockHandler.postDelayed(reloadAppsDebounced, 300L);
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme("package");
        try {
            registerReceiver(packageReceiver, filter);
        } catch (Exception ignored) {}
    }

    private void loadInstalledAppsAsync() {
        if (bgExecutor.isShutdown()) return;
        bgExecutor.execute(() -> {
            final List<AppInfo> apps = loadInstalledApps();
            runOnUiThread(() -> {
                if (!isFinishing() && appsAdapter != null) {
                    appsLoaded = true;
                    appsAdapter.updateData(apps);
                    EditText et = viewApps != null ? viewApps.findViewById(R.id.etSearchApps) : null;
                    updateAppsEmptyState(et != null && et.getText() != null ? et.getText().toString() : "");
                }
            });
        });
    }

    private static final String[] SETTINGS_GROUPS = {"Phone", "Navigation", "Audio", "Display", "Look", "Advanced", "About"};
    private static final int[] SETTINGS_GROUP_IDS = {
            R.id.setGrpPhone, R.id.setGrpNavigation, R.id.setGrpAudio,
            R.id.setGrpDisplay, R.id.setGrpLook, R.id.setGrpAdvanced, R.id.setGrpAbout
    };
    private static final int[] SETTINGS_PAGE_IDS = {
            R.id.setPagePhone, R.id.setPageNavigation, R.id.setPageAudio,
            R.id.setPageDisplay, R.id.setPageLook, R.id.setPageAdvanced, R.id.setPageAbout
    };
    private final android.util.SparseArray<View> settingsViewCache = new android.util.SparseArray<>();

    private void setupSetupWidgets() {
        for (int i = 0; i < SETTINGS_GROUPS.length; i++) {
            final String key = SETTINGS_GROUPS[i];
            View item = settingsView(SETTINGS_GROUP_IDS[i]);
            if (item != null) item.setOnClickListener(v -> showSettingsGroup(key));
        }
        showSettingsGroup(getSharedPreferences("ad_display", MODE_PRIVATE).getString("settings_group", "Phone"));

        // Phone and CarPlay
        btnSelectDriverPhone = settingsView(R.id.tvSetDriverPhone);
        String driver = getDeviceNameFromAddress(prefHelper.getSelectedDriverDevice());
        if (driver != null) btnSelectDriverPhone.setText(driver);
        onSettingsRow(R.id.rowSetDriverPhone, () -> showDeviceSelectorDialog(false));
        btnSelectCarPlayApp = settingsView(R.id.tvSetCarPlayApp);
        btnSelectCarPlayApp.setText(carPlayAppName());
        onSettingsRow(R.id.rowSetCarPlayApp, this::showCarPlayPicker);
        androidx.appcompat.widget.SwitchCompat swAuto = settingsView(R.id.switchSetAutoOpen);
        swAuto.setChecked(isAutoOpenCarPlay());
        onSettingsRow(R.id.rowSetAutoOpen, () -> {
            boolean next = !isAutoOpenCarPlay();
            getSharedPreferences("ad_display", MODE_PRIVATE).edit().putBoolean("auto_carplay", next).apply();
            swAuto.setChecked(next);
            if (viewCarPlay != null) {
                androidx.appcompat.widget.SwitchCompat other = viewCarPlay.findViewById(R.id.switchAutoOpen);
                if (other != null) other.setChecked(next);
            }
        });

        // Navigation
        btnSelectMapApp = settingsView(R.id.tvSetMapApp);
        btnSelectMapApp.setText(prefHelper.getMapName());
        onSettingsRow(R.id.rowSetMapApp, this::showMapPicker);
        onSettingsRow(R.id.rowSetGps, () -> {
            if (gpsManager != null) gpsManager.start();
            notifier.show(Notifier.Kind.INFO, "GPS restarted");
        });
        androidx.appcompat.widget.SwitchCompat swWeather = settingsView(R.id.switchSetOnlineWeather);
        if (swWeather != null) {
            swWeather.setChecked(prefHelper.isOnlineWeatherAllowed() && prefHelper.isAutoWeatherEnabled());
            onSettingsRow(R.id.rowSetOnlineWeather, () -> {
                boolean next = !(prefHelper.isOnlineWeatherAllowed() && prefHelper.isAutoWeatherEnabled());
                prefHelper.setOnlineWeatherAllowed(next);
                prefHelper.setAutoWeatherEnabled(next);
                swWeather.setChecked(next);
                if (next && thermometerWatcher != null) {
                    thermometerWatcher.triggerImmediateLocationWeatherSync();
                    notifier.show(Notifier.Kind.OK, "Online GPS weather enabled");
                } else {
                    if (thermometerWatcher != null) thermometerWatcher.disableWeather();
                    notifier.show(Notifier.Kind.INFO, "Online GPS weather disabled");
                }
            });
        }

        // Audio
        btnSelectRadioApp = settingsView(R.id.tvSetRadioApp);
        btnSelectRadioApp.setText(prefHelper.getRadioName());
        onSettingsRow(R.id.rowSetRadioApp, this::showRadioPicker);
        onSettingsRow(R.id.rowSetEqualiser, this::openAudioEqualizer);
        refreshMediaAccessRow();
        onSettingsRow(R.id.rowSetMediaAccess, this::openMediaAccessSettings);

        // Display
        androidx.appcompat.widget.SwitchCompat swNight = settingsView(R.id.switchSetNight);
        // toggleTheme() recreates the activity; restoring saved state would put the old value back.
        swNight.setSaveEnabled(false);
        swNight.setChecked(isNightTheme());
        onSettingsRow(R.id.rowSetNight, this::toggleTheme);
        androidx.appcompat.widget.SwitchCompat swAutoNight = settingsView(R.id.switchSetAutoNight);
        swAutoNight.setSaveEnabled(false);
        boolean auto = THEME_AUTO.equals(themeMode());
        swAutoNight.setChecked(auto);
        TextView tvAuto = settingsView(R.id.tvSetAutoNight);
        tvAuto.setText(auto ? autoThemeDetail() : "Night at sunset, Day at sunrise");
        onSettingsRow(R.id.rowSetAutoNight, this::toggleAutoTheme);
        View kmh = settingsView(R.id.segUnitKmh);
        View mph = settingsView(R.id.segUnitMph);
        kmh.setOnClickListener(v -> { if (isMph()) toggleSpeedUnit(); });
        mph.setOnClickListener(v -> { if (!isMph()) toggleSpeedUnit(); });
        onSettingsRow(R.id.rowSetUnits, this::toggleSpeedUnit);
        updateUnitSegment();
        View tempC = settingsView(R.id.segTempC);
        View tempF = settingsView(R.id.segTempF);
        if (tempC != null) tempC.setOnClickListener(v -> { if (isTempFahrenheit()) toggleTempUnit(); });
        if (tempF != null) tempF.setOnClickListener(v -> { if (!isTempFahrenheit()) toggleTempUnit(); });
        onSettingsRow(R.id.rowSetTempUnits, this::toggleTempUnit);
        updateTempUnitSegment();
        androidx.appcompat.widget.SwitchCompat swClock = settingsView(R.id.switchSetClock);
        swClock.setChecked(is24HourClock());
        updateClockDetail();
        onSettingsRow(R.id.rowSetClock, () -> {
            getSharedPreferences("ad_display", MODE_PRIVATE).edit().putBoolean("clock_24", !is24HourClock()).apply();
            swClock.setChecked(is24HourClock());
            updateClockDetail();
            rescheduleClockTick();
        });
        refreshAcOverlayRow();
        onSettingsRow(R.id.rowSetAcOverlay, this::handleAcOverlayRowClick);
        onSettingsRow(R.id.rowSetDisableFactoryAc,
                () -> FactoryAcTestController.showDialog(this, skin, notifier));

        // Advanced
        onSettingsRow(R.id.rowSetFactory, this::openFactorySettings);
        onSettingsRow(R.id.rowSetAndroid, () -> {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                notifier.show(Notifier.Kind.ALERT, "Can't open Android settings");
            }
        });
        onSettingsRow(R.id.rowSetBluetooth, () -> showDeviceSelectorDialog(false));
        onSettingsRow(R.id.rowSetRestart, () -> {
            saveActiveTabForRecreate();
            recreate();
        });
        onSettingsRow(R.id.rowSetReport, () -> reportController.show(thermometerWatcher != null && thermometerWatcher.hasReading()));
        onSettingsRow(R.id.rowSetButtonTest, this::showButtonTestDialog);
        // About is filled by refreshAbout() each time it is opened.
    }

    @SuppressWarnings("unchecked")
    private <T extends View> T settingsView(int id) {
        if (viewSetup == null || id == 0) return null;
        View cached = settingsViewCache.get(id);
        if (cached != null) return (T) cached;
        View found = viewSetup.findViewById(id);
        if (found != null) settingsViewCache.put(id, found);
        return (T) found;
    }

    private void onSettingsRow(int id, Runnable action) {
        View row = settingsView(id);
        if (row == null) return;
        row.setOnClickListener(v -> action.run());
    }

    private void showSettingsGroup(String key) {
        settingsGroup = key;
        getSharedPreferences("ad_display", MODE_PRIVATE).edit().putString("settings_group", key).apply();
        for (int i = 0; i < SETTINGS_GROUPS.length; i++) {
            String k = SETTINGS_GROUPS[i];
            View item = settingsView(SETTINGS_GROUP_IDS[i]);
            View page = settingsView(SETTINGS_PAGE_IDS[i]);
            boolean on = k.equals(key);
            if (on && page == null && "Look".equals(k)) page = inflateLookPage();
            if (item != null) {
                item.setSelected(on);
                ((TextView) item).setTypeface(on ? fontSemibold() : fontMedium());
            }
            if (page != null) page.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        android.widget.ScrollView contentScroll = settingsView(R.id.settingsContentScroll);
        if (contentScroll != null) contentScroll.scrollTo(0, 0);
        if ("About".equals(key)) refreshAbout();
    }

    private String lastLocationText = "";
    private boolean aboutLoading;

    /** Reads the About facts on a background thread and lists them under their headings. */
    private void refreshAbout() {
        if (aboutLoading || settingsView(R.id.aboutList) == null) return;
        aboutLoading = true;
        final AboutInfo.Live live = new AboutInfo.Live();
        live.phone = tvHeaderBluetooth != null ? String.valueOf(tvHeaderBluetooth.getText()) : "";
        live.temperature = tvWeatherText != null ? String.valueOf(tvWeatherText.getText()) : "";
        live.location = lastLocationText;
        if (gpsManager != null) {
            switch (gpsManager.getGpsState()) {
                case FIX: live.gps = "has a fix"; break;
                case SEARCHING: live.gps = "searching for satellites"; break;
                case PROVIDER_OFF: live.gps = "location is off"; break;
                default: live.gps = "no location permission"; break;
            }
        }
        live.carPlayPackage = prefHelper.getCarPlayPackage();
        live.mapPackage = prefHelper.getMapPackage();
        live.radioPackage = prefHelper.getRadioPackage();
        final Context app = getApplicationContext();
        new Thread(() -> {
            List<AboutInfo.Section> collected = null;
            try {
                if (CarPlayLink.isActive()) {
                    live.phone = live.phone + " · " + AboutInfo.or(CarPlayLink.kind(), "CarPlay") + " linked";
                }
                collected = AboutInfo.collect(app, live);
            } catch (Throwable ignored) {
            }
            final List<AboutInfo.Section> sections = collected;
            runOnUiThread(() -> {
                aboutLoading = false;
                LinearLayout list = settingsView(R.id.aboutList);
                if (isFinishing() || list == null || sections == null) return;
                list.removeAllViews();
                LayoutInflater inflater = getLayoutInflater();
                for (AboutInfo.Section section : sections) {
                    TextView heading = (TextView) inflater.inflate(R.layout.item_about_heading, list, false);
                    heading.setText(section.title);
                    list.addView(heading);
                    for (AboutInfo.Row row : section.rows) {
                        View v = inflater.inflate(R.layout.item_about_row, list, false);
                        ((ImageView) v.findViewById(R.id.aboutIcon)).setImageResource(row.icon);
                        ((TextView) v.findViewById(R.id.aboutTitle)).setText(row.title);
                        TextView detail = v.findViewById(R.id.aboutDetail);
                        detail.setText(row.detail);
                        if (row.detailId != 0) detail.setId(row.detailId);
                        list.addView(v);
                    }
                }
                if (skin != null) skin.apply(list);
            });
        }, "AboutInfo").start();
    }

    private void updateUnitSegment() {
        if (viewSetup == null) return;
        boolean mph = isMph();
        TextView kmh = settingsView(R.id.segUnitKmh);
        TextView mphView = settingsView(R.id.segUnitMph);
        TextView detail = settingsView(R.id.tvSetUnits);
        kmh.setSelected(!mph);
        mphView.setSelected(mph);
        detail.setText(mph ? "Miles per hour (mph)" : "Kilometres per hour (km/h)");
    }

    private boolean isTempFahrenheit() {
        if (prefHelper.isTempFahrenheitSet()) return prefHelper.isTempFahrenheit();
        return isMph();
    }

    private void updateTempUnitSegment() {
        if (viewSetup == null) return;
        boolean fahr = isTempFahrenheit();
        TextView segC = settingsView(R.id.segTempC);
        TextView segF = settingsView(R.id.segTempF);
        TextView detail = settingsView(R.id.tvSetTempUnits);
        if (segC != null) segC.setSelected(!fahr);
        if (segF != null) segF.setSelected(fahr);
        if (detail != null) detail.setText(fahr ? "Degrees Fahrenheit (°F)" : "Degrees Celsius (°C)");
    }

    private void toggleTempUnit() {
        boolean next = !isTempFahrenheit();
        prefHelper.setTempFahrenheit(next);
        updateTempUnitSegment();
        if (thermometerWatcher != null) {
            thermometerWatcher.setUseFahrenheit(next);
        }
        notifier.show(Notifier.Kind.INFO, "Temperature set to " + (next ? "°F" : "°C"));
    }

    private void refreshMediaAccessRow() {
        TextView detail = settingsView(R.id.tvSetMediaAccess);
        if (detail == null) return;
        if (NotificationAccess.isGranted(this)) {
            detail.setText("Allowed · showing live track info and album art");
        } else {
            detail.setText("Off · tap to grant notification access");
        }
    }

    private void openMediaAccessSettings() {
        Intent settings = NotificationAccess.createSettingsIntent(this);
        if (settings != null) {
            try {
                startActivity(settings);
                return;
            } catch (Exception ignored) {}
        }
        new AlertDialog.Builder(this)
                .setTitle("Notification access")
                .setMessage("This head unit doesn't expose Notification Access in Settings.\n\nFrom a computer connected via ADB, run:\n\n"
                        + NotificationAccess.adbGrantCommand(this))
                .setPositiveButton("Close", null)
                .show();
    }

    private void refreshAcOverlayRow() {
        TextView detail = settingsView(R.id.tvSetAcOverlay);
        androidx.appcompat.widget.SwitchCompat sw = settingsView(R.id.switchSetAcOverlay);
        boolean enabled = prefHelper.isAcHudEnabled();
        boolean permitted = AcOverlayService.canDrawOverlays(this);
        if (sw != null) sw.setChecked(enabled && permitted);
        if (detail == null) return;
        if (!enabled) {
            detail.setText("Off · tap to enable ApexDrive AC climate HUD");
        } else if (permitted) {
            String err = AcOverlayService.getLastError();
            detail.setText(err.isEmpty()
                    ? "Active over all apps (including CarPlay)"
                    : "Overlay issue: " + err);
        } else {
            detail.setText("In ApexDrive only · tap to allow over CarPlay & all apps");
        }
    }

    private void handleAcOverlayRowClick() {
        if (!AcOverlayService.canDrawOverlays(this)) {
            prefHelper.setAcHudEnabled(true);
            Intent perm = AcOverlayService.createOverlayPermissionIntent(this);
            if (perm != null) {
                try {
                    notifier.show(Notifier.Kind.INFO, "Allow Display over other apps",
                            "Turn on ApexDrive so AC HUD works over CarPlay");
                    startActivity(perm);
                    return;
                } catch (Exception ignored) {}
            }
            new AlertDialog.Builder(this)
                    .setTitle("Display over other apps")
                    .setMessage("This head unit doesn't expose the overlay permission screen.\n\nFrom a computer via ADB, run:\n\n"
                            + AcOverlayService.adbGrantCommand(this))
                    .setPositiveButton("Close", null)
                    .show();
            return;
        }
        boolean next = !prefHelper.isAcHudEnabled();
        prefHelper.setAcHudEnabled(next);
        if (next) {
            AcOverlayService.start(this);
            notifier.show(Notifier.Kind.OK, "System-wide AC HUD enabled", "Shows over CarPlay and all apps");
        } else {
            AcOverlayService.stop(this);
            hideAcHud();
            notifier.show(Notifier.Kind.INFO, "ApexDrive AC HUD disabled");
        }
        refreshAcOverlayRow();
    }

    private boolean is24HourClock() {
        return getSharedPreferences("ad_display", MODE_PRIVATE)
                .getBoolean("clock_24", android.text.format.DateFormat.is24HourFormat(this));
    }

    private void updateClockDetail() {
        TextView detail = settingsView(R.id.tvSetClock);
        if (detail != null) detail.setText(is24HourClock() ? "Shows 17:30" : "Shows 5:30 PM");
    }

    private boolean isMph() {
        return PreferenceHelper.UNIT_MPH.equals(prefHelper.getSpeedUnit());
    }

    private android.graphics.drawable.Drawable skinBackground(int res) {
        return skin != null && skin.isActive() ? skin.background(res) : ContextCompat.getDrawable(this, res);
    }

    private void toggleSpeedUnit() {
        String next = isMph() ? PreferenceHelper.UNIT_KMH : PreferenceHelper.UNIT_MPH;
        prefHelper.setSpeedUnit(next);
        updateUnitSegment();
        if (tvSpeedUnit != null) tvSpeedUnit.setText(next.toLowerCase(Locale.US));
        if (speedGauge != null) speedGauge.setUnit(PreferenceHelper.UNIT_MPH.equals(next));
        if (gpsManager != null) {
            gpsManager.setUseMph(PreferenceHelper.UNIT_MPH.equals(next));
        }
        notifier.show(Notifier.Kind.INFO, "Speedometer set to " + next);
    }

    private void resetTrip() {
        if (gpsManager != null) {
            final double prevDistMeters = gpsManager.getTripDistanceMeters();
            final long prevMovingMillis = gpsManager.getTripMovingMillis();
            gpsManager.resetTrip();
            String distText = isMph() ? "Trip 0.0 mi" : "Trip 0.0 km";
            if (tvTripDistance != null) tvTripDistance.setText(distText);
            if (tvTripTime != null) tvTripTime.setText("0 min");
            if (tvNavTripDist != null) tvNavTripDist.setText(distText);
            if (tvNavTripDuration != null) tvNavTripDuration.setText("0 min");
            lastTripDistText = distText;
            lastTripDurationText = "0 min";
            if (prevDistMeters > 0.0 || prevMovingMillis > 0L) {
                notifier.show(Notifier.Kind.OK, "Trip reset", null, "Undo", () -> {
                    if (gpsManager != null) {
                        gpsManager.restoreTrip(prevDistMeters, prevMovingMillis);
                        notifier.show(Notifier.Kind.INFO, "Trip restored");
                    }
                });
            } else {
                notifier.show(Notifier.Kind.OK, "Trip reset");
            }
        }
    }

    private void showButtonTestDialog() {
        if (isFinishing()) return;
        if (activeButtonMonitor != null) {
            activeButtonMonitor.stop();
            activeButtonMonitor = null;
        }

        int pad = dp(16);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, pad / 2);

        TextView tvStatus = new TextView(this);
        tvStatus.setText("Starting button & MCU monitor...");
        tvStatus.setTextSize(15);
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        layout.addView(tvStatus);

        TextView tvLog = new TextView(this);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextSize(12);
        tvLog.setTextIsSelectable(true);
        tvLog.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(260));
        scrollLp.topMargin = dp(10);
        scroll.setLayoutParams(scrollLp);
        scroll.addView(tvLog);
        layout.addView(scroll);

        final CarButtonMonitor monitor = new CarButtonMonitor(this, (statusLine, liveLog) -> {
            if (isFinishing()) return;
            tvStatus.setText(statusLine);
            tvLog.setText(liveLog);
        });
        activeButtonMonitor = monitor;

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Test car buttons (live)")
                .setView(layout)
                .setPositiveButton("Save report", null)
                .setNeutralButton("Reset 3s baseline", null)
                .setNegativeButton("Close", (d, w) -> {
                    java.io.File saved = monitor.saveReport();
                    if (saved != null) {
                        notifier.show(Notifier.Kind.OK, "Button report saved", saved.getName());
                    }
                })
                .create();

        dialog.setOnShowListener(d -> {
            Button btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (btnSave != null) {
                btnSave.setOnClickListener(v -> {
                    java.io.File saved = monitor.saveReport();
                    if (saved != null) {
                        notifier.show(Notifier.Kind.OK, "Saved " + saved.getName(), saved.getAbsolutePath());
                    } else {
                        notifier.show(Notifier.Kind.ALERT, "Could not save button report");
                    }
                });
            }
            Button btnReset = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (btnReset != null) {
                btnReset.setOnClickListener(v -> monitor.resetBaseline());
            }

            monitor.start();
        });

        dialog.setOnKeyListener((d, keyCode, event) -> {
            monitor.recordKeyEvent(event);
            // Let Back close the dialog; consume media/hardware keys while testing.
            return keyCode != KeyEvent.KEYCODE_BACK;
        });

        dialog.setOnDismissListener(d -> {
            monitor.stop();
            if (activeButtonMonitor == monitor) {
                activeButtonMonitor = null;
            }
        });

        dialog.show();
    }

    private void openFactorySettings() {
        new AlertDialog.Builder(this)
                .setTitle("Open factory settings?")
                .setMessage("These are the head unit's own setup screens. Wrong values can stop the radio, camera or steering wheel buttons working.")
                .setPositiveButton("Open", (dialog, which) -> {
                    String[] factoryIntents = {
                            "com.ts.factory",
                            "com.microntek.factorysettings",
                            "com.syu.settings",
                            "com.android.settings"
                    };
                    for (String pkg : factoryIntents) {
                        if (launchAppPackage(pkg)) return;
                    }
                    try {
                        startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception e) {
                        notifier.show(Notifier.Kind.ALERT, "Can't open Android settings");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openAudioEqualizer() {
        String[] eqPackages = {
                "com.tw.eq",
                "com.ts.eq",
                "com.microntek.eq",
                "com.syu.eq",
                "com.android.sound"
        };
        for (String pkg : eqPackages) {
            if (launchAppPackage(pkg)) return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            notifier.show(Notifier.Kind.CAUTION, "No equalizer app found");
        }
    }

    private void openBluetoothManager() {
        if (btWatcher != null) {
            btWatcher.forceRefresh();
        }
        String[] btPackages = {
                "com.tw.bt",
                "com.allwinner.bluetooth",
                "com.goc.bluetooth",
                "com.android.ecar",
                "com.microntek.bluetooth",
                "com.ts.bt",
                "com.syu.bt",
                "com.forfan.bt",
                "cn.manstep.phonemirrorbox",
                "com.android.bluetooth"
        };
        for (String pkg : btPackages) {
            if (launchAppPackage(pkg)) return;
        }
        // Unknown firmware: look for the head unit's own Bluetooth phone app by its name.
        String found = findHeadUnitBluetoothApp();
        if (found != null && launchAppPackage(found)) return;
        // Android's Bluetooth settings page crashes ("Settings keeps stopping") on a unit
        // without a Bluetooth adapter, so check first.
        if (BluetoothAdapter.getDefaultAdapter() == null) {
            notifier.show(Notifier.Kind.ALERT, "No Bluetooth on this head unit", "Phone settings need Bluetooth");
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            notifier.show(Notifier.Kind.ALERT, "Can't open Bluetooth settings", "Open them from the head unit's own menu");
        }
    }

    /**
     * Finds a launcher app that looks like the head unit's Bluetooth phone app, such as one
     * labelled "Bluetooth" or "BT". Android's own Settings is skipped: its Bluetooth page
     * can't pair phones through the head unit's Bluetooth module.
     */
    private String findHeadUnitBluetoothApp() {
        try {
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : getPackageManager().queryIntentActivities(main, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || pkg.equals("com.android.settings")) continue;
                String label = String.valueOf(ri.loadLabel(getPackageManager())).trim().toLowerCase(Locale.US);
                String p = pkg.toLowerCase(Locale.US);
                if (label.contains("bluetooth") || label.equals("bt") || label.startsWith("bt ")
                        || label.contains("蓝牙") || p.contains("bluetooth") || p.endsWith(".bt")) {
                    return pkg;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private interface AppPickerCallback {
        void onSelected(String packageName, String cleanName);
    }

    /**
     * Loads launcher app names off the main thread (skipping icon decoding) and displays an
     * AlertDialog with installed apps listed ahead of uninstalled presets (B-07).
     */
    private void showAppPickerDialog(final String title, final List<AppPickerList.Entry> knownPresets,
                                     final AppPickerCallback onSelected) {
        final Context appCtx = getApplicationContext();
        final String selfPkg = getPackageName();
        if (bgExecutor.isShutdown()) return;
        bgExecutor.execute(() -> {
            List<AppPickerList.Entry> installed = loadInstalledAppLabels(appCtx, selfPkg);
            final List<AppPickerList.Item> items = AppPickerList.build(knownPresets, installed);
            final String[] labels = AppPickerList.displayLabels(items);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                new AlertDialog.Builder(this)
                        .setTitle(title)
                        .setItems(labels, (dialog, which) -> {
                            AppPickerList.Item picked = items.get(which);
                            onSelected.onSelected(picked.packageName, picked.cleanName);
                        })
                        .show();
            });
        });
    }

    private static List<AppPickerList.Entry> loadInstalledAppLabels(Context context, String selfPkg) {
        List<AppPickerList.Entry> list = new ArrayList<>();
        try {
            PackageManager pm = context.getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(selfPkg)) continue;
                    String label = String.valueOf(ri.loadLabel(pm));
                    list.add(new AppPickerList.Entry(label, pkg));
                }
            }
        } catch (Exception ignored) {}
        return list;
    }

    private void showCarPlayPicker() {
        List<AppPickerList.Entry> known = new ArrayList<>();
        known.add(new AppPickerList.Entry("DiPlay (Open-Source)", "com.shihab.diplay"));
        known.add(new AppPickerList.Entry("TLink / Zlink 5.3 (Factory)", "com.zjinnova.zlink"));
        known.add(new AppPickerList.Entry("Zlink (Default)", "com.zlink.carplay"));
        known.add(new AppPickerList.Entry("SpeedPlay", "com.speedplay.carplay"));
        known.add(new AppPickerList.Entry("AutoKit", "cn.manstep.phonemirrorbox"));
        showAppPickerDialog("Select CarPlay / Phone Bridge App", known, this::saveCarPlayApp);
    }

    private void saveCarPlayApp(String pkg, String name) {
        prefHelper.setCarPlayPackage(pkg);
        prefHelper.setCarPlayName(name);
        if (btnSelectCarPlayApp != null) {
            btnSelectCarPlayApp.setText(name);
        }
        if (tvCarPlayProtocol != null) {
            tvCarPlayProtocol.setText(name);
        }
        notifier.show(Notifier.Kind.OK, "CarPlay app set", name);
    }

    private void showRadioPicker() {
        List<AppPickerList.Entry> known = new ArrayList<>();
        known.add(new AppPickerList.Entry("Radio", "com.tw.radio"));
        known.add(new AppPickerList.Entry("Allwinner Radio", "com.allwinner.radio"));
        known.add(new AppPickerList.Entry("SYU Radio", "com.syu.radio"));
        known.add(new AppPickerList.Entry("TopWay Radio", "com.ts.radio"));
        known.add(new AppPickerList.Entry("Microntek Radio", "com.microntek.radio"));
        known.add(new AppPickerList.Entry("Android Radio Tuner", "com.android.radio"));
        known.add(new AppPickerList.Entry("Car FM Tuner", "com.car.radio"));
        showAppPickerDialog("Select Radio Tuner App", known, this::saveRadioApp);
    }

    private void saveRadioApp(String pkg, String name) {
        prefHelper.setRadioPackage(pkg);
        prefHelper.setRadioName(name);
        if (btnSelectRadioApp != null) {
            btnSelectRadioApp.setText(name);
        }
        notifier.show(Notifier.Kind.OK, "Radio app set", name);
    }

    private void launchRadioApp() {
        String configuredPkg = prefHelper.getRadioPackage();
        boolean launched = false;
        if (configuredPkg != null && !configuredPkg.isEmpty()) {
            launched = launchAppPackage(configuredPkg);
        }
        if (!launched) {
            String detectedPkg = findInstalledRadioPackage();
            if (detectedPkg != null) {
                prefHelper.setRadioPackage(detectedPkg);
                try {
                    ApplicationInfo ai = getPackageManager().getApplicationInfo(detectedPkg, 0);
                    prefHelper.setRadioName(getPackageManager().getApplicationLabel(ai).toString());
                } catch (Exception ignored) {}
                launched = launchAppPackage(detectedPkg);
            }
        }
        if (!launched) {
            notifier.show(Notifier.Kind.CAUTION, "No radio app found", "Choose your car's tuner app in Settings");
            showRadioPicker();
        }
    }

    private void showMapPicker() {
        List<AppPickerList.Entry> known = new ArrayList<>();
        known.add(new AppPickerList.Entry("OsmAnd+ Offline", "net.osmand.plus"));
        known.add(new AppPickerList.Entry("OsmAnd Standard", "net.osmand"));
        known.add(new AppPickerList.Entry("Organic Maps Offline", "app.organicmaps"));
        known.add(new AppPickerList.Entry("Maps.Me Offline", "com.mapswithme.maps.pro"));
        known.add(new AppPickerList.Entry("HERE WeGo Offline", "com.here.app.maps"));
        known.add(new AppPickerList.Entry("2GIS Navigation", "ru.dublgis.dgismobile"));
        known.add(new AppPickerList.Entry("Google Maps", "com.google.android.apps.maps"));
        known.add(new AppPickerList.Entry("Waze", "com.waze"));
        showAppPickerDialog("Select Navigation Map Engine", known, this::saveMapApp);
    }

    private void saveMapApp(String pkg, String name) {
        prefHelper.setMapPackage(pkg);
        prefHelper.setMapName(name);
        if (btnSelectMapApp != null) {
            btnSelectMapApp.setText(name);
        }
        TextView mapBadge = viewMaps != null ? viewMaps.findViewById(R.id.tvMapStatusBadge) : null;
        if (mapBadge != null) mapBadge.setText(name);
        notifier.show(Notifier.Kind.OK, "Map app set", name);
    }

    private String findInstalledRadioPackage() {
        PackageManager pm = getPackageManager();
        String[] knownRadioPackages = {
                "com.tw.radio",
                "com.allwinner.radio",
                "com.softwinner.radio",
                "com.syu.radio",
                "com.ts.radio",
                "com.microntek.radio",
                "com.microntek.fm",
                "com.android.radio",
                "com.car.radio",
                "com.car.fm",
                "com.autonavi.radio",
                "com.hct.radio",
                "com.xy.radio",
                "com.mediatek.radio",
                "com.nwd.radio",
                "com.yecon.radio",
                "com.forfan.radio",
                "com.sds.radio",
                "cn.flyaudio.radio",
                "com.roadrover.radio",
                "com.chaochuang.radio",
                "com.t3.radio",
                "com.dingwei.radio"
        };
        for (String pkg : knownRadioPackages) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }

        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);
        if (apps != null) {
            for (ResolveInfo info : apps) {
                String pkg = info.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                String label = info.loadLabel(pm).toString().toLowerCase(Locale.US);
                String pkgLower = pkg.toLowerCase(Locale.US);
                if (pkgLower.contains("radio") || pkgLower.contains("tuner") ||
                        label.contains("radio") || label.contains("fm tuner") || label.equals("fm")) {
                    return pkg;
                }
            }
        }
        return null;
    }

    private void initAcHud() {
        acHudOverlay = findViewById(R.id.acHudOverlay);
        if (acHudOverlay != null) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            android.view.ViewGroup.LayoutParams lp = acHudOverlay.getLayoutParams();
            if (lp != null) {
                lp.width = Math.min(dp(760), Math.max(dp(320), dm.widthPixels - dp(32)));
                acHudOverlay.setLayoutParams(lp);
            }
            tvAcDriverTemp = acHudOverlay.findViewById(R.id.tvAcDriverTemp);
            tvAcPassengerTemp = acHudOverlay.findViewById(R.id.tvAcPassengerTemp);
            tvAcModes = acHudOverlay.findViewById(R.id.tvAcModes);
            tvAcAirflow = acHudOverlay.findViewById(R.id.tvAcAirflow);
            acDriverZone = acHudOverlay.findViewById(R.id.acHudDriverZone);
            acPassengerZone = acHudOverlay.findViewById(R.id.acHudPassengerZone);
            acFanRow = acHudOverlay.findViewById(R.id.llAcFanBars);
            float barRadius = dp(6);
            for (int i = 0; i < AcOverlayService.FAN_BAR_IDS.length; i++) {
                View bar = acHudOverlay.findViewById(AcOverlayService.FAN_BAR_IDS[i]);
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setCornerRadius(barRadius);
                acFanBarDrawables[i] = gd;
                if (bar != null) bar.setBackground(gd);
            }
        }
        if (TwCarData.isAvailable() && prefHelper.isAcHudEnabled() && AcOverlayService.canDrawOverlays(this)) {
            AcOverlayService.start(this);
        }
        if (acHudOverlay == null || !TwCarData.isAvailable()) return;
        acHudOverlay.setOnClickListener(v -> hideAcHud());
        acBusListener = (id, arg1, arg2, obj) -> {
            if (id != SantaFeAcDecoder.ID_CAN_AC) return;
            final SantaFeAcDecoder.AcState state = SantaFeAcDecoder.decode(obj);
            if (state == null) return;
            runOnUiThread(() -> {
                if (isFinishing() || !prefHelper.isAcHudEnabled()) return;
                // When the system-wide overlay service is running, let it draw the single HUD.
                if (AcOverlayService.isActiveOverAllApps(MainActivity.this)) return;
                if (lastAcState != null && state.sameRaw(lastAcState)) return;
                lastAcState = state;
                showAcHud(state);
            });
        };
        TwBus.getInstance().addListener(acBusListener);
    }

    private void showAcHud(SantaFeAcDecoder.AcState s) {
        if (acHudOverlay == null || s == null) return;
        boolean fahr = isTempFahrenheit();

        if (tvAcModes != null) tvAcModes.setText(s.formatModes());
        if (tvAcAirflow != null) tvAcAirflow.setText(s.formatAirflowAndFan());
        if (s.powerOn) {
            if (acDriverZone != null) acDriverZone.setVisibility(View.VISIBLE);
            if (acPassengerZone != null) acPassengerZone.setVisibility(View.VISIBLE);
            if (acFanRow != null) acFanRow.setVisibility(View.VISIBLE);
            if (tvAcDriverTemp != null) tvAcDriverTemp.setText(s.formatDriverTemp(fahr));
            if (tvAcPassengerTemp != null) tvAcPassengerTemp.setText(s.formatPassengerTemp(fahr));
            int activeCol = color(R.color.ad_accent);
            int inactiveCol = color(R.color.ad_separator);
            for (int i = 0; i < acFanBarDrawables.length; i++) {
                acFanBarDrawables[i].setColor(i < s.fanLevel ? activeCol : inactiveCol);
            }
        } else {
            if (acDriverZone != null) acDriverZone.setVisibility(View.GONE);
            if (acPassengerZone != null) acPassengerZone.setVisibility(View.GONE);
            if (acFanRow != null) acFanRow.setVisibility(View.GONE);
        }

        clockHandler.removeCallbacks(hideAcHudRunnable);
        acHudGeneration++;
        acHudOverlay.animate().cancel();
        if (acHudOverlay.getVisibility() != View.VISIBLE) {
            acHudOverlay.setAlpha(0f);
            acHudOverlay.setTranslationY(dp(20));
            acHudOverlay.setVisibility(View.VISIBLE);
            acHudOverlay.animate().alpha(1f).translationY(0f).setDuration(160L).start();
        } else {
            acHudOverlay.setAlpha(1f);
            acHudOverlay.setTranslationY(0f);
        }
        clockHandler.postDelayed(hideAcHudRunnable, 3200L);
    }

    private void hideAcHud() {
        clockHandler.removeCallbacks(hideAcHudRunnable);
        if (acHudOverlay == null || acHudOverlay.getVisibility() != View.VISIBLE) return;
        final int gen = acHudGeneration;
        acHudOverlay.animate().alpha(0f).translationY(dp(12)).setDuration(180L)
                .withEndAction(() -> {
                    if (acHudOverlay != null && acHudGeneration == gen) {
                        acHudOverlay.setVisibility(View.GONE);
                    }
                }).start();
    }

    private void initTopwayBt() {
        if (!TopwayBtManager.isAvailable()) return;
        topwayBtListener = () -> {
            if (isFinishing()) return;
            refreshOtherPhones();
            if (activeTopwayDialogList != null && deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                renderTopwayDeviceList(activeTopwayDialogList);
            }
            if (activeScanList != null && addBtDeviceDialog != null && addBtDeviceDialog.isShowing()) {
                renderTopwayScanList();
            }
            maybeAutoConnectPriorityPhone();
        };
        TopwayBtManager.getInstance().addListener(topwayBtListener);
    }

    private void cancelPrioritySwitch() {
        clockHandler.removeCallbacks(priorityConnectRetry);
        TopwayBtManager.getInstance().cancelPendingSwitch();
        priorityRetry.reset();
    }

    private void maybeAutoConnectPriorityPhone() {
        if (userManuallyChoseBt || !TopwayBtManager.isAvailable()) return;
        TopwayBtManager mgr = TopwayBtManager.getInstance();
        if (!mgr.isOpen() || mgr.isScanning()) return;

        String prioMac = prefHelper.getSelectedDriverDevice();
        TopwayBtManager.AutoConnectAction action = TopwayBtManager.decideAutoConnect(
                prioMac,
                prefHelper.isBtPriorityAutoConnect(),
                prefHelper.isBtPriorityExclusive(),
                mgr.isConnected(),
                mgr.getConnectedMac(),
                mgr.getPairedDevices()
        );
        if (action == TopwayBtManager.AutoConnectAction.ALREADY_CONNECTED) {
            priorityRetry.reset();
            clockHandler.removeCallbacks(priorityConnectRetry);
            return;
        }
        if (action == TopwayBtManager.AutoConnectAction.NONE) return;
        if (!priorityRetry.acquire(prioMac, android.os.SystemClock.elapsedRealtime())) return;

        if (action == TopwayBtManager.AutoConnectAction.SWITCH_TO_PRIORITY) {
            mgr.switchToDevice(prioMac);
        } else {
            mgr.connectDevice(prioMac);
        }
        clockHandler.removeCallbacks(priorityConnectRetry);
        clockHandler.postDelayed(priorityConnectRetry, PriorityRetry.INTERVAL_MS);
    }

    private void showTopwayDeviceOptionsDialog(final TopwayBtManager.Device dev) {
        if (isFinishing() || dev == null) return;
        TopwayBtManager mgr = TopwayBtManager.getInstance();
        boolean isConn = mgr.isConnected() && TopwayBtManager.sameMac(dev.mac, mgr.getConnectedMac());
        boolean isPrio = TopwayBtManager.sameMac(dev.mac, prefHelper.getSelectedDriverDevice());

        List<String> opts = new ArrayList<>();
        opts.add(isConn ? "Disconnect" : "Connect now");
        opts.add(isPrio ? "Clear auto-connect priority" : "Set as ★ priority auto-connect phone");
        if (isConn) opts.add("Open CarPlay");
        opts.add("Remove / unpair device");

        new AlertDialog.Builder(this)
                .setTitle(dev.name)
                .setItems(opts.toArray(new String[0]), (d, which) -> {
                    String picked = opts.get(which);
                    if ("Connect now".equals(picked)) {
                        userManuallyChoseBt = true;
                        mgr.connectDevice(dev.mac);
                        notifier.show(Notifier.Kind.INFO, "Connecting to " + dev.name);
                        if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                            deviceSelectorDialog.dismiss();
                        }
                    } else if ("Disconnect".equals(picked)) {
                        userManuallyChoseBt = true;
                        mgr.disconnect();
                        notifier.show(Notifier.Kind.INFO, "Disconnected " + dev.name);
                    } else if (picked.startsWith("Set as")) {
                        prefHelper.setSelectedDriverDevice(dev.mac, dev.name);
                        prefHelper.setBtPriorityAutoConnect(true);
                        userManuallyChoseBt = false;
                        priorityRetry.reset();
                        if (btnSelectDriverPhone != null) btnSelectDriverPhone.setText(dev.name);
                        refreshOtherPhones();
                        if (!isConn && priorityRetry.acquire(dev.mac, android.os.SystemClock.elapsedRealtime())) {
                            clockHandler.removeCallbacks(priorityConnectRetry);
                            clockHandler.postDelayed(priorityConnectRetry, PriorityRetry.INTERVAL_MS);
                            if (mgr.isConnected()) mgr.switchToDevice(dev.mac);
                            else mgr.connectDevice(dev.mac);
                        }
                        notifier.show(Notifier.Kind.OK, dev.name + " set as priority",
                                "Car will auto-connect to this phone first");
                    } else if (picked.startsWith("Clear")) {
                        cancelPrioritySwitch();
                        prefHelper.setSelectedDriverDevice("", "");
                        if (btnSelectDriverPhone != null) btnSelectDriverPhone.setText("Not chosen");
                        refreshOtherPhones();
                        notifier.show(Notifier.Kind.INFO, "Priority phone cleared");
                    } else if ("Open CarPlay".equals(picked)) {
                        launchCarPlay();
                    } else if (picked.startsWith("Remove")) {
                        confirmDeleteTopwayDevice(dev);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteTopwayDevice(final TopwayBtManager.Device dev) {
        if (isFinishing() || dev == null) return;
        final boolean isPrio = TopwayBtManager.sameMac(dev.mac, prefHelper.getSelectedDriverDevice());
        new AlertDialog.Builder(this)
                .setTitle("Delete " + dev.name + "?")
                .setMessage("Removes this phone from the car's Bluetooth module.")
                .setPositiveButton("Delete", (cd, cw) -> {
                    if (isPrio) {
                        prefHelper.setSelectedDriverDevice("", "");
                        if (btnSelectDriverPhone != null) btnSelectDriverPhone.setText("Not chosen");
                    }
                    TopwayBtManager.getInstance().removeDevice(dev.mac);
                    refreshOtherPhones();
                    if (activeTopwayDialogList != null) renderTopwayDeviceList(activeTopwayDialogList);
                    notifier.show(Notifier.Kind.OK, "Deleted " + dev.name);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteAndroidDevice(final BluetoothDevice dev, final String name,
                                            final LinearLayout deviceContainer, final int[] accentHolder) {
        if (isFinishing() || dev == null) return;
        final boolean isPrio = TopwayBtManager.sameMac(dev.getAddress(), prefHelper.getSelectedDriverDevice());
        new AlertDialog.Builder(this)
                .setTitle("Delete " + name + "?")
                .setMessage("Unpairs this phone from Bluetooth.")
                .setPositiveButton("Delete", (cd, cw) -> {
                    boolean ok = btWatcher != null && btWatcher.unpairDevice(dev);
                    if (ok && isPrio) {
                        prefHelper.setSelectedDriverDevice("", "");
                        if (btnSelectDriverPhone != null) btnSelectDriverPhone.setText("Not chosen");
                    }
                    refreshOtherPhones();
                    if (deviceContainer != null && accentHolder != null && deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                        populateDeviceListWithLoader(null, deviceContainer, null, a, accentHolder[0], 0);
                    }
                    notifier.show(ok ? Notifier.Kind.OK : Notifier.Kind.CAUTION,
                            ok ? "Removed " + name : "Couldn't unpair " + name,
                            ok ? "" : "Try Car BT app");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddBluetoothDeviceDialog() {
        if (isFinishing()) return;
        TopwayBtManager mgr = TopwayBtManager.getInstance();
        mgr.refreshPairedDevices();

        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad / 2);

        activeScanHeader = new TextView(this);
        activeScanHeader.setTextSize(14);
        activeScanHeader.setTextColor(color(R.color.ad_label_2));
        root.addView(activeScanHeader);

        activeScanList = new LinearLayout(this);
        activeScanList.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(240));
        slp.topMargin = dp(12);
        scroll.setLayoutParams(slp);
        scroll.addView(activeScanList);
        root.addView(scroll);

        addBtDeviceDialog = new AlertDialog.Builder(this)
                .setTitle("Add / Pair Bluetooth Phone")
                .setView(root)
                .setPositiveButton("Scan again", null)
                .setNeutralButton("Open Car BT App", (d, w) -> openBluetoothManager())
                .setNegativeButton("Close", null)
                .create();

        addBtDeviceDialog.setOnShowListener(d -> {
            Button rescan = addBtDeviceDialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (rescan != null) {
                rescan.setOnClickListener(v -> mgr.startScan());
            }
            mgr.startScan();
            renderTopwayScanList();
        });
        addBtDeviceDialog.setOnDismissListener(d -> {
            mgr.stopScan();
            activeScanList = null;
            activeScanHeader = null;
            addBtDeviceDialog = null;
        });
        addBtDeviceDialog.show();
    }

    private void renderTopwayScanList() {
        if (activeScanList == null) return;
        TopwayBtManager mgr = TopwayBtManager.getInstance();
        if (activeScanHeader != null) {
            String btName = mgr.getLocalName().isEmpty() ? "Car Bluetooth" : mgr.getLocalName();
            String pin = mgr.getLocalPin().isEmpty() ? "0000" : mgr.getLocalPin();
            activeScanHeader.setText("Car Bluetooth: " + btName + "  ·  PIN: " + pin
                    + (mgr.isScanning() ? "\nScanning for nearby phones…" : "\nTap a phone below to pair & connect, or pair from your phone's Bluetooth settings."));
        }
        activeScanList.removeAllViews();
        List<TopwayBtManager.Device> found = mgr.getDiscoveredDevices();
        if (found.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText(mgr.isScanning()
                    ? "Looking for nearby phones… make sure Bluetooth settings is open on your phone."
                    : "No nearby devices found yet. Tap Scan again, or connect to the car from your phone.");
            tv.setTextColor(color(R.color.ad_label_3));
            tv.setPadding(dp(8), dp(16), dp(8), dp(16));
            activeScanList.addView(tv);
            return;
        }
        for (TopwayBtManager.Device dev : found) {
            View row = getLayoutInflater().inflate(R.layout.item_phone_row, activeScanList, false);
            ((TextView) row.findViewById(R.id.tvPhoneRowName)).setText(dev.name);
            ((TextView) row.findViewById(R.id.tvPhoneRowDetail)).setText("Tap to pair & connect · " + dev.mac);
            row.setOnClickListener(v -> {
                mgr.stopScan();
                userManuallyChoseBt = true;
                mgr.connectDevice(dev.mac);
                notifier.show(Notifier.Kind.INFO, "Pairing with " + dev.name, "Confirm pairing on your phone if prompted");
                if (addBtDeviceDialog != null && addBtDeviceDialog.isShowing()) {
                    addBtDeviceDialog.dismiss();
                }
            });
            activeScanList.addView(row);
        }
    }

    @SuppressLint("MissingPermission")
    private void renderTopwayDeviceList(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        TopwayBtManager mgr = TopwayBtManager.getInstance();
        String prioMac = TopwayBtManager.canonicalMac(prefHelper.getSelectedDriverDevice());
        String activeMac = TopwayBtManager.canonicalMac(mgr.getConnectedMac());
        List<TopwayBtManager.Device> paired = mgr.getPairedDevices();
        java.util.Set<String> seenMacs = new java.util.HashSet<>();

        if (activeBtManagerInfo != null) {
            String btName = mgr.getLocalName();
            String pin = mgr.getLocalPin();
            StringBuilder info = new StringBuilder();
            if (!btName.isEmpty()) info.append(btName);
            if (!pin.isEmpty()) info.append(info.length() > 0 ? " · PIN " : "PIN ").append(pin);
            if (info.length() > 0) info.append(" · ");
            info.append(mgr.getStatus());
            activeBtManagerInfo.setText(info.toString());
            activeBtManagerInfo.setVisibility(View.VISIBLE);
        }

        if (paired.isEmpty()) {
            TextView tvInfo = new TextView(this);
            tvInfo.setText(mgr.isOpen()
                    ? "No paired devices yet. Tap Pair a phone below to scan, or Refresh."
                    : "Car Bluetooth module status: " + mgr.getStatus()
                            + "\nTap Car BT app if your firmware locks Bluetooth.");
            tvInfo.setTextColor(color(R.color.ad_label_2));
            tvInfo.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.ad_text_label));
            tvInfo.setPadding(16, 12, 16, 12);
            tvInfo.setGravity(Gravity.CENTER);
            container.addView(tvInfo);

            Button btnRefresh = new Button(this);
            btnRefresh.setText(mgr.isOpen() ? "Refresh paired list" : "Retry car Bluetooth");
            btnRefresh.setAllCaps(false);
            btnRefresh.setTextColor(color(R.color.ad_label_1));
            btnRefresh.setBackground(skinBackground(R.drawable.ad_bg_btn_secondary));
            btnRefresh.setOnClickListener(v -> {
                mgr.refreshPairedDevices();
                if (btWatcher != null) btWatcher.requestTopwayReconnect();
                notifier.show(Notifier.Kind.INFO, "Refreshing car Bluetooth");
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.gravity = Gravity.CENTER_HORIZONTAL;
            rlp.bottomMargin = dp(8);
            container.addView(btnRefresh, rlp);
        } else {
            LayoutInflater inflater = LayoutInflater.from(this);
            for (TopwayBtManager.Device dev : paired) {
                String devKey = TopwayBtManager.canonicalMac(dev.mac);
                seenMacs.add(devKey);
                View card = inflater.inflate(R.layout.item_device_card, container, false);
                TextView tvName = card.findViewById(R.id.tvDialogDeviceName);
                TextView tvStatus = card.findViewById(R.id.tvDialogDeviceStatus);
                TextView btnConnect = card.findViewById(R.id.btnConnectPill);
                View btnDelete = card.findViewById(R.id.btnDeleteDevice);
                View ivConnected = card.findViewById(R.id.ivDialogConnected);
                ImageView ivIcon = card.findViewById(R.id.ivDialogDeviceIcon);

                boolean isConn = mgr.isConnected() && devKey.equals(activeMac);
                boolean isPrio = !prioMac.isEmpty() && devKey.equals(prioMac);
                tvName.setText((isPrio ? "★ " : "") + dev.name);
                tvStatus.setTextColor(color(R.color.ad_label_2));
                if (ivIcon != null && dev.name.toLowerCase(Locale.US).contains("iphone")) {
                    ivIcon.setImageResource(R.drawable.ic_sym_phone_iphone);
                }
                if (isConn) {
                    tvStatus.setText(isPrio ? "Connected · Priority phone" : "Connected · tap for options");
                    btnConnect.setText("Disconnect");
                    if (ivConnected != null) ivConnected.setVisibility(View.VISIBLE);
                } else {
                    tvStatus.setText(isPrio ? "Priority auto-connect" : "Paired · tap for options");
                    btnConnect.setText("Connect");
                }
                btnConnect.setOnClickListener(v -> {
                    userManuallyChoseBt = true;
                    if (isConn) {
                        mgr.disconnect();
                        notifier.show(Notifier.Kind.INFO, "Disconnecting " + dev.name);
                    } else {
                        mgr.connectDevice(dev.mac);
                        notifier.show(Notifier.Kind.INFO, "Connecting to " + dev.name);
                        if (deviceSelectorDialog != null) deviceSelectorDialog.dismiss();
                    }
                });
                if (btnDelete != null) {
                    btnDelete.setVisibility(View.VISIBLE);
                    btnDelete.setOnClickListener(v -> confirmDeleteTopwayDevice(dev));
                }
                card.setOnClickListener(v -> showTopwayDeviceOptionsDialog(dev));
                container.addView(card);
            }
        }

        // Only fall back to Android-bonded devices when Topway MCU BT is closed/unavailable.
        // Matches stock com.tw.bt and avoids duplicate/stale Android entries.
        if (!mgr.isOpen()) {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null && adapter.isEnabled()) {
                try {
                    java.util.Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                    java.util.Set<BluetoothDevice> extras = new java.util.LinkedHashSet<>();
                    if (bonded != null) {
                        for (BluetoothDevice d : bonded) {
                            if (d != null && !seenMacs.contains(TopwayBtManager.canonicalMac(d.getAddress()))) {
                                extras.add(d);
                            }
                        }
                    }
                    if (!extras.isEmpty()) {
                        renderDeviceCards(extras, container, accent(), true);
                    }
                } catch (Exception ignored) {}
            }
        }
    }

    private void initTopwayRadio() {
        if (!TopwayRadio.isAvailable()) return;
        topwayRadio = new TopwayRadio(new TopwayRadio.Listener() {
            @Override public void onFocusLost() {
                runOnUiThread(() -> {
                    if (!isDestroyed() && isRadioPlaying) toggleRadio();
                });
            }

            @Override public void onTransientPauseChanged(boolean paused) {
                runOnUiThread(() -> {
                    if (isFinishing() || !isRadioPlaying || viewAudio == null) return;
                    TextView tvPreset = viewAudio.findViewById(R.id.tvAudioPresetBadge);
                    if (tvPreset != null) {
                        String freq = TopwayRadio.formatTenKhzToMhz(prefHelper.getRadioFreqTenKhz());
                        tvPreset.setText(paused ? "Paused · auto-resume" : "Active · " + freq + " MHz");
                    }
                    setPlayState(!paused);
                });
            }

            @Override
            public void onFrequencyChanged(int freq10kHz, String formattedMhz) {
                prefHelper.setRadioFreqTenKhz(freq10kHz);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    TextView tvFreq = viewAudio != null ? viewAudio.findViewById(R.id.tvRadioFreq) : null;
                    if (tvFreq != null) tvFreq.setText(formattedMhz);
                    if (isRadioPlaying) {
                        TextView tvPreset = viewAudio != null ? viewAudio.findViewById(R.id.tvAudioPresetBadge) : null;
                        if (tvPreset != null) tvPreset.setText("Active · " + formattedMhz + " MHz");
                        String rds = topwayRadio != null ? topwayRadio.getLastRds() : "";
                        setTrackText("FM " + formattedMhz + " MHz", rds.isEmpty() ? "Radio" : rds);
                    }
                });
            }

            @Override
            public void onRdsStationChanged(String stationName) {
                runOnUiThread(() -> {
                    if (isFinishing() || !isRadioPlaying) return;
                    if (stationName != null && !stationName.isEmpty()) {
                        setTrackText(null, stationName);
                    }
                });
            }
        });
        topwayRadio.start();
    }

    private void stopRadioSilently() {
        if (!isRadioPlaying) return;
        isRadioPlaying = false;
        if (topwayRadio != null) topwayRadio.pause(this);
        if (viewAudio != null) {
            Button btnRadioPlay = viewAudio.findViewById(R.id.btnRadioPlay);
            if (btnRadioPlay != null) btnRadioPlay.setText("Play radio");
            TextView tvPreset = viewAudio.findViewById(R.id.tvAudioPresetBadge);
            if (tvPreset != null) tvPreset.setText("Standby");
        }
        setRadioButtonIcon(false);
        setPlayState(false);
    }

    private void switchAudioRoute(AudioRouteSwitcher.Route target) {
        preferredAudioRoute = target;
        lastMediaWasRadio = false;
        stopRadioSilently();
        syncAudioRouteUi();
        if (viewAudio != null) {
            TextView tvActive = viewAudio.findViewById(R.id.tvAudioActiveSource);
            if (tvActive != null) {
                tvActive.setText(target == AudioRouteSwitcher.Route.BLUETOOTH ? "Bluetooth audio" : "CarPlay audio");
            }
            if (target == AudioRouteSwitcher.Route.BLUETOOTH) {
                selectAudioSource(viewAudio.findViewById(R.id.btnSrcBluetooth));
            }
        }
        final AudioRouteSwitcher.Callback cb = new AudioRouteSwitcher.Callback() {
            @Override
            public void onSwitchStatus(AudioRouteSwitcher.Route route, String title, String detail, boolean warning) {
                if (isFinishing()) return;
                syncAudioRouteUi();
                notifier.show(warning ? Notifier.Kind.CAUTION : Notifier.Kind.INFO, title, detail);
            }

            @Override
            public void onCarPlayStillLinked() {
                if (isFinishing()) return;
                carPlayLinked = true;
                syncAudioRouteUi();
                notifier.show(Notifier.Kind.CAUTION,
                        "CarPlay is still linked",
                        "Disconnect wireless CarPlay in " + carPlayAppName() + " or iPhone Wi-Fi/CarPlay settings");
            }
        };
        if (target == AudioRouteSwitcher.Route.BLUETOOTH) {
            audioRouteSwitcher.switchToBluetooth(
                    this, bgExecutor, prefHelper.getCarPlayPackage(),
                    prefHelper.getSelectedDriverDevice(), btWatcher, cb);
        } else {
            audioRouteSwitcher.switchToCarPlay(
                    this, prefHelper.getCarPlayPackage(),
                    prefHelper.getSelectedDriverDevice(), btWatcher, this::launchCarPlay, cb);
        }
    }

    private void syncAudioRouteUi() {
        MediaStateHolder.Snapshot snap = MediaStateHolder.getInstance().getSnapshot();
        boolean btActive = snap != null && "com.tw.bt".equals(snap.sourcePackage) && snap.playing;
        AudioRouteSwitcher.Route active = AudioRouteSwitcher.resolveActiveRoute(
                preferredAudioRoute, carPlayLinked, btActive);
        boolean isBt = active == AudioRouteSwitcher.Route.BLUETOOTH;
        if (viewAudio != null) {
            View btnBt = viewAudio.findViewById(R.id.btnAudioRouteBluetooth);
            View btnCp = viewAudio.findViewById(R.id.btnAudioRouteCarPlay);
            if (btnBt != null) btnBt.setSelected(isBt);
            if (btnCp != null) btnCp.setSelected(!isBt);
            TextView tvState = viewAudio.findViewById(R.id.tvAudioRouteState);
            if (tvState != null) {
                tvState.setText(carPlayLinked ? "CarPlay linked"
                        : (isBt ? "Bluetooth mode" : "CarPlay mode"));
            }
        }
        if (viewCarPlay != null) {
            View btnBt = viewCarPlay.findViewById(R.id.btnPhoneRouteBluetooth);
            View btnCp = viewCarPlay.findViewById(R.id.btnPhoneRouteCarPlay);
            if (btnBt != null) btnBt.setSelected(isBt);
            if (btnCp != null) btnCp.setSelected(!isBt);
        }
    }

    private void toggleRadio() {
        if (topwayRadio == null) {
            launchRadioApp();
            return;
        }
        int freq = prefHelper.getRadioFreqTenKhz();
        if (isRadioPlaying) {
            if (!topwayRadio.pause(this)) {
                notifier.show(Notifier.Kind.ALERT, "Could not confirm radio pause");
                return;
            }
            isRadioPlaying = false;
        } else {
            radioStartGraceUntilMs = SystemClock.elapsedRealtime() + 2500L;
            if (!topwayRadio.play(this, freq)) {
                notifier.show(Notifier.Kind.CAUTION, "Opening radio app",
                        "MCU bus: " + TwBus.getInstance().getStatus());
                launchRadioApp();
                return;
            }
            isRadioPlaying = true;
            lastMediaWasRadio = true;
            if (viewAudio != null) {
                selectAudioSource(viewAudio.findViewById(R.id.btnSrcRadio));
            }
        }
        renderRadio();
    }

    private void renderRadio() {
        String freq = TopwayRadio.formatTenKhzToMhz(prefHelper.getRadioFreqTenKhz());
        setTrackText("FM " + freq + " MHz", "Radio");
        setPlayState(isRadioPlaying);
        setRadioButtonIcon(isRadioPlaying);
        if (viewAudio != null) {
            ((Button) viewAudio.findViewById(R.id.btnRadioPlay)).setText(isRadioPlaying ? "Pause radio" : "Play radio");
            ((TextView) viewAudio.findViewById(R.id.tvAudioPresetBadge)).setText(isRadioPlaying ? "Tuner selected" : "Standby");
            ((TextView) viewAudio.findViewById(R.id.tvAudioActiveSource)).setText("FM radio");
            ((ImageView) viewAudio.findViewById(R.id.ivAudioAlbumArt)).setImageDrawable(null);
            viewAudio.findViewById(R.id.ivAudioAlbumArtPlaceholder).setVisibility(View.VISIBLE);
        }
        if (viewDash != null) {
            ((TextView) viewDash.findViewById(R.id.tvTrackSource)).setText("FM radio");
            ((ImageView) viewDash.findViewById(R.id.ivAlbumArt)).setImageDrawable(null);
            viewDash.findViewById(R.id.ivAlbumArtPlaceholder).setVisibility(View.VISIBLE);
        }
        dashArtAppliedOnce = audioArtAppliedOnce = false;
        lastDashArtBmp = lastAudioArtBmp = null;
    }

    private static final String THEME_AUTO = ThemeMode.AUTO, THEME_DAY = ThemeMode.DAY, THEME_NIGHT = ThemeMode.NIGHT;
    /** Whether the theme in use was built as Night; compared with the clock to switch at sunset. */
    private boolean appliedNight;

    /** "auto", "day" or "night". Someone who already chose Day or Night keeps that choice. */
    private String themeMode() {
        return ThemeMode.fromPrefs(getSharedPreferences(ThemeMode.PREF_NAME, MODE_PRIVATE));
    }

    private boolean isNightTheme() {
        String mode = themeMode();
        if (THEME_DAY.equals(mode)) return false;
        if (THEME_NIGHT.equals(mode)) return true;
        return autoIsNight();
    }

    /** Night between sunset and sunrise at the car's last known position. */
    private boolean autoIsNight() {
        double[] p = sunPosition();
        return SunTimes.isNight(p[0], p[1], java.util.Calendar.getInstance());
    }

    /**
     * The last known position, rounded and kept so the theme is right at start-up before GPS
     * has a fix. {NaN, NaN} when none was ever known (then 06:30 and 18:30 are used).
     */
    @SuppressLint("MissingPermission")
    private double[] sunPosition() {
        android.content.SharedPreferences d = getSharedPreferences("ad_display", MODE_PRIVATE);
        android.location.Location loc = gpsManager != null ? gpsManager.getLastLocation() : null;
        if (loc == null) {
            try {
                android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
                if (lm != null) {
                    loc = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                    if (loc == null) loc = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                }
            } catch (Exception ignored) {
                // No location permission yet.
            }
        }
        if (loc != null && (loc.getLatitude() != 0 || loc.getLongitude() != 0)) {
            float lat = Math.round(loc.getLatitude() * 10) / 10f, lon = Math.round(loc.getLongitude() * 10) / 10f;
            if (d.getFloat("sun_lat", Float.NaN) != lat || d.getFloat("sun_lon", Float.NaN) != lon) {
                d.edit().putFloat("sun_lat", lat).putFloat("sun_lon", lon).apply();
            }
            return new double[]{lat, lon};
        }
        return new double[]{d.getFloat("sun_lat", Float.NaN), d.getFloat("sun_lon", Float.NaN)};
    }

    /** Detail line for the automatic row: when the theme changes today. */
    private String autoThemeDetail() {
        double[] p = sunPosition();
        int[] t = Double.isNaN(p[0]) ? null : SunTimes.localMinutes(p[0], p[1], java.util.Calendar.getInstance());
        int rise = t != null ? t[0] : SunTimes.FALLBACK_SUNRISE_MIN;
        int set = t != null ? t[1] : SunTimes.FALLBACK_SUNSET_MIN;
        String when = "Night " + hhmm(set) + ", Day " + hhmm(rise);
        return t != null ? when : when + " until GPS has a fix";
    }

    private String hhmm(int minutes) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(java.util.Calendar.MINUTE, minutes % 60);
        return new SimpleDateFormat(is24HourClock() ? "H:mm" : "h:mm a", Locale.getDefault()).format(c.getTime());
    }

    private void saveActiveTabForRecreate() {
        getSharedPreferences("ad_display", MODE_PRIVATE).edit()
                .putInt("reopen_tab", tabIndexFor(currentActiveRailBtn)).apply();
    }

    private void setThemeMode(String mode) {
        getSharedPreferences("ad_display", MODE_PRIVATE).edit()
                .putString("theme_mode", mode)
                .putInt("reopen_tab", tabIndexFor(currentActiveRailBtn)).apply();
        recreate();
    }

    /** The Night switch picks Day or Night by hand, which turns Automatic off. */
    private void toggleTheme() {
        setThemeMode(isNightTheme() ? THEME_DAY : THEME_NIGHT);
    }

    private void toggleAutoTheme() {
        setThemeMode(THEME_AUTO.equals(themeMode()) ? (isNightTheme() ? THEME_NIGHT : THEME_DAY) : THEME_AUTO);
    }

    /** In Automatic, switches the theme when sunset or sunrise has passed. */
    private void checkAutoTheme() {
        if (!activityResumed || !THEME_AUTO.equals(themeMode())) return;
        if (autoIsNight() != appliedNight) {
            saveActiveTabForRecreate();
            recreate();
        }
    }

    // --- Look (Settings > Look) -----------------------------------------------------------

    private interface IntPref { int get(); }
    private interface IntSetter { void set(int value); }
    private interface BoolPref { boolean get(); }
    private interface BoolSetter { void set(boolean value); }

    private static final String[] TILE_IDS = {HomeTiles.DRIVE, HomeTiles.SPEED, HomeTiles.MEDIA, HomeTiles.PHONE};
    private String appliedHomeTiles = HomeTiles.DEFAULT;
    private java.util.Map<String, View> homeTileViews;
    private boolean wallpaperLoading;

    /**
     * Applies Settings > Look to the whole launcher at once, without restarting. At start-up
     * (repaint false) the views were already painted while they were inflated, so only the
     * wallpaper, status bar, rail labels and Home tiles are set.
     */
    private void applyLook(boolean repaint) {
        Look look = prefHelper.getLook(isNightTheme());
        boolean changed = !look.sameSkin(skin.look());
        skin.setLook(look);
        if (repaint && changed) {
            skin.apply(findViewById(R.id.appRoot));
            for (View v : new View[]{viewDash, viewCarPlay, viewMaps, viewAudio, viewApps, viewSetup}) {
                if (v != null && v.getParent() == null) skin.apply(v);
            }
            // Hidden Home tiles are detached from Home; repaint them too so they match when shown again.
            if (homeTileViews != null) {
                for (View tile : homeTileViews.values()) if (tile.getParent() == null) skin.apply(tile);
            }
            if (currentActiveRailBtn != null) updateRailAppearance(currentActiveRailBtn);
            if (lastPhoneName != null) {
                showPhoneState(lastPhoneName, lastPhoneDetail, lastPhoneStatus, lastPhoneStatusColor, lastPhoneConnected);
            }
            if (viewMaps != null) refreshRecentPlaces();
        }
        applyWallpaper();
        applyStatusBar();
        syncSpeedGaugePalette();
        if (btnHeaderTheme != null) {
            btnHeaderTheme.setImageResource(isNightTheme() ? R.drawable.ic_sym_light_mode : R.drawable.ic_sym_dark_mode);
        }
        int labels = prefHelper.isRailLabels() ? View.VISIBLE : View.GONE;
        for (TextView t : new TextView[]{tvDashLabel, tvCarPlayLabel, tvMapsLabel, tvAudioLabel, tvAppsLabel, tvSetupLabel}) {
            t.setVisibility(labels);
        }
        applyHomeTiles();
        if (viewSetup != null) refreshLookPage();
    }

    private void syncSpeedGaugePalette() {
        if (speedGauge == null) return;
        speedGauge.setPalette(
                color(R.color.ad_accent),
                color(R.color.ad_label_1),
                color(R.color.ad_label_2),
                color(R.color.ad_label_3),
                color(R.color.ad_separator),
                color(R.color.ad_surface_2),
                color(R.color.ad_ok)
        );
    }

    private void applyWallpaper() {
        int wp = prefHelper.getLookWallpaper();
        if (wp == Look.WALLPAPER_CUSTOM && wallpaperImage == null) loadWallpaperImage();
        findViewById(R.id.appRoot).setBackground(skin.wallpaper(wp, wallpaperImage));
        View preview = viewSetup != null ? viewSetup.findViewById(R.id.lookPreview) : null;
        if (preview != null) preview.setBackground(skin.wallpaper(wp, wallpaperImage));
    }

    /** Reads the saved wallpaper image off the main thread; the canvas colour shows until then. */
    private void loadWallpaperImage() {
        if (wallpaperLoading) return;
        wallpaperLoading = true;
        final Context app = getApplicationContext();
        new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            final android.graphics.Bitmap bmp = WallpaperStore.load(app);
            runOnUiThread(() -> {
                wallpaperLoading = false;
                if (bmp == null || isFinishing()) return;
                wallpaperImage = bmp;
                applyWallpaper();
                if (viewSetup != null) refreshLookPage();
            });
        }, "wallpaper").start();
    }

    private void pickWallpaperImage() {
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(pick, "Choose a wallpaper"), REQ_WALLPAPER);
        } catch (Exception e) {
            notifier.show(Notifier.Kind.ALERT, "No app here can choose an image");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_WALLPAPER || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final Context app = getApplicationContext();
        final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        final int w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
        new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            final android.graphics.Bitmap bmp = WallpaperStore.save(app, uri, w, h) ? WallpaperStore.load(app) : null;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (bmp == null) {
                    notifier.show(Notifier.Kind.ALERT, "Can't use that image");
                    return;
                }
                wallpaperImage = bmp;
                wallpaperFileExists = true;
                prefHelper.setLookWallpaper(Look.WALLPAPER_CUSTOM);
                applyLook(true);
            });
        }, "wallpaper").start();
    }

    private void applyStatusBar() {
        updateWeatherPillVisibility();
        setShown(findViewById(R.id.statusGps), prefHelper.isStatusGps());
        setShown(pillHeaderBluetooth, prefHelper.isStatusPhone());
        clockSeconds = prefHelper.isClockSeconds();
        float px = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                Look.clockSp(prefHelper.getClockSize()), getResources().getDisplayMetrics());
        tvClock.setTag(R.id.skin_text_px, px);
        tvClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px * skin.look().textScale());
        rescheduleClockTick();
    }

    private void updateWeatherPillVisibility() {
        float tempC = thermometerWatcher != null ? thermometerWatcher.getCurrentTempCelsius() : Float.NaN;
        setShown(pillHeaderWeather, CarThermometerWatcher.shouldDisplayTemperature(prefHelper.isStatusTemp(), tempC));
    }

    private static void setShown(View v, boolean shown) {
        if (v != null) v.setVisibility(shown ? View.VISIBLE : View.GONE);
    }

    /** Applies Home section visibility from Settings > Look without breaking the 2-column OEM cockpit. */
    private void applyHomeTiles() {
        if (viewDash == null) return;
        HomeTiles saved = prefHelper.getHomeTiles();
        if (saved.serialize().equals(appliedHomeTiles)) return;
        appliedHomeTiles = saved.serialize();
        View speedCol = viewDash.findViewById(R.id.tileSpeed);
        View colDiv = viewDash.findViewById(R.id.homeColumnDivider);
        View rightCol = viewDash.findViewById(R.id.homeRightColumn);
        View drive = viewDash.findViewById(R.id.tileDrive);
        View media = viewDash.findViewById(R.id.tileNowPlaying);
        View phone = viewDash.findViewById(R.id.cardBluetooth);
        List<String> shown = saved.visible();
        boolean showSpeed = shown.contains(HomeTiles.SPEED);
        boolean showDrive = shown.contains(HomeTiles.DRIVE);
        boolean showMedia = shown.contains(HomeTiles.MEDIA);
        boolean showPhone = shown.contains(HomeTiles.PHONE);
        if (speedCol != null) speedCol.setVisibility(showSpeed ? View.VISIBLE : View.GONE);
        if (drive != null) drive.setVisibility(showDrive ? View.VISIBLE : View.GONE);
        if (media != null) media.setVisibility(showMedia ? View.VISIBLE : View.GONE);
        if (phone != null) phone.setVisibility(showPhone ? View.VISIBLE : View.GONE);
        boolean showRight = showDrive || showMedia || showPhone;
        if (rightCol != null) rightCol.setVisibility(showRight ? View.VISIBLE : View.GONE);
        if (colDiv != null) colDiv.setVisibility(showSpeed && showRight ? View.VISIBLE : View.GONE);
    }

    /** The Look page is built the first time it is opened, so Settings itself stays as light as before. */
    private static final int[] TILE_ROW_IDS = {R.id.rowLookTileDrive, R.id.rowLookTileSpeed, R.id.rowLookTileMedia, R.id.rowLookTilePhone};
    private static final int[] TILE_UP_IDS = {R.id.btnLookTileUpDrive, R.id.btnLookTileUpSpeed, R.id.btnLookTileUpMedia, R.id.btnLookTileUpPhone};
    private static final int[] TILE_SWITCH_IDS = {R.id.switchLookTileDrive, R.id.switchLookTileSpeed, R.id.switchLookTileMedia, R.id.switchLookTilePhone};
    private static final int[] TILE_DETAIL_IDS = {R.id.tvLookTileDrive, R.id.tvLookTileSpeed, R.id.tvLookTileMedia, R.id.tvLookTilePhone};
    private static final int[] SEG_LOOK_STYLE_IDS = {R.id.segLookStyle0, R.id.segLookStyle1, R.id.segLookStyle2, R.id.segLookStyle3, R.id.segLookStyle4};
    private static final int[] SEG_LOOK_RADIUS_IDS = {R.id.segLookRadius0, R.id.segLookRadius1, R.id.segLookRadius2};
    private static final int[] SEG_LOOK_OPACITY_IDS = {R.id.segLookOpacity0, R.id.segLookOpacity1, R.id.segLookOpacity2};
    private static final int[] SEG_LOOK_TEXT_IDS = {R.id.segLookText0, R.id.segLookText1, R.id.segLookText2};
    private static final int[] SEG_LOOK_CLOCK_IDS = {R.id.segLookClock0, R.id.segLookClock1, R.id.segLookClock2};

    private View inflateLookPage() {
        android.view.ViewStub stub = settingsView(R.id.setPageLookStub);
        if (stub == null) return null;
        View page = stub.inflate();
        setupLookPage();
        return page;
    }

    private void setupLookPage() {
        for (int i = 0; i < SEG_LOOK_STYLE_IDS.length; i++) {
            final int style = i;
            settingsView(SEG_LOOK_STYLE_IDS[i]).setOnClickListener(v -> {
                prefHelper.applyLookStyle(style);
                applyLook(true);
            });
        }
        lookSegments(SEG_LOOK_RADIUS_IDS, R.id.rowLookRadius, prefHelper::getLookRadius, prefHelper::setLookRadius);
        lookSegments(SEG_LOOK_OPACITY_IDS, R.id.rowLookOpacity, prefHelper::getLookOpacity, prefHelper::setLookOpacity);
        lookSegments(SEG_LOOK_TEXT_IDS, R.id.rowLookText, prefHelper::getLookTextSize, prefHelper::setLookTextSize);
        lookSegments(SEG_LOOK_CLOCK_IDS, R.id.rowLookClockSize, prefHelper::getClockSize, prefHelper::setClockSize);
        ((TextView) settingsView(R.id.tvLookRadius)).setText("Cards and buttons");
        ((TextView) settingsView(R.id.tvLookOpacity)).setText("See-through amount");
        ((TextView) settingsView(R.id.tvLookText)).setText("All text");
        ((TextView) settingsView(R.id.tvLookClockSize)).setText("Status bar clock");

        lookSwitch(R.id.rowLookSeconds, prefHelper::isClockSeconds, prefHelper::setClockSeconds);
        lookSwitch(R.id.rowLookStatusTemp, prefHelper::isStatusTemp, prefHelper::setStatusTemp);
        lookSwitch(R.id.rowLookStatusGps, prefHelper::isStatusGps, prefHelper::setStatusGps);
        lookSwitch(R.id.rowLookStatusPhone, prefHelper::isStatusPhone, prefHelper::setStatusPhone);
        lookSwitch(R.id.rowLookRailLabels, prefHelper::isRailLabels, prefHelper::setRailLabels);

        for (int i = 0; i < TILE_IDS.length; i++) {
            final String id = TILE_IDS[i];
            onSettingsRow(TILE_ROW_IDS[i], () -> {
                HomeTiles tiles = prefHelper.getHomeTiles();
                if (tiles.isShown(id) && tiles.visible().size() == 1) {
                    notifier.show(Notifier.Kind.INFO, "Home needs at least one tile");
                    return;
                }
                tiles.setShown(id, !tiles.isShown(id));
                prefHelper.setHomeTiles(tiles);
                applyLook(true);
            });
            settingsView(TILE_UP_IDS[i]).setOnClickListener(v -> {
                HomeTiles tiles = prefHelper.getHomeTiles();
                tiles.moveUp(id);
                prefHelper.setHomeTiles(tiles);
                applyLook(true);
            });
        }
        onSettingsRow(R.id.rowLookReset, () -> {
            prefHelper.resetLook();
            applyLook(true);
        });

        // The preview's wallpaper is clipped to the art corner radius.
        View preview = settingsView(R.id.lookPreview);
        preview.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        getResources().getDimension(R.dimen.ad_radius_control) * skin.look().radiusScale());
            }
        });
        preview.setClipToOutline(true);
        applyWallpaper();
        refreshLookPage();
    }

    /** Segments set a value at once; tapping the rest of the row steps to the next value. */
    private void lookSegments(int[] segIds, int rowId, IntPref getter, IntSetter setter) {
        for (int i = 0; i < segIds.length; i++) {
            final int value = i;
            settingsView(segIds[i]).setOnClickListener(v -> {
                setter.set(value);
                applyLook(true);
            });
        }
        onSettingsRow(rowId, () -> {
            setter.set((getter.get() + 1) % segIds.length);
            applyLook(true);
        });
    }

    private void lookSwitch(int rowId, BoolPref getter, BoolSetter setter) {
        onSettingsRow(rowId, () -> {
            setter.set(!getter.get());
            applyLook(true);
        });
    }

    /** Shows the saved Look settings on the Look page: segments, switches, swatches and tile order. */
    private void refreshLookPage() {
        if (viewSetup == null || settingsView(R.id.setPageLook) == null) return;
        Look look = skin.look();
        selectSegment(SEG_LOOK_STYLE_IDS, look.style);
        selectSegment(SEG_LOOK_RADIUS_IDS, look.radius);
        selectSegment(SEG_LOOK_OPACITY_IDS, look.opacity);
        selectSegment(SEG_LOOK_TEXT_IDS, look.textSize);
        selectSegment(SEG_LOOK_CLOCK_IDS, prefHelper.getClockSize());
        ((TextView) settingsView(R.id.tvLookStyle)).setText(Look.STYLE_DETAILS[look.style]);
        int wp = prefHelper.getLookWallpaper();
        ((TextView) settingsView(R.id.tvLookWallpaper)).setText(wp == Look.WALLPAPER_CUSTOM
                ? "Your image. Tap it again to choose another" : Look.WALLPAPER_NAMES[wp]);
        int accentIndex = Look.accentIndex(look.accent);
        ((TextView) settingsView(R.id.tvLookAccent)).setText(accentIndex == 0
                ? "From the style" : Look.ACCENT_NAMES[accentIndex]);
        ((androidx.appcompat.widget.SwitchCompat) settingsView(R.id.switchLookSeconds)).setChecked(prefHelper.isClockSeconds());
        ((androidx.appcompat.widget.SwitchCompat) settingsView(R.id.switchLookStatusTemp)).setChecked(prefHelper.isStatusTemp());
        ((androidx.appcompat.widget.SwitchCompat) settingsView(R.id.switchLookStatusGps)).setChecked(prefHelper.isStatusGps());
        ((androidx.appcompat.widget.SwitchCompat) settingsView(R.id.switchLookStatusPhone)).setChecked(prefHelper.isStatusPhone());
        ((androidx.appcompat.widget.SwitchCompat) settingsView(R.id.switchLookRailLabels)).setChecked(prefHelper.isRailLabels());
        ((TextView) settingsView(R.id.tvLookSeconds)).setText(is24HourClock() ? "Shows 17:30:05" : "Shows 5:30:05 PM");

        // Tile rows follow the Home order.
        HomeTiles tiles = prefHelper.getHomeTiles();
        View first = settingsView(R.id.rowLookTileDrive);
        LinearLayout page = (LinearLayout) first.getParent();
        int at = page.getChildCount();
        View[] rows = new View[TILE_ROW_IDS.length];
        for (int i = 0; i < TILE_ROW_IDS.length; i++) {
            rows[i] = settingsView(TILE_ROW_IDS[i]);
            at = Math.min(at, page.indexOfChild(rows[i]));
        }
        for (View row : rows) page.removeView(row);
        List<String> order = tiles.order();
        List<String> visible = tiles.visible();
        for (int n = 0; n < order.size(); n++) {
            int i = java.util.Arrays.asList(TILE_IDS).indexOf(order.get(n));
            page.addView(rows[i], at + n);
            boolean shown = tiles.isShown(TILE_IDS[i]);
            ((androidx.appcompat.widget.SwitchCompat) settingsView(TILE_SWITCH_IDS[i])).setChecked(shown);
            ((TextView) settingsView(TILE_DETAIL_IDS[i])).setText(shown
                    ? "Shown, place " + (visible.indexOf(TILE_IDS[i]) + 1) + " of " + visible.size() : "Hidden");
        }

        buildAccentSwatches(accentIndex);
        buildWallpaperSwatches(wp);
    }

    private void selectSegment(int[] segIds, int selected) {
        for (int i = 0; i < segIds.length; i++) {
            View seg = settingsView(segIds[i]);
            if (seg != null) seg.setSelected(i == selected);
        }
    }

    private boolean wallpaperFileExists;
    private boolean wallpaperFileChecked;
    private int lastAccentSwatchStyle = -1;
    private boolean lastAccentSwatchNight;
    private int lastAccentSwatchSelected = -1;
    private boolean lastWpSwatchNight;
    private int lastWpSwatchSelected = -1;
    private int lastWpSwatchAccent;
    private android.graphics.Bitmap lastWpSwatchBmp;

    private boolean hasSavedWallpaperFile() {
        if (!wallpaperFileChecked) {
            wallpaperFileExists = WallpaperStore.exists(this);
            wallpaperFileChecked = true;
        }
        return wallpaperFileExists;
    }

    private void buildAccentSwatches(int selected) {
        LinearLayout strip = settingsView(R.id.lookAccents);
        int curStyle = skin.look().style;
        boolean curNight = skin.look().night;
        if (strip.getChildCount() != Look.ACCENT_IDS.length) {
            strip.removeAllViews();
            int size = dp(52), gap = dp(7);
            for (int i = 0; i < Look.ACCENT_IDS.length; i++) {
                final int id = Look.ACCENT_IDS[i];
                ImageView sw = new ImageView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                if (i > 0) lp.setMarginStart(gap);
                sw.setLayoutParams(lp);
                sw.setScaleType(ImageView.ScaleType.CENTER);
                sw.setContentDescription(i == 0 ? "Accent from the style" : Look.ACCENT_NAMES[i] + " accent");
                sw.setOnClickListener(v -> {
                    prefHelper.setAccentColor(id);
                    applyLook(true);
                });
                strip.addView(sw);
            }
            lastAccentSwatchStyle = -1;
        }
        if (curStyle == lastAccentSwatchStyle && curNight == lastAccentSwatchNight && selected == lastAccentSwatchSelected) {
            return;
        }
        lastAccentSwatchStyle = curStyle;
        lastAccentSwatchNight = curNight;
        lastAccentSwatchSelected = selected;
        for (int i = 0; i < Look.ACCENT_IDS.length; i++) {
            Look sample = new Look(curStyle, Look.ACCENT_IDS[i], 1, 0, 1, curNight);
            int fill = sample.color(Look.Token.ACCENT);
            ImageView sw = (ImageView) strip.getChildAt(i);
            sw.setBackground(swatch(fill, i == selected));
            if (i == 0 || i == selected) {
                sw.setImageResource(i == selected ? R.drawable.ic_sym_check : R.drawable.ic_sym_palette);
                ImageViewCompat.setImageTintList(sw, ColorStateList.valueOf(sample.color(Look.Token.ON_ACCENT)));
            } else {
                sw.setImageDrawable(null);
            }
        }
    }

    private void buildWallpaperSwatches(int selected) {
        LinearLayout strip = settingsView(R.id.lookWallpapers);
        boolean hasImage = wallpaperImage != null || hasSavedWallpaperFile();
        boolean curNight = skin.look().night;
        float radius = dp(12);
        boolean rebuilt = false;
        if (strip.getChildCount() != Look.WALLPAPER_NAMES.length) {
            rebuilt = true;
            strip.removeAllViews();
            int w = dp(96), h = dp(64), gap = dp(12);
            for (int i = 0; i < Look.WALLPAPER_NAMES.length; i++) {
                final int wp = i;
                FrameLayout sw = new FrameLayout(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
                if (i > 0) lp.setMarginStart(gap);
                sw.setLayoutParams(lp);
                sw.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                    }
                });
                sw.setClipToOutline(true);
                sw.setContentDescription(Look.WALLPAPER_NAMES[i] + " wallpaper");
                sw.setOnClickListener(v -> {
                    if (wp == Look.WALLPAPER_CUSTOM && (wp == prefHelper.getLookWallpaper() || !hasSavedWallpaperFile())) {
                        pickWallpaperImage();
                        return;
                    }
                    prefHelper.setLookWallpaper(wp);
                    applyLook(true);
                });
                if (i == Look.WALLPAPER_CUSTOM) {
                    ImageView icon = new ImageView(this);
                    sw.addView(icon, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
                }
                strip.addView(sw);
            }
            lastWpSwatchSelected = -1;
        }
        int curAccent = color(R.color.ad_accent);
        boolean artChanged = rebuilt || (curNight != lastWpSwatchNight) || (wallpaperImage != lastWpSwatchBmp);
        boolean selChanged = (selected != lastWpSwatchSelected) || (curAccent != lastWpSwatchAccent);
        if (!artChanged && !selChanged) return;
        lastWpSwatchNight = curNight;
        lastWpSwatchBmp = wallpaperImage;
        lastWpSwatchSelected = selected;
        lastWpSwatchAccent = curAccent;
        for (int i = 0; i < Look.WALLPAPER_NAMES.length; i++) {
            FrameLayout sw = (FrameLayout) strip.getChildAt(i);
            if (artChanged || i == Look.WALLPAPER_CUSTOM) {
                android.graphics.drawable.Drawable art = i == Look.WALLPAPER_CUSTOM && wallpaperImage == null
                        ? new android.graphics.drawable.ColorDrawable(color(R.color.ad_surface_3))
                        : skin.wallpaper(i, wallpaperImage);
                sw.setBackground(art);
            }
            android.graphics.drawable.GradientDrawable ring = (android.graphics.drawable.GradientDrawable) sw.getForeground();
            if (ring == null) {
                ring = new android.graphics.drawable.GradientDrawable();
                ring.setCornerRadius(radius);
                sw.setForeground(ring);
            }
            ring.setStroke(dp(i == selected ? 4 : 1), color(i == selected ? R.color.ad_accent : R.color.ad_separator));
            if (i == Look.WALLPAPER_CUSTOM) {
                ImageView icon = (ImageView) sw.getChildAt(0);
                boolean showIcon = (wallpaperImage == null || i == selected);
                icon.setVisibility(showIcon ? View.VISIBLE : View.GONE);
                if (showIcon) {
                    icon.setImageResource(hasImage && wallpaperImage != null ? R.drawable.ic_sym_wallpaper : R.drawable.ic_sym_add);
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color(R.color.ad_label_1)));
                }
            }
        }
    }

    /** A round colour swatch; the selected one gets a ring in the label colour. */
    private android.graphics.drawable.Drawable swatch(int fill, boolean selected) {
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(fill);
        if (!selected) return new android.graphics.drawable.InsetDrawable(dot, dp(4));
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(dp(3), color(R.color.ad_label_1));
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                ring, new android.graphics.drawable.InsetDrawable(dot, dp(6))});
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** The design-system accent in the current look. */
    private int accent() {
        return color(R.color.ad_accent_text);
    }

    private void initNavigation() {
        railBtnDash.setOnClickListener(v -> showView(viewDash, railBtnDash));
        railBtnCarPlay.setOnClickListener(v -> showView(screen(SCREEN_CARPLAY), railBtnCarPlay));
        railBtnMaps.setOnClickListener(v -> showView(screen(SCREEN_MAPS), railBtnMaps));
        railBtnAudio.setOnClickListener(v -> showView(screen(SCREEN_AUDIO), railBtnAudio));
        railBtnApps.setOnClickListener(v -> showView(screen(SCREEN_APPS), railBtnApps));
        railBtnSetup.setOnClickListener(v -> showView(screen(SCREEN_SETUP), railBtnSetup));
    }

    private static final int SCREEN_DASH = 0, SCREEN_CARPLAY = 1, SCREEN_MAPS = 2,
            SCREEN_AUDIO = 3, SCREEN_APPS = 4, SCREEN_SETUP = 5;

    /** Returns a screen, building it the first time it is needed. */
    private View screen(int which) {
        LayoutInflater inflater = getLayoutInflater();
        switch (which) {
            case SCREEN_CARPLAY:
                if (viewCarPlay == null) {
                    viewCarPlay = LauncherPage.inflatePage(inflater, R.layout.view_carplay, viewContainer);
                    setupCarPlayWidgets();
                    if (lastPhoneName != null) {
                        showPhoneState(lastPhoneName, lastPhoneDetail, lastPhoneStatus, lastPhoneStatusColor, lastPhoneConnected);
                    }
                }
                return viewCarPlay;
            case SCREEN_MAPS:
                if (viewMaps == null) {
                    viewMaps = LauncherPage.inflatePage(inflater, R.layout.view_maps, viewContainer);
                    setupMapsWidgets();
                }
                return viewMaps;
            case SCREEN_AUDIO:
                if (viewAudio == null) {
                    viewAudio = LauncherPage.inflatePage(inflater, R.layout.view_audio, viewContainer);
                    setupAudioWidgets();
                    if (lastMediaWasRadio) renderRadio();
                    else applyMediaSnapshot(MediaStateHolder.getInstance().getSnapshot());
                    setRadioButtonIcon(isRadioPlaying);
                }
                return viewAudio;
            case SCREEN_APPS:
                if (viewApps == null) {
                    viewApps = LauncherPage.inflatePage(inflater, R.layout.view_apps, viewContainer);
                    setupAppsWidgets();
                }
                return viewApps;
            case SCREEN_SETUP:
                if (viewSetup == null) {
                    settingsViewCache.clear();
                    viewSetup = LauncherPage.inflatePage(inflater, R.layout.view_setup, viewContainer);
                    setupSetupWidgets();
                }
                return viewSetup;
            default:
                if (viewDash == null) {
                    viewDash = LauncherPage.inflatePage(inflater, R.layout.view_dashboard, viewContainer);
                    setupDashWidgets();
                }
                return viewDash;
        }
    }

    /**
     * Builds the other screens one at a time while the main thread is idle, after Home is
     * on screen, so the first launch only pays for Home and later taps are still instant.
     */
    private void buildRemainingScreensWhenIdle() {
        // Apps (heavy icon/package scan) and Settings (151 views) inflate on first visit.
        final int[] order = {SCREEN_CARPLAY, SCREEN_AUDIO, SCREEN_MAPS};
        final int[] next = {0};
        final boolean[] emojiInitDone = {false};
        getWindow().getDecorView().post(() -> Looper.myQueue().addIdleHandler(() -> {
            if (isFinishing()) return false;
            if (!emojiInitDone[0]) {
                emojiInitDone[0] = true;
                initEmojiCompatDeferred();
                return true;
            }
            screen(order[next[0]++]);
            return next[0] < order.length;
        }));
    }

    /** Runs androidx.emoji2.text.EmojiCompatInitializer after first frame (removed from InitializationProvider). */
    private void initEmojiCompatDeferred() {
        try {
            Class<?> appInitCls = Class.forName("androidx.startup.AppInitializer");
            Class<?> emojiInitCls = Class.forName("androidx.emoji2.text.EmojiCompatInitializer");
            Object appInit = appInitCls.getMethod("getInstance", Context.class).invoke(null, getApplicationContext());
            appInitCls.getMethod("initializeComponent", Class.class).invoke(appInit, emojiInitCls);
        } catch (Throwable ignored) {}
    }

    private int tabIndexFor(View railBtn) {
        if (railBtn == railBtnCarPlay) return SCREEN_CARPLAY;
        if (railBtn == railBtnMaps) return SCREEN_MAPS;
        if (railBtn == railBtnAudio) return SCREEN_AUDIO;
        if (railBtn == railBtnApps) return SCREEN_APPS;
        if (railBtn == railBtnSetup) return SCREEN_SETUP;
        return SCREEN_DASH;
    }

    private View railButtonFor(int tab) {
        switch (tab) {
            case SCREEN_CARPLAY: return railBtnCarPlay;
            case SCREEN_MAPS: return railBtnMaps;
            case SCREEN_AUDIO: return railBtnAudio;
            case SCREEN_APPS: return railBtnApps;
            case SCREEN_SETUP: return railBtnSetup;
            default: return railBtnDash;
        }
    }

    private void showView(View targetView, View activeRailBtn) {
        currentActiveRailBtn = activeRailBtn;
        if (targetView.getParent() == null) {
            viewContainer.addView(targetView);
        }
        // Keep lightweight main tabs attached and toggle VISIBLE/GONE for instant switches.
        // Release Settings (heavy view hierarchy) when leaving it, and drop cached app icon bitmaps
        // when leaving Apps to keep RAM lower on 2 GB head units.
        for (int i = viewContainer.getChildCount() - 1; i >= 0; i--) {
            View child = viewContainer.getChildAt(i);
            if (child == targetView) {
                if (child.getVisibility() != View.VISIBLE) {
                    child.setVisibility(View.VISIBLE);
                }
            } else if (child == viewSetup) {
                viewContainer.removeViewAt(i);
                viewSetup = null;
                settingsViewCache.clear();
                btnSelectDriverPhone = null;
                btnSelectCarPlayApp = null;
                btnSelectRadioApp = null;
                btnSelectMapApp = null;
            } else {
                if (child == viewApps && appsAdapter != null) {
                    appsAdapter.clearIconCache();
                }
                if (child.getVisibility() != View.GONE) {
                    child.setVisibility(View.GONE);
                }
            }
        }
        updateRailAppearance(activeRailBtn);
    }

    private void updateRailAppearance(View activeRailBtn) {
        int normal = color(R.color.ad_label_2);
        int selected = color(R.color.ad_accent_text);
        View[] buttons = {railBtnDash, railBtnCarPlay, railBtnMaps, railBtnAudio, railBtnApps, railBtnSetup};
        ImageView[] icons = {ivDashIcon, ivCarPlayIcon, ivMapsIcon, ivAudioIcon, ivAppsIcon, ivSetupIcon};
        TextView[] labels = {tvDashLabel, tvCarPlayLabel, tvMapsLabel, tvAudioLabel, tvAppsLabel, tvSetupLabel};
        int[] outline = {R.drawable.ic_sym_home, R.drawable.ic_sym_phone_iphone, R.drawable.ic_sym_map,
                R.drawable.ic_sym_music_note, R.drawable.ic_sym_apps, R.drawable.ic_sym_settings};
        int[] filled = {R.drawable.ic_sym_home_fill, R.drawable.ic_sym_phone_iphone, R.drawable.ic_sym_map_fill,
                R.drawable.ic_sym_music_note_fill, R.drawable.ic_sym_apps_fill, R.drawable.ic_sym_settings_fill};
        android.graphics.Typeface semibold = fontSemibold();
        android.graphics.Typeface medium = fontMedium();
        for (int i = 0; i < buttons.length; i++) {
            boolean on = buttons[i] == activeRailBtn;
            buttons[i].setSelected(on);
            icons[i].setImageResource(on ? filled[i] : outline[i]);
            icons[i].setColorFilter(on ? selected : normal, PorterDuff.Mode.SRC_IN);
            labels[i].setTextColor(on ? selected : normal);
            labels[i].setTypeface(on ? semibold : medium);
        }
    }

    private void setPlayState(boolean playing) {
        if (btnMediaPlayPause == null) return;
        btnMediaPlayPause.setImageResource(playing ? R.drawable.ic_sym_pause_fill : R.drawable.ic_sym_play_arrow_fill);
        btnMediaPlayPause.setContentDescription(playing ? "Pause" : "Play");
        android.widget.ImageButton audio = viewAudio != null ? viewAudio.findViewById(R.id.btnAudioPlayPause) : null;
        if (audio != null) {
            audio.setImageResource(playing ? R.drawable.ic_sym_pause_fill : R.drawable.ic_sym_play_arrow_fill);
            audio.setContentDescription(playing ? "Pause" : "Play");
        }
    }

    private void selectAudioSource(View chosen) {
        if (viewAudio == null) return;
        int[] ids = {R.id.btnSrcRadio, R.id.btnSrcBluetooth, R.id.btnSrcSpotify, R.id.btnSrcUsb};
        for (int id : ids) {
            View src = viewAudio.findViewById(id);
            if (src != null) src.setSelected(src == chosen);
        }
    }

    /** Updates the track on Home and Audio; null keeps the current text. */
    private void setTrackText(String title, String artist) {
        TextView audioTitle = viewAudio != null ? viewAudio.findViewById(R.id.tvAudioTrackTitle) : null;
        TextView audioArtist = viewAudio != null ? viewAudio.findViewById(R.id.tvAudioTrackArtist) : null;
        if (title != null) {
            if (tvTrackTitle != null) tvTrackTitle.setText(title);
            if (audioTitle != null) audioTitle.setText(title);
        }
        if (artist != null) {
            if (tvTrackArtist != null) tvTrackArtist.setText(artist);
            if (audioArtist != null) audioArtist.setText(artist);
        }
    }

    private void setRadioButtonIcon(boolean playing) {
        TextView btn = viewAudio != null ? viewAudio.findViewById(R.id.btnRadioPlay) : null;
        if (btn != null) {
            androidx.core.widget.TextViewCompat.setCompoundDrawablesRelativeWithIntrinsicBounds(btn,
                    playing ? R.drawable.ic_btn_pause : R.drawable.ic_btn_play_arrow, 0, 0, 0);
        }
    }

    private void setDot(View dot, int colorRes) {
        if (dot instanceof ImageView) {
            // Kept as the view's tint resource so a Look change repaints the dot in its current state.
            dot.setTag(R.id.skin_tint, colorRes);
            ImageViewCompat.setImageTintList((ImageView) dot, ColorStateList.valueOf(color(colorRes)));
        }
    }

    /** A design-system colour in the current look (Settings > Look). */
    private int color(int colorRes) {
        return skin.color(colorRes);
    }

    private void initClock() {
        final SimpleDateFormat sdf24 = new SimpleDateFormat("H:mm", Locale.getDefault());
        final SimpleDateFormat sdf12 = new SimpleDateFormat("h:mm a", Locale.getDefault());
        final SimpleDateFormat sdf24s = new SimpleDateFormat("H:mm:ss", Locale.getDefault());
        final SimpleDateFormat sdf12s = new SimpleDateFormat("h:mm:ss a", Locale.getDefault());
        clockTick = new Runnable() {
            @Override
            public void run() {
                if (tvClock == null) return;
                boolean h24 = is24HourClock();
                long now = System.currentTimeMillis();
                tvClock.setText((clockSeconds ? (h24 ? sdf24s : sdf12s) : (h24 ? sdf24 : sdf12)).format(new Date(now)));
                if (!clockSeconds || now % 60000 < 1000) checkAutoTheme();
                if (activityResumed) {
                    // Tick every second only when seconds are shown; otherwise align to the next minute (B-04).
                    long delay = clockSeconds ? (1000L - now % 1000L + 10L) : (60_000L - now % 60_000L + 25L);
                    clockHandler.postDelayed(this, delay);
                }
            }
        };
        clockTick.run();
    }

    private void rescheduleClockTick() {
        if (clockTick == null) return;
        clockHandler.removeCallbacks(clockTick);
        if (activityResumed) {
            clockHandler.post(clockTick);
        } else {
            clockTick.run();
        }
    }

    private void initTelemetry() {
        gpsManager = new GpsTelemetryManager(this);
        gpsManager.setUseMph(isMph());
        gpsManager.setTelemetryListener(new GpsTelemetryManager.TelemetryListener() {
            @Override
            public void onSpeedUpdated(int speed, String unit) {
                runOnUiThread(() -> {
                    boolean mph = "MPH".equalsIgnoreCase(unit);
                    if (speedGauge != null) speedGauge.setSpeed(speed, mph);
                    tvSpeed.setText(String.valueOf(speed));
                    tvSpeedUnit.setText(unit.toLowerCase(Locale.US));
                });
            }

            @Override
            public void onHeadingUpdated(String headingText, float bearingDegrees) {
                runOnUiThread(() -> {
                    lastHeadingText = headingText;
                    tvHeading.setText(headingText);
                    if (tvHomeHeadingBadge != null) {
                        tvHomeHeadingBadge.setText(headingText != null && !"–".equals(headingText)
                                ? headingText : getString(R.string.ad_tap_to_reset));
                    }
                    if (tvNavHeadingBig != null) {
                        tvNavHeadingBig.setText(headingText);
                    }
                });
            }

            @Override
            public void onCoordinatesUpdated(double latitude, double longitude, double altitudeMeters, float accuracyMeters) {
                runOnUiThread(() -> {
                    setDot(findViewById(R.id.ivGpsDot), R.color.ad_ok);
                    StringBuilder locSb = new StringBuilder(GeoFormat.formatPair(latitude, longitude, 4));
                    if (!Double.isNaN(altitudeMeters)) {
                        locSb.append(String.format(Locale.US, " · %.0f m", altitudeMeters));
                    }
                    if (!Float.isNaN(accuracyMeters)) {
                        locSb.append(String.format(Locale.US, " · ±%.0f m", accuracyMeters));
                    }
                    lastLocationText = locSb.toString();
                    TextView about = viewSetup != null ? viewSetup.findViewById(R.id.tvSetLocation) : null;
                    if (about != null) about.setText(lastLocationText);
                    if (Float.isNaN(accuracyMeters)) {
                        lastGpsAccuracyText = "GPS fix";
                        lastGpsDotColor = R.color.ad_ok;
                    } else {
                        lastGpsAccuracyText = accuracyMeters <= 10 ? "GPS good" : accuracyMeters <= 30 ? "GPS weak" : "GPS poor";
                        lastGpsDotColor = accuracyMeters <= 30 ? R.color.ad_ok : R.color.ad_caution;
                    }
                    if (tvNavAccuracy != null) {
                        tvNavAccuracy.setText(lastGpsAccuracyText);
                        if (viewMaps != null) setDot(viewMaps.findViewById(R.id.ivNavGpsDot), lastGpsDotColor);
                    }
                    if (thermometerWatcher != null && Math.abs(latitude) > 0.01 && Math.abs(longitude) > 0.01) {
                        thermometerWatcher.onLocationUpdated(latitude, longitude);
                    }
                });
            }

            @Override
            public void onTripUpdated(double distanceKm, long movingMillis) {
                long elapsedMinutes = movingMillis / 60000L;
                runOnUiThread(() -> {
                    boolean isMph = isMph();
                    String homeDist = isMph
                            ? String.format(Locale.US, "%.1f mi", distanceKm * 0.621371)
                            : String.format(Locale.US, "%.1f km", distanceKm);
                    String distText = "Trip " + homeDist;
                    String durText = String.format(Locale.US, "%d min", elapsedMinutes);
                    lastTripDistText = distText;
                    lastTripDurationText = durText;
                    tvTripDistance.setText(homeDist);
                    tvTripTime.setText(durText);
                    TextView avg = viewDash != null ? viewDash.findViewById(R.id.tvAvgSpeed) : null;
                    if (avg != null) {
                        double hours = movingMillis / 3600000.0;
                        double km = isMph ? distanceKm * 0.621371 : distanceKm;
                        avg.setText(hours > 0.05 ? String.format(Locale.US, "Avg %.0f", km / hours) : "Avg –");
                    }
                    if (tvNavTripDist != null) {
                        tvNavTripDist.setText(distText);
                    }
                    if (tvNavTripDuration != null) {
                        tvNavTripDuration.setText(durText);
                    }
                });
            }

            @Override
            public void onGpsStatusChanged(boolean hasFix, int satelliteCount) {
                runOnUiThread(() -> {
                    findViewById(R.id.tvGps).setContentDescription(getString(hasFix ? R.string.ad_gps_fix : R.string.ad_gps_none));
                    setDot(findViewById(R.id.ivGpsDot), hasFix ? R.color.ad_ok : R.color.ad_label_3);
                    if (speedGauge != null) {
                        if (hasFix) {
                            String banner = satelliteCount > 0 ? "GPS · " + satelliteCount + " sat" : "GPS locked";
                            speedGauge.setGpsBanner(true, banner);
                        } else {
                            GpsTelemetryManager.GpsState st = gpsManager != null
                                    ? gpsManager.getGpsState() : GpsTelemetryManager.GpsState.SEARCHING;
                            String banner = st == GpsTelemetryManager.GpsState.NO_PERMISSION ? "No GPS access"
                                    : st == GpsTelemetryManager.GpsState.PROVIDER_OFF ? "GPS off"
                                    : "Acquiring GPS";
                            speedGauge.setSpeed(0, isMph());
                            speedGauge.setGpsBanner(false, banner);
                        }
                    }
                    if (!hasFix) {
                        tvSpeed.setText("0");
                        lastHeadingText = "–";
                        lastLocationText = "";
                        tvHeading.setText(lastHeadingText);
                        if (tvHomeHeadingBadge != null) tvHomeHeadingBadge.setText(R.string.ad_tap_to_reset);
                        if (tvNavHeadingBig != null) tvNavHeadingBig.setText(lastHeadingText);
                        TextView location = viewSetup == null ? null : viewSetup.findViewById(R.id.tvSetLocation);
                        if (location != null) location.setText("–");
                        lastGpsAccuracyText = "GPS none";
                        lastGpsDotColor = R.color.ad_label_3;
                        if (tvNavAccuracy != null) {
                            tvNavAccuracy.setText(lastGpsAccuracyText);
                            if (viewMaps != null) setDot(viewMaps.findViewById(R.id.ivNavGpsDot), lastGpsDotColor);
                        }
                    }
                });
            }
        });
        gpsManager.start();
    }

    private void initBluetooth() {
        btWatcher = new BluetoothWatcher(this);
        btWatcher.setListener((isConnected, deviceName, details) -> runOnUiThread(() -> {
            boolean wasConnected = isCarPlayConnected;
            isCarPlayConnected = isConnected;
            if (isConnected && !wasConnected && isAutoOpenCarPlay() && isSavedPhoneConnected()) {
                launchCarPlay();
            }
            if (isConnected) {
                updateConnectedPhoneUi(deviceName, details);
            } else {
                updateDisconnectedPhoneUi();
            }
        }));
        btWatcher.start();
    }

    @SuppressLint("MissingPermission")
    private boolean isSavedPhoneConnected() {
        String saved = TopwayBtManager.canonicalMac(prefHelper.getSelectedDriverDevice());
        if (saved.isEmpty() || btWatcher == null) return false;
        BluetoothDevice dev = btWatcher.getConnectedDevice();
        if (dev != null && saved.equals(TopwayBtManager.canonicalMac(dev.getAddress()))) return true;
        String twMac = TopwayBtManager.canonicalMac(btWatcher.getTopwayConnectedAddress());
        return !twMac.isEmpty() && saved.equals(twMac);
    }

    /** True while the CarPlay app has a phone linked (see {@link CarPlayLink}). */
    private volatile boolean carPlayLinked;
    private volatile boolean autoLaunchedForCurrentLink = false;
    private static final long CARPLAY_LINK_POLL_MS = 3000;
    private final Runnable carPlayLinkPoll = new Runnable() {
        @Override
        public void run() {
            if (!activityResumed || inSafeMode || bgExecutor.isShutdown()) return;
            bgExecutor.execute(() -> {
                final boolean linked = CarPlayLink.isActive();
                if (!linked && !isCarPlayConnected) {
                    autoLaunchedForCurrentLink = false;
                }
                if (linked != carPlayLinked) {
                    runOnUiThread(() -> {
                        if (isFinishing() || inSafeMode) return;
                        if (linked != carPlayLinked) {
                            carPlayLinked = linked;
                            syncAudioRouteUi();
                            if (linked && isAutoOpenCarPlay() && activityResumed && !autoLaunchedForCurrentLink
                                    && !AudioRouteSwitcher.shouldSuppressAutoOpenCarPlay(preferredAudioRoute)) {
                                autoLaunchedForCurrentLink = true;
                                launchCarPlay();
                            }
                            // Android's Bluetooth evidence wins when it has a phone; otherwise show the link.
                            if (!isCarPlayConnected) updateDisconnectedPhoneUi();
                        }
                    });
                }
                if (activityResumed && !inSafeMode) {
                    clockHandler.removeCallbacks(carPlayLinkPoll);
                    clockHandler.postDelayed(carPlayLinkPoll, CARPLAY_LINK_POLL_MS);
                }
            });
        }
    };

    private String lastPhoneName, lastPhoneDetail, lastPhoneStatus;
    private int lastPhoneStatusColor;
    private boolean lastPhoneConnected;

    private void updateConnectedPhoneUi(String deviceName, String details) {
        String name = deviceName != null ? deviceName : "Phone";
        showPhoneState(name, details != null ? details : "Connected", "Connected", R.color.ad_ok, true);
    }

    private void updateDisconnectedPhoneUi() {
        String savedAddr = prefHelper.getSelectedDriverDevice();
        String savedName = getDeviceNameFromAddress(savedAddr);

        if (carPlayLinked) {
            String kind = CarPlayLink.kind();
            updateConnectedPhoneUi(savedName != null ? savedName : "iPhone", kind.isEmpty() ? "CarPlay" : kind);
            return;
        }

        if (savedName != null) {
            showPhoneState(savedName, "Not connected", "Not connected", R.color.ad_label_3, false);
        } else {
            showPhoneState("No phone", "Not connected", "Not connected", R.color.ad_label_3, false);
        }
    }

    /** Writes one phone state to the status bar chip, the Home tile and the Phone screen. */
    private void showPhoneState(String name, String detail, String status, int statusColor, boolean connected) {
        // Kept so the Phone screen shows the current state when it is built later.
        lastPhoneName = name;
        lastPhoneDetail = detail;
        lastPhoneStatus = status;
        lastPhoneStatusColor = statusColor;
        lastPhoneConnected = connected;
        int dotColor = statusColor != 0 ? statusColor : (connected ? R.color.ad_ok : R.color.ad_label_3);
        if (tvHeaderBluetooth != null) tvHeaderBluetooth.setText(connected ? name : "No phone");
        setDot(ivHeaderBtIcon, dotColor);
        if (viewDash != null) setDot(viewDash.findViewById(R.id.ivBtStatusDot), dotColor);
        if (tvBtDeviceName != null) tvBtDeviceName.setText(name);
        if (tvBtProfileDetail != null) tvBtProfileDetail.setText(detail);
        if (tvBtStatusBadge != null) tvBtStatusBadge.setText(status != null && !status.isEmpty() ? status : (connected ? "Connected" : "Not connected"));
        if (viewCarPlay != null) {
            TextView device = viewCarPlay.findViewById(R.id.tvConnectDevice);
            TextView line = viewCarPlay.findViewById(R.id.tvConnectStatus);
            TextView body = viewCarPlay.findViewById(R.id.tvConnectBody);
            TextView auto = viewCarPlay.findViewById(R.id.tvAutoOpenDetail);
            // A saved but disconnected phone is named, as on the Home tile.
            if (device != null) device.setText(connected ? name + " is connected"
                    : "No phone".equals(name) ? "No phone connected" : name);
            if (line != null) line.setText(detail != null && !detail.isEmpty() ? detail : (connected ? "Calls and audio" : "Not connected"));
            setDot(viewCarPlay.findViewById(R.id.ivConnectDot), dotColor);
            if (body != null) {
                body.setText(connected
                        ? "CarPlay opens in " + carPlayAppName() + "."
                        : "Connect your phone with Bluetooth, then open CarPlay.");
            }
            if (auto != null) auto.setText(connected ? "When " + name + " connects" : "When your phone connects");
            refreshOtherPhones();
        }
    }

    private String getDeviceNameFromAddress(String address) {
        if (address == null || address.isEmpty()) return null;
        if (btWatcher != null) {
            String cached = btWatcher.getCachedBondedName(address);
            if (cached != null && !cached.isEmpty()) {
                if (TopwayBtManager.sameMac(address, prefHelper.getSelectedDriverDevice())
                        && !cached.equals(prefHelper.getSelectedDriverName())) {
                    prefHelper.setSelectedDriverDevice(address, cached);
                }
                return cached;
            }
        }
        // Fall back to the name saved when the driver phone was chosen.
        if (TopwayBtManager.sameMac(address, prefHelper.getSelectedDriverDevice())) {
            String saved = prefHelper.getSelectedDriverName();
            if (!saved.isEmpty()) return saved;
        }
        return null;
    }

    private void initCarThermometer() {
        thermometerWatcher = new CarThermometerWatcher(this, (tempFormatted, tempCelsius, condition) -> runOnUiThread(() -> {
            boolean hasReading = !Float.isNaN(tempCelsius);
            if (tvWeatherText != null) {
                if (hasReading && tempFormatted != null && !tempFormatted.isEmpty()) {
                    tvWeatherText.setTag(tempFormatted);
                    tvWeatherText.setText(getResources().getConfiguration().screenWidthDp < 760
                            ? tempFormatted.split(" · ", 2)[0] : tempFormatted);
                } else {
                    tvWeatherText.setTag("");
                    tvWeatherText.setText("");
                }
            }
            if (tvWeatherIcon != null) {
                tvWeatherIcon.setText(hasReading && condition != null ? condition : "");
            }
            setShown(pillHeaderWeather, CarThermometerWatcher.shouldDisplayTemperature(prefHelper.isStatusTemp(), tempCelsius));
        }));
        thermometerWatcher.setUseFahrenheit(isTempFahrenheit());
        thermometerWatcher.start();
    }

    private void cycleWeatherState() {
        showTemperatureCalibrationDialog();
    }

    private void showTemperatureCalibrationDialog() {
        if (isFinishing() || thermometerWatcher == null) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(24), dp(24), dp(24));
        layout.setBackground(skinBackground(R.drawable.ad_bg_glass_sheet));

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Calibrate temperature");
        title.setTextColor(color(R.color.ad_label_1));
        title.setTextSize(22);
        title.setTypeface(fontSemibold());
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(title);

        android.widget.ImageButton btnCloseTemp = new android.widget.ImageButton(this);
        int closeSize = dp(52);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(closeSize, closeSize);
        closeLp.setMarginStart(dp(12));
        btnCloseTemp.setLayoutParams(closeLp);
        btnCloseTemp.setPadding(dp(12), dp(12), dp(12), dp(12));
        btnCloseTemp.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btnCloseTemp.setBackground(skinBackground(R.drawable.ad_bg_btn_close));
        btnCloseTemp.setImageResource(R.drawable.ic_sym_close);
        ImageViewCompat.setImageTintList(btnCloseTemp, ColorStateList.valueOf(color(R.color.ad_label_1)));
        btnCloseTemp.setContentDescription("Close");
        headerRow.addView(btnCloseTemp);
        layout.addView(headerRow);

        // With no reading there is nothing to calibrate: the driver sets the temperature instead.
        final boolean hasReading = thermometerWatcher.hasReading();
        TextView subtitle = new TextView(this);
        subtitle.setText(hasReading
                ? "Match the outside temperature on your instrument cluster, or use GPS weather."
                : "No temperature reading. Set it from your instrument cluster with − and +, or use GPS weather.");
        subtitle.setTextColor(color(R.color.ad_label_2));
        subtitle.setTextSize(16);
        subtitle.setPadding(0, dp(8), 0, dp(16));
        layout.addView(subtitle);

        final TextView tvCurrentVal = new TextView(this);
        final float[] tempHolder = new float[]{ thermometerWatcher.getCurrentTempCelsius() };
        final boolean isFahr = thermometerWatcher.isFahrenheit();
        updateTempDisplay(tvCurrentVal, tempHolder[0], isFahr);
        tvCurrentVal.setTextSize(48);
        tvCurrentVal.setTextColor(color(R.color.ad_label_1));
        tvCurrentVal.setTypeface(fontSemibold());
        tvCurrentVal.setGravity(Gravity.CENTER);
        tvCurrentVal.setPadding(0, 0, 0, dp(16));
        layout.addView(tvCurrentVal);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);

        // The first press with no reading starts from a mild 20 °C rather than from nothing.
        Button btnMinus = new Button(this);
        btnMinus.setText("− 1°");
        btnMinus.setTextSize(22);
        btnMinus.setTextColor(color(R.color.ad_label_1));
        btnMinus.setBackground(skinBackground(R.drawable.ad_bg_btn_secondary));
        btnMinus.setLayoutParams(new LinearLayout.LayoutParams(0, dp(64), 1f));
        btnMinus.setOnClickListener(v -> {
            tempHolder[0] = UnitMath.stepOutsideCelsius(tempHolder[0], -1, isFahr);
            updateTempDisplay(tvCurrentVal, tempHolder[0], isFahr);
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(16), dp(64)));

        Button btnPlus = new Button(this);
        btnPlus.setText("+ 1°");
        btnPlus.setTextSize(22);
        btnPlus.setTextColor(color(R.color.ad_label_1));
        btnPlus.setBackground(skinBackground(R.drawable.ad_bg_btn_secondary));
        btnPlus.setLayoutParams(new LinearLayout.LayoutParams(0, dp(64), 1f));
        btnPlus.setOnClickListener(v -> {
            tempHolder[0] = UnitMath.stepOutsideCelsius(tempHolder[0], 1, isFahr);
            updateTempDisplay(tvCurrentVal, tempHolder[0], isFahr);
        });

        btnRow.addView(btnMinus);
        btnRow.addView(spacer);
        btnRow.addView(btnPlus);
        layout.addView(btnRow);

        Button btnSyncGps = new Button(this);
        btnSyncGps.setText("Use GPS weather");
        btnSyncGps.setAllCaps(false);
        btnSyncGps.setTextSize(18);
        btnSyncGps.setTextColor(color(R.color.ad_label_1));
        btnSyncGps.setBackground(skinBackground(R.drawable.ad_bg_btn_secondary));
        LinearLayout.LayoutParams lpGps = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        lpGps.setMargins(0, dp(16), 0, 0);
        btnSyncGps.setLayoutParams(lpGps);

        Button btnSave = new Button(this);
        btnSave.setText("Save temperature");
        btnSave.setAllCaps(false);
        btnSave.setTextSize(18);
        btnSave.setTextColor(color(R.color.ad_on_accent));
        btnSave.setBackground(skinBackground(R.drawable.ad_bg_btn_primary));
        LinearLayout.LayoutParams lpSave = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        lpSave.setMargins(0, dp(12), 0, 0);
        btnSave.setLayoutParams(lpSave);

        layout.addView(btnSyncGps);
        layout.addView(btnSave);

        // Scrolls rather than cutting off Save if the dialog is taller than the 600 px screen.
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(layout);
        builder.setView(scroll);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setDimAmount(0.5f);
        }
        btnCloseTemp.setOnClickListener(v -> dialog.dismiss());

        btnSyncGps.setOnClickListener(v -> {
            prefHelper.setOnlineWeatherAllowed(true);
            prefHelper.setAutoWeatherEnabled(true);
            if (viewSetup != null) {
                androidx.appcompat.widget.SwitchCompat swWeather = settingsView(R.id.switchSetOnlineWeather);
                if (swWeather != null) swWeather.setChecked(true);
            }
            thermometerWatcher.clearManualCalibration();
            Location loc = (gpsManager != null) ? gpsManager.getLastLocation() : null;
            if (loc != null && Math.abs(loc.getLatitude()) > 0.01 && Math.abs(loc.getLongitude()) > 0.01) {
                thermometerWatcher.onLocationUpdated(loc.getLatitude(), loc.getLongitude());
            } else {
                thermometerWatcher.triggerImmediateLocationWeatherSync();
            }
            notifier.show(Notifier.Kind.INFO, "Weather uses GPS location", "Updating for the vehicle's position");
            dialog.dismiss();
        });

        btnSave.setOnClickListener(v -> {
            float target = tempHolder[0];
            if (Float.isNaN(target)) {
                notifier.show(Notifier.Kind.INFO, "Set a temperature first", "Use − or + to match your instrument cluster");
                return;
            }
            if (thermometerWatcher.calibrateDisplayedTo(target)) {
                float offset = target - thermometerWatcher.getRawTempCelsius();
                notifier.show(Notifier.Kind.OK, "Temperature calibrated",
                        "Offset " + UnitMath.formatTempOffset(offset, isFahr));
            } else {
                // No reading to offset: keep the driver's value as a manual temperature.
                thermometerWatcher.setManualTemp(target, "Manual");
                notifier.show(Notifier.Kind.OK, "Temperature set", "Tap the temperature to change it or switch to GPS weather");
            }
            dialog.dismiss();
        });

        dialog.show();
    }

    private void updateTempDisplay(TextView tv, float tempC, boolean isMph) {
        if (Float.isNaN(tempC)) {
            tv.setText(isMph ? "–°F" : "–°C");
        } else if (isMph) {
            float tempF = (tempC * 9f / 5f) + 32f;
            tv.setText(String.format(Locale.US, "%.0f°F", tempF));
        } else {
            tv.setText(String.format(Locale.US, "%.0f°C", tempC));
        }
    }

    private void cleanupDialogBtReceivers() {
        if (dialogBtReceiver != null) {
            try {
                unregisterReceiver(dialogBtReceiver);
            } catch (Exception ignored) {}
            dialogBtReceiver = null;
        }
        if (dialogPollRunnable != null) {
            dialogPollHandler.removeCallbacks(dialogPollRunnable);
            dialogPollRunnable = null;
        }
    }

    private void showDeviceSelectorDialog(boolean isAutoDismiss) {
        if (isFinishing()) return;
        if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
            deviceSelectorDialog.dismiss();
        }
        cleanupDialogBtReceivers();

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_device_selector, null);
        builder.setView(dialogView);
        deviceSelectorDialog = builder.create();

        if (deviceSelectorDialog.getWindow() != null) {
            deviceSelectorDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            deviceSelectorDialog.getWindow().setDimAmount(0.5f);
        }

        LinearLayout deviceContainer = dialogView.findViewById(R.id.deviceListContainer);
        activeBtManagerInfo = dialogView.findViewById(R.id.tvBtManagerInfo);
        View layoutDeviceLoading = dialogView.findViewById(R.id.layoutDeviceLoading);
        ProgressBar pbDeviceLoading = dialogView.findViewById(R.id.pbDeviceLoading);
        TextView tvDeviceLoadingText = dialogView.findViewById(R.id.tvDeviceLoadingText);
        Button btnPair = dialogView.findViewById(R.id.btnPairNewDevice);
        Button btnCarBtApp = dialogView.findViewById(R.id.btnCarBtApp);
        View btnSkip = dialogView.findViewById(R.id.btnSkipSelector);

        int accentColor = accent();
        if (pbDeviceLoading != null) {
            pbDeviceLoading.setIndeterminateTintList(ColorStateList.valueOf(accentColor));
        }

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        populateDeviceListWithLoader(dialogView, deviceContainer, layoutDeviceLoading, adapter, accentColor, 0);

        if (btnPair != null) {
            btnPair.setOnClickListener(v -> {
                cleanupDialogBtReceivers();
                if (deviceSelectorDialog != null) deviceSelectorDialog.dismiss();
                if (TopwayBtManager.isAvailable()) {
                    showAddBluetoothDeviceDialog();
                } else {
                    openBluetoothManager();
                }
            });
        }

        if (btnCarBtApp != null) {
            btnCarBtApp.setOnClickListener(v -> {
                cleanupDialogBtReceivers();
                if (deviceSelectorDialog != null) deviceSelectorDialog.dismiss();
                openBluetoothManager();
            });
        }

        if (btnSkip != null) {
            btnSkip.setOnClickListener(v -> {
                cleanupDialogBtReceivers();
                if (deviceSelectorDialog != null) deviceSelectorDialog.dismiss();
            });
        }

        deviceSelectorDialog.setOnDismissListener(dialog -> {
            cleanupDialogBtReceivers();
            activeTopwayDialogList = null;
            activeBtManagerInfo = null;
            if (isBtConnecting && btWatcher != null) {
                btWatcher.cancelPendingConnection();
                isBtConnecting = false;
            }
        });

        deviceSelectorDialog.show();
        if (deviceSelectorDialog.getWindow() != null) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int sheetW = Math.min(dp(580), Math.max(dp(320), dm.widthPixels - dp(48)));
            deviceSelectorDialog.getWindow().setLayout(sheetW, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void populateDeviceListWithLoader(View dialogView, LinearLayout deviceContainer, View layoutDeviceLoading, BluetoothAdapter adapter, int accentColor, int attempt) {
        // Topway head units manage Bluetooth on the MCU via TWUtil(8) — always show it first so Android BT never hides it.
        if (TopwayBtManager.isAvailable() && deviceContainer != null) {
            cleanupDialogBtReceivers();
            if (layoutDeviceLoading != null) layoutDeviceLoading.setVisibility(View.GONE);
            activeTopwayDialogList = deviceContainer;
            TopwayBtManager.getInstance().refreshPairedDevices();
            renderTopwayDeviceList(deviceContainer);
            return;
        }

        @SuppressLint("MissingPermission")
        java.util.Set<BluetoothDevice> pairedDevices = (adapter != null && adapter.isEnabled()) ? adapter.getBondedDevices() : null;

        if (pairedDevices != null && !pairedDevices.isEmpty()) {
            if (layoutDeviceLoading != null) layoutDeviceLoading.setVisibility(View.GONE);
            renderDeviceCards(pairedDevices, deviceContainer, accentColor, false);
            return;
        }

        // Bluetooth stack waking up during cold boot: poll up to 8 times (4.8s) and listen for broadcast state changes
        if (attempt < 8) {
            if (layoutDeviceLoading != null) layoutDeviceLoading.setVisibility(View.VISIBLE);
            if (deviceContainer != null) deviceContainer.removeAllViews();

            if (dialogBtReceiver == null) {
                dialogBtReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null) return;
                        String action = intent.getAction();
                        if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action) ||
                                BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                            BluetoothAdapter currentAdapter = BluetoothAdapter.getDefaultAdapter();
                            @SuppressLint("MissingPermission")
                            java.util.Set<BluetoothDevice> devices = (currentAdapter != null && currentAdapter.isEnabled()) ? currentAdapter.getBondedDevices() : null;
                            if (devices != null && !devices.isEmpty()) {
                                cleanupDialogBtReceivers();
                                if (layoutDeviceLoading != null) layoutDeviceLoading.setVisibility(View.GONE);
                                renderDeviceCards(devices, deviceContainer, accentColor, false);
                            }
                        }
                    }
                };
                IntentFilter filter = new IntentFilter();
                filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
                filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
                registerReceiver(dialogBtReceiver, filter);
            }

            dialogPollRunnable = () -> {
                if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                    BluetoothAdapter currAdapter = BluetoothAdapter.getDefaultAdapter();
                    populateDeviceListWithLoader(dialogView, deviceContainer, layoutDeviceLoading, currAdapter, accentColor, attempt + 1);
                }
            };
            dialogPollHandler.postDelayed(dialogPollRunnable, 600);
        } else {
            // Polling timeout: display clean empty state
            cleanupDialogBtReceivers();
            if (layoutDeviceLoading != null) layoutDeviceLoading.setVisibility(View.GONE);
            if (deviceContainer != null) {
                deviceContainer.removeAllViews();
                TextView tvEmpty = new TextView(this);
                BluetoothAdapter btNow = BluetoothAdapter.getDefaultAdapter();
                tvEmpty.setText(btNow != null && !btNow.isEnabled()
                        ? "Bluetooth is off. Turn it on in Phone settings, then try again."
                        : "No paired phones. Pair a phone to use it here.");
                tvEmpty.setTextColor(color(R.color.ad_label_2));
                tvEmpty.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.ad_text_label));
                tvEmpty.setPadding(16, 24, 16, 24);
                tvEmpty.setGravity(android.view.Gravity.CENTER);
                deviceContainer.addView(tvEmpty);
            }
        }
    }

    @SuppressLint("MissingPermission")
    private void renderDeviceCards(java.util.Set<BluetoothDevice> pairedDevices, LinearLayout deviceContainer, int accentColor, boolean append) {
        if (deviceContainer == null) return;
        if (!append) deviceContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        String savedAddr = prefHelper.getSelectedDriverDevice();
        final int[] accentHolder = new int[]{accentColor};

        for (BluetoothDevice device : pairedDevices) {
            View card = inflater.inflate(R.layout.item_device_card, deviceContainer, false);
            TextView tvName = card.findViewById(R.id.tvDialogDeviceName);
            TextView tvStatus = card.findViewById(R.id.tvDialogDeviceStatus);
            TextView btnConnect = card.findViewById(R.id.btnConnectPill);
            View btnDelete = card.findViewById(R.id.btnDeleteDevice);
            View ivConnected = card.findViewById(R.id.ivDialogConnected);
            ImageView ivIcon = card.findViewById(R.id.ivDialogDeviceIcon);
            int label2 = color(R.color.ad_label_2);

            @SuppressLint("MissingPermission")
            String name = (device.getName() != null && !device.getName().isEmpty()) ? device.getName() : "Phone (" + device.getAddress() + ")";
            tvName.setText(name);
            if (btnDelete != null) {
                btnDelete.setVisibility(View.VISIBLE);
                btnDelete.setOnClickListener(v -> confirmDeleteAndroidDevice(device, name, deviceContainer, accentHolder));
            }

            boolean isActuallyConnected = (btWatcher != null && btWatcher.isDeviceCurrentlyConnected(device));
            boolean isSavedDriver = TopwayBtManager.sameMac(savedAddr, device.getAddress());
            String lower = name.toLowerCase(Locale.US);
            if (ivIcon != null && (lower.contains("iphone") || lower.contains("ipad"))) {
                ivIcon.setImageResource(R.drawable.ic_sym_phone_iphone);
            }
            tvStatus.setTextColor(label2);
            if (isActuallyConnected) {
                tvStatus.setText("Connected");
                btnConnect.setVisibility(View.GONE);
                if (ivConnected != null) ivConnected.setVisibility(View.VISIBLE);
            } else {
                tvStatus.setText(isSavedDriver ? "Your phone" : "Paired");
                btnConnect.setText("Connect");
            }

            View.OnClickListener selectListener = v -> {
                if (isBtConnecting) return;

                cleanupDialogBtReceivers();

                // If this device is ALREADY verified as connected (via A2DP, Adapter, Audio routing, or vendor BT)
                if (btWatcher != null && btWatcher.isDeviceCurrentlyConnected(device)) {
                    prefHelper.setSelectedDriverDevice(device.getAddress(), device.getName());
                    isCarPlayConnected = true;
                    updateConnectedPhoneUi(name, "Connected");
                    notifier.show(Notifier.Kind.OK, name + " connected", "Starting CarPlay");
                    if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                        deviceSelectorDialog.dismiss();
                    }
                    launchCarPlay();
                    return;
                }

                // Device is not yet confirmed connected: initiate real connection and gate CarPlay launch on success
                isBtConnecting = true;
                prefHelper.setSelectedDriverDevice(device.getAddress(), device.getName());

                tvStatus.setText("Connecting…");
                btnConnect.setText("Connecting…");

                // Disable all cards while connection is in progress so driver doesn't spam
                for (int i = 0; i < deviceContainer.getChildCount(); i++) {
                    View c = deviceContainer.getChildAt(i);
                    c.setEnabled(false);
                    View b = c.findViewById(R.id.btnConnectPill);
                    if (b != null) b.setEnabled(false);
                }

                showPhoneState(name, "Connecting…", "Connecting…", R.color.ad_caution, false);
                notifier.show(Notifier.Kind.INFO, "Connecting to " + name);

                if (btWatcher != null) {
                    btWatcher.connectToDevice(device, new BluetoothWatcher.DeviceConnectionCallback() {
                        @Override
                        public void onConnecting(BluetoothDevice dev) {
                            runOnUiThread(() -> {
                                if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                                    tvStatus.setText("Connecting…");
                                }
                            });
                        }

                        @Override
                        public void onSuccess(BluetoothDevice dev) {
                            runOnUiThread(() -> {
                                isBtConnecting = false;
                                isCarPlayConnected = true;
                                prefHelper.setSelectedDriverDevice(device.getAddress(), device.getName());

                                if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                                    tvStatus.setText("Connected, opening CarPlay");
                                    btnConnect.setVisibility(View.GONE);
                                    if (ivConnected != null) ivConnected.setVisibility(View.VISIBLE);
                                }

                                updateConnectedPhoneUi(name, "Connected");
                                notifier.show(Notifier.Kind.OK, "Connected to " + name, "Starting CarPlay");

                                clockHandler.postDelayed(() -> {
                                    if (isFinishing()) return;
                                    if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                                        deviceSelectorDialog.dismiss();
                                    }
                                    launchCarPlay();
                                }, 500);
                            });
                        }

                        @Override
                        public void onFailure(BluetoothDevice dev, String errorMessage) {
                            runOnUiThread(() -> {
                                isBtConnecting = false;
                                if (!isCarPlayConnected && !carPlayLinked) {
                                    updateDisconnectedPhoneUi();
                                }

                                if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                                    tvStatus.setText("Couldn't confirm. Already connected?");
                                    btnConnect.setText("Open CarPlay");

                                    View.OnClickListener launchAnywayListener = fl -> {
                                        prefHelper.setSelectedDriverDevice(device.getAddress(), device.getName());
                                        if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
                                            deviceSelectorDialog.dismiss();
                                        }
                                        launchCarPlay();
                                    };

                                    card.setOnClickListener(launchAnywayListener);
                                    btnConnect.setOnClickListener(launchAnywayListener);

                                    // Re-enable cards for retry or choosing another device
                                    for (int i = 0; i < deviceContainer.getChildCount(); i++) {
                                        View c = deviceContainer.getChildAt(i);
                                        c.setEnabled(true);
                                        View b = c.findViewById(R.id.btnConnectPill);
                                        if (b != null) b.setEnabled(true);
                                    }
                                }

                                notifier.show(Notifier.Kind.CAUTION, "Couldn't confirm " + name, "If it's connected, tap Open CarPlay, or check Phone settings");
                            });
                        }
                    });
                } else {
                    isBtConnecting = false;
                    notifier.show(Notifier.Kind.ALERT, "Bluetooth is unavailable");
                }
            };

            card.setOnClickListener(selectListener);
            btnConnect.setOnClickListener(selectListener);
            deviceContainer.addView(card);
        }
    }

    private void initMediaReceiver() {
        try {
            startService(new Intent(this, MediaSyncService.class));
        } catch (Exception ignored) {}

        // In-process now-playing updates (no external broadcast listener so metadata cannot be spoofed).
        MediaStateHolder.getInstance().addListener(mediaStateListener);
    }

    private final MediaStateHolder.Listener mediaStateListener = this::applyMediaSnapshot;
    private android.graphics.Bitmap lastDashArtBmp;
    private android.graphics.Bitmap lastAudioArtBmp;
    private boolean dashArtAppliedOnce = false;
    private boolean audioArtAppliedOnce = false;

    private void applyMediaSnapshot(MediaStateHolder.Snapshot s) {
        if (s == null) return;
        if (isRadioPlaying && SystemClock.elapsedRealtime() < radioStartGraceUntilMs) return;
        if (PlaybackPolicy.keepRadio(lastMediaWasRadio, s.playing)) return;
        if (s.hasTrack() || s.playing) {
            lastMediaWasRadio = false;
            if (s.playing && isRadioPlaying) {
                stopRadioSilently();
            }
            setTrackText(s.hasTrack() ? s.title : "Playing", s.artist != null ? s.artist : "");
            setPlayState(s.playing);
        } else if (!isRadioPlaying) {
            if (tvTrackTitle != null) tvTrackTitle.setText("Nothing playing");
            if (tvTrackArtist != null) tvTrackArtist.setText("Phone or radio");
            TextView audioTitle = viewAudio != null ? viewAudio.findViewById(R.id.tvAudioTrackTitle) : null;
            TextView audioArtist = viewAudio != null ? viewAudio.findViewById(R.id.tvAudioTrackArtist) : null;
            if (audioTitle != null) audioTitle.setText("Nothing playing");
            if (audioArtist != null) audioArtist.setText("Choose a source below");
            setPlayState(false);
        }

        String sourceName = s.sourcePackage != null ? appLabel(s.sourcePackage) : "";
        if (viewDash != null) {
            if (!dashArtAppliedOnce || s.art != lastDashArtBmp) {
                dashArtAppliedOnce = true;
                lastDashArtBmp = s.art;
                ImageView art = viewDash.findViewById(R.id.ivAlbumArt);
                View placeholder = viewDash.findViewById(R.id.ivAlbumArtPlaceholder);
                if (art != null) art.setImageBitmap(s.art);
                if (placeholder != null) {
                    int vis = s.art != null ? View.GONE : View.VISIBLE;
                    if (placeholder.getVisibility() != vis) placeholder.setVisibility(vis);
                }
            }
            TextView source = viewDash.findViewById(R.id.tvTrackSource);
            if (source != null) source.setText(s.hasTrack() ? sourceName : "");
        }
        if (viewAudio != null) {
            if (!audioArtAppliedOnce || s.art != lastAudioArtBmp) {
                audioArtAppliedOnce = true;
                lastAudioArtBmp = s.art;
                ImageView art = viewAudio.findViewById(R.id.ivAudioAlbumArt);
                View placeholder = viewAudio.findViewById(R.id.ivAudioAlbumArtPlaceholder);
                if (art != null) art.setImageBitmap(s.art);
                if (placeholder != null) {
                    int vis = s.art != null ? View.GONE : View.VISIBLE;
                    if (placeholder.getVisibility() != vis) placeholder.setVisibility(vis);
                }
            }
            TextView activeSource = viewAudio.findViewById(R.id.tvAudioActiveSource);
            if (activeSource != null && !isRadioPlaying) {
                activeSource.setText(!sourceName.isEmpty() ? sourceName : "No source");
            }
        }
        // Only a CarPlay bridge actively playing updates the projection banner; never flip disconnected state to true permanently.
        if (s.playing && isCarPlayBridge(s.sourcePackage)) {
            String savedName = getDeviceNameFromAddress(prefHelper.getSelectedDriverDevice());
            updateConnectedPhoneUi(savedName != null ? savedName : "Phone", "CarPlay active");
        }
        syncAudioRouteUi();
    }

    private boolean isCarPlayBridge(String pkg) {
        if (pkg == null) return false;
        return pkg.equals(prefHelper.getCarPlayPackage()) || pkg.contains("zlink") || pkg.contains("zjinnova")
                || pkg.contains("diplay") || pkg.contains("carplay") || pkg.contains("autokit") || pkg.contains("carlinke");
    }

    private void launchCarPlay() {
        // 1. The app the user chose in Settings.
        if (launchAppPackage(prefHelper.getCarPlayPackage())) {
            checkCarPlayOpened(carPlayAppName());
            return;
        }

        // 2. Zlink's explicit entry point.
        try {
            Intent zlinkIntent = new Intent("zjinnova.android.intent.action.ZLINK_MAIN");
            zlinkIntent.putExtra("page", "LINK");
            zlinkIntent.putExtra("feature", "carplay");
            zlinkIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (zlinkIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(zlinkIntent);
                checkCarPlayOpened("Zlink");
                return;
            }
        } catch (Exception ignored) {}

        // 3. Common CarPlay bridge apps; remember the one that worked.
        String[] commonCarPlayPackages = {
                "com.zjinnova.zlink",
                "com.zlink.carplay",
                "com.speedplay.carplay",
                "cn.manstep.phonemirrorbox",
                "com.zlink",
                "com.shihab.diplay",
                "com.autokit",
                "com.carlinke"
        };
        for (String fallback : commonCarPlayPackages) {
            if (launchAppPackage(fallback)) {
                prefHelper.setCarPlayPackage(fallback);
                prefHelper.setCarPlayName(appLabel(fallback));
                checkCarPlayOpened(appLabel(fallback));
                return;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("No CarPlay app found")
                .setMessage("Couldn't open " + prefHelper.getCarPlayName() + " or another CarPlay app. Choose the app that runs CarPlay on this head unit.")
                .setPositiveButton("Choose app", (dialog, which) -> showCarPlayPicker())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private volatile boolean activityResumed;
    private String pendingCarPlayApp = "";
    private final Runnable carPlayOpenCheck = () -> {
        if (!activityResumed || isFinishing()) return;
        // Wireless CarPlay is started from the iPhone: TLINK5 has its own Bluetooth name,
        // which the head unit's Bluetooth app does not list.
        String linkName = CarPlayLink.bluetoothName();
        notifier.show(Notifier.Kind.ALERT, pendingCarPlayApp + " didn't open CarPlay",
                linkName.isEmpty()
                        ? "On the iPhone, open Settings > General > CarPlay and choose this car"
                        : "On the iPhone, open Settings > General > CarPlay and choose \"" + linkName + "\"");
    };

    /**
     * Some CarPlay apps (Zlink, TLINK) close straight away when no phone is connected, so
     * the launcher comes back and nothing seems to happen. If it is still in front a moment
     * after the launch, say so instead of failing silently.
     */
    private void checkCarPlayOpened(String appName) {
        pendingCarPlayApp = appName;
        clockHandler.removeCallbacks(carPlayOpenCheck);
        clockHandler.postDelayed(carPlayOpenCheck, 2500);
    }

    /** The CarPlay app's name as installed (cached), or the saved name when it is not installed. */
    private String carPlayAppName() {
        String pkg = prefHelper.getCarPlayPackage();
        String cached = lookupInstalledLabel(pkg);
        return cached != null ? cached : prefHelper.getCarPlayName();
    }

    private String appLabel(String pkg) {
        String cached = lookupInstalledLabel(pkg);
        return cached != null ? cached : pkg;
    }

    private String lookupInstalledLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        String cached = appLabelCache.get(pkg);
        if (cached != null) {
            return MISSING_LABEL.equals(cached) ? null : cached;
        }
        try {
            PackageManager pm = getPackageManager();
            String label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            appLabelCache.put(pkg, label);
            return label;
        } catch (Exception e) {
            appLabelCache.put(pkg, MISSING_LABEL);
            return null;
        }
    }

    private boolean launchApp(AppInfo app) {
        if (app == null) return false;
        try {
            if (app.getActivityName() != null && !app.getActivityName().isEmpty()) {
                Intent intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
                intent.setComponent(new ComponentName(app.getPackageName(), app.getActivityName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(intent);
                return true;
            }
        } catch (Exception ignored) {}
        return launchAppPackage(app.getPackageName());
    }

    private boolean launchAppPackage(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return false;
        try {
            PackageManager pm = getPackageManager();
            Intent intent = pm.getLaunchIntentForPackage(packageName);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(intent);
                return true;
            }

            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            mainIntent.setPackage(packageName);
            List<ResolveInfo> activities = pm.queryIntentActivities(mainIntent, 0);
            if (activities != null && !activities.isEmpty()) {
                ResolveInfo info = activities.get(0);
                ComponentName cn = new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
                Intent launchIntent = new Intent(Intent.ACTION_MAIN);
                launchIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                launchIntent.setComponent(cn);
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(launchIntent);
                return true;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    private List<AppInfo> loadInstalledApps() {
        List<AppInfo> list = new ArrayList<>();
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN, null);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> resolvedApps = pm.queryIntentActivities(intent, 0);
        for (ResolveInfo ri : resolvedApps) {
            if (ri.activityInfo.packageName.equals(getPackageName())) {
                continue;
            }
            String label = ri.loadLabel(pm).toString();
            // Icons are loaded lazily and cached at 72dp by AppsGridAdapter.
            list.add(new AppInfo(label, ri.activityInfo.packageName, ri.activityInfo.name, null));
        }

        Collections.sort(list, (a, b) -> a.getLabel().compareToIgnoreCase(b.getLabel()));
        return list;
    }

    private void checkPermissions() {
        String[] permissions = {
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
        };

        List<String> needed = new ArrayList<>();
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                needed.add(p);
            }
        }

        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), PERMISSION_REQ_CODE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQ_CODE && gpsManager != null) {
            gpsManager.start();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        if (!inSafeMode && currentActiveRailBtn != null) out.putInt("active_tab", tabIndexFor(currentActiveRailBtn));
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (inSafeMode) return;
        makeFullScreen();
        if (gpsManager != null) {
            gpsManager.start();
            gpsManager.setUiVisible(true);
        }
        if (btWatcher != null) btWatcher.forceRefresh();
        if (TopwayBtManager.isAvailable()) TopwayBtManager.getInstance().refreshPairedDevices();
        if (TwCarData.isAvailable() && prefHelper.isAcHudEnabled() && AcOverlayService.canDrawOverlays(this)) {
            AcOverlayService.start(this);
        }
        if (viewSetup != null) {
            refreshMediaAccessRow();
            refreshAcOverlayRow();
        }
        rescheduleClockTick();
        clockHandler.removeCallbacks(carPlayLinkPoll);
        clockHandler.post(carPlayLinkPoll);
        checkAutoTheme();
    }

    @Override
    protected void onPause() {
        super.onPause();
        activityResumed = false;
        if (inSafeMode) return;
        if (gpsManager != null) gpsManager.setUiVisible(false);
        if (clockTick != null) clockHandler.removeCallbacks(clockTick);
        clockHandler.removeCallbacks(carPlayLinkPoll);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (appsAdapter != null && (level >= TRIM_MEMORY_UI_HIDDEN
                || level == TRIM_MEMORY_RUNNING_LOW
                || level == TRIM_MEMORY_RUNNING_CRITICAL)) {
            appsAdapter.clearIconCache();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (appsAdapter != null) {
            appsAdapter.clearIconCache();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        clockHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        if (reportController != null) reportController.close();
        if (notifier != null) notifier.dismiss();
        if (acHudOverlay != null) acHudOverlay.animate().cancel();
        lastDashArtBmp = null;
        lastAudioArtBmp = null;
        wallpaperImage = null;
        btnSelectDriverPhone = null;
        btnSelectCarPlayApp = null;
        btnSelectRadioApp = null;
        btnSelectMapApp = null;
        if (activeButtonMonitor != null) {
            activeButtonMonitor.stop();
            activeButtonMonitor = null;
        }
        if (inSafeMode) return;
        if (gpsManager != null) gpsManager.stop();
        if (btWatcher != null) btWatcher.stop();
        if (thermometerWatcher != null) thermometerWatcher.stop();
        if (topwayRadio != null) {
            if (isRadioPlaying) topwayRadio.pause(this);
            topwayRadio.stop();
        }
        audioRouteSwitcher.cancel();
        if (acBusListener != null) {
            TwBus.getInstance().removeListener(acBusListener);
            acBusListener = null;
        }
        if (topwayBtListener != null) {
            TopwayBtManager.getInstance().removeListener(topwayBtListener);
            topwayBtListener = null;
        }
        if (addBtDeviceDialog != null && addBtDeviceDialog.isShowing()) {
            addBtDeviceDialog.dismiss();
        }
        cleanupDialogBtReceivers();
        if (deviceSelectorDialog != null && deviceSelectorDialog.isShowing()) {
            deviceSelectorDialog.dismiss();
        }
        MediaStateHolder.getInstance().removeListener(mediaStateListener);
        if (packageReceiver != null) {
            try {
                unregisterReceiver(packageReceiver);
            } catch (Exception ignored) {}
        }
    }
}
