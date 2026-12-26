package ru.shagometr.app.stats;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.SQLiteMode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

import ru.shagometr.app.Settings;
import ru.shagometr.app.data.AppDatabase;
import ru.shagometr.app.data.LocationPoint;
import ru.shagometr.app.data.StepRecord;
import ru.shagometr.app.data.StorageInfo;
import ru.shagometr.app.util.RetentionCleaner;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
public class StatsRepositoryTest {
    private static final ZoneId MSK = ZoneId.of("Europe/Moscow");
    private static final int TZ_OFFSET_MIN = 180;

    private Context context;
    private AppDatabase db;
    private StatsRepository repository;
    private ZonedDateTime now;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("shagometr_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        db = AppDatabase.get(context);
        SQLiteDatabase sql = db.getWritableDatabase();
        sql.delete("step_records", null, null);
        sql.delete("daily_stats", null, null);
        sql.delete("location_points", null, null);
        repository = new StatsRepository(context);
        now = ZonedDateTime.of(2026, 12, 26, 13, 5, 30, 0, MSK);
        seed();
    }

    private void addSteps(LocalDate day, int hour, int minute, long steps, long elapsedMs) {
        LocalDateTime local = day.atTime(hour, minute, 3);
        long ts = local.toInstant(ZoneOffset.ofTotalSeconds(TZ_OFFSET_MIN * 60)).toEpochMilli();
        db.insertStepRecord(ts, steps, elapsedMs, TZ_OFFSET_MIN, day.toString());
    }

    private void seed() {
        LocalDate today = LocalDate.of(2026, 12, 26);
        addSteps(today, 9, 0, 100, 60_000);
        addSteps(today, 9, 1, 50, 60_000);
        addSteps(today, 12, 4, 777, 60_000);
        addSteps(today, 13, 0, 20, 60_000);
        addSteps(today, 13, 1, 30, 60_000);

        LocalDate yesterday = LocalDate.of(2026, 12, 25);
        addSteps(yesterday, 11, 0, 1000, 120_000);
        addSteps(yesterday, 11, 2, 500, 60_000);

        addSteps(LocalDate.of(2026, 12, 14), 10, 0, 2000, 300_000);
        addSteps(LocalDate.of(2026, 11, 1), 8, 0, 5000, 600_000);
        addSteps(LocalDate.of(2025, 12, 31), 23, 50, 9999, 900_000);
    }

    @Test
    public void hourUsesRollingSixtyMinuteWindow() {
        StatsSnapshot s = repository.load(PeriodType.HOUR, null, null, now, 500);
        assertEquals(50, s.totalSteps);
        assertEquals(120_000, s.recordedMs);
        assertEquals(25.0, s.avgPerMinute, 0.0001);
        assertEquals(30, s.maxMinuteSteps);
        assertEquals(60, s.chartLabels.size());
        assertEquals(60, s.chartValues.size());
        long chartSum = 0;
        for (long v : s.chartValues) {
            chartSum += v;
        }
        assertEquals(50, chartSum);
        assertEquals("Последние 60 минут · 12:05–13:05", s.rangeLabel);
    }

    @Test
    public void threeHoursUsesRollingWindowWithMinuteGaps() {
        StatsSnapshot s = repository.load(PeriodType.THREE_HOURS, null, null, now, 500);
        assertEquals(827, s.totalSteps);
        assertEquals(180_000, s.recordedMs);
        assertEquals(827 / 3.0, s.avgPerMinute, 0.0001);
        assertEquals(777, s.maxMinuteSteps);
        assertEquals(180, s.chartValues.size());
        assertEquals(180, s.chartLabels.size());
        assertEquals("10:05", s.chartLabels.get(0));
        assertEquals("10:35", s.chartLabels.get(30));
        long sum = 0;
        int positiveBuckets = 0;
        for (long value : s.chartValues) {
            sum += value;
            if (value > 0) {
                positiveBuckets++;
            }
        }
        assertEquals(827, sum);
        assertEquals(3, positiveBuckets);
        // Минуты с шагами: 12:04, 13:00, 13:01. Между ними — разрывы (нули).
        assertEquals(777L, (long) s.chartValues.get(118));
        assertEquals(0L, (long) s.chartValues.get(119));
        assertEquals(0L, (long) s.chartValues.get(173));
        assertEquals(20L, (long) s.chartValues.get(174));
        assertEquals(30L, (long) s.chartValues.get(175));
        assertEquals(0L, (long) s.chartValues.get(176));
        assertEquals("Последние 3 часа · 10:05–13:05", s.rangeLabel);
        assertEquals(1, s.calendarDays);
        assertEquals(0, s.dataDays);
    }

