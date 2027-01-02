package com.apexdrive.launcher.services;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.apexdrive.launcher.utils.PreferenceHelper;
import com.apexdrive.launcher.utils.UnitMath;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Outside temperature from, in priority order: a manual value, the vehicle (CAN broadcast,
 * vendor Settings key or system property), the built-in ambient sensor, and online weather.
 *
 * The raw reading of each source is kept separately and the calibration offset is applied
 * exactly once, when the value is published. With no reading at all the listener receives
 * "" and a NaN temperature so the status bar hides the temperature indicator cleanly;
 * nothing is invented.
 *
 * All state is read and written on the main thread. Worker threads (weather) hand their
 * result over with a single post to the main handler.
 */
public class CarThermometerWatcher implements SensorEventListener {

    public interface TemperatureListener {
        /** tempCelsius is {@link Float#NaN} when there is no reading. */
        void onTemperatureUpdated(String tempFormatted, float tempCelsius, String condition);
    }

    private enum Source { MANUAL, VEHICLE, SENSOR, WEATHER }

    /** A vehicle reading older than this is no longer shown. */
    private static final long VEHICLE_MAX_AGE_MS = 15 * 60 * 1000L;
    /** A weather reading older than this is no longer shown. */
    private static final long WEATHER_MAX_AGE_MS = 45 * 60 * 1000L;

    private final Context context;
    private final TemperatureListener listener;
    private final PreferenceHelper prefHelper;
    private SensorManager sensorManager;
    private Sensor tempSensor;
    private BroadcastReceiver canbusReceiver;
    private TwBus.Listener twTempListener;
    private final Handler pollHandler = new Handler(Looper.getMainLooper());
    private boolean useFahrenheit = false;
    private volatile boolean stopped = false;

    // Per-source raw readings (indexed by Source.ordinal()).
    private final float[] rawC = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private final long[] readAt = new long[4];
    private final String[] label = {"Manual", "Car sensor", "Built-in sensor", "Outside"};
    private float offsetC;

    // What is currently shown. Volatile so the getters are safe from any thread.
    private volatile float displayedC = Float.NaN;
    private volatile float displayedRawC = Float.NaN;
    private volatile String displayedCondition = "No data";
    private volatile String displayedCity = "";

    private static final long POLL_INTERVAL_MS = 60 * 1000L;
    private long lastBroadcastAt = 0;

    /**
     * Key names that say "outside temperature": out_temp, outside_temperature, ext.temp,
     * ambient_air_temp, temp_out and the like. Head units name these differently, so the
     * Settings tables and broadcast extras are searched by name instead of a fixed list.
     */
    private static final Pattern OUTSIDE_TEMP_KEY = Pattern.compile(
            "(?i).*(out|outside|outdoor|ext|exterior|external|ambient|env)[_.-]?(air[_.-]?)?(temp|tmp).*"
                    + "|.*(temp|tmp)[_.-]?(out|outside|outdoor|ext|exterior|external|ambient)([_.-].*)?");
    /** Names that look like an outside temperature but are something else. */
    private static final Pattern NOT_OUTSIDE_KEY = Pattern.compile(
            "(?i).*(cpu|soc|chip|board|batt|bat_|coolant|water|oil|engine|inside|inner|indoor|cabin|interior"
                    + "|set|target|seat|unit|max|min|alarm|warn|enable|switch|show|display_mode).*");
    private long lastSettingsScanAt = 0;
    /** Table and key that last gave a reading, read directly on later polls. */
    private Uri foundTable;
    private String foundKey;
    private final ArrayDeque<String> history = new ArrayDeque<>();
    // Background worker for Settings.System/Global scans and SystemProperties checks (never on UI thread).
    private ExecutorService vehicleScanExecutor;
    // Incremented on every live CAN/TwBus broadcast so an older in-flight scan result is discarded.
    private final AtomicInteger vehicleBroadcastGen = new AtomicInteger(0);
    private volatile boolean vehicleScanInFlight = false;

    private String weatherCity = "";
    private static final int MAX_HTTP_BYTES = 64 * 1024;
    private ExecutorService weatherExecutor;
    private String weatherEtagCell = "";
    private String weatherEtag = "";
    private String weatherLastModified = "";
    private float lastWeatherTempC = Float.NaN;
    private String lastWeatherCondition = "Outside";
    // Weather scheduling. Times are SystemClock.elapsedRealtime(); 0 means "never".
    private static final long WEATHER_REFRESH_MS = 10 * 60 * 1000L;
    private static final long WEATHER_RETRY_BASE_MS = 30 * 1000L;
    private double lastWeatherLat = 0.0;
    private double lastWeatherLon = 0.0;
    private long lastWeatherSuccessAt = 0;
    private long lastWeatherAttemptAt = 0;
    private int weatherFailures = 0;
    private boolean weatherFetching = false;
    private volatile int weatherGeneration;
    private LocationListener coarseLocationListener;
    private Runnable coarseLocationTimeout;

