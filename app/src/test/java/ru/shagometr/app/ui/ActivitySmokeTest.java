package ru.shagometr.app.ui;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.SQLiteMode;

import ru.shagometr.app.R;
import ru.shagometr.app.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
public class ActivitySmokeTest {
    @Before
    public void clearPreferences() {
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("shagometr_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void mainActivityInflatesAndBindsControls() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        assertNotNull(activity.findViewById(R.id.swTracking));
        assertNotNull(activity.findViewById(R.id.swLocation));
        assertNotNull(activity.findViewById(R.id.ddInterval));
        assertNotNull(activity.findViewById(R.id.tvStepsToday));
        assertNotNull(activity.findViewById(R.id.tvStatsSwipeHint));
        assertNotNull(activity.findViewById(R.id.btnSettings));
        assertTrue(activity.findViewById(R.id.swTracking) instanceof com.google.android.material.materialswitch.MaterialSwitch);
        com.google.android.material.textfield.MaterialAutoCompleteTextView dd =
                activity.findViewById(R.id.ddInterval);
        assertNotNull(dd.getAdapter());
        assertEquals(7, dd.getAdapter().getCount());
        assertEquals("1 минута", dd.getAdapter().getItem(0));
        assertEquals("5 минут", dd.getAdapter().getItem(1));
        assertEquals("10 минут", dd.getAdapter().getItem(2));
        assertEquals("30 минут", dd.getAdapter().getItem(6));
        controller.pause().stop().destroy();
    }

    @Test
    public void swipeLeftOnMainOpensStatistics() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        float width = activity.getResources().getDisplayMetrics().widthPixels;
        float height = activity.getResources().getDisplayMetrics().heightPixels;
        long time = SystemClock.uptimeMillis();
        float startX = width * 0.85f;
        float endX = width * 0.2f;
        float y = height * 0.55f;
        MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, startX, y, 0);
        MotionEvent move = MotionEvent.obtain(time, time + 60, MotionEvent.ACTION_MOVE,
                (startX + endX) / 2f, y + 1f, 0);
        MotionEvent up = MotionEvent.obtain(time, time + 120, MotionEvent.ACTION_UP,
                endX, y + 3f, 0);
        activity.dispatchTouchEvent(down);
        activity.dispatchTouchEvent(move);
        activity.dispatchTouchEvent(up);
        Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertNotNull(started.getComponent());
        assertEquals(StatsActivity.class.getName(), started.getComponent().getClassName());
        down.recycle();
        move.recycle();
        up.recycle();
        controller.pause().stop().destroy();
    }

    @Test
    public void swipeRightOnStatisticsReturnsToMain() {
        ActivityController<StatsActivity> controller = Robolectric.buildActivity(StatsActivity.class).setup();
        StatsActivity activity = controller.get();
        float width = activity.getResources().getDisplayMetrics().widthPixels;
        float height = activity.getResources().getDisplayMetrics().heightPixels;
        long time = SystemClock.uptimeMillis();
        float y = Math.min(100f, height * 0.1f);
        float startX = width * 0.35f;
        float endX = width * 0.9f;
        MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, startX, y, 0);
        MotionEvent move = MotionEvent.obtain(time, time + 60, MotionEvent.ACTION_MOVE,
                (startX + endX) / 2f, y + 1f, 0);
        MotionEvent up = MotionEvent.obtain(time, time + 120, MotionEvent.ACTION_UP,
                endX, y + 3f, 0);
        activity.dispatchTouchEvent(down);
        activity.dispatchTouchEvent(move);
        activity.dispatchTouchEvent(up);
        assertTrue(activity.isFinishing());
        down.recycle();
        move.recycle();
        up.recycle();
        controller.pause().stop().destroy();
    }

    @Test
    public void statsActivityInflates() {
        ActivityController<StatsActivity> controller = Robolectric.buildActivity(StatsActivity.class).setup();
        StatsActivity activity = controller.get();
        assertNotNull(activity.findViewById(R.id.chipGroup));
        assertNotNull(activity.findViewById(R.id.chartView));
        assertNotNull(activity.findViewById(R.id.lineChartView));
        assertNotNull(activity.findViewById(R.id.chipThreeHours));
        assertNotNull(activity.findViewById(R.id.tvTotal));
        assertNotNull(activity.findViewById(R.id.tvChartZoomHint));
        com.google.android.material.materialswitch.MaterialSwitch swLine =
                activity.findViewById(R.id.swChartLine);
        assertNotNull(swLine);
        assertTrue(swLine.isChecked());
        assertEquals("Линия", ((android.widget.TextView) activity.findViewById(R.id.tvChartStyle)).getText().toString());
        swLine.setChecked(false);
        assertFalse(Settings.isLineChartMode(activity));
        assertEquals("Столбцы", ((android.widget.TextView) activity.findViewById(R.id.tvChartStyle)).getText().toString());
        controller.pause().stop().destroy();
    }

    @Test
    public void settingsActivityInflates() {
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        SettingsActivity activity = controller.get();
        assertNotNull(activity.findViewById(R.id.swNotification));
        assertNotNull(activity.findViewById(R.id.swAutoStop));
        assertNotNull(activity.findViewById(R.id.spExportPeriod));
        assertNotNull(activity.findViewById(R.id.btnExportGpx));
        assertNotNull(activity.findViewById(R.id.btnAddWidget));
        controller.pause().stop().destroy();
    }
}
