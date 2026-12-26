package ru.shagometr.app.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/**
 * Провайдер домашнего виджета «Шагометр» (2×10).
 * Данные обновляются по системному onUpdate (не реже раза в 30 минут),
 * по нажатию кнопки обновления, при открытии приложения и после каждой
 * поминутной записи шагов, пока экран включён.
 */
public class ShagometrWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "ru.shagometr.app.action.WIDGET_REFRESH";
    private static final String TAG = "ShagometrWidget";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        WidgetUpdater.requestUpdate(context);
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        WidgetUpdater.requestUpdate(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);
        WidgetUpdater.requestUpdate(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            final PendingResult pendingResult = goAsync();
            final Context app = context.getApplicationContext();
            new Thread(() -> {
                try {
                    WidgetUpdater.updateAllSync(app);
                } catch (Throwable error) {
                    Log.w(TAG, "Не удалось обновить виджет по кнопке", error);
                } finally {
                    pendingResult.finish();
                }
            }, "shagometr-widget-refresh").start();
        }
    }
}
