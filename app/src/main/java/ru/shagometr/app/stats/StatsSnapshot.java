package ru.shagometr.app.stats;

import java.time.LocalDate;
import java.util.List;

/**
 * Готовый срез статистики для отображения на экране.
 */
public final class StatsSnapshot {
    public final PeriodType type;
    public final String rangeLabel;
    public final LocalDate fromDay;
    public final LocalDate toDay;
    public final long totalSteps;
    public final long recordedMs;
    public final double avgPerMinute;
    public final double avgPerDay;
    public final long maxMinuteSteps;
    public final long bestDaySteps;
    public final LocalDate bestDay;
    public final int dataDays;
    public final int goalDays;
    public final int calendarDays;
    public final List<String> chartLabels;
    public final List<Long> chartValues;

    public StatsSnapshot(PeriodType type, String rangeLabel, LocalDate fromDay, LocalDate toDay,
                         long totalSteps, long recordedMs, double avgPerMinute, double avgPerDay,
                         long maxMinuteSteps, long bestDaySteps, LocalDate bestDay,
                         int dataDays, int goalDays, int calendarDays,
                         List<String> chartLabels, List<Long> chartValues) {
        this.type = type;
        this.rangeLabel = rangeLabel;
        this.fromDay = fromDay;
        this.toDay = toDay;
        this.totalSteps = totalSteps;
        this.recordedMs = recordedMs;
        this.avgPerMinute = avgPerMinute;
        this.avgPerDay = avgPerDay;
        this.maxMinuteSteps = maxMinuteSteps;
        this.bestDaySteps = bestDaySteps;
        this.bestDay = bestDay;
        this.dataDays = dataDays;
        this.goalDays = goalDays;
        this.calendarDays = calendarDays;
        this.chartLabels = chartLabels;
        this.chartValues = chartValues;
    }
}
