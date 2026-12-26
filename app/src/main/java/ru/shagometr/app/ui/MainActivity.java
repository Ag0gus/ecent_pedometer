package ru.shagometr.app.ui;

import android.Manifest;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Toast;
import android.widget.RadioGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.shagometr.app.LocationMode;
import ru.shagometr.app.R;
import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;
import ru.shagometr.app.data.DailyStat;
import ru.shagometr.app.service.TrackingService;
import ru.shagometr.app.tracking.TrackingController;
import ru.shagometr.app.util.BatteryUtils;
import ru.shagometr.app.util.Formatters;
import ru.shagometr.app.util.Permissions;
import ru.shagometr.app.widget.WidgetUpdater;

public class MainActivity extends AppCompatActivity {
    private AppDatabase db;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    private MaterialSwitch swTracking;
    private MaterialSwitch swLocation;
    private RadioGroup rgAccuracy;
    private MaterialRadioButton rbEconomy;
    private MaterialRadioButton rbBalanced;
    private MaterialRadioButton rbPrecise;
    private MaterialAutoCompleteTextView ddInterval;
    private MaterialButton btnSettings;
    private SwipeLeftDetector swipeLeftDetector;
    private MaterialCardView cardToday;
    private LinearProgressIndicator progressGoal;
    private android.widget.TextView tvTodayDate;
    private android.widget.TextView tvStepsToday;
    private android.widget.TextView tvGoalLine;
    private android.widget.TextView tvAvgToday;
    private android.widget.TextView tvTrackingStatus;
    private android.widget.TextView tvLocationStatus;
    private android.widget.TextView tvAutoStopWarning;
    private android.widget.TextView tvModeDescription;
    private android.widget.TextView tvBatteryImpact;
    private android.widget.TextView tvAutoStopInfo;
    private android.widget.TextView tvLocationNote;

    private boolean updatingUi = false;
    private boolean refreshInFlight = false;
    private boolean resumed = false;
    private boolean stepSensorAvailable = false;
    private boolean pendingStartAfterNotification = false;
    private boolean pendingLocationEnable = false;

    private ActivityResultLauncher<String> activityPermissionLauncher;
    private ActivityResultLauncher<String[]> locationPermissionLauncher;
    private ActivityResultLauncher<String> notificationPermissionLauncher;

    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (!resumed) {
                return;
            }
            refreshUi();
            uiHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        db = AppDatabase.get(this);
        bindViews();
        setupIntervalDropdown();
        registerPermissionLaunchers();
        setupListeners();
        swipeLeftDetector = new SwipeLeftDetector(
                ViewConfiguration.get(this).getScaledTouchSlop(),
                72f * getResources().getDisplayMetrics().density);