    public void disableWeather() {
        weatherGeneration++;
        cancelCoarseLocationRequest();
        if (weatherExecutor != null) weatherExecutor.shutdownNow();
        weatherExecutor = null;
        weatherFetching = false;
        weatherFailures = 0;
        lastWeatherSuccessAt = lastWeatherAttemptAt = 0;
        lastWeatherLat = lastWeatherLon = lastFetchLat = lastFetchLon = 0;
        weatherEtagCell = weatherEtag = weatherLastModified = weatherCity = "";
        rawC[Source.WEATHER.ordinal()] = lastWeatherTempC = Float.NaN;
        readAt[Source.WEATHER.ordinal()] = 0;
        publish();
    }

    static boolean retryDue(int failures, long elapsed) {
        if (failures <= 0) return true;
        long delay = WEATHER_RETRY_BASE_MS << Math.min(failures - 1, 5);
        return elapsed >= Math.min(WEATHER_REFRESH_MS, delay);
    }

    static boolean acceptsWeather(int request, int current, boolean enabled) {
        return enabled && request == current;
    }

    /** True only when the user wants temperature shown and a real reading exists. */
    public static boolean shouldDisplayTemperature(boolean statusEnabled, float tempCelsius) {
        return statusEnabled && !Float.isNaN(tempCelsius);
    }

    /** Periodic vehicle polling only runs before the first boot scan or while a cached key exists. */
    static boolean shouldRunPeriodicSettingsScan(boolean initialScanDone, boolean hasCachedKey) {
        return !initialScanDone || hasCachedKey;
    }

    private boolean acceptsWeather(int request) {
        return acceptsWeather(request, weatherGeneration, !stopped && isOnlineWeatherEnabled());
    }
    private double lastFetchLat = 0.0;
    private double lastFetchLon = 0.0;

    public CarThermometerWatcher(Context context, TemperatureListener listener) {
        this.context = context;
        this.listener = listener;
        this.prefHelper = new PreferenceHelper(context);
        this.offsetC = prefHelper.getTempOffset();
        this.useFahrenheit = prefHelper.isTempFahrenheit();
        // Only a value the driver typed in is restored. Sensor, vehicle and weather
        // readings are never replayed from a previous run as if they were live.
        float saved = prefHelper.getSavedTempCelsius();
        if (prefHelper.isManualTempCalibration() && !Float.isNaN(saved)) {
            rawC[Source.MANUAL.ordinal()] = saved;
            label[Source.MANUAL.ordinal()] = prefHelper.getSavedCondition();
        }
    }

    /** Temperature unit, independent of the speed unit. Persisted. */
    public void setUseFahrenheit(boolean useFahrenheit) {
        this.useFahrenheit = useFahrenheit;
        prefHelper.setTempFahrenheit(useFahrenheit);
        publish();
    }

    public boolean isFahrenheit() {
        return useFahrenheit;
    }

    public boolean hasReading() {
        return !Float.isNaN(displayedC);
    }

    /** Displayed temperature including the calibration offset, or {@link Float#NaN} when there is none. */
    public float getCurrentTempCelsius() {
        return displayedC;
    }

    /** Raw reading of the source being displayed, before the offset, or NaN when there is none. */
    public float getRawTempCelsius() {
        return displayedRawC;
    }

    public void setManualTemp(float tempC, String condition) {
        rawC[Source.MANUAL.ordinal()] = tempC;
        readAt[Source.MANUAL.ordinal()] = SystemClock.elapsedRealtime();
        if (condition != null) label[Source.MANUAL.ordinal()] = condition;
        prefHelper.setSavedTempCelsius(tempC);
        prefHelper.setSavedCondition(label[Source.MANUAL.ordinal()]);
        prefHelper.setManualTempCalibration(true);
        publish();
    }

    public void setTempOffset(float offset) {
        if (Float.isNaN(offset)) return;
        offsetC = offset;
        prefHelper.setTempOffset(offset);
        publish();
    }

    /**
     * Sets the offset so that the displayed source shows {@code targetCelsius}.
     * @return false when there is no reading to calibrate against
     */
    public boolean calibrateDisplayedTo(float targetCelsius) {
        if (Float.isNaN(displayedRawC) || Float.isNaN(targetCelsius)) return false;
        setTempOffset(targetCelsius - displayedRawC);
        return true;
    }

    public void clearManualCalibration() {
        prefHelper.setManualTempCalibration(false);
        prefHelper.setTempOffset(0.0f);
        offsetC = 0.0f;
        rawC[Source.MANUAL.ordinal()] = Float.NaN;
        publish();
    }

