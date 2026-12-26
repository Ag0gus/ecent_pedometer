package ru.shagometr.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.SQLiteMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
public class ScreenshotRenderTest {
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
        seed();
    }

    private void add(LocalDate day, int hour, int minute, long steps) {
        ZoneId zone = ZoneId.of("Europe/Moscow");
        LocalDateTime local = day.atTime(hour, minute, 3);
        long ts = local.atZone(zone).toInstant().toEpochMilli();
        db.insertStepRecord(ts, steps, 60_000, 180, day.toString());
    }

    private void seed() {
        LocalDate today = LocalDate.now();
        for (int day = 0; day < 14; day++) {
            LocalDate d = today.minusDays(day);
            final boolean highDay = day % 3 == 1;
            // Демо-данные: 72 минуты прогулок в течение дня, среднее ~90 шагов/мин
            // (в «активные» дни — ~215 шагов/мин, чтобы на графике были разные столбцы).
            for (int i = 0; i < 72; i++) {
                int hour = 8 + i / 6;
                int minute = (i % 6) * 10 + (day * 7) % 10;
                long steps = (highDay ? 185 : 60) + ((i * 13 + day * 17) % 61);
                add(d, hour, minute, steps);
            }
        }
    }

    private void idle(int millis) {
        long deadline = System.nanoTime() + millis * 1_000_000L;
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            try {
                Thread.sleep(15);
            } catch (InterruptedException ignored) {
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void save(ActivityController<?> controller, String name, int scrollY) throws Exception {
        idle(600);
        View decor = controller.get().getWindow().getDecorView();
        int width = 1080;
        int height = 2000;
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height);
        @SuppressWarnings("unchecked")
        ActivityController<android.app.Activity> c = (ActivityController<android.app.Activity>) controller;
        android.app.Activity activity = c.get();
        View scroll = findScroll(activity.getWindow().getDecorView());
        if (scroll != null) {
            scroll.scrollTo(0, scrollY);
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        decor.draw(canvas);
        File dir = new File("../docs/screenshots");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private View findScroll(View view) {
        if (view instanceof android.widget.ScrollView) {
            return view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findScroll(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    public void renderMain() throws Exception {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        save(controller, "main.png", 0);
        save(controller, "main_scrolled.png", 1100);
        controller.pause().stop().destroy();
    }

    @Test
    public void renderStats() throws Exception {
        ActivityController<StatsActivity> controller = Robolectric.buildActivity(StatsActivity.class).setup();
        save(controller, "stats.png", 0);
        controller.pause().stop().destroy();
    }

    @Test
    public void renderSettings() throws Exception {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        save(controller, "settings.png", 0);
        save(controller, "settings_scrolled.png", 1250);
        controller.pause().stop().destroy();
    }
}
