package ru.shagometr.app.stats;

import android.content.Context;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ru.shagometr.app.data.AppDatabase;
import ru.shagometr.app.data.DailyStat;
import ru.shagometr.app.data.StepRecord;
import ru.shagometr.app.util.Formatters;

/**
 * Считает статистику за выбранный период по локальной базе.
 * Для «Часа» и «3 часов» используются сырые поминутные записи, для остальных периодов — дневные агрегаты.
 */
public final class StatsRepository {
    private static final DateTimeFormatter HOUR_LABEL = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final int MAX_DAILY_BARS = 45;
    private static final long MINUTE_MS = 60_000L;
    private static final int HOUR_BUCKETS = 60;
    private static final int THREE_HOURS_BUCKETS = 180;

    private final AppDatabase db;

    public StatsRepository(Context context) {
        this.db = AppDatabase.get(context);
    }

    public StatsSnapshot load(PeriodType type, LocalDate customFrom, LocalDate customTo,
                              ZonedDateTime now, int goalSteps) {
        ZoneId zone = now.getZone();
        LocalDate today = now.toLocalDate();
        LocalDate from;
        LocalDate to;
        long windowStart = 0L;
        long windowEnd = 0L;
        int bucketCount = 0;

        switch (type) {
            case HOUR:
                from = today;
                to = today;
                windowEnd = now.toInstant().toEpochMilli();
                windowStart = windowEnd - HOUR_BUCKETS * MINUTE_MS;
                bucketCount = HOUR_BUCKETS;
                break;
            case THREE_HOURS:
                from = today;
                to = today;
                windowEnd = now.toInstant().toEpochMilli();
                windowStart = windowEnd - THREE_HOURS_BUCKETS * MINUTE_MS;
                bucketCount = THREE_HOURS_BUCKETS;
                break;
            case WEEK:
                from = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                to = today;
                break;
            case MONTH:
                from = today.withDayOfMonth(1);
                to = today;
                break;
            case YEAR:
                from = today.withDayOfYear(1);
                to = today;
                break;
            case DAY:
                from = today;
                to = today;
                break;
            case CUSTOM:
            default:
                to = customTo == null ? today : customTo;
                from = customFrom == null ? today.minusDays(6) : customFrom;
                if (to.isAfter(today)) {
                    to = today;
                }
                if (from.isAfter(to)) {
                    from = to;
                }
                break;
        }

        String rangeLabel = Formatters.periodTitle(type, from, to, today, windowStart, windowEnd, zone);

        if (type == PeriodType.HOUR || type == PeriodType.THREE_HOURS) {
            return loadRolling(type, rangeLabel, from, to, windowStart, windowEnd, zone, bucketCount);
        }
        return loadDaily(type, rangeLabel, from, to, goalSteps);
    }

    private StatsSnapshot loadRolling(PeriodType type, String rangeLabel, LocalDate from, LocalDate to,
                                      long windowStart, long windowEnd, ZoneId zone, int bucketCount) {
        List<StepRecord> records = db.getStepRecordsBetween(windowStart, windowEnd);
        long total = 0L;
        long recorded = 0L;
        long maxMinute = 0L;
        long[] buckets = new long[bucketCount];
        for (StepRecord r : records) {
            total += r.steps;
            recorded += r.elapsedMs;
            if (r.elapsedMs > 0) {
                long normalized = Math.round(r.steps * 60_000.0 / r.elapsedMs);
                if (normalized > maxMinute) {
                    maxMinute = normalized;
                }
            }
            int index = (int) Math.floor((r.timestampMs - windowStart) / (double) MINUTE_MS);
            if (index < 0) {
                index = 0;
            } else if (index >= bucketCount) {
                index = bucketCount - 1;
            }
            buckets[index] += r.steps;
        }

        List<String> labels = new ArrayList<>(bucketCount);
        List<Long> values = new ArrayList<>(bucketCount);
        for (int i = 0; i < bucketCount; i++) {
            labels.add(Instant.ofEpochMilli(windowStart + i * MINUTE_MS).atZone(zone).format(HOUR_LABEL));
            values.add(buckets[i]);
        }
        double avgMinute = recorded > 0 ? total / (recorded / 60_000.0) : 0.0;
        return new StatsSnapshot(type, rangeLabel, from, to, total, recorded, avgMinute, 0.0,
                maxMinute, 0L, null, 0, 0, 1, labels, values);
    }

