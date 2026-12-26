package ru.shagometr.app.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import ru.shagometr.app.Settings;
import ru.shagometr.app.tracking.TrackingController;
import ru.shagometr.app.util.Permissions;

/**
 * После перезагрузки телефона возобновляет подсчёт шагов, если пользователь
 * оставил отслеживание включённым. Геолокация возобновляется после открытия приложения:
 * Android 14+ не разрешает запускать location-foreground-сервис из фона.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (!Settings.isTrackingEnabled(context)) {
            return;
        }
        if (!Permissions.hasActivityRecognition(context)) {
            Settings.setTrackingEnabled(context, false);
            return;
        }
        TrackingController.startServiceForBoot(context);
    }
}