        SensorManager sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        stepSensorAvailable = sm != null && (sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
                || sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null);
    }

    private void bindViews() {
        swTracking = findViewById(R.id.swTracking);
        swLocation = findViewById(R.id.swLocation);
        rgAccuracy = findViewById(R.id.rgAccuracy);
        rbEconomy = findViewById(R.id.rbEconomy);
        rbBalanced = findViewById(R.id.rbBalanced);
        rbPrecise = findViewById(R.id.rbPrecise);
        ddInterval = findViewById(R.id.ddInterval);
        btnSettings = findViewById(R.id.btnSettings);
        cardToday = findViewById(R.id.cardToday);
        progressGoal = findViewById(R.id.progressGoal);
        tvTodayDate = findViewById(R.id.tvTodayDate);
        tvStepsToday = findViewById(R.id.tvStepsToday);
        tvGoalLine = findViewById(R.id.tvGoalLine);
        tvAvgToday = findViewById(R.id.tvAvgToday);
        tvTrackingStatus = findViewById(R.id.tvTrackingStatus);
        tvLocationStatus = findViewById(R.id.tvLocationStatus);
        tvAutoStopWarning = findViewById(R.id.tvAutoStopWarning);
        tvModeDescription = findViewById(R.id.tvModeDescription);
        tvBatteryImpact = findViewById(R.id.tvBatteryImpact);
        tvAutoStopInfo = findViewById(R.id.tvAutoStopInfo);
        tvLocationNote = findViewById(R.id.tvLocationNote);
    }

    private void setupIntervalDropdown() {
        List<String> items = new ArrayList<>();
        for (int minutes : Settings.LOCATION_INTERVAL_OPTIONS) {
            items.add(Formatters.intervalItem(minutes));
        }
        ddInterval.setAdapter(new NoFilterArrayAdapter(this, R.layout.item_dropdown, items));
        ddInterval.setThreshold(0);
        ddInterval.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= Settings.LOCATION_INTERVAL_OPTIONS.length) {
                return;
            }
            int minutes = Settings.LOCATION_INTERVAL_OPTIONS[position];
            if (Settings.getLocationIntervalMin(this) != minutes) {
                Settings.setLocationIntervalMin(this, minutes);
                TrackingController.refreshService(this);
                updateLocationExplanation();
                refreshUi();
            }
        });
    }

    private void registerPermissionLaunchers() {
        activityPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) {
                        askNotificationThenStartIfNeeded();
                    } else {
                        onActivityPermissionDenied();
                    }
                    refreshUi();
                });

        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (pendingStartAfterNotification) {
                        pendingStartAfterNotification = false;
                        startTrackingNow();
                    }
                    refreshUi();
                });

        locationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                    boolean wasPending = pendingLocationEnable;
                    pendingLocationEnable = false;
                    if (Permissions.hasLocation(this)) {
                        if (wasPending) {
                            tryEnableLocationNow();
                        }
                    } else {
                        onLocationPermissionDenied();
                    }
                    refreshUi();
                });
    }

    private void setupListeners() {
        swTracking.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            if (isChecked) {
                requestStartTracking();
            } else {
                TrackingController.stopTracking(this);
                refreshUi();
            }
        });

        swLocation.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            if (isChecked) {
                if (!Permissions.hasLocation(this)) {
                    pendingLocationEnable = true;
                    locationPermissionLauncher.launch(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    });
                    refreshUi();
                } else {
                    tryEnableLocationNow();
                    refreshUi();
                }
            } else {
                pendingLocationEnable = false;
                Settings.setLocationEnabled(this, false);
                TrackingController.refreshService(this);
                refreshUi();
            }
        });

        rgAccuracy.setOnCheckedChangeListener((group, checkedId) -> {
            if (updatingUi || checkedId == View.NO_ID) {
                return;
            }
            LocationMode mode;
            if (checkedId == R.id.rbEconomy) {
                mode = LocationMode.ECONOMY;
            } else if (checkedId == R.id.rbBalanced) {
                mode = LocationMode.BALANCED;
            } else if (checkedId == R.id.rbPrecise) {
                mode = LocationMode.PRECISE;
            } else {
                return;
            }
            if (Settings.getLocationMode(this) != mode) {
                Settings.setLocationMode(this, mode);
                TrackingController.refreshService(this);
                updateLocationExplanation();
            }
        });

        btnSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
    }

    /**
     * Свайп справа налево в любом месте главного экрана открывает статистику.
     * События не поглощаются: прокрутка, переключатели и выпадающий список работают как раньше.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        boolean openStats = false;
        if (swipeLeftDetector != null) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    swipeLeftDetector.onDown(ev.getX(), ev.getY());
                    break;
                case MotionEvent.ACTION_MOVE:
                    swipeLeftDetector.onMove(ev.getX(), ev.getY());
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    swipeLeftDetector.cancel();
                    break;
                case MotionEvent.ACTION_UP:
                    openStats = swipeLeftDetector.onUp(ev.getX(), ev.getY());
                    break;
                case MotionEvent.ACTION_CANCEL:
                    swipeLeftDetector.cancel();
                    break;
                default:
                    break;
            }
        }
        boolean handled = super.dispatchTouchEvent(ev);
        if (openStats) {
            startActivity(new Intent(this, StatsActivity.class));
        }
        return handled;
    }

    // ---------------------------------------------------------------------
    // Запуск/остановка и разрешения
    // ---------------------------------------------------------------------

    private void requestStartTracking() {
        if (!Permissions.hasActivityRecognition(this)) {
            activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION);
            refreshUi();
            return;
        }
        askNotificationThenStartIfNeeded();
    }

    private void askNotificationThenStartIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && !Permissions.canPostNotifications(this)
                && !Settings.wasNotificationAsked(this)) {
            Settings.setNotificationAsked(this, true);
            pendingStartAfterNotification = true;
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            startTrackingNow();
        }
    }

    private void startTrackingNow() {
        pendingStartAfterNotification = false;
        TrackingController.startTracking(this);
        refreshUi();
    }

    private void onActivityPermissionDenied() {
        if (Build.VERSION.SDK_INT >= 29
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACTIVITY_RECOGNITION)) {
            showOpenSettingsDialog(R.string.permission_dialog_activity);
        } else {
            Toast.makeText(this, R.string.toast_activity_denied, Toast.LENGTH_LONG).show();
        }
    }

    private void onLocationPermissionDenied() {
        boolean canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                || shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (!canAskAgain) {
            showOpenSettingsDialog(R.string.permission_dialog_location);
        } else {
            Toast.makeText(this, R.string.toast_location_denied, Toast.LENGTH_LONG).show();
        }
    }

    private boolean tryEnableLocationNow() {
        if (BatteryUtils.isBatteryGuardTriggered(this)) {
            int percent = BatteryUtils.percentFrom(BatteryUtils.stickyBatteryIntent(this));
            Toast.makeText(this, getString(R.string.toast_battery_guard, percent,
                    Settings.getAutoStopThreshold(this)), Toast.LENGTH_LONG).show();
            refreshUi();
            return false;
        }
        if (!TrackingController.isGooglePlayServicesAvailable(this)) {
            Toast.makeText(this, R.string.toast_no_gms, Toast.LENGTH_LONG).show();
            refreshUi();
            return false;
        }
        Settings.setLocationEnabled(this, true);
        TrackingController.refreshService(this);
        refreshUi();
        return true;
    }

    private void showOpenSettingsDialog(int messageRes) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.permission_dialog_title)
                .setMessage(messageRes)
                .setPositiveButton(R.string.dialog_open_settings, (dialog, which) -> openAppSettings())
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    private void openAppSettings() {
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------------
    // Обновление интерфейса
    // ---------------------------------------------------------------------

    private void refreshUi() {
        if (refreshInFlight || dbExecutor.isShutdown()) {
            return;
        }
        refreshInFlight = true;
        final LocalDate today = LocalDate.now();
        try {
            dbExecutor.execute(() -> {
                long total = 0L;
                long recorded = 0L;
                try {
                    List<DailyStat> rows = db.getDailyStats(today.toString(), today.toString());
                    if (!rows.isEmpty()) {
                        total = rows.get(0).totalSteps;
                        recorded = rows.get(0).recordedMs;
                    }
                } catch (RuntimeException ignored) {
                }
                final long fTotal = total;
                final long fRecorded = recorded;
                runOnUiThread(() -> {
                    refreshInFlight = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    applyUi(today, fTotal, fRecorded);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            refreshInFlight = false;
        }
    }

    private void applyUi(LocalDate today, long total, long recorded) {
        updatingUi = true;
        try {
            tvTodayDate.setText(getString(R.string.date_today, Formatters.dayMonthYear(today)));
            tvStepsToday.setText(Formatters.formatSteps(total));
            int goal = Settings.getGoalSteps(this);
            if (total >= goal) {
                tvGoalLine.setText(getString(R.string.goal_achieved, Formatters.formatSteps(goal)));
            } else {
                tvGoalLine.setText(getString(R.string.goal_remaining,
                        Formatters.formatSteps(goal), Formatters.formatSteps(goal - total)));
            }
            int percent = (int) Math.min(100, Math.round(total * 100.0 / goal));
            progressGoal.setProgressCompat(percent, false);
            double avgMinute = recorded > 0 ? total / (recorded / 60_000.0) : 0.0;
            tvAvgToday.setText(getString(R.string.avg_minute_today, Formatters.oneDecimal(avgMinute)));

            boolean trackingPref = Settings.isTrackingEnabled(this);
            boolean running = TrackingService.isRunning;
            boolean locationPref = Settings.isLocationEnabled(this);
            if (swTracking.isChecked() != trackingPref) {
                swTracking.setChecked(trackingPref);
            }
            if (swLocation.isChecked() != locationPref) {
                swLocation.setChecked(locationPref);
            }
            swLocation.setEnabled(trackingPref);
            swLocation.setAlpha(trackingPref ? 1f : 0.45f);

            if (!trackingPref) {
                tvTrackingStatus.setText(R.string.tracking_off);
            } else if (!stepSensorAvailable) {
                tvTrackingStatus.setText(R.string.tracking_no_sensor);
            } else if (running) {
                tvTrackingStatus.setText(R.string.tracking_running);
            } else {
                tvTrackingStatus.setText(R.string.tracking_starting);
            }

            if (!trackingPref) {
                tvLocationStatus.setText(locationPref
                        ? R.string.location_status_paused : R.string.location_status_unavailable);
            } else if (Settings.wasLocationAutoStopped(this)) {
                tvLocationStatus.setText(R.string.location_status_autostopped);
            } else if (!locationPref) {
                tvLocationStatus.setText(R.string.location_status_off);
            } else {
                tvLocationStatus.setText(getString(R.string.location_status_on,
                        Settings.getLocationIntervalMin(this),
                        getString(Settings.getLocationMode(this).titleRes)));
            }

            LocationMode mode = Settings.getLocationMode(this);
            int checkedChipId = mode == LocationMode.ECONOMY ? R.id.rbEconomy
                    : (mode == LocationMode.BALANCED ? R.id.rbBalanced : R.id.rbPrecise);
            if (rgAccuracy.getCheckedRadioButtonId() != checkedChipId) {
                rgAccuracy.check(checkedChipId);
            }
            String intervalText = Formatters.intervalItem(Settings.getLocationIntervalMin(this));
            if (!intervalText.contentEquals(ddInterval.getText())) {
                // Не трогаем поле, пока открыт выпадающий список: иначе его можно случайно закрыть.
                ddInterval.setText(intervalText, false);
            }

            if (trackingPref && Settings.wasLocationAutoStopped(this)) {
                tvAutoStopWarning.setVisibility(View.VISIBLE);
                tvAutoStopWarning.setText(getString(R.string.autostop_warning,
                        Settings.getAutoStoppedLevel(this), Settings.getAutoStoppedThreshold(this)));
            } else {
                tvAutoStopWarning.setVisibility(View.GONE);
            }
        } finally {
            updatingUi = false;
        }
        updateLocationExplanation();
        updateLocationNote();
    }

    private void updateLocationExplanation() {
        LocationMode mode = Settings.getLocationMode(this);
        int interval = Settings.getLocationIntervalMin(this);
        tvModeDescription.setText(mode.descriptionRes);

        double base = mode == LocationMode.ECONOMY ? 1.0 : (mode == LocationMode.BALANCED ? 2.0 : 4.0);
        double factor = interval <= 2 ? 2.0 : (interval <= 5 ? 1.5 : (interval <= 15 ? 1.0 : 0.6));
        double score = base * factor;
        int levelRes;
        if (score < 1.5) {
            levelRes = R.string.battery_level_low;
        } else if (score < 4.0) {
            levelRes = R.string.battery_level_medium;
        } else {
            levelRes = R.string.battery_level_high;
        }
        tvBatteryImpact.setText(getString(R.string.battery_impact_fmt,
                getString(levelRes), Formatters.minutesCount(interval)));
        if (Settings.isAutoStopEnabled(this)) {
            tvAutoStopInfo.setText(getString(R.string.autostop_info_on, Settings.getAutoStopThreshold(this)));
        } else {
            tvAutoStopInfo.setText(R.string.autostop_info_off);
        }
    }

    private void updateLocationNote() {
        String note = null;
        if (Settings.isTrackingEnabled(this) && Settings.isLocationEnabled(this)) {
            if (Permissions.hasCoarseLocation(this) && !Permissions.hasFineLocation(this)) {
                note = getString(R.string.location_note_coarse);
            } else if (!TrackingController.isGooglePlayServicesAvailable(this)) {
                note = getString(R.string.location_note_no_gms);
            }
        }
        if (note != null) {
            tvLocationNote.setText(note);
            tvLocationNote.setVisibility(View.VISIBLE);
        } else {
            tvLocationNote.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (Settings.isTrackingEnabled(this) && !Permissions.hasActivityRecognition(this)) {
            TrackingController.stopTracking(this);
        }
        if (Settings.isTrackingEnabled(this)) {
            if (Settings.isLocationEnabled(this) && !Permissions.hasLocation(this)) {
                Settings.setLocationEnabled(this, false);
                TrackingController.refreshService(this);
            }
            TrackingController.onAppForeground(this);
        }
        uiHandler.removeCallbacks(refreshRunnable);
        uiHandler.post(refreshRunnable);
        WidgetUpdater.requestUpdate(this);
    }

    @Override
    protected void onPause() {
        resumed = false;
        uiHandler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(refreshRunnable);
        dbExecutor.shutdownNow();
        super.onDestroy();
    }
}
