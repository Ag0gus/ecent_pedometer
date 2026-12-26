package ru.shagometr.app.data;

/**
 * Сведения о размере базы и количестве записей для экрана настроек.
 */
public final class StorageInfo {
    public final long dbBytes;
    public final long stepRecordCount;
    public final long locationPointCount;
    public final long dailyRowCount;
    public final long oldestRawMs;

    public StorageInfo(long dbBytes, long stepRecordCount, long locationPointCount,
                       long dailyRowCount, long oldestRawMs) {
        this.dbBytes = dbBytes;
        this.stepRecordCount = stepRecordCount;
        this.locationPointCount = locationPointCount;
        this.dailyRowCount = dailyRowCount;
        this.oldestRawMs = oldestRawMs;
    }
}
