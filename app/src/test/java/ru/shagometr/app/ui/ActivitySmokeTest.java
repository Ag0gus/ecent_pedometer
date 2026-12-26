package ru.shagometr.app.ui;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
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
