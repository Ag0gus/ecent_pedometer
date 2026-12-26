package ru.shagometr.app.data;

import java.time.LocalDate;

/**
 * Дневной агрегат. Хранится бессрочно, даже когда сырые записи уже удалены.
 */
public final class DailyStat {
    public final String localDay;
    public final long totalSteps;
    public final long recordedMs;
    public final long bestMinuteSteps;

    public DailyStat(String localDay, long totalSteps, long recordedMs, long bestMinuteSteps) {
        this.localDay = localDay;
        this.totalSteps = totalSteps;
        this.recordedMs = recordedMs;
        this.bestMinuteSteps = bestMinuteSteps;
    }

    public LocalDate date() {
        return LocalDate.parse(localDay);
    }
}
