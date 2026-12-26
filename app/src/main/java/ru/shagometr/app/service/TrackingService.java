package ru.shagometr.app.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import ru.shagometr.app.R;
import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;
import ru.shagometr.app.tracking.TrackingController;
import ru.shagometr.app.ui.MainActivity;
import ru.shagometr.app.util.BatteryUtils;
import ru.shagometr.app.util.Formatters;
import ru.shagometr.app.util.Permissions;
import ru.shagometr.app.util.RetentionCleaner;
import ru.shagometr.app.widget.WidgetUpdater;

/**
 * Foreground-сервис, который:
 *  - слушает аппаратный счётчик шагов (или step detector как запасной вариант);
 *  - раз в минуту пишет поминутную запись шагов в SQLite;
 *  - по настройке запрашивает геолокацию через FusedLocationProviderClient;
 *  - следит за зарядом и автоматически отключает геолокацию при низком заряде.
 */
public class TrackingService extends Service {
    private static final String TAG = "TrackingService";

    public static final String ACTION_START = "ru.shagometr.app.action.START";
    public static final String ACTION_REFRESH = "ru.shagometr.app.action.REFRESH";
    public static final String ACTION_STOP = "ru.shagometr.app.action.STOP";
    public static final String ACTION_BOOT = "ru.shagometr.app.action.BOOT";
    public static final String ACTION_APP_FOREGROUND = "ru.shagometr.app.action.APP_FOREGROUND";

    public static final String CHANNEL_ID = "tracking";
    public static final int NOTIFICATION_ID = 4101;

    /** Флаг для UI: сервис реально запущен в этом процессе. */
    public static volatile boolean isRunning = false;

    private static final long MIN_RECORD_ELAPSED_MS = 30_000L;
    private static final long CLEANUP_PERIOD_MS = 60L * 60L * 1000L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService dbExecutor;
    private AppDatabase db;
    private PowerManager.WakeLock wakeLock;
    private SensorManager sensorManager;
    private Sensor stepCounterSensor;
    private Sensor stepDetectorSensor;
    private boolean sensorRegistered = false;
    private boolean usingDetector = false;
    private boolean counterAnchored = false;
    private float anchorCounterValue = 0f;
    private float latestCounterValue = 0f;
    private long anchorTimeMs = 0L;
    private long pendingDetectorSteps = 0L;

    private FusedLocationProviderClient fusedClient;
    private boolean locationUpdatesActive = false;
    private int activePriority = Integer.MIN_VALUE;
    private long activeIntervalMs = -1L;
    private long lastSavedLocationTimestampMs = 0L;

    private BroadcastReceiver batteryReceiver;
    private int lastBatteryPercent = -1;
    private boolean lastCharging = false;