    private StatsSnapshot loadDaily(PeriodType type, String rangeLabel, LocalDate from, LocalDate to,
                                    int goalSteps) {
        List<DailyStat> rows = db.getDailyStats(from.toString(), to.toString());
        Map<LocalDate, DailyStat> byDate = new HashMap<>();
        long total = 0L;
        long recorded = 0L;
        long bestMinute = 0L;
        long bestDaySteps = 0L;
        LocalDate bestDay = null;
        int dataDays = 0;
        int goalDays = 0;
        for (DailyStat row : rows) {
            LocalDate date = row.date();
            byDate.put(date, row);
            total += row.totalSteps;
            recorded += row.recordedMs;
            bestMinute = Math.max(bestMinute, row.bestMinuteSteps);
            if (row.recordedMs > 0) {
                dataDays++;
            }
            if (goalSteps > 0 && row.totalSteps >= goalSteps) {
                goalDays++;
            }
            if (bestDay == null || row.totalSteps > bestDaySteps) {
                bestDay = date;
                bestDaySteps = row.totalSteps;
            }
        }
        int calendarDays = (int) ChronoUnit.DAYS.between(from, to) + 1;
        double avgMinute = recorded > 0 ? total / (recorded / 60_000.0) : 0.0;
        double avgDay = total / (double) calendarDays;

        Chart chart = buildChart(type, from, to, byDate);
        return new StatsSnapshot(type, rangeLabel, from, to, total, recorded, avgMinute, avgDay,
                bestMinute, bestDaySteps, bestDay, dataDays, goalDays, calendarDays,
                chart.labels, chart.values);
    }

    private Chart buildChart(PeriodType type, LocalDate from, LocalDate to, Map<LocalDate, DailyStat> byDate) {
        List<String> labels = new ArrayList<>();
        List<Long> values = new ArrayList<>();
        long span = ChronoUnit.DAYS.between(from, to) + 1;

        if (type == PeriodType.DAY) {
            long[] hours = new long[24];
            for (StepRecord r : db.getStepRecordsByDay(from.toString())) {
                long localMs = r.timestampMs + r.tzOffsetMin * 60_000L;
                int hour = (int) (Math.floorMod(localMs, 86_400_000L) / 3_600_000L);
                hours[hour] += r.steps;
            }
            for (int h = 0; h < 24; h++) {
                labels.add(String.format(Locale.ROOT, "%02d", h));
                values.add(hours[h]);
            }
            return new Chart(labels, values);
        }

        if (type == PeriodType.YEAR) {
            int year = from.getYear();
            for (int m = 1; m <= to.getMonthValue(); m++) {
                long sum = 0L;
                for (DailyStat row : byDate.values()) {
                    LocalDate d = row.date();
                    if (d.getYear() == year && d.getMonthValue() == m) {
                        sum += row.totalSteps;
                    }
                }
                labels.add(Formatters.monthShort(m));
                values.add(sum);
            }
            return new Chart(labels, values);
        }

        if (type == PeriodType.WEEK || type == PeriodType.MONTH
                || (type == PeriodType.CUSTOM && span <= MAX_DAILY_BARS)) {
            LocalDate cursor = from;
            while (!cursor.isAfter(to)) {
                if (type == PeriodType.WEEK) {
                    labels.add(Formatters.weekdayShort(cursor));
                } else if (type == PeriodType.MONTH) {
                    labels.add(String.valueOf(cursor.getDayOfMonth()));
                } else {
                    labels.add(String.format(Locale.ROOT, "%02d.%02d",
                            cursor.getDayOfMonth(), cursor.getMonthValue()));
                }
                DailyStat row = byDate.get(cursor);
                values.add(row == null ? 0L : row.totalSteps);
                cursor = cursor.plusDays(1);
            }
            return new Chart(labels, values);
        }

        if (span <= 3 * 366) {
            LocalDate cursor = from.withDayOfMonth(1);
            while (!cursor.isAfter(to)) {
                LocalDate monthEnd = cursor.withDayOfMonth(cursor.lengthOfMonth());
                if (monthEnd.isAfter(to)) {
                    monthEnd = to;
                }
                long sum = 0L;
                for (DailyStat row : byDate.values()) {
                    LocalDate d = row.date();
                    if (!d.isBefore(cursor) && !d.isAfter(monthEnd)) {
                        sum += row.totalSteps;
                    }
                }
                labels.add(String.format(Locale.ROOT, "%02d.%02d", cursor.getMonthValue(), cursor.getYear() % 100));
                values.add(sum);
                cursor = cursor.plusMonths(1);
            }
            return new Chart(labels, values);
        }

        for (int year = from.getYear(); year <= to.getYear(); year++) {
            long sum = 0L;
            for (DailyStat row : byDate.values()) {
                if (row.date().getYear() == year) {
                    sum += row.totalSteps;
                }
            }
            labels.add(String.valueOf(year));
            values.add(sum);
        }
        return new Chart(labels, values);
    }

    private static final class Chart {
        final List<String> labels;
        final List<Long> values;

        Chart(List<String> labels, List<Long> values) {
            this.labels = labels;
            this.values = values;
        }
    }
}
