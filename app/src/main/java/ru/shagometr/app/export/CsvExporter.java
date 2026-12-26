package ru.shagometr.app.export;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import ru.shagometr.app.data.StepRecord;

/**
 * Экспорт поминутных записей шагов в CSV (UTF-8, запятая, перевод строки \n).
 */
public final class CsvExporter {
    public static final String HEADER =
            "timestamp_utc,timestamp_local,timezone_offset_minutes,timestamp_epoch_ms,steps,interval_ms";

    private CsvExporter() {
    }

    public static void writeStepsCsv(Writer writer, List<StepRecord> records) throws IOException {
        writer.write(HEADER);
        writer.write("\n");
        for (StepRecord r : records) {
            Instant instant = Instant.ofEpochMilli(r.timestampMs);
            ZoneOffset offset = ZoneOffset.ofTotalSeconds(r.tzOffsetMin * 60);
            writer.write(DateTimeFormatter.ISO_INSTANT.format(instant));
            writer.write(",");
            writer.write(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atOffset(offset)));
            writer.write(",");
            writer.write(Integer.toString(r.tzOffsetMin));
            writer.write(",");
            writer.write(Long.toString(r.timestampMs));
            writer.write(",");
            writer.write(Long.toString(r.steps));
            writer.write(",");
            writer.write(Long.toString(r.elapsedMs));
            writer.write("\n");
        }
        writer.flush();
    }
}
