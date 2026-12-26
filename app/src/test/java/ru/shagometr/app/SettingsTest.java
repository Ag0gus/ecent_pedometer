package ru.shagometr.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsTest {
    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("shagometr_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void locationIntervalOptionsAreExactlyOneFiveToThirty() {
        assertEquals(7, Settings.LOCATION_INTERVAL_OPTIONS.length);
        int[] expected = {1, 5, 10, 15, 20, 25, 30};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], Settings.LOCATION_INTERVAL_OPTIONS[i]);
        }
    }

    @Test
    public void defaultIntervalIsFiveAndAllOptionsRoundTrip() {
        assertEquals(5, Settings.getLocationIntervalMin(context));
        for (int option : Settings.LOCATION_INTERVAL_OPTIONS) {
            Settings.setLocationIntervalMin(context, option);
            assertEquals(option, Settings.getLocationIntervalMin(context));
        }
    }

    @Test
    public void oldUnsupportedIntervalsAreNormalizedToNearestOption() {
        assertEquals(1, Settings.normalizeLocationInterval(2));
        assertEquals(5, Settings.normalizeLocationInterval(3));
        assertEquals(5, Settings.normalizeLocationInterval(4));
        assertEquals(10, Settings.normalizeLocationInterval(12));
        assertEquals(15, Settings.normalizeLocationInterval(13));
        assertEquals(20, Settings.normalizeLocationInterval(18));
        assertEquals(25, Settings.normalizeLocationInterval(23));
        assertEquals(30, Settings.normalizeLocationInterval(28));
        assertEquals(1, Settings.normalizeLocationInterval(-5));
        assertEquals(30, Settings.normalizeLocationInterval(999));
    }

    @Test
    public void lineChartModeDefaultsOnAndPersists() {
        assertTrue(Settings.isLineChartMode(context));
        Settings.setLineChartMode(context, false);
        assertFalse(Settings.isLineChartMode(context));
        Settings.setLineChartMode(context, true);
        assertTrue(Settings.isLineChartMode(context));
    }
}