    @Test
    public void dayUsesDailyAggregateAndHourlyChart() {
        StatsSnapshot s = repository.load(PeriodType.DAY, null, null, now, 500);
        assertEquals(977, s.totalSteps);
        assertEquals(300_000, s.recordedMs);
        assertEquals(977 / 5.0, s.avgPerMinute, 0.0001);
        assertEquals(977.0, s.avgPerDay, 0.0001);
        assertEquals(777, s.maxMinuteSteps);
        assertEquals(1, s.dataDays);
        assertEquals(1, s.calendarDays);
        assertEquals(1, s.goalDays);
        assertEquals(24, s.chartValues.size());
        assertEquals(150L, (long) s.chartValues.get(9));
        assertEquals(777L, (long) s.chartValues.get(12));
        assertEquals(50L, (long) s.chartValues.get(13));
        assertEquals("Сегодня, 26 декабря 2026", s.rangeLabel);
        assertEquals("00", s.chartLabels.get(0));
        assertEquals("23", s.chartLabels.get(23));
    }

    @Test
    public void weekStartsMondayAndIncludesToday() {
        StatsSnapshot s = repository.load(PeriodType.WEEK, null, null, now, 500);
        assertEquals(2477, s.totalSteps);
        assertEquals(480_000, s.recordedMs);
        assertEquals(6, s.calendarDays);
        assertEquals(2, s.dataDays);
        assertEquals(2, s.goalDays);
        assertEquals(1500, s.bestDaySteps);
        assertEquals(LocalDate.of(2026, 12, 25), s.bestDay);
        assertEquals(2477 / 6.0, s.avgPerDay, 0.0001);
        assertEquals(2477 / 8.0, s.avgPerMinute, 0.0001);
        assertEquals(6, s.chartValues.size());
        assertEquals(1500L, (long) s.chartValues.get(4));
        assertEquals(977L, (long) s.chartValues.get(5));
        assertEquals("Пн", s.chartLabels.get(0));
        assertEquals("Сб", s.chartLabels.get(5));
        assertEquals("21–26 декабря 2026", s.rangeLabel);
    }

    @Test
    public void monthExcludesOtherMonthsAndFutureDays() {
        StatsSnapshot s = repository.load(PeriodType.MONTH, null, null, now, 500);
        assertEquals(4477, s.totalSteps);
        assertEquals(26, s.calendarDays);
        assertEquals(3, s.dataDays);
        assertEquals(3, s.goalDays);
        assertEquals(2000, s.bestDaySteps);
        assertEquals(LocalDate.of(2026, 12, 14), s.bestDay);
        assertEquals(26, s.chartValues.size());
        assertEquals(777, s.maxMinuteSteps);
        long sum = 0;
        for (long v : s.chartValues) {
            sum += v;
        }
        assertEquals(4477, sum);
        assertEquals("Декабрь 2026", s.rangeLabel);
    }

