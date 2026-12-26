package ru.shagometr.app.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Локальная SQLite-база: поминутные записи шагов, дневные агрегаты и точки GPS.
 * Все данные остаются на устройстве.
 */
public final class AppDatabase extends SQLiteOpenHelper {
    public static final String DB_NAME = "shagometr.db";
    private static final int DB_VERSION = 1;

    public static final String TABLE_STEPS = "step_records";
    public static final String TABLE_DAILY = "daily_stats";
    public static final String TABLE_LOCATIONS = "location_points";

    private static volatile AppDatabase instance;

    private AppDatabase(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = new AppDatabase(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_STEPS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "timestamp_ms INTEGER NOT NULL, "
                + "steps INTEGER NOT NULL, "
                + "elapsed_ms INTEGER NOT NULL, "
                + "tz_offset_min INTEGER NOT NULL, "
                + "local_day TEXT NOT NULL)");
        db.execSQL("CREATE INDEX idx_steps_ts ON " + TABLE_STEPS + "(timestamp_ms)");
        db.execSQL("CREATE INDEX idx_steps_day ON " + TABLE_STEPS + "(local_day)");
        db.execSQL("CREATE TABLE " + TABLE_DAILY + " ("
                + "local_day TEXT PRIMARY KEY, "
                + "total_steps INTEGER NOT NULL DEFAULT 0, "
                + "recorded_ms INTEGER NOT NULL DEFAULT 0, "
                + "best_minute_steps INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE " + TABLE_LOCATIONS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "timestamp_ms INTEGER NOT NULL, "
                + "lat REAL NOT NULL, "
                + "lon REAL NOT NULL, "
                + "accuracy_m REAL, "
                + "altitude_m REAL, "
                + "provider TEXT, "
                + "tz_offset_min INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX idx_locations_ts ON " + TABLE_LOCATIONS + "(timestamp_ms)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Первая версия схемы. Для будущих версий здесь будут миграции.
    }

    /**
     * Атомарно пишет поминутную запись и обновляет дневной агрегат.
     */
    public synchronized void insertStepRecord(long timestampMs, long steps, long elapsedMs,
                                              int tzOffsetMin, String localDay) {
        final long safeSteps = Math.max(0L, steps);
        final long safeElapsed = Math.max(0L, elapsedMs);
        final long bestMinuteCandidate;
        if (safeElapsed >= 45_000L && safeElapsed <= 90_000L && safeSteps > 0) {
            bestMinuteCandidate = Math.round(safeSteps * 60_000.0 / (double) safeElapsed);
        } else {
            bestMinuteCandidate = 0L;
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("timestamp_ms", timestampMs);
            cv.put("steps", safeSteps);
            cv.put("elapsed_ms", safeElapsed);
            cv.put("tz_offset_min", tzOffsetMin);
            cv.put("local_day", localDay);
            db.insertOrThrow(TABLE_STEPS, null, cv);

            int updated;
            SQLiteStatement st = db.compileStatement(
                    "UPDATE " + TABLE_DAILY + " SET total_steps = total_steps + ?, "
                            + "recorded_ms = recorded_ms + ?, "
                            + "best_minute_steps = MAX(best_minute_steps, ?) "
                            + "WHERE local_day = ?");
            try {
                st.bindLong(1, safeSteps);
                st.bindLong(2, safeElapsed);
                st.bindLong(3, bestMinuteCandidate);
                st.bindString(4, localDay);
                updated = st.executeUpdateDelete();
            } finally {
                st.close();
            }
            if (updated == 0) {
                ContentValues day = new ContentValues();
                day.put("local_day", localDay);
                day.put("total_steps", safeSteps);
                day.put("recorded_ms", safeElapsed);
                day.put("best_minute_steps", bestMinuteCandidate);
                db.insertOrThrow(TABLE_DAILY, null, day);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public synchronized void insertLocationPoint(long timestampMs, double lat, double lon,
                                                 Double accuracyM, Double altitudeM,
                                                 String provider, int tzOffsetMin) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("timestamp_ms", timestampMs);
        cv.put("lat", lat);
        cv.put("lon", lon);
        if (accuracyM != null && accuracyM >= 0) {
            cv.put("accuracy_m", accuracyM);
        } else {
            cv.putNull("accuracy_m");
        }
        if (altitudeM != null) {
            cv.put("altitude_m", altitudeM);
        } else {
            cv.putNull("altitude_m");
        }
        cv.put("provider", provider);
        cv.put("tz_offset_min", tzOffsetMin);
        db.insertOrThrow(TABLE_LOCATIONS, null, cv);
    }

    public synchronized List<DailyStat> getDailyStats(String fromDayInclusive, String toDayInclusive) {
        List<DailyStat> result = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(TABLE_DAILY,
                new String[]{"local_day", "total_steps", "recorded_ms", "best_minute_steps"},
                "local_day >= ? AND local_day <= ?", new String[]{fromDayInclusive, toDayInclusive},
                null, null, "local_day ASC")) {
            while (c.moveToNext()) {
                result.add(new DailyStat(c.getString(0), c.getLong(1), c.getLong(2), c.getLong(3)));
            }
        }
        return result;
    }

    public synchronized long getDailyTotalSteps(String localDay) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT total_steps FROM " + TABLE_DAILY + " WHERE local_day = ?",
                new String[]{localDay})) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return 0L;
    }

    public synchronized List<StepRecord> getStepRecordsBetween(long fromMs, long toMs) {
        List<StepRecord> result = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(TABLE_STEPS,
                new String[]{"timestamp_ms", "steps", "elapsed_ms", "tz_offset_min", "local_day"},
                "timestamp_ms >= ? AND timestamp_ms <= ?", new String[]{String.valueOf(fromMs), String.valueOf(toMs)},
                null, null, "timestamp_ms ASC")) {
            while (c.moveToNext()) {
                result.add(new StepRecord(c.getLong(0), c.getLong(1), c.getLong(2), c.getInt(3), c.getString(4)));
            }
        }
        return result;
    }

    public synchronized List<StepRecord> getStepRecordsByDay(String localDay) {
        List<StepRecord> result = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(TABLE_STEPS,
                new String[]{"timestamp_ms", "steps", "elapsed_ms", "tz_offset_min", "local_day"},
                "local_day = ?", new String[]{localDay}, null, null, "timestamp_ms ASC")) {
            while (c.moveToNext()) {
                result.add(new StepRecord(c.getLong(0), c.getLong(1), c.getLong(2), c.getInt(3), c.getString(4)));
            }
        }
        return result;
    }

    public synchronized List<LocationPoint> getLocationPointsBetween(long fromMs, long toMs) {
        List<LocationPoint> result = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(TABLE_LOCATIONS,
                new String[]{"timestamp_ms", "lat", "lon", "accuracy_m", "altitude_m", "provider", "tz_offset_min"},
                "timestamp_ms >= ? AND timestamp_ms <= ?", new String[]{String.valueOf(fromMs), String.valueOf(toMs)},
                null, null, "timestamp_ms ASC")) {
            while (c.moveToNext()) {
                Double accuracy = c.isNull(3) ? null : c.getDouble(3);
                Double altitude = c.isNull(4) ? null : c.getDouble(4);
                result.add(new LocationPoint(c.getLong(0), c.getDouble(1), c.getDouble(2),
                        accuracy, altitude, c.getString(5), c.getInt(6)));
            }
        }
        return result;
    }

    /**
     * Удаляет только сырые поминутные записи и GPS-точки старше cutoff.
     * Дневные агрегаты (daily_stats) не трогает.
     *
     * @return массив {удалено записей шагов, удалено точек локации}
     */
    public synchronized int[] deleteOldRawData(long cutoffMs) {
        int deletedSteps;
        int deletedLocations;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            deletedSteps = db.delete(TABLE_STEPS, "timestamp_ms < ?", new String[]{String.valueOf(cutoffMs)});
            deletedLocations = db.delete(TABLE_LOCATIONS, "timestamp_ms < ?", new String[]{String.valueOf(cutoffMs)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (deletedSteps > 0 || deletedLocations > 0) {
            try {
                // Возвращаем освободившиеся страницы файловой системе, чтобы размер БД уменьшился.
                db.execSQL("VACUUM");
            } catch (SQLiteException ignored) {
                // Не критично: данные уже удалены, размер обновится при следующей очистке.
            }
        }
        return new int[]{deletedSteps, deletedLocations};
    }

    public synchronized StorageInfo getStorageInfo(Context context) {
        SQLiteDatabase db = getReadableDatabase();
        long stepCount = DatabaseUtils.queryNumEntries(db, TABLE_STEPS);
        long locationCount = DatabaseUtils.queryNumEntries(db, TABLE_LOCATIONS);
        long dailyCount = DatabaseUtils.queryNumEntries(db, TABLE_DAILY);
        long oldest = 0L;
        long minSteps = queryMin(db, TABLE_STEPS);
        long minLocations = queryMin(db, TABLE_LOCATIONS);
        if (minSteps > 0 && minLocations > 0) {
            oldest = Math.min(minSteps, minLocations);
        } else if (minSteps > 0) {
            oldest = minSteps;
        } else if (minLocations > 0) {
            oldest = minLocations;
        }

        File dbFile = context.getApplicationContext().getDatabasePath(DB_NAME);
        long bytes = dbFile.length();
        bytes += new File(dbFile.getPath() + "-wal").length();
        bytes += new File(dbFile.getPath() + "-shm").length();
        bytes += new File(dbFile.getPath() + "-journal").length();
        // На некоторых устройствах и в тестовой среде размер файла может ещё не обновиться
        // после VACUUM/чекпоинта. Логический размер страниц SQLite даёт достоверный минимум.
        long pageCount = queryPragmaLong(db, "PRAGMA page_count");
        long pageSize = queryPragmaLong(db, "PRAGMA page_size");
        if (pageCount > 0 && pageSize > 0) {
            bytes = Math.max(bytes, pageCount * pageSize);
        }
        return new StorageInfo(bytes, stepCount, locationCount, dailyCount, oldest);
    }

    private static long queryPragmaLong(SQLiteDatabase db, String pragma) {
        try (Cursor c = db.rawQuery(pragma, null)) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (RuntimeException ignored) {
        }
        return 0L;
    }

    private static long queryMin(SQLiteDatabase db, String table) {
        try (Cursor c = db.rawQuery("SELECT MIN(timestamp_ms) FROM " + table, null)) {
            if (c.moveToFirst() && !c.isNull(0)) {
                return c.getLong(0);
            }
        }
        return 0L;
    }
}
