package ru.shagometr.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Единая точка доступа к настройкам приложения (SharedPreferences).
 */
public final class Settings {
    private static final String PREFS_NAME = "shagometr_prefs";

    public static final String KEY_TRACKING_ENABLED = "tracking_enabled";
    public static final String KEY_LOCATION_ENABLED = "location_enabled";
    public static final String KEY_LOCATION_MODE = "location_mode";
    public static final String KEY_LOCATION_INTERVAL_MIN = "location_interval_min";
    public static final String KEY_AUTOSTOP_ENABLED = "auto_stop_enabled";
    public static final String KEY_AUTOSTOP_THRESHOLD = "auto_stop_threshold";
    public static final String KEY_LOCATION_AUTOSTOPPED = "location_auto_stopped";
    public static final String KEY_AUTOSTOP_LEVEL = "auto_stop_level";
    public static final String KEY_AUTOSTOP_THRESHOLD_AT_STOP = "auto_stop_threshold_at_stop";
    public static final String KEY_RETENTION_DAYS = "retention_days";
    public static final String KEY_GOAL_STEPS = "goal_steps";
    public static final String KEY_NOTIFICATION_ASKED = "notification_asked";
    public static final String KEY_LAST_CLEANUP_MS = "last_cleanup_ms";
    public static final String KEY_LINE_CHART_MODE = "line_chart_mode";

    public static final int DEFAULT_GOAL_STEPS = 10_000;
    public static final int DEFAULT_LOCATION_INTERVAL_MIN = 5;
    public static final int DEFAULT_AUTOSTOP_THRESHOLD = 15;
    public static final int DEFAULT_RETENTION_DAYS = 90;
    public static final int MIN_RETENTION_DAYS = 1;
    public static final int MAX_RETENTION_DAYS = 3650;
    /** Допустимые значения выпадающего списка интервала геолокации (минуты). */
    public static final int[] LOCATION_INTERVAL_OPTIONS = {1, 5, 10, 15, 20, 25, 30};

    private Settings() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isTrackingEnabled(Context context) {
        return prefs(context).getBoolean(KEY_TRACKING_ENABLED, false);
    }

    public static void setTrackingEnabled(Context context, boolean enabled) {
        SharedPreferences.Editor editor = prefs(context).edit().putBoolean(KEY_TRACKING_ENABLED, enabled);
        if (!enabled) {
            editor.remove(KEY_LOCATION_AUTOSTOPPED);
            editor.remove(KEY_AUTOSTOP_LEVEL);
            editor.remove(KEY_AUTOSTOP_THRESHOLD_AT_STOP);
        }
        editor.apply();
    }

    public static boolean isLocationEnabled(Context context) {
        return prefs(context).getBoolean(KEY_LOCATION_ENABLED, false);
    }

    /**
     * Сохраняет намерение пользователя. При включении снимает отметку авто-остановки.
     */
    public static void setLocationEnabled(Context context, boolean enabled) {
        SharedPreferences.Editor editor = prefs(context).edit().putBoolean(KEY_LOCATION_ENABLED, enabled);
        if (enabled) {
            editor.remove(KEY_LOCATION_AUTOSTOPPED);
            editor.remove(KEY_AUTOSTOP_LEVEL);
            editor.remove(KEY_AUTOSTOP_THRESHOLD_AT_STOP);
        }
        editor.apply();
    }

    public static LocationMode getLocationMode(Context context) {
        return LocationMode.fromValue(prefs(context).getString(KEY_LOCATION_MODE, LocationMode.BALANCED.prefValue));
    }

    public static void setLocationMode(Context context, LocationMode mode) {
        prefs(context).edit().putString(KEY_LOCATION_MODE, mode.prefValue).apply();
    }

    public static int getLocationIntervalMin(Context context) {
        int value = prefs(context).getInt(KEY_LOCATION_INTERVAL_MIN, DEFAULT_LOCATION_INTERVAL_MIN);
        return normalizeLocationInterval(value);
    }