    private boolean foregroundStarted = false;
    private boolean bootDeferredLocation = false;
    private volatile long todayStepsForNotification = -1L;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            onTick();
        }
    };

    private final SensorEventListener sensorListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) {
                return;
            }
            if (event.sensor.getType() == Sensor.TYPE_STEP_COUNTER) {
                float value = event.values[0];
                if (!counterAnchored) {
                    anchorCounterValue = value;
                    counterAnchored = true;
                    anchorTimeMs = System.currentTimeMillis();
                }
                latestCounterValue = value;
            } else if (event.sensor.getType() == Sensor.TYPE_STEP_DETECTOR) {
                long add = Math.max(1L, Math.round(event.values[0]));
                pendingDetectorSteps += add;
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // Точность аппаратного счётчика шагов не влияет на обработку.
        }
    };

    private final LocationCallback locationCallback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult result) {
            if (!isRunning || bootDeferredLocation || !Settings.isLocationEnabled(TrackingService.this)) {
                return;
            }
            for (Location location : result.getLocations()) {
                saveLocation(location);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        db = AppDatabase.get(this);
        dbExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "shagometr-db");
            t.setDaemon(true);
            return t;
        });
        mainHandler.removeCallbacks(tickRunnable);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Shagometr::tracking");
            wakeLock.setReferenceCounted(false);
            // CPU должен просыпаться каждый час/минуту, чтобы таймер сработал при погашенном экране.
            wakeLock.acquire();
        }

        createNotificationChannel();
        initSensors();
        fusedClient = LocationServices.getFusedLocationProviderClient(this);
        initBatteryState();
        scheduleNextTick();

        long now = System.currentTimeMillis();
        runCleanupIfDue(now);
        loadTodayStepsForNotification();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_REFRESH;
        if (ACTION_STOP.equals(action)) {
            stopTrackingService();
            return START_NOT_STICKY;
        }
        if (!Settings.isTrackingEnabled(this)) {
            stopTrackingService();
            return START_NOT_STICKY;
        }
        if (!Permissions.hasActivityRecognition(this)) {
            // Без разрешения «Двигательная активность» счётчик шагов недоступен.
            Settings.setTrackingEnabled(this, false);
            stopTrackingService();
            return START_NOT_STICKY;
        }

        // При старте из BOOT_COMPLETED нельзя запрашивать location-тип FGS без видимого UI.
        // Шаги начинаем считать сразу, а геолокацию возобновим при открытии приложения.
        if (ACTION_BOOT.equals(action)) {
            bootDeferredLocation = true;
        } else if (ACTION_APP_FOREGROUND.equals(action) || ACTION_START.equals(action)
                || ACTION_REFRESH.equals(action)) {
            bootDeferredLocation = false;
        }

        if (!bootDeferredLocation) {
            evaluateBatteryGuard();
        }
        ensureForeground(bootDeferredLocation);
        if (!foregroundStarted) {
            stopTrackingService();
            return START_NOT_STICKY;
        }
        syncState();
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        mainHandler.removeCallbacks(tickRunnable);
        if (locationUpdatesActive) {
            stopLocationUpdates();
        }
        if (sensorRegistered && sensorManager != null) {
            try {
                sensorManager.unregisterListener(sensorListener);
            } catch (RuntimeException ignored) {
            }
        }
        sensorRegistered = false;
        if (batteryReceiver != null) {
            try {
                unregisterReceiver(batteryReceiver);
            } catch (RuntimeException ignored) {
            }
            batteryReceiver = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        if (dbExecutor != null) {
            dbExecutor.shutdown();
        }
        super.onDestroy();
    }

    private void stopTrackingService() {
        if (locationUpdatesActive) {
            stopLocationUpdates();
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        foregroundStarted = false;
        stopSelf();
    }

    // ---------------------------------------------------------------------
    // Уведомление и foreground-режим
    // ---------------------------------------------------------------------

    private void createNotificationChannel() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.channel_description));
        channel.setShowBadge(false);
        channel.enableVibration(false);
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String text = buildNotificationText();
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(this, R.color.notification_accent))
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    private String buildNotificationText() {
        StringBuilder sb = new StringBuilder();
        if (todayStepsForNotification >= 0) {
            long steps = todayStepsForNotification;
            sb.append("Сегодня: ").append(Formatters.formatSteps(steps)).append(" ")
                    .append(Formatters.pluralRu(steps, "шаг", "шага", "шагов"));
        } else {
            sb.append("Идёт подсчёт шагов");
        }
        sb.append(" · ");
        if (Settings.isLocationEnabled(this)) {
            if (bootDeferredLocation) {
                sb.append("геолокация возобновится после открытия приложения");
            } else {
                sb.append("геолокация: ")
                        .append(getString(Settings.getLocationMode(this).titleRes))
                        .append(", ")
                        .append(Formatters.minutesCount(Settings.getLocationIntervalMin(this)));
            }
        } else if (Settings.wasLocationAutoStopped(this)) {
            sb.append("геолокация остановлена из-за низкого заряда");
        } else {
            sb.append("геолокация выключена");
        }
        return sb.toString();
    }

    private int buildForegroundTypes(boolean deferLocation) {
        int types = 0;
        if (Permissions.hasActivityRecognition(this)) {
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH;
        }
        if (!deferLocation && Settings.isLocationEnabled(this) && Permissions.hasLocation(this)) {
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        }
        return types;
    }

    private void ensureForeground(boolean deferLocation) {
        int types = buildForegroundTypes(deferLocation);
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), types);
            foregroundStarted = true;
            return;
        } catch (RuntimeException e) {
            Log.w(TAG, "startForeground не удался для типов " + types, e);
        }
        // Если система не разрешила location-тип (например, старт из фона), пробуем только health.
        if ((types & ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) != 0) {
            int fallback = types & ~ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fallback);
                foregroundStarted = true;
                bootDeferredLocation = true;
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "startForeground не удался и без геолокации", e);
            }
        }
        foregroundStarted = false;
    }

    private void updateNotification() {
        if (!isRunning || !foregroundStarted) {
            return;
        }
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification());
        } catch (SecurityException e) {
            // На Android 13+ уведомление может быть скрыто, если пользователь не дал разрешение.
            // Сам foreground-сервис при этом продолжает работать.
            Log.d(TAG, "Уведомление скрыто системой", e);
        }
    }

    private void loadTodayStepsForNotification() {
        enqueueDb(() -> {
            long total = db.getDailyTotalSteps(LocalDate.now().toString());
            mainHandler.post(() -> {
                if (!isRunning) {
                    return;
                }
                todayStepsForNotification = total;
                updateNotification();
            });
        });
    }

    // ---------------------------------------------------------------------
    // Синхронизация состояния с настройками
    // ---------------------------------------------------------------------

    private void syncState() {
        if (!Settings.isTrackingEnabled(this)) {
            stopTrackingService();
            return;
        }
        ensureSensorRegistered();
        evaluateBatteryGuard();

        if (bootDeferredLocation) {
            stopLocationUpdates();
        } else if (Settings.isLocationEnabled(this)) {
            if (!Permissions.hasLocation(this)
                    || !TrackingController.isGooglePlayServicesAvailable(this)) {
                Settings.setLocationEnabled(this, false);
                stopLocationUpdates();
            } else {
                startOrUpdateLocationUpdates();
            }
        } else {
            stopLocationUpdates();
        }
        updateNotification();
        runCleanupIfDue(System.currentTimeMillis());
    }

    // ---------------------------------------------------------------------
    // Шаги
    // ---------------------------------------------------------------------

    private void initSensors() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager == null) {
            return;
        }
        stepCounterSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        stepDetectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
    }

    private boolean ensureSensorRegistered() {
        if (sensorRegistered) {
            return true;
        }
        if (sensorManager == null) {
            return false;
        }
        if (stepCounterSensor != null) {
            try {
                sensorRegistered = sensorManager.registerListener(sensorListener, stepCounterSensor,
                        SensorManager.SENSOR_DELAY_NORMAL);
                if (sensorRegistered) {
                    usingDetector = false;
                }
            } catch (SecurityException e) {
                sensorRegistered = false;
            }
        }
        if (!sensorRegistered && stepDetectorSensor != null) {
            try {
                sensorRegistered = sensorManager.registerListener(sensorListener, stepDetectorSensor,
                        SensorManager.SENSOR_DELAY_NORMAL);
                if (sensorRegistered) {
                    usingDetector = true;
                    pendingDetectorSteps = 0L;
                    anchorTimeMs = System.currentTimeMillis();
                }
            } catch (SecurityException e) {
                sensorRegistered = false;
            }
        }
        return sensorRegistered;
    }

    private void scheduleNextTick() {
        if (!isRunning) {
            return;
        }
        mainHandler.removeCallbacks(tickRunnable);
        long now = System.currentTimeMillis();
        long delay = 60_000L - (now % 60_000L) + 120L;
        mainHandler.postDelayed(tickRunnable, delay);
    }

    private void onTick() {
        if (!isRunning) {
            return;
        }
        if (!Settings.isTrackingEnabled(this)) {
            stopTrackingService();
            return;
        }
        long now = System.currentTimeMillis();
        long elapsed = anchorTimeMs > 0 ? now - anchorTimeMs : 0L;
        boolean canRecord = false;
        long deltaSteps = 0L;

        if (elapsed >= MIN_RECORD_ELAPSED_MS && sensorRegistered) {
            if (usingDetector) {
                deltaSteps = pendingDetectorSteps;
                pendingDetectorSteps = 0L;
                anchorTimeMs = now;
                canRecord = true;
            } else if (counterAnchored) {
                double diff = (double) latestCounterValue - (double) anchorCounterValue;
                if (diff < 0) {
                    // Счётчик сбросился (например, перезагрузка) — начинаем отсчёт заново.
                    diff = 0;
                }
                deltaSteps = Math.round(diff);
                anchorCounterValue = latestCounterValue;
                anchorTimeMs = now;
                canRecord = true;
            }
        }

        if (canRecord) {
            ZonedDateTime local = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
            int tzOffsetMin = local.getOffset().getTotalSeconds() / 60;
            String localDay = local.toLocalDate().toString();
            final long fNow = now;
            final long fSteps = deltaSteps;
            final long fElapsed = elapsed;
            enqueueDb(() -> {
                try {
                    db.insertStepRecord(fNow, fSteps, fElapsed, tzOffsetMin, localDay);
                    long total = db.getDailyTotalSteps(LocalDate.now().toString());
                    mainHandler.post(() -> {
                        if (!isRunning) {
                            return;
                        }
                        todayStepsForNotification = total;
                        updateNotification();
                    });
                    WidgetUpdater.requestUpdateIfScreenOn(TrackingService.this);
                } catch (RuntimeException e) {
                    Log.e(TAG, "Не удалось записать поминутные шаги", e);
                }
            });
        }

        scheduleNextTick();
        runCleanupIfDue(now);
    }

    private void runCleanupIfDue(long nowMs) {
        if (nowMs - Settings.getLastCleanupMs(this) < CLEANUP_PERIOD_MS) {
            return;
        }
        // Ставим отметку заранее, чтобы не отправить очистку несколько раз подряд.
        Settings.setLastCleanupMs(this, nowMs);
        enqueueDb(() -> RetentionCleaner.cleanupNow(this, nowMs));
    }

    // ---------------------------------------------------------------------
    // Геолокация
    // ---------------------------------------------------------------------

    private void startOrUpdateLocationUpdates() {
        if (fusedClient == null) {
            return;
        }
        int priority = Settings.getLocationMode(this).priority;
        long intervalMs = Settings.getLocationIntervalMin(this) * 60_000L;
        if (locationUpdatesActive && activePriority == priority && activeIntervalMs == intervalMs) {
            return;
        }
        stopLocationUpdates();
        LocationRequest request = new LocationRequest.Builder(priority, intervalMs)
                .setMinUpdateIntervalMillis(intervalMs)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(0L)
                .setWaitForAccurateLocation(false)
                .build();
        try {
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Не удалось запросить геолокацию", e);
                        Settings.setLocationEnabled(this, false);
                        stopLocationUpdates();
                        updateNotification();
                    });
            locationUpdatesActive = true;
            activePriority = priority;
            activeIntervalMs = intervalMs;
        } catch (SecurityException e) {
            Settings.setLocationEnabled(this, false);
            stopLocationUpdates();
        }
    }

    private void stopLocationUpdates() {
        if (locationUpdatesActive && fusedClient != null) {
            try {
                fusedClient.removeLocationUpdates(locationCallback);
            } catch (RuntimeException ignored) {
            }
        }
        locationUpdatesActive = false;
        activePriority = Integer.MIN_VALUE;
        activeIntervalMs = -1L;
    }

    private void saveLocation(Location location) {
        if (location == null) {
            return;
        }
        double lat = location.getLatitude();
        double lon = location.getLongitude();
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            return;
        }
        if (lat == 0.0 && lon == 0.0) {
            return;
        }
        long ts = location.getTime();
        long now = System.currentTimeMillis();
        if (ts <= 0 || ts > now + 5L * 60_000L) {
            ts = now;
        }
        if (ts <= lastSavedLocationTimestampMs) {
            return;
        }
        lastSavedLocationTimestampMs = ts;
        final long timestamp = ts;
        final Double accuracy = location.hasAccuracy() ? Double.valueOf(location.getAccuracy()) : null;
        final Double altitude = location.hasAltitude() ? Double.valueOf(location.getAltitude()) : null;
        String provider = location.getProvider();
        int tz = TimeZone.getDefault().getOffset(timestamp) / 60_000;
        enqueueDb(() -> {
            try {
                db.insertLocationPoint(timestamp, lat, lon, accuracy, altitude, provider, tz);
            } catch (RuntimeException e) {
                Log.e(TAG, "Не удалось записать точку геолокации", e);
            }
        });
    }

    // ---------------------------------------------------------------------
    // Батарея и авто-стоп геолокации
    // ---------------------------------------------------------------------

    private void initBatteryState() {
        applyBatteryIntent(BatteryUtils.stickyBatteryIntent(this));
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                applyBatteryIntent(intent);
                boolean wasLocationEnabled = Settings.isLocationEnabled(TrackingService.this);
                evaluateBatteryGuard();
                if (wasLocationEnabled && !Settings.isLocationEnabled(TrackingService.this)) {
                    updateNotification();
                }
            }
        };
        try {
            // ACTION_BATTERY_CHANGED — защищённая системная рассылка, подделать её стороннее
            // приложение не может. EXPORTED гарантирует доставку от системы на всех версиях.
            ContextCompat.registerReceiver(this, batteryReceiver,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED);
        } catch (RuntimeException e) {
            Log.w(TAG, "Не удалось подписаться на заряд батареи", e);
        }
    }

    private void applyBatteryIntent(Intent intent) {
        lastBatteryPercent = BatteryUtils.percentFrom(intent);
        lastCharging = BatteryUtils.isChargingFrom(intent);
    }

    private void evaluateBatteryGuard() {
        if (!Settings.isLocationEnabled(this)) {
            return;
        }
        if (!Settings.isAutoStopEnabled(this)) {
            return;
        }
        if (lastBatteryPercent < 0) {
            return;
        }
        int threshold = Settings.getAutoStopThreshold(this);
        if (!lastCharging && lastBatteryPercent <= threshold) {
            Settings.markLocationAutoStopped(this, lastBatteryPercent, threshold);
            stopLocationUpdates();
        }
    }

    // ---------------------------------------------------------------------
    // Вспомогательное
    // ---------------------------------------------------------------------

    private void enqueueDb(Runnable task) {
        if (dbExecutor == null) {
            return;
        }
        try {
            dbExecutor.execute(task);
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Очередь записи в БД уже закрыта", e);
        }
    }
}
