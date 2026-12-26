package ru.shagometr.app.tracking;

import android.content.Context;
import android.content.Intent;

import androidx.core.content.ContextCompat;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

import ru.shagometr.app.Settings;
import ru.shagometr.app.service.TrackingService;

/**
 * Команды запуска/остановки сервиса. Все изменения настроек сохраняются сразу,
 * а работающий сервис получает ACTION_REFRESH.
 */
public final class TrackingController {
    private TrackingController() {
    }

    public static void startTracking(Context context) {
        Settings.setTrackingEnabled(context, true);
        startService(context, TrackingService.ACTION_START);
    }

    public static void stopTracking(Context context) {
        Settings.setTrackingEnabled(context, false);
        context.stopService(new Intent(context, TrackingService.class));
    }

    /**
     * Перезапускает сервис, если он был остановлен системой, либо сообщает ему,
     * что приложение снова на переднем плане (это нужно для возобновления геолокации
     * после автоматического старта сервиса из BOOT_COMPLETED).
     */
    public static void onAppForeground(Context context) {
        if (!Settings.isTrackingEnabled(context)) {
            return;
        }
        if (TrackingService.isRunning) {
            try {
                context.startService(new Intent(context, TrackingService.class)
                        .setAction(TrackingService.ACTION_APP_FOREGROUND));
            } catch (RuntimeException ignored) {
                // Сервис уже работает; отсутствие обновления типа не критично.
            }
        } else {
            startService(context, TrackingService.ACTION_START);
        }
    }

    public static void refreshService(Context context) {
        if (!Settings.isTrackingEnabled(context)) {
            return;
        }
        if (TrackingService.isRunning) {
            try {
                context.startService(new Intent(context, TrackingService.class)
                        .setAction(TrackingService.ACTION_REFRESH));
            } catch (RuntimeException ignored) {
                // Приложение на переднем плане, поэтому запуск разрешён; сбой маловероятен.
            }
        } else {
            startService(context, TrackingService.ACTION_REFRESH);
        }
    }

    public static void startServiceForBoot(Context context) {
        if (!Settings.isTrackingEnabled(context)) {
            return;
        }
        try {
            ContextCompat.startForegroundService(context,
                    new Intent(context, TrackingService.class).setAction(TrackingService.ACTION_BOOT));
        } catch (RuntimeException ignored) {
            // Система может запретить фоновый старт на отдельных прошивках.
        }
    }

    public static boolean isGooglePlayServicesAvailable(Context context) {
        try {
            return GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
                    == ConnectionResult.SUCCESS;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void startService(Context context, String action) {
        try {
            ContextCompat.startForegroundService(context,
                    new Intent(context, TrackingService.class).setAction(action));
        } catch (RuntimeException e) {
            // На Android 12+ фоновый старт может быть запрещён; ACTION_START всегда идёт из UI.
            Settings.setTrackingEnabled(context, false);
        }
    }
}