    public static void setLocationIntervalMin(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_LOCATION_INTERVAL_MIN, normalizeLocationInterval(minutes)).apply();
    }

    /**
     * Приводит значение к ближайшему из допустимых: 1, 5, 10, 15, 20, 25, 30 минут.
     * Нужно на случай, если в старых настройках сохранилось другое число.
     */
    public static int normalizeLocationInterval(int minutes) {
        int best = LOCATION_INTERVAL_OPTIONS[0];
        int bestDistance = Integer.MAX_VALUE;
        for (int option : LOCATION_INTERVAL_OPTIONS) {
            int distance = Math.abs(option - minutes);
            if (distance < bestDistance || (distance == bestDistance && option > best)) {
                best = option;
                bestDistance = distance;
            }
        }
        return best;
    }

    public static boolean isAutoStopEnabled(Context context) {
        return prefs(context).getBoolean(KEY_AUTOSTOP_ENABLED, true);
    }

    public static void setAutoStopEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTOSTOP_ENABLED, enabled).apply();
    }

    public static int getAutoStopThreshold(Context context) {
        int value = prefs(context).getInt(KEY_AUTOSTOP_THRESHOLD, DEFAULT_AUTOSTOP_THRESHOLD);
        return Math.max(5, Math.min(50, value));
    }

    public static void setAutoStopThreshold(Context context, int percent) {
        percent = Math.max(5, Math.min(50, percent));
        prefs(context).edit().putInt(KEY_AUTOSTOP_THRESHOLD, percent).apply();
    }

    /**
     * Геолокация была автоматически остановлена из-за низкого заряда.
     */
    public static void markLocationAutoStopped(Context context, int batteryLevel, int threshold) {
        prefs(context).edit()
                .putBoolean(KEY_LOCATION_ENABLED, false)
                .putBoolean(KEY_LOCATION_AUTOSTOPPED, true)
                .putInt(KEY_AUTOSTOP_LEVEL, batteryLevel)
                .putInt(KEY_AUTOSTOP_THRESHOLD_AT_STOP, threshold)
                .apply();
    }

    public static boolean wasLocationAutoStopped(Context context) {
        return prefs(context).getBoolean(KEY_LOCATION_AUTOSTOPPED, false);
    }

    public static int getAutoStoppedLevel(Context context) {
        return prefs(context).getInt(KEY_AUTOSTOP_LEVEL, 0);
    }

    public static int getAutoStoppedThreshold(Context context) {
        return prefs(context).getInt(KEY_AUTOSTOP_THRESHOLD_AT_STOP, getAutoStopThreshold(context));
    }

    public static void clearAutoStopped(Context context) {
        prefs(context).edit()
                .remove(KEY_LOCATION_AUTOSTOPPED)
                .remove(KEY_AUTOSTOP_LEVEL)
                .remove(KEY_AUTOSTOP_THRESHOLD_AT_STOP)
                .apply();
    }

    /**
     * Срок хранения сырых данных в днях. 0 — хранить бессрочно.
     */
    public static int getRetentionDays(Context context) {
        int value = prefs(context).getInt(KEY_RETENTION_DAYS, DEFAULT_RETENTION_DAYS);
        if (value == 0) {
            return 0;
        }
        return Math.max(MIN_RETENTION_DAYS, Math.min(MAX_RETENTION_DAYS, value));
    }

    public static void setRetentionDays(Context context, int days) {
        if (days != 0) {
            days = Math.max(MIN_RETENTION_DAYS, Math.min(MAX_RETENTION_DAYS, days));
        }
        prefs(context).edit().putInt(KEY_RETENTION_DAYS, days).apply();
    }

    public static int getGoalSteps(Context context) {
        return Math.max(1, prefs(context).getInt(KEY_GOAL_STEPS, DEFAULT_GOAL_STEPS));
    }

    public static void setGoalSteps(Context context, int steps) {
        prefs(context).edit().putInt(KEY_GOAL_STEPS, Math.max(1, steps)).apply();
    }

    public static boolean wasNotificationAsked(Context context) {
        return prefs(context).getBoolean(KEY_NOTIFICATION_ASKED, false);
    }

    public static void setNotificationAsked(Context context, boolean asked) {
        prefs(context).edit().putBoolean(KEY_NOTIFICATION_ASKED, asked).apply();
    }

    public static long getLastCleanupMs(Context context) {
        return prefs(context).getLong(KEY_LAST_CLEANUP_MS, 0L);
    }

    public static void setLastCleanupMs(Context context, long value) {
        prefs(context).edit().putLong(KEY_LAST_CLEANUP_MS, value).apply();
    }

    /**
     * Вид графиков статистики: true — линейный, false — столбчатый (как в версии 1.0).
     * По умолчанию включён линейный вид с разрывами в интервалах без шагов.
     */
    public static boolean isLineChartMode(Context context) {
        return prefs(context).getBoolean(KEY_LINE_CHART_MODE, true);
    }

    public static void setLineChartMode(Context context, boolean lineMode) {
        prefs(context).edit().putBoolean(KEY_LINE_CHART_MODE, lineMode).apply();
    }
}
