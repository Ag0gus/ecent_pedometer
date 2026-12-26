package ru.shagometr.app.util;

import android.content.Context;
import android.util.Log;

import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;

/**
 * Удаляет сырые данные старше выбранного срока. Дневные агрегаты остаются навсегда.
 */
public final class RetentionCleaner {
    private static final String TAG = "RetentionCleaner";
    public static final long ONE_DAY_MS = 24L * 60L * 60L * 1000L;

    private RetentionCleaner() {
    }

    public static int[] cleanupNow(Context context, long nowMs) {
        int days = Settings.getRetentionDays(context);
        int[] deleted = new int[]{0, 0};
        try {
            if (days > 0) {
                long cutoff = nowMs - days * ONE_DAY_MS;
                deleted = AppDatabase.get(context).deleteOldRawData(cutoff);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Не удалось очистить старые данные", e);
        }
        Settings.setLastCleanupMs(context, nowMs);
        return deleted;
    }

    /**
     * Запускает очистку, если она не выполнялась последний час.
     */
    public static void cleanupIfDue(Context context, long nowMs) {
        if (nowMs - Settings.getLastCleanupMs(context) < 60L * 60L * 1000L) {
            return;
        }
        cleanupNow(context, nowMs);
    }
}
