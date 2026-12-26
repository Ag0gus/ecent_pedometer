package ru.shagometr.app.widget;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.PowerManager;
import android.util.Log;
import android.widget.RemoteViews;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import ru.shagometr.app.R;
import ru.shagometr.app.Settings;
import ru.shagometr.app.stats.PeriodType;
import ru.shagometr.app.stats.StatsRepository;
import ru.shagometr.app.stats.StatsSnapshot;
import ru.shagometr.app.ui.MainActivity;
import ru.shagometr.app.util.Formatters;

/**
 * Собирает данные для виджета 2×10 и обновляет все его экземпляры.
 * Тяжёлые запросы к базе и отрисовка графика выполняются в фоновом потоке.
 */
public final class WidgetUpdater {
    private static final String TAG = "WidgetUpdater";
    private static final int CHART_WIDTH = 720;
    private static final int CHART_HEIGHT = 240;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "shagometr-widget");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicBoolean UPDATE_PENDING = new AtomicBoolean(false);

    private WidgetUpdater() {
    }

    public static void requestUpdate(Context context) {
        final Context app = context.getApplicationContext();
        if (!UPDATE_PENDING.compareAndSet(false, true)) {
            return;
        }
        try {
            EXECUTOR.execute(() -> {
                try {
                    updateAllSync(app);
                } catch (Throwable error) {
                    Log.w(TAG, "Не удалось обновить виджет", error);
                } finally {
                    UPDATE_PENDING.set(false);
                }
            });
        } catch (RuntimeException error) {
            UPDATE_PENDING.set(false);
            Log.w(TAG, "Очередь обновления виджета недоступна", error);
        }
    }

    /**
     * Обновление по событию сервиса: при погашенном экране виджет не трогаем,
     * чтобы не будить лишний раз лаунчер.
     */
    public static void requestUpdateIfScreenOn(Context context) {
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) {
            return;
        }
        requestUpdate(context);
    }

    public static void updateAllSync(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, ShagometrWidgetProvider.class));
        if (ids == null || ids.length == 0) {
            return;
        }
        ZonedDateTime now = ZonedDateTime.now();
        WidgetSnapshot snapshot = buildSnapshot(app, now);
        for (int id : ids) {
            int widthDp = 0;
            try {
                widthDp = manager.getAppWidgetOptions(id)
                        .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            } catch (RuntimeException ignored) {
                // Если лаунчер не отдал размеры, используем полную вёрстку.
            }
            boolean compact = widthDp > 0 && widthDp < 480;
            RemoteViews views = buildRemoteViews(app, snapshot, now, compact);
            manager.updateAppWidget(id, views);
        }
    }

    static WidgetSnapshot buildSnapshot(Context context, ZonedDateTime now) {
        int goal = Settings.getGoalSteps(context);
        StatsRepository repository = new StatsRepository(context);
        StatsSnapshot day = repository.load(PeriodType.DAY, null, null, now, goal);
        long hour = repository.load(PeriodType.HOUR, null, null, now, goal).totalSteps;
        long threeHours = repository.load(PeriodType.THREE_HOURS, null, null, now, goal).totalSteps;
        long week = repository.load(PeriodType.WEEK, null, null, now, goal).totalSteps;
        long month = repository.load(PeriodType.MONTH, null, null, now, goal).totalSteps;
        long year = repository.load(PeriodType.YEAR, null, null, now, goal).totalSteps;
        return new WidgetSnapshot(now.toLocalDate(), day.totalSteps, day.avgPerMinute,
                day.chartValues, hour, threeHours, week, month, year, goal);
    }

    static RemoteViews buildRemoteViews(Context context, WidgetSnapshot snapshot, ZonedDateTime now) {
        return buildRemoteViews(context, snapshot, now, false);
    }

    /**
     * @param compact true для узкой раскладки, когда лаунчер ужимает 10-колоночный
     *                виджет до 5 колонок: часть подписей сокращается, чтобы не обрезалась.
     */
    static RemoteViews buildRemoteViews(Context context, WidgetSnapshot snapshot, ZonedDateTime now,
                                        boolean compact) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_shagometr);
        views.setTextViewText(R.id.tvWidgetSteps, Formatters.formatSteps(snapshot.todaySteps));
        if (snapshot.goalSteps > 0 && snapshot.todaySteps >= snapshot.goalSteps) {
            views.setTextViewText(R.id.tvWidgetGoal, compact
                    ? context.getString(R.string.widget_goal_reached)
                    : context.getString(R.string.widget_goal_line_reached,
                    Formatters.formatSteps(snapshot.goalSteps)));
            views.setProgressBar(R.id.pbWidgetGoal, 100, 100, false);
        } else {
            long remaining = Math.max(0L, snapshot.goalSteps - snapshot.todaySteps);
            views.setTextViewText(R.id.tvWidgetGoal, compact
                    ? context.getString(R.string.widget_remaining, Formatters.formatSteps(remaining))
                    : context.getString(R.string.widget_goal_line,
                    Formatters.formatSteps(snapshot.goalSteps), Formatters.formatSteps(remaining)));
            int percent = snapshot.goalSteps > 0
                    ? (int) Math.min(100, Math.round(snapshot.todaySteps * 100.0 / snapshot.goalSteps)) : 0;
            views.setProgressBar(R.id.pbWidgetGoal, 100, percent, false);
        }
        views.setTextViewText(R.id.tvWidgetAvgMinute, Formatters.oneDecimal(snapshot.avgPerMinute));
        views.setTextViewText(R.id.tvWidgetHour, Formatters.formatSteps(snapshot.hourSteps));
        views.setTextViewText(R.id.tvWidgetThreeHours, Formatters.formatSteps(snapshot.threeHoursSteps));
        views.setTextViewText(R.id.tvWidgetWeek, Formatters.formatSteps(snapshot.weekSteps));
        views.setTextViewText(R.id.tvWidgetMonth, Formatters.formatSteps(snapshot.monthSteps));
        views.setTextViewText(R.id.tvWidgetYear, Formatters.formatSteps(snapshot.yearSteps));
        Bitmap chart = WidgetChartRenderer.renderHourlyBars(context, snapshot.chartValues,
                CHART_WIDTH, CHART_HEIGHT);
        views.setImageViewBitmap(R.id.ivWidgetChart, chart);

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(context, 2001, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widgetRoot, openIntent);

        Intent refresh = new Intent(context, ShagometrWidgetProvider.class)
                .setAction(ShagometrWidgetProvider.ACTION_REFRESH);
        PendingIntent refreshIntent = PendingIntent.getBroadcast(context, 2002, refresh,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.btnWidgetRefresh, refreshIntent);
        return views;
    }

    public static void requestPinWidget(Activity activity) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(activity);
            if (manager.isRequestPinAppWidgetSupported()) {
                boolean requested = manager.requestPinAppWidget(
                        new ComponentName(activity, ShagometrWidgetProvider.class), null, null);
                if (requested) {
                    return;
                }
            }
            Toast.makeText(activity, R.string.widget_add_unavailable, Toast.LENGTH_LONG).show();
        } catch (RuntimeException error) {
            Log.w(TAG, "Не удалось запросить закрепление виджета", error);
            Toast.makeText(activity, R.string.widget_add_error, Toast.LENGTH_LONG).show();
        }
    }

    static final class WidgetSnapshot {
        final LocalDate date;
        final long todaySteps;
        final double avgPerMinute;
        final List<Long> chartValues;
        final long hourSteps;
        final long threeHoursSteps;
        final long weekSteps;
        final long monthSteps;
        final long yearSteps;
        final int goalSteps;

        WidgetSnapshot(LocalDate date, long todaySteps, double avgPerMinute, List<Long> chartValues,
                       long hourSteps, long threeHoursSteps, long weekSteps, long monthSteps,
                       long yearSteps, int goalSteps) {
            this.date = date;
            this.todaySteps = todaySteps;
            this.avgPerMinute = avgPerMinute;
            this.chartValues = chartValues == null ? new ArrayList<>() : new ArrayList<>(chartValues);
            this.hourSteps = hourSteps;
            this.threeHoursSteps = threeHoursSteps;
            this.weekSteps = weekSteps;
            this.monthSteps = monthSteps;
            this.yearSteps = yearSteps;
            this.goalSteps = goalSteps;
        }
    }
}
