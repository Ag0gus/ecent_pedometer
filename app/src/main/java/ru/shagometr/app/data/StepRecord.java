package ru.shagometr.app.data;

/**
 * Одна поминутная запись шагов.
 */
public final class StepRecord {
    public final long timestampMs;
    public final long steps;
    public final long elapsedMs;
    public final int tzOffsetMin;
    public final String localDay;

    public StepRecord(long timestampMs, long steps, long elapsedMs, int tzOffsetMin, String localDay) {
        this.timestampMs = timestampMs;
        this.steps = steps;
        this.elapsedMs = elapsedMs;
        this.tzOffsetMin = tzOffsetMin;
        this.localDay = localDay;
    }
}
