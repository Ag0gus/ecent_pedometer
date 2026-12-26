package ru.shagometr.app.util;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import ru.shagometr.app.Settings;

public final class BatteryUtils {
    private BatteryUtils() {
    }

    public static Intent stickyBatteryIntent(Context context) {
        return context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    public static int percentFrom(Intent intent) {
        if (intent == null) {
            return -1;
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level < 0 || scale <= 0) {
            return -1;
        }
        int percent = Math.round(level * 100f / scale);
        return Math.max(0, Math.min(100, percent));
    }

    public static boolean isChargingFrom(Intent intent) {
        if (intent == null) {
            return false;
        }
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL) {
            return true;
        }
        int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        return plugged != 0;
    }

    /**
     * Сработал бы авто-стоп геолокации прямо сейчас: заряд не выше порога и телефон не заряжается.
     */
    public static boolean isBatteryGuardTriggered(Context context) {
        if (!Settings.isAutoStopEnabled(context)) {
            return false;
        }
        Intent intent = stickyBatteryIntent(context);
        int percent = percentFrom(intent);
        if (percent < 0) {
            return false;
        }
        if (isChargingFrom(intent)) {
            return false;
        }
        return percent <= Settings.getAutoStopThreshold(context);
    }
}
