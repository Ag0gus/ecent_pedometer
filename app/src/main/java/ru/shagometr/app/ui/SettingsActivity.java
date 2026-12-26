package ru.shagometr.app.ui;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.shagometr.app.R;
import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;
import ru.shagometr.app.data.LocationPoint;
import ru.shagometr.app.data.StepRecord;
import ru.shagometr.app.data.StorageInfo;
import ru.shagometr.app.export.CsvExporter;
import ru.shagometr.app.export.GpxExporter;
import ru.shagometr.app.tracking.TrackingController;
import ru.shagometr.app.util.Formatters;
import ru.shagometr.app.util.Permissions;
import ru.shagometr.app.util.RetentionCleaner;
import ru.shagometr.app.widget.WidgetUpdater;

public class SettingsActivity extends AppCompatActivity {
    private static final String TAG = "SettingsActivity";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT);

    private AppDatabase db;
    private boolean updatingUi = false;
    private int storageGeneration = 0;
    private boolean exportBusy = false;
    private List<StepRecord> pendingSteps;
    private List<LocationPoint> pendingPoints;

    private TextView tvGoalValue;
    private TextView tvRetentionValue;
    private TextView tvStorageSummary;
    private TextView tvThresholdValue;
    private TextView tvBatteryOptimization;
    private MaterialSwitch swNotification;
    private MaterialSwitch swAutoStop;
    private Spinner spExportPeriod;
    private MaterialButton btnExportSteps;
    private MaterialButton btnExportGpx;
    private MaterialButton btnBatteryOptimization;
    private MaterialButton btnAutostart;

    private ActivityResultLauncher<String> notificationPermissionLauncher;
    private ActivityResultLauncher<String> createCsvLauncher;
    private ActivityResultLauncher<String> createGpxLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        db = AppDatabase.get(this);
        bindViews();
        MaterialToolbar toolbar = findViewById(R.id.toolbarSettings);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        setupExportSpinner();
        registerLaunchers();
        setupListeners();
    }

    private void bindViews() {
        tvGoalValue = findViewById(R.id.tvGoalValue);
        tvRetentionValue = findViewById(R.id.tvRetentionValue);
        tvStorageSummary = findViewById(R.id.tvStorageSummary);
        tvThresholdValue = findViewById(R.id.tvThresholdValue);
        tvBatteryOptimization = findViewById(R.id.tvBatteryOptimization);
        swNotification = findViewById(R.id.swNotification);
        swAutoStop = findViewById(R.id.swAutoStop);
        spExportPeriod = findViewById(R.id.spExportPeriod);
        btnExportSteps = findViewById(R.id.btnExportSteps);
        btnExportGpx = findViewById(R.id.btnExportGpx);
        btnBatteryOptimization = findViewById(R.id.btnBatteryOptimization);
        btnAutostart = findViewById(R.id.btnAutostart);
    }

    private void setupExportSpinner() {
        String[] items = new String[]{
                getString(R.string.export_period_all),
                getString(R.string.export_period_today),
                getString(R.string.export_period_7),
                getString(R.string.export_period_30)
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, R.layout.item_dropdown, items);
        adapter.setDropDownViewResource(R.layout.item_dropdown);
        spExportPeriod.setAdapter(adapter);
    }

    private void registerLaunchers() {
        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    Settings.setNotificationAsked(this, true);
                    if (!granted) {
                        new MaterialAlertDialogBuilder(this)
                                .setTitle(R.string.permission_dialog_title)
                                .setMessage(R.string.permission_dialog_notification)
                                .setPositiveButton(R.string.dialog_open_settings,
                                        (dialog, which) -> openNotificationSettings())
                                .setNegativeButton(R.string.dialog_cancel, null)
                                .show();
                    }
                    refreshUi();
                });

        createCsvLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("text/csv"), uri -> {
                    if (uri == null) {
                        pendingSteps = null;
                        exportBusy = false;
                        return;
                    }
                    writeStepsAsync(uri);
                });

        createGpxLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/gpx+xml"), uri -> {
                    if (uri == null) {
                        pendingPoints = null;
                        exportBusy = false;
                        return;
                    }
                    writeGpxAsync(uri);
                });
    }

    private void setupListeners() {
        findViewById(R.id.rowGoal).setOnClickListener(v -> showGoalDialog());
        findViewById(R.id.rowRetention).setOnClickListener(v -> showRetentionDialog());
        findViewById(R.id.rowThreshold).setOnClickListener(v -> showThresholdDialog());

        swAutoStop.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            Settings.setAutoStopEnabled(this, isChecked);
            TrackingController.refreshService(this);
            refreshUi();
        });

        swNotification.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            onNotificationSwitchChanged(isChecked);
        });

        btnExportSteps.setOnClickListener(v -> startExport(true));
        btnExportGpx.setOnClickListener(v -> startExport(false));
        btnBatteryOptimization.setOnClickListener(v -> openBatteryOptimizationSettings());
        btnAutostart.setOnClickListener(v -> openAutostartSettings());
        findViewById(R.id.btnAddWidget).setOnClickListener(v -> WidgetUpdater.requestPinWidget(this));
    }

    // ---------------------------------------------------------------------
    // Обновление интерфейса
    // ---------------------------------------------------------------------

    private void refreshUi() {
        updatingUi = true;
        try {
            tvGoalValue.setText(getString(R.string.goal_value,
                    Formatters.formatSteps(Settings.getGoalSteps(this))));
            int days = Settings.getRetentionDays(this);
            tvRetentionValue.setText(days == 0
                    ? getString(R.string.retention_forever) : Formatters.daysCount(days));
            swAutoStop.setChecked(Settings.isAutoStopEnabled(this));
            tvThresholdValue.setText(getString(R.string.threshold_value, Settings.getAutoStopThreshold(this)));
            swNotification.setChecked(NotificationManagerCompat.from(this).areNotificationsEnabled());

            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            tvBatteryOptimization.setText(ignoring
                    ? R.string.battery_optimization_off : R.string.battery_optimization_on);
            tvBatteryOptimization.setTextColor(ContextCompat.getColor(this,
                    ignoring ? R.color.accent : R.color.warning_text));
        } finally {
            updatingUi = false;
        }
        refreshStorageInfo();
    }

    private void refreshStorageInfo() {
        final int generation = ++storageGeneration;
        tvStorageSummary.setText(R.string.storage_calculating);
        try {
            executor.execute(() -> {
                StorageInfo info = null;
                try {
                    info = db.getStorageInfo(this);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Не удалось получить сведения о базе", e);
                }
                final StorageInfo result = info;
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || generation != storageGeneration) {
                        return;
                    }
                    if (result == null) {
                        tvStorageSummary.setText("—");
                        return;
                    }
                    String oldest = result.oldestRawMs > 0
                            ? Formatters.dayMonthYear(Instant.ofEpochMilli(result.oldestRawMs)
                                    .atZone(ZoneId.systemDefault()).toLocalDate())
                            : getString(R.string.storage_oldest_none);
                    tvStorageSummary.setText(getString(R.string.storage_summary,
                            Formatters.formatBytes(result.dbBytes),
                            Formatters.formatSteps(result.stepRecordCount),
                            Formatters.formatSteps(result.locationPointCount),
                            Formatters.formatSteps(result.dailyRowCount),
                            oldest));
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
        WidgetUpdater.requestUpdate(this);
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
    }

    // ---------------------------------------------------------------------
    // Диалоги настроек
    // ---------------------------------------------------------------------

    private AlertDialog createNumberDialog(int titleRes, int hintRes, int helperRes,
                                           String initialValue, boolean showForeverCheckbox) {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_number, null, false);
        final TextInputLayout til = content.findViewById(R.id.tilNumber);
        final TextInputEditText edit = content.findViewById(R.id.editNumber);
        TextView helper = content.findViewById(R.id.tvNumberHelper);
        MaterialCheckBox cbForever = content.findViewById(R.id.cbForever);
        til.setHint(getString(hintRes));
        helper.setText(helperRes);
        edit.setText(initialValue);
        edit.setSelection(edit.getText() != null ? edit.getText().length() : 0);
        if (showForeverCheckbox) {
            cbForever.setVisibility(View.VISIBLE);
            cbForever.setOnCheckedChangeListener((buttonView, isChecked) -> {
                edit.setEnabled(!isChecked);
                if (isChecked) {
                    til.setError(null);
                }
            });
        }
        return new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setView(content)
                .setPositiveButton(R.string.dialog_save, null)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
    }

    private void showGoalDialog() {
        final AlertDialog dialog = createNumberDialog(R.string.goal_dialog_title, R.string.goal_dialog_hint,
                R.string.goal_dialog_helper, String.valueOf(Settings.getGoalSteps(this)), false);
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            TextInputLayout til = dialog.findViewById(R.id.tilNumber);
            TextInputEditText edit = dialog.findViewById(R.id.editNumber);
            String text = edit.getText() == null ? "" : edit.getText().toString().trim();
            int value;
            try {
                value = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                value = -1;
            }
            if (value < 1 || value > 1_000_000) {
                if (til != null) {
                    til.setError(getString(R.string.goal_invalid));
                }
                return;
            }
            Settings.setGoalSteps(this, value);
            dialog.dismiss();
            Toast.makeText(this, R.string.goal_saved, Toast.LENGTH_SHORT).show();
            refreshUi();
            WidgetUpdater.requestUpdate(this);
        }));
        dialog.show();
    }

    private void showRetentionDialog() {
        int days = Settings.getRetentionDays(this);
        boolean forever = days == 0;
        final AlertDialog dialog = createNumberDialog(R.string.retention_dialog_title, R.string.retention_hint,
                R.string.retention_dialog_helper,
                String.valueOf(forever ? Settings.DEFAULT_RETENTION_DAYS : days), true);
        if (forever) {
            MaterialCheckBox cb = dialog.findViewById(R.id.cbForever);
            TextInputEditText edit = dialog.findViewById(R.id.editNumber);
            if (cb != null) {
                cb.setChecked(true);
            }
            if (edit != null) {
                edit.setEnabled(false);
            }
        }
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            TextInputLayout til = dialog.findViewById(R.id.tilNumber);
            TextInputEditText edit = dialog.findViewById(R.id.editNumber);
            MaterialCheckBox cbForever = dialog.findViewById(R.id.cbForever);
            boolean foreverChecked = cbForever != null && cbForever.isChecked();
            int newDays = 0;
            if (!foreverChecked) {
                String text = edit != null && edit.getText() != null ? edit.getText().toString().trim() : "";
                try {
                    newDays = Integer.parseInt(text);
                } catch (NumberFormatException e) {
                    newDays = -1;
                }
                if (newDays < Settings.MIN_RETENTION_DAYS || newDays > Settings.MAX_RETENTION_DAYS) {
                    if (til != null) {
                        til.setError(getString(R.string.retention_invalid));
                    }
                    return;
                }
            }
            Settings.setRetentionDays(this, newDays);
            dialog.dismiss();
            runRetentionCleanup(newDays);
        }));
        dialog.show();
    }

    private void runRetentionCleanup(int newDays) {
        final long now = System.currentTimeMillis();
        try {
            executor.execute(() -> {
                int[] deleted = RetentionCleaner.cleanupNow(this, now);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    refreshUi();
                    if (deleted[0] + deleted[1] > 0) {
                        Toast.makeText(this, getString(R.string.retention_deleted, deleted[0], deleted[1]),
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, newDays == 0 ? R.string.retention_saved_forever : R.string.retention_saved,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    private void showThresholdDialog() {
        final AlertDialog dialog = createNumberDialog(R.string.threshold_dialog_title, R.string.threshold_hint,
                R.string.threshold_dialog_helper, String.valueOf(Settings.getAutoStopThreshold(this)), false);
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            TextInputLayout til = dialog.findViewById(R.id.tilNumber);
            TextInputEditText edit = dialog.findViewById(R.id.editNumber);
            String text = edit.getText() == null ? "" : edit.getText().toString().trim();
            int value;
            try {
                value = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                value = -1;
            }
            if (value < 5 || value > 50) {
                if (til != null) {
                    til.setError(getString(R.string.threshold_invalid));
                }
                return;
            }
            Settings.setAutoStopThreshold(this, value);
            dialog.dismiss();
            TrackingController.refreshService(this);
            Toast.makeText(this, R.string.threshold_saved, Toast.LENGTH_SHORT).show();
            refreshUi();
        }));
        dialog.show();
    }

    // ---------------------------------------------------------------------
    // Уведомления
    // ---------------------------------------------------------------------

    private void onNotificationSwitchChanged(boolean checked) {
        if (checked) {
            if (Build.VERSION.SDK_INT >= 33 && !Permissions.canPostNotifications(this)) {
                Settings.setNotificationAsked(this, true);
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                refreshUi();
            } else {
                openNotificationSettings();
                refreshUi();
            }
        } else {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.notification_hide_dialog_title)
                    .setMessage(R.string.notification_hide_dialog_message)
                    .setPositiveButton(R.string.dialog_open_settings, (dialog, which) -> openNotificationSettings())
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
            refreshUi();
        }
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (RuntimeException e) {
            openAppDetails();
        }
    }

    // ---------------------------------------------------------------------
    // Батарея и автозапуск
    // ---------------------------------------------------------------------

    private void openBatteryOptimizationSettings() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        if (!ignoring) {
            try {
                Intent request = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(request);
                return;
            } catch (RuntimeException ignored) {
                // Перейдём в общий список оптимизации батареи.
            }
        }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (RuntimeException e) {
            openAppDetails();
        }
    }

    private void openAutostartSettings() {
        try {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"));
            startActivity(intent);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_SHORT).show();
            openAppDetails();
        }
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------------
    // Экспорт CSV / GPX
    // ---------------------------------------------------------------------

    private long computeExportFromMs() {
        int position = spExportPeriod.getSelectedItemPosition();
        if (position <= 0) {
            return 0L;
        }
        LocalDate today = LocalDate.now();
        LocalDate fromDate;
        if (position == 1) {
            fromDate = today;
        } else if (position == 2) {
            fromDate = today.minusDays(6);
        } else {
            fromDate = today.minusDays(29);
        }
        return fromDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private void startExport(boolean steps) {
        if (exportBusy) {
            return;
        }
        exportBusy = true;
        final long fromMs = computeExportFromMs();
        try {
            executor.execute(() -> {
                if (steps) {
                    List<StepRecord> records = null;
                    try {
                        records = db.getStepRecordsBetween(fromMs, Long.MAX_VALUE);
                    } catch (RuntimeException e) {
                        Log.e(TAG, "Ошибка чтения шагов для экспорта", e);
                    }
                    final List<StepRecord> result = records;
                    mainHandler.post(() -> afterExportQuery(steps, result));
                } else {
                    List<LocationPoint> points = null;
                    try {
                        points = db.getLocationPointsBetween(fromMs, Long.MAX_VALUE);
                    } catch (RuntimeException e) {
                        Log.e(TAG, "Ошибка чтения геолокации для экспорта", e);
                    }
                    final List<LocationPoint> result = points;
                    mainHandler.post(() -> afterExportQuery(steps, result));
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            exportBusy = false;
        }
    }

    private void afterExportQuery(boolean steps, List<?> result) {
        if (isFinishing() || isDestroyed()) {
            exportBusy = false;
            return;
        }
        if (result == null || result.isEmpty()) {
            exportBusy = false;
            Toast.makeText(this, R.string.export_no_data, Toast.LENGTH_LONG).show();
            return;
        }
        String stamp = FILE_STAMP.format(LocalDateTime.now());
        try {
            if (steps) {
                @SuppressWarnings("unchecked")
                List<StepRecord> records = (List<StepRecord>) result;
                pendingSteps = records;
                createCsvLauncher.launch("shagometr-steps-" + stamp + ".csv");
            } else {
                @SuppressWarnings("unchecked")
                List<LocationPoint> points = (List<LocationPoint>) result;
                pendingPoints = points;
                createGpxLauncher.launch("shagometr-track-" + stamp + ".gpx");
            }
        } catch (RuntimeException e) {
            exportBusy = false;
            pendingSteps = null;
            pendingPoints = null;
            Toast.makeText(this, getString(R.string.export_error,
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void writeStepsAsync(Uri uri) {
        final List<StepRecord> data = pendingSteps;
        pendingSteps = null;
        if (data == null) {
            exportBusy = false;
            return;
        }
        try {
            executor.execute(() -> {
                String error = null;
                try (OutputStream os = openExportStream(uri);
                     BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(os, StandardCharsets.UTF_8))) {
                    CsvExporter.writeStepsCsv(writer, data);
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    Log.e(TAG, "Ошибка записи CSV", e);
                }
                final String message = error;
                mainHandler.post(() -> afterExportWrite(message));
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            exportBusy = false;
        }
    }

    private void writeGpxAsync(Uri uri) {
        final List<LocationPoint> data = pendingPoints;
        pendingPoints = null;
        if (data == null) {
            exportBusy = false;
            return;
        }
        try {
            executor.execute(() -> {
                String error = null;
                try (OutputStream os = openExportStream(uri);
                     BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(os, StandardCharsets.UTF_8))) {
                    GpxExporter.writeGpx(writer, data, System.currentTimeMillis());
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    Log.e(TAG, "Ошибка записи GPX", e);
                }
                final String message = error;
                mainHandler.post(() -> afterExportWrite(message));
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            exportBusy = false;
        }
    }

    private OutputStream openExportStream(Uri uri) throws IOException {
        OutputStream os = getContentResolver().openOutputStream(uri, "wt");
        if (os == null) {
            throw new IOException("Не удалось открыть файл для записи");
        }
        return os;
    }

    private void afterExportWrite(String error) {
        exportBusy = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (error == null) {
            Toast.makeText(this, R.string.export_saved, Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, getString(R.string.export_error, error), Toast.LENGTH_LONG).show();
        }
    }
}
