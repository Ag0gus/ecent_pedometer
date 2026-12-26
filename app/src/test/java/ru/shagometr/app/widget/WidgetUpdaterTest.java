package ru.shagometr.app.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.SQLiteMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;

import ru.shagometr.app.R;
import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;
import ru.shagometr.app.util.Formatters;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h891dp-440dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
public class WidgetUpdaterTest {
    private Context context;
    private AppDatabase db;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("shagometr_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        db = AppDatabase.get(context);
        android.database.sqlite.SQLiteDatabase sql = db.getWritableDatabase();
        sql.delete("step_records", null, null);
        sql.delete("daily_stats", null, null);
        sql.delete("location_points", null, null);
    }

    private void addFixed(LocalDate day, int hour, int minute, long steps, long elapsedMs) {
        LocalDateTime local = day.atTime(hour, minute, 3);
        long ts = local.toInstant(ZoneOffset.ofHours(3)).toEpochMilli();
        db.insertStepRecord(ts, steps, elapsedMs, 180, day.toString());
    }

    private ZonedDateTime seedFixedDay() {
        ZonedDateTime now = ZonedDateTime.of(2026, 12, 26, 13, 5, 30, 0, ZoneId.of("Europe/Moscow"));
        LocalDate today = now.toLocalDate();
        addFixed(today, 9, 0, 100, 60_000);
        addFixed(today, 9, 1, 50, 60_000);
        addFixed(today, 12, 4, 777, 60_000);
        addFixed(today, 13, 0, 20, 60_000);
        addFixed(today, 13, 1, 30, 60_000);
        return now;
    }

    @Test
    public void snapshotUsesRepositoryTotalsForAllWidgetPeriods() {
        ZonedDateTime now = seedFixedDay();
        Settings.setGoalSteps(context, 500);
        WidgetUpdater.WidgetSnapshot s = WidgetUpdater.buildSnapshot(context, now);
        assertEquals(977, s.todaySteps);
        assertEquals(500, s.goalSteps);
        assertEquals(977 / 5.0, s.avgPerMinute, 0.001);
        assertEquals(50, s.hourSteps);
        assertEquals(827, s.threeHoursSteps);
        assertEquals(977, s.weekSteps);
        assertEquals(977, s.monthSteps);
        assertEquals(977, s.yearSteps);
        assertEquals(24, s.chartValues.size());
        assertEquals(150L, (long) s.chartValues.get(9));
        assertEquals(777L, (long) s.chartValues.get(12));
    }

    @Test
    public void remoteViewsApplyWithoutLauncherAndShowValues() {
        ZonedDateTime now = seedFixedDay();
        Settings.setGoalSteps(context, 500);
        WidgetUpdater.WidgetSnapshot s = WidgetUpdater.buildSnapshot(context, now);
        RemoteViews remoteViews = WidgetUpdater.buildRemoteViews(context, s, now);
        FrameLayout parent = new FrameLayout(context);
        View view = remoteViews.apply(context, parent);
        assertNotNull(view);
        assertEquals("977", ((TextView) view.findViewById(R.id.tvWidgetSteps)).getText().toString());
        assertEquals("Цель 500 достигнута", ((TextView) view.findViewById(R.id.tvWidgetGoal)).getText().toString());
        assertEquals("50", ((TextView) view.findViewById(R.id.tvWidgetHour)).getText().toString());
        assertEquals("827", ((TextView) view.findViewById(R.id.tvWidgetThreeHours)).getText().toString());
        assertEquals("977", ((TextView) view.findViewById(R.id.tvWidgetWeek)).getText().toString());
        assertEquals("977", ((TextView) view.findViewById(R.id.tvWidgetMonth)).getText().toString());
        assertEquals("977", ((TextView) view.findViewById(R.id.tvWidgetYear)).getText().toString());
        ImageView chart = view.findViewById(R.id.ivWidgetChart);
        assertNotNull(chart.getDrawable());
    }

    @Test
    public void remainingGoalIsShownWhenGoalIsNotReached() {
        ZonedDateTime now = seedFixedDay();
        Settings.setGoalSteps(context, 1000);
        WidgetUpdater.WidgetSnapshot s = WidgetUpdater.buildSnapshot(context, now);
        RemoteViews remoteViews = WidgetUpdater.buildRemoteViews(context, s, now);
        View view = remoteViews.apply(context, new FrameLayout(context));
        assertEquals("Цель " + Formatters.formatSteps(1000) + " · осталось 23",
                ((TextView) view.findViewById(R.id.tvWidgetGoal)).getText().toString());
        View compactView = WidgetUpdater.buildRemoteViews(context, s, now, true)
                .apply(context, new FrameLayout(context));
        assertEquals("Осталось: 23",
                ((TextView) compactView.findViewById(R.id.tvWidgetGoal)).getText().toString());
    }

    @Test
    public void chartRendererDrawsBitmapWithContent() {
        Bitmap bitmap = WidgetChartRenderer.renderHourlyBars(context,
                Arrays.asList(0L, 40L, 80L, 0L, 120L, 60L, 0L), 720, 240);
        assertEquals(720, bitmap.getWidth());
        assertEquals(240, bitmap.getHeight());
        int nonTransparent = 0;
        for (int y = 0; y < bitmap.getHeight(); y += 10) {
            for (int x = 0; x < bitmap.getWidth(); x += 10) {
                if ((bitmap.getPixel(x, y) >>> 24) != 0) {
                    nonTransparent++;
                }
            }
        }
        assertTrue(nonTransparent > 0);
    }

    private void addDemo(LocalDate day, int hour, int minute, long steps) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDateTime local = day.atTime(hour, minute, 3);
        ZonedDateTime zoned = local.atZone(zone);
        long ts = zoned.toInstant().toEpochMilli();
        db.insertStepRecord(ts, steps, 60_000, zoned.getOffset().getTotalSeconds() / 60, day.toString());
    }

    @Test
    public void renderWidgetPreviewForDocs() throws Exception {
        LocalDate today = LocalDate.now();
        for (int day = 0; day < 14; day++) {
            LocalDate d = today.minusDays(day);
            boolean highDay = day % 3 == 1;
            for (int i = 0; i < 72; i++) {
                int hour = 8 + i / 6;
                int minute = (i % 6) * 10 + (day * 7) % 10;
                long steps = (highDay ? 185 : 60) + ((i * 13 + day * 17) % 61);
                addDemo(d, hour, minute, steps);
            }
        }
        ZonedDateTime now = ZonedDateTime.now();
        WidgetUpdater.WidgetSnapshot snapshot = WidgetUpdater.buildSnapshot(context, now);
        RemoteViews remoteViews = WidgetUpdater.buildRemoteViews(context, snapshot, now);
        FrameLayout parent = new FrameLayout(context);
        View view = remoteViews.apply(context, parent);
        float density = context.getResources().getDisplayMetrics().density;
        int widthPx = Math.round(670f * density);
        int heightPx = Math.round(110f * density);
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, widthPx, heightPx);
        Bitmap bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File dir = new File("../docs/screenshots");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "widget_10x2.png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(widthPx > 0 && heightPx > 0);
    }
}