    @Test
    public void yearAndCustomRange() {
        StatsSnapshot year = repository.load(PeriodType.YEAR, null, null, now, 500);
        assertEquals(9477, year.totalSteps);
        assertEquals(360, year.calendarDays);
        assertEquals(4, year.dataDays);
        assertEquals(4, year.goalDays);
        assertEquals(5000, year.bestDaySteps);
        assertEquals(LocalDate.of(2026, 11, 1), year.bestDay);
        assertEquals(12, year.chartValues.size());
        assertEquals(5000L, (long) year.chartValues.get(10));
        assertEquals(4477L, (long) year.chartValues.get(11));
        assertEquals("2026 год", year.rangeLabel);

        StatsSnapshot custom = repository.load(PeriodType.CUSTOM,
                LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26), now, 500);
        assertEquals(2477, custom.totalSteps);
        assertEquals(2, custom.calendarDays);
        assertEquals(2, custom.dataDays);
        assertEquals(1238.5, custom.avgPerDay, 0.0001);
        assertEquals(2, custom.chartValues.size());
        assertEquals(1500L, (long) custom.chartValues.get(0));
        assertEquals(977L, (long) custom.chartValues.get(1));
        assertEquals("25.12", custom.chartLabels.get(0));
        assertEquals("26.12", custom.chartLabels.get(1));
        assertEquals("25–26 декабря 2026", custom.rangeLabel);
    }

    @Test
    public void futureCustomBoundsAreClampedToToday() {
        StatsSnapshot s = repository.load(PeriodType.CUSTOM,
                LocalDate.of(2026, 12, 20), LocalDate.of(2027, 2, 1), now, 500);
        assertEquals(LocalDate.of(2026, 12, 26), s.toDay);
        assertEquals(2477, s.totalSteps);
    }

    @Test
    public void customLongRangeUsesMonthlyBuckets() {
        StatsSnapshot s = repository.load(PeriodType.CUSTOM,
                LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 26), now, 500);
        assertEquals(24, s.chartValues.size());
        assertEquals("01.25", s.chartLabels.get(0));
        assertEquals("12.26", s.chartLabels.get(23));
        assertEquals(0L, (long) s.chartValues.get(0));
        assertEquals(9999L, (long) s.chartValues.get(11));
        assertEquals(5000L, (long) s.chartValues.get(22));
        assertEquals(4477L, (long) s.chartValues.get(23));
    }

    @Test
    public void retentionDeletesOnlyRawDataAndKeepsAggregates() {
        long oldTs = now.minusDays(20).toInstant().toEpochMilli();
        long recentTs = now.minusHours(1).toInstant().toEpochMilli();
        db.insertLocationPoint(oldTs, 55.75, 37.61, 10.0, 150.0, "gps", TZ_OFFSET_MIN);
        db.insertLocationPoint(recentTs, 55.76, 37.62, 20.0, null, "network", TZ_OFFSET_MIN);

        Settings.setRetentionDays(context, 7);
        int[] deleted = RetentionCleaner.cleanupNow(context, now.toInstant().toEpochMilli());
        assertEquals(3, deleted[0]);
        assertEquals(1, deleted[1]);

        List<StepRecord> raw = db.getStepRecordsBetween(0L, Long.MAX_VALUE);
        assertEquals(7, raw.size());
        List<LocationPoint> points = db.getLocationPointsBetween(0L, Long.MAX_VALUE);
        assertEquals(1, points.size());
        assertEquals(recentTs, points.get(0).timestampMs);

        StorageInfo info = db.getStorageInfo(context);
        assertEquals(7, info.stepRecordCount);
        assertEquals(1, info.locationPointCount);
        assertEquals(5, info.dailyRowCount);
        assertTrue(info.dbBytes > 0);

        // Сырые записи за старые даты удалены, но годовая и месячная статистика не изменилась.
        StatsSnapshot year = repository.load(PeriodType.YEAR, null, null, now, 500);
        assertEquals(9477, year.totalSteps);
        assertEquals(4, year.dataDays);
        assertEquals(5000, year.bestDaySteps);
        StatsSnapshot month = repository.load(PeriodType.MONTH, null, null, now, 500);
        assertEquals(4477, month.totalSteps);
        assertEquals(3, month.dataDays);
        assertNotNull(year.bestDay);
    }

    @Test
    public void foreverRetentionDeletesNothing() {
        Settings.setRetentionDays(context, 0);
        int[] deleted = RetentionCleaner.cleanupNow(context, now.toInstant().toEpochMilli());
        assertEquals(0, deleted[0]);
        assertEquals(0, deleted[1]);
        assertEquals(10, db.getStepRecordsBetween(0L, Long.MAX_VALUE).size());
    }
}