    public void start() {
        stopped = false;
        publish();

        try {
            sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager != null) {
                tempSensor = sensorManager.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE);
                if (tempSensor != null) {
                    sensorManager.registerListener(this, tempSensor, SensorManager.SENSOR_DELAY_NORMAL);
                }
            }
        } catch (Exception ignored) {}

        canbusReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (intent == null) return;
                parseCanbusTempIntent(intent);
            }
        };

        // Vendor actions: names collected from common Chinese head-unit firmwares.
        // [verify in car] which of these the unit really sends, and with which extras.
        IntentFilter filter = new IntentFilter();
        filter.addAction("android.intent.action.AIR_CONDITION_CHANGED");
        filter.addAction("com.android.ecar.cannews");
        filter.addAction("com.canbus.temperature");
        filter.addAction("com.microntek.canbus.display");
        filter.addAction("com.microntek.canbus.temperature");
        filter.addAction("com.ts.can.temperature");
        filter.addAction("action.hct.canbus.temp");
        filter.addAction("com.syu.canbus");
        filter.addAction("com.hiworld.canbus.carinfo");
        filter.addAction("com.raise.canbus");
        filter.addAction("com.android.settings.CANBUS_CAR_INFO");

        try {
            context.registerReceiver(canbusReceiver, filter);
        } catch (Exception ignored) {}

        // Topway (Allwinner T3) live CANbus exterior temperature on shared TwBus (0x0508).
        if (TwCarData.isAvailable()) {
            twTempListener = (id, arg1, arg2, obj) -> {
                if (stopped || id != (TwCarData.ID_OUTSIDE_TEMP & 0xFFFF)) return;
                final float c = TwCarData.parseOutsideTempCelsius(obj);
                final String rawDesc = "TWUtil 0x0508 arg1=" + arg1 + " arg2=" + arg2 + " " + TwCarData.describe(obj);
                if (Float.isNaN(c)) {
                    pollHandler.post(() -> {
                        if (!stopped) note(rawDesc + " (ignored)");
                    });
                    return;
                }
                vehicleBroadcastGen.incrementAndGet();
                pollHandler.post(() -> {
                    if (stopped) return;
                    lastBroadcastAt = SystemClock.elapsedRealtime();
                    foundTable = null;
                    foundKey = "TWUtil 0x0508";
                    note("TWUtil 0x0508=" + c + " C");
                    acceptVehicleValue(c);
                });
            };
            TwBus bus = TwBus.getInstance();
            bus.addListener(twTempListener);
            if (bus.isOpen()) {
                bus.write(TwCarData.ID_OUTSIDE_TEMP & 0xFFFF, 0xff);
            } else {
                // TwBus opens asynchronously; re-query once open if no 0x0508 arrived yet.
                pollHandler.postDelayed(() -> {
                    if (!stopped && lastBroadcastAt == 0 && bus.isOpen()) {
                        bus.write(TwCarData.ID_OUTSIDE_TEMP & 0xFFFF, 0xff);
                    }
                }, 2500L);
            }
        }

        scheduleVehicleScan();
        startPeriodicPoll();

        // Immediate automatic location-based weather sync on ignition / boot
        if (isOnlineWeatherEnabled()) {
            triggerImmediateLocationWeatherSync();
        }
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    public void triggerImmediateLocationWeatherSync() {
        if (!isOnlineWeatherEnabled()) return;
        // Only an existing location is used: the last known fix, else the saved coarse
        // location. There is no IP-based lookup (P-37).
        Location last = null;
        if (hasLocationPermission()) {
            try {
                LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
                if (lm != null) {
                    last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                    if (last == null) last = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                    if (last == null) last = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
                }
            } catch (SecurityException ignored) {
                // Permission revoked mid-call: fall back to the saved location below.
            } catch (Exception ignored) {
            }
        }
        if (last != null && (last.getLatitude() != 0.0 || last.getLongitude() != 0.0)) {
            fetchOnlineWeather(last.getLatitude(), last.getLongitude());
        } else if (prefHelper.hasSavedWeatherLocation()) {
            fetchOnlineWeather(prefHelper.getSavedWeatherLat(), prefHelper.getSavedWeatherLon());
        } else {
            requestSingleCoarseLocationForWeather();
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void requestSingleCoarseLocationForWeather() {
        if (stopped || !isOnlineWeatherEnabled() || !hasLocationPermission() || coarseLocationListener != null) return;
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null || !lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return;
            coarseLocationListener = new LocationListener() {
                @Override public void onLocationChanged(Location loc) {
                    cancelCoarseLocationRequest();
                    if (!stopped && loc != null && (loc.getLatitude() != 0.0 || loc.getLongitude() != 0.0)) {
                        onLocationUpdated(loc.getLatitude(), loc.getLongitude());
                    }
                }
                @Override public void onStatusChanged(String p, int s, Bundle e) {}
                @Override public void onProviderEnabled(String p) {}
                @Override public void onProviderDisabled(String p) {}
            };
            lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, coarseLocationListener, Looper.getMainLooper());
            coarseLocationTimeout = this::cancelCoarseLocationRequest;
            pollHandler.postDelayed(coarseLocationTimeout, 15_000L);
        } catch (Exception ignored) {
            cancelCoarseLocationRequest();
        }
    }

    private void cancelCoarseLocationRequest() {
        if (coarseLocationTimeout != null) {
            pollHandler.removeCallbacks(coarseLocationTimeout);
            coarseLocationTimeout = null;
        }
        if (coarseLocationListener != null) {
            try {
                LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
                if (lm != null) lm.removeUpdates(coarseLocationListener);
            } catch (Exception ignored) {}
            coarseLocationListener = null;
        }
    }

    /** Weather makes network calls only when the user has allowed it and auto weather is on. */
    private boolean isOnlineWeatherEnabled() {
        return prefHelper.isOnlineWeatherAllowed() && prefHelper.isAutoWeatherEnabled();
    }

    @SuppressWarnings("deprecation")
    private boolean hasActiveNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception ignored) {
            return false;
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public void onLocationUpdated(double latitude, double longitude) {
        if (latitude == 0.0 && longitude == 0.0) return;
        if (!isOnlineWeatherEnabled()) return;
        double rLat = round2(latitude), rLon = round2(longitude);
        if (!prefHelper.hasSavedWeatherLocation()
                || (float) rLat != (float) prefHelper.getSavedWeatherLat()
                || (float) rLon != (float) prefHelper.getSavedWeatherLon()) {
            prefHelper.setSavedWeatherLocation(rLat, rLon); // written only when the 1 km cell changes
        }

        lastFetchLat = latitude;
        lastFetchLon = longitude;
        boolean moved = lastWeatherSuccessAt != 0
                && (Math.abs(latitude - lastWeatherLat) > 0.03 || Math.abs(longitude - lastWeatherLon) > 0.03); // ~3 km
        if (moved) {
            fetchOnlineWeather(latitude, longitude);
        } else {
            refreshWeatherIfDue();
        }
    }

    /**
     * Fetches when the last successful reading is old, or after a failure once the
     * backoff (30 s doubling to 10 min) has passed. A failed attempt no longer blocks
     * retries for 10 minutes.
     */
    private void refreshWeatherIfDue() {
        if (!isOnlineWeatherEnabled() || weatherFetching) return;
        if (lastFetchLat == 0.0 && lastFetchLon == 0.0) return;
        long now = SystemClock.elapsedRealtime();
        if (weatherFailures == 0 && lastWeatherSuccessAt != 0 && now - lastWeatherSuccessAt < WEATHER_REFRESH_MS) {
            return;
        }
        fetchOnlineWeather(lastFetchLat, lastFetchLon);
    }

    public void fetchOnlineWeather(double latitude, double longitude) {
        if (!isOnlineWeatherEnabled() || weatherFetching) return;
        if (latitude == 0.0 && longitude == 0.0) return;
        long now = SystemClock.elapsedRealtime();
        if (stopped || !retryDue(weatherFailures, now - lastWeatherAttemptAt)) return;
        // Skip spawning HTTP threads when the head unit has no active internet connection.
        if (!hasActiveNetwork()) return;
        final int generation = weatherGeneration;
        lastWeatherAttemptAt = now;
        weatherFetching = true;
        lastFetchLat = latitude;
        lastFetchLon = longitude;

        final String knownCity = weatherCity;
        final String cellKey = String.format(Locale.US, "%.2f,%.2f", latitude, longitude);
        final boolean sameCell = cellKey.equals(weatherEtagCell);
        final String reqEtag = sameCell ? weatherEtag : "";
        final String reqLastMod = sameCell ? weatherLastModified : "";
        final boolean needCity = weatherCity.isEmpty()
                || Math.abs(latitude - lastWeatherLat) > 0.03 || Math.abs(longitude - lastWeatherLon) > 0.03;

        if (weatherExecutor == null || weatherExecutor.isShutdown()) {
            weatherExecutor = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "ApexWeather");
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
        }
        final ExecutorService exec = weatherExecutor;
        try {
            // Forecast and reverse-geocode depend only on (lat, lon) so they run concurrently.
            final Future<String> cityFuture = needCity
                    ? exec.submit(() -> acceptsWeather(generation) ? resolveCityName(latitude, longitude) : "")
                    : null;
            exec.execute(() -> {
                try {
                    if (!acceptsWeather(generation)) return;
                    String urlStr = String.format(Locale.US,
                            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current_weather=true",
                            latitude, longitude);
                    HttpResult resp = httpGet(urlStr, 4000, reqEtag, reqLastMod);
                    if (resp.code == HttpURLConnection.HTTP_NOT_MODIFIED && !Float.isNaN(lastWeatherTempC)) {
                        String city = cityFuture != null ? awaitCity(cityFuture, knownCity) : knownCity;
                        pollHandler.post(() -> onWeatherResult(generation, lastWeatherTempC, lastWeatherCondition, city,
                                latitude, longitude, cellKey, resp.etag, resp.lastModified));
                        return;
                    }
                    if (resp.code == 200 && resp.body != null) {
                        JSONObject json = new JSONObject(resp.body);
                        if (json.has("current_weather")) {
                            JSONObject cw = json.getJSONObject("current_weather");
                            final float temp = (float) cw.getDouble("temperature");
                            final String condition = mapWeatherCode(cw.optInt("weathercode", 0));
                            final String city = cityFuture != null ? awaitCity(cityFuture, "") : knownCity;
                            pollHandler.post(() -> onWeatherResult(generation, temp, condition, city,
                                    latitude, longitude, cellKey, resp.etag, resp.lastModified));
                            return;
                        }
                    }
                } catch (Exception ignored) {}
                if (cityFuture != null) cityFuture.cancel(true);
                pollHandler.post(() -> { if (acceptsWeather(generation)) onWeatherFailed(); }); // reached on any failure
            });
        } catch (Exception ignored) {
            weatherFetching = false;
        }
    }

    private static String awaitCity(Future<String> cityFuture, String fallback) {
        try {
            String city = cityFuture.get(3500L, TimeUnit.MILLISECONDS);
            return city != null ? city : fallback;
        } catch (Exception ignored) {
            cityFuture.cancel(true);
            return fallback;
        }
    }

    private static final class HttpResult {
        final int code;
        final String body;
        final String etag;
        final String lastModified;

        HttpResult(int code, String body, String etag, String lastModified) {
            this.code = code;
            this.body = body;
            this.etag = etag != null ? etag : "";
            this.lastModified = lastModified != null ? lastModified : "";
        }
    }

    private static HttpResult httpGet(String urlStr, int timeoutMs, String ifNoneMatch, String ifModifiedSince) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            if (ifNoneMatch != null && !ifNoneMatch.isEmpty()) {
                conn.setRequestProperty("If-None-Match", ifNoneMatch);
            }
            if (ifModifiedSince != null && !ifModifiedSince.isEmpty()) {
                conn.setRequestProperty("If-Modified-Since", ifModifiedSince);
            }
            int code = conn.getResponseCode();
            String etag = conn.getHeaderField("ETag");
            String lastMod = conn.getHeaderField("Last-Modified");
            if (code == 200) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    StringBuilder sb = new StringBuilder();
                    char[] buf = new char[2048];
                    int total = 0;
                    int n;
                    while ((n = reader.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_HTTP_BYTES) return new HttpResult(-1, null, "", "");
                        sb.append(buf, 0, n);
                    }
                    return new HttpResult(code, sb.toString(), etag, lastMod);
                }
            }
            return new HttpResult(code, null, etag, lastMod);
        } catch (Exception ignored) {
            return new HttpResult(-1, null, "", "");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Runs on the main thread: all weather fields change together. */
    private void onWeatherResult(int generation, float tempC, String condition, String city, double lat, double lon,
                                 String cellKey, String etag, String lastModified) {
        if (!acceptsWeather(generation)) return;
        weatherFetching = false;
        if (stopped) return;
        if (!UnitMath.isPlausibleOutsideCelsius(tempC)) {
            onWeatherFailed();
            return;
        }
        weatherFailures = 0;
        lastWeatherSuccessAt = SystemClock.elapsedRealtime();
        lastWeatherLat = lat;
        lastWeatherLon = lon;
        boolean newCell = !cellKey.equals(weatherEtagCell);
        weatherEtagCell = cellKey;
        if (etag != null && !etag.isEmpty()) weatherEtag = etag;
        else if (newCell) weatherEtag = "";
        if (lastModified != null && !lastModified.isEmpty()) weatherLastModified = lastModified;
        else if (newCell) weatherLastModified = "";
        lastWeatherTempC = tempC;
        lastWeatherCondition = condition;
        weatherCity = city; // "" when unknown, so a city from an earlier place is not kept
        label[Source.WEATHER.ordinal()] = condition;
        setReading(Source.WEATHER, tempC);
    }

    /** Runs on the main thread. The previous value ages out instead of staying "live". */
    private void onWeatherFailed() {
        weatherFetching = false;
        if (stopped) return;
        weatherFailures++;
    }

    /** Blocking; call from a worker thread. Returns "" when unknown. */
    private String resolveCityName(double latitude, double longitude) {
        try {
            String geoUrl = String.format(Locale.US,
                    "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.2f&longitude=%.2f&localityLanguage=en",
                    latitude, longitude);
            HttpResult resp = httpGet(geoUrl, 3000, "", "");
            if (resp.code == 200 && resp.body != null) {
                JSONObject obj = new JSONObject(resp.body);
                String city = obj.optString("city", "");
                if (city.isEmpty()) city = obj.optString("locality", "");
                if (city.isEmpty()) city = obj.optString("principalSubdivision", "");
                return city.toUpperCase(Locale.US);
            }
        } catch (Exception ignored) {}
        return "";
    }

    private String mapWeatherCode(int code) {
        if (code == 0) return "Clear";
        if (code >= 1 && code <= 3) return "Partly cloudy";
        if (code == 45 || code == 48) return "Fog";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "Rain";
        if ((code >= 71 && code <= 77) || (code >= 85 && code <= 86)) return "Snow";
        if (code >= 95 && code <= 99) return "Thunderstorm";
        return "Outside";
    }

    /**
     * Vehicle broadcast. Only extras that name an outside temperature are read; generic
     * names such as "temp" or "temperature" could be coolant or cabin air, so they are
     * ignored. Values are taken as degrees Celsius. [verify in car] key names and unit.
     */
    private void parseCanbusTempIntent(Intent intent) {
        vehicleBroadcastGen.incrementAndGet();
        lastBroadcastAt = SystemClock.elapsedRealtime();
        try {
            Bundle extras = intent.getExtras();
            if (extras == null) return;
            note("broadcast " + intent.getAction() + " " + extras.keySet());
            for (String key : extras.keySet()) {
                if (!isOutsideTempKey(key)) continue;
                Object o = extras.get(key);
                if (o instanceof Number) {
                    acceptVehicleValue(((Number) o).floatValue());
                    return;
                }
                if (o instanceof String) {
                    parseAndSetTemp((String) o);
                    return;
                }
            }
        } catch (Exception ignored) {}
    }

    static boolean isOutsideTempKey(String key) {
        return key != null && OUTSIDE_TEMP_KEY.matcher(key).matches() && !NOT_OUTSIDE_KEY.matcher(key).matches();
    }

    /** Pure decision helper: only apply a background scan result if no newer live broadcast arrived. */
    static boolean shouldApplyVehicleScan(boolean stopped, int scanGen, int currentGen, boolean hasValidValue) {
        return !stopped && hasValidValue && scanGen == currentGen;
    }

    private static final class VehicleScanResult {
        final int gen;
        final Uri foundTable;
        final String foundKey;
        final boolean clearCachedKey;
        final long scannedAt;
        final float valueC;
        final List<String> notes;

        VehicleScanResult(int gen, Uri foundTable, String foundKey, boolean clearCachedKey,
                          long scannedAt, float valueC, List<String> notes) {
            this.gen = gen;
            this.foundTable = foundTable;
            this.foundKey = foundKey;
            this.clearCachedKey = clearCachedKey;
            this.scannedAt = scannedAt;
            this.valueC = valueC;
            this.notes = notes;
        }
    }

    private void scheduleVehicleScan() {
        if (stopped || vehicleScanInFlight) return;
        if (vehicleScanExecutor == null || vehicleScanExecutor.isShutdown()) {
            vehicleScanExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "ApexTempScan");
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
        }
        final int genAtStart = vehicleBroadcastGen.get();
        final Uri cachedTable = this.foundTable;
        final String cachedKey = this.foundKey;
        final long prevScanAt = this.lastSettingsScanAt;
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        vehicleScanInFlight = true;
        try {
            vehicleScanExecutor.execute(() -> {
                VehicleScanResult res = runVehicleScan(appCtx, genAtStart, cachedTable, cachedKey, prevScanAt);
                if (stopped) {
                    vehicleScanInFlight = false;
                    return;
                }
                pollHandler.post(() -> applyVehicleScanResult(res));
            });
        } catch (Exception ignored) {
            vehicleScanInFlight = false;
        }
    }

    private VehicleScanResult runVehicleScan(Context appCtx, int genAtStart,
                                             Uri cachedTable, String cachedKey, long prevScanAt) {
        List<String> notes = new ArrayList<>();
        boolean clearCached = false;
        Uri newTable = cachedTable;
        String newKey = cachedKey;
        long scannedAt = prevScanAt;
        float val = Float.NaN;

        if (cachedTable != null && cachedKey != null) {
            val = readSettingsKey(appCtx, cachedTable, cachedKey);
            if (!Float.isNaN(val)) {
                return new VehicleScanResult(genAtStart, cachedTable, cachedKey, false, scannedAt, val, notes);
            }
            // Cached key stopped providing a plausible reading: clear it and re-discover.
            clearCached = true;
            newTable = null;
            newKey = null;
            notes.add("settings cache invalidated: " + cachedTable.getLastPathSegment() + "/" + cachedKey);
        }

        long now = SystemClock.elapsedRealtime();
        if (prevScanAt == 0 || clearCached) {
            scannedAt = now;
            Uri[] tables = {Settings.System.CONTENT_URI, Settings.Global.CONTENT_URI};
            for (Uri table : tables) {
                if (stopped || Thread.currentThread().isInterrupted() || genAtStart != vehicleBroadcastGen.get()) {
                    return new VehicleScanResult(genAtStart, newTable, newKey, clearCached, scannedAt, Float.NaN, notes);
                }
                VehicleScanResult found = scanSettingsTable(appCtx, table, genAtStart, scannedAt, notes);
                if (found != null) return found;
            }
        }

        if (stopped || Thread.currentThread().isInterrupted() || genAtStart != vehicleBroadcastGen.get()) {
            return new VehicleScanResult(genAtStart, newTable, newKey, clearCached, scannedAt, Float.NaN, notes);
        }

        // Fallback: known vendor Settings.System keys.
        try {
            String[] settingKeys = {
                    "can_temperature",
                    "out_temperature",
                    "car_out_temp",
                    "canbus_temp",
                    "exterior_temp",
                    "mcu_out_temp"
            };
            for (String key : settingKeys) {
                String raw = Settings.System.getString(appCtx.getContentResolver(), key);
                float parsed = parseTempString(raw);
                if (!Float.isNaN(parsed)) {
                    return new VehicleScanResult(genAtStart, Settings.System.CONTENT_URI, key, false, scannedAt, parsed, notes);
                }
            }
        } catch (Exception ignored) {}

        float propVal = checkSystemProperties();
        if (!Float.isNaN(propVal)) {
            return new VehicleScanResult(genAtStart, newTable, newKey, clearCached, scannedAt, propVal, notes);
        }
        return new VehicleScanResult(genAtStart, newTable, newKey, clearCached, scannedAt, Float.NaN, notes);
    }

    private void applyVehicleScanResult(VehicleScanResult res) {
        vehicleScanInFlight = false;
        if (stopped || res == null) return;
        for (String line : res.notes) note(line);
        if (res.gen != vehicleBroadcastGen.get()) {
            // A live CAN/TwBus broadcast arrived mid-scan and wins.
            return;
        }
        if (res.scannedAt > lastSettingsScanAt) {
            lastSettingsScanAt = res.scannedAt;
        }
        if (res.clearCachedKey) {
            foundTable = null;
            foundKey = null;
        }
        if (shouldApplyVehicleScan(stopped, res.gen, vehicleBroadcastGen.get(), !Float.isNaN(res.valueC))) {
            if (res.foundTable != null && res.foundKey != null) {
                foundTable = res.foundTable;
                foundKey = res.foundKey;
            }
            acceptVehicleValue(res.valueC);
        }
    }

    /** Searches a whole Settings table for an outside-temperature key with a plausible value. */
    private VehicleScanResult scanSettingsTable(Context appCtx, Uri table, int genAtStart,
                                                long scannedAt, List<String> notes) {
        Cursor c = null;
        try {
            c = appCtx.getContentResolver().query(table, new String[]{"name", "value"}, null, null, null);
            if (c == null) return null;
            while (c.moveToNext()) {
                if (stopped || Thread.currentThread().isInterrupted() || genAtStart != vehicleBroadcastGen.get()) {
                    return null;
                }
                String name = c.getString(0);
                if (!isOutsideTempKey(name)) continue;
                String value = c.getString(1);
                notes.add("settings " + table.getLastPathSegment() + "/" + name + "=" + value);
                float parsed = parseTempString(value);
                if (!Float.isNaN(parsed)) {
                    return new VehicleScanResult(genAtStart, table, name, false, scannedAt, parsed, notes);
                }
            }
        } catch (Exception e) {
            notes.add("settings " + table.getLastPathSegment() + " not readable: " + e.getClass().getSimpleName());
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    private static float readSettingsKey(Context appCtx, Uri table, String key) {
        try {
            String value = Settings.System.CONTENT_URI.equals(table)
                    ? Settings.System.getString(appCtx.getContentResolver(), key)
                    : Settings.Global.getString(appCtx.getContentResolver(), key);
            return parseTempString(value);
        } catch (Exception ignored) {}
        return Float.NaN;
    }

    static float parseTempString(String value) {
        if (value == null) return Float.NaN;
        try {
            String cleaned = value.replaceAll("[^0-9.-]", "");
            if (cleaned.isEmpty()) return Float.NaN;
            float parsed = Float.parseFloat(cleaned);
            return UnitMath.isPlausibleOutsideCelsius(parsed) ? parsed : Float.NaN;
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }

    private void note(String line) {
        if (history.size() >= 20) history.removeFirst();
        history.addLast(line);
    }

    /** What the vehicle sources showed, for the head unit report. Main thread. */
    public String getDiagnostics() {
        StringBuilder sb = new StringBuilder();
        sb.append("Showing: ").append(Float.isNaN(displayedC) ? "no reading" : displayedC + " C")
                .append(" from ").append(displayedCondition).append('\n');
        sb.append("Vehicle key: ").append(foundKey == null ? "none found"
                : (foundTable != null ? foundTable.getLastPathSegment() + "/" : "") + foundKey).append('\n');
        sb.append("Last vehicle broadcast: ").append(lastBroadcastAt == 0 ? "never"
                : (SystemClock.elapsedRealtime() - lastBroadcastAt) / 1000 + " s ago").append('\n');
        for (String l : history) sb.append(l).append('\n');
        return sb.toString();
    }

    private static volatile java.lang.reflect.Method sysPropGet;
    private static volatile boolean sysPropUnavailable;

    /**
     * Reads vendor system properties in-process (no "getprop" process is spawned, P-48).
     * android.os.SystemProperties is a hidden API; on failure this stays silent and the
     * properties are simply not used. [verify in car] which property the unit sets.
     */
    private static float checkSystemProperties() {
        if (sysPropUnavailable) return Float.NaN;
        String[] props = {
                "persist.sys.can.temp",
                "sys.car.temp",
                "sys.car.outtemp",
                "persist.fyt.temp",
                "sys.canbus.out_temp"
        };
        try {
            if (sysPropGet == null) {
                Class<?> c = Class.forName("android.os.SystemProperties");
                sysPropGet = c.getMethod("get", String.class);
            }
            for (String prop : props) {
                String val = (String) sysPropGet.invoke(null, prop);
                float parsed = parseTempString(val);
                if (!Float.isNaN(parsed)) {
                    return parsed;
                }
            }
        } catch (Throwable t) {
            sysPropUnavailable = true;
        }
        return Float.NaN;
    }

    /**
     * Vendor string value (Settings key or property). Taken as degrees Celsius: the unit
     * cannot be told from the number, so a value outside the plausible range is rejected
     * rather than guessed to be Fahrenheit. [verify in car] unit used by the head unit.
     */
    private void parseAndSetTemp(String strVal) {
        float parsed = parseTempString(strVal);
        if (!Float.isNaN(parsed)) {
            acceptVehicleValue(parsed);
        }
    }

    private void acceptVehicleValue(float valueC) {
        if (!UnitMath.isPlausibleOutsideCelsius(valueC)) return;
        setReading(Source.VEHICLE, valueC);
    }

    private void startPeriodicPoll() {
        pollHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (stopped) return;
                // Only re-poll a vehicle source that has actually worked; if this unit
                // has no car temp feed, stay quiet and wait passively for broadcasts.
                long sinceBroadcast = SystemClock.elapsedRealtime() - lastBroadcastAt;
                if (lastBroadcastAt != 0 && sinceBroadcast > VEHICLE_MAX_AGE_MS
                        && TwCarData.isAvailable() && TwBus.getInstance().isOpen()) {
                    TwBus.getInstance().write(TwCarData.ID_OUTSIDE_TEMP & 0xFFFF, 0xff);
                }
                if (shouldRunPeriodicSettingsScan(lastSettingsScanAt != 0, foundTable != null)
                        && (lastBroadcastAt == 0 || sinceBroadcast > VEHICLE_MAX_AGE_MS)) {
                    scheduleVehicleScan();
                }
                publish(); // lets a reading that has become stale drop out and hide the pill
                refreshWeatherIfDue();
                pollHandler.postDelayed(this, POLL_INTERVAL_MS);
            }
        }, POLL_INTERVAL_MS);
    }

    private void setReading(Source s, float valueC) {
        rawC[s.ordinal()] = valueC;
        readAt[s.ordinal()] = SystemClock.elapsedRealtime();
        publish();
    }

    private boolean isUsable(Source s) {
        int i = s.ordinal();
        if (Float.isNaN(rawC[i])) return false;
        long age = SystemClock.elapsedRealtime() - readAt[i];
        if (s == Source.VEHICLE) return age <= VEHICLE_MAX_AGE_MS;
        if (s == Source.WEATHER) return isOnlineWeatherEnabled() && age <= WEATHER_MAX_AGE_MS;
        return true;
    }

    /** Picks the highest-priority usable source, applies the offset once and notifies. */
    private void publish() {
        Source active = null;
        for (Source s : Source.values()) {
            if (isUsable(s)) { active = s; break; }
        }
        String city = "";
        if (active == null) {
            displayedRawC = Float.NaN;
            displayedC = Float.NaN;
            displayedCondition = "No data";
        } else {
            float raw = rawC[active.ordinal()];
            displayedRawC = raw;
            displayedC = (active == Source.MANUAL) ? raw : UnitMath.applyOffset(raw, offsetC);
            displayedCondition = label[active.ordinal()];
            if (active == Source.WEATHER) city = weatherCity;
        }
        displayedCity = city;
        notifyListener();
    }

    private void notifyListener() {
        if (listener == null) return;
        float tempC = displayedC;
        String desc = !displayedCity.isEmpty() ? displayedCity + " · " + displayedCondition : displayedCondition;
        String formatted;
        if (Float.isNaN(tempC)) {
            formatted = "";
        } else if (useFahrenheit) {
            formatted = String.format(Locale.US, "%.0f°F · %s", UnitMath.celsiusToFahrenheit(tempC), desc);
        } else {
            formatted = String.format(Locale.US, "%.0f°C · %s", tempC, desc);
        }
        listener.onTemperatureUpdated(formatted, tempC, displayedCondition);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_AMBIENT_TEMPERATURE && event.values.length > 0) {
            float v = event.values[0];
            if (!UnitMath.isPlausibleOutsideCelsius(v)) return;
            setReading(Source.SENSOR, v);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    public void stop() {
        stopped = true;
        weatherGeneration++;
        cancelCoarseLocationRequest();
        vehicleScanInFlight = false;
        weatherFetching = false; // a pending result is discarded with the handler queue
        pollHandler.removeCallbacksAndMessages(null);
        if (vehicleScanExecutor != null) {
            vehicleScanExecutor.shutdownNow();
            vehicleScanExecutor = null;
        }
        if (weatherExecutor != null) {
            weatherExecutor.shutdownNow();
            weatherExecutor = null;
        }
        if (sensorManager != null && tempSensor != null) {
            sensorManager.unregisterListener(this);
        }
        if (canbusReceiver != null) {
            try {
                context.unregisterReceiver(canbusReceiver);
            } catch (Exception ignored) {}
            canbusReceiver = null;
        }
        if (twTempListener != null) {
            TwBus.getInstance().removeListener(twTempListener);
            twTempListener = null;
        }
    }
}
