package ru.shagometr.app.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.StringWriter;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import ru.shagometr.app.data.StepRecord;

public class CsvExporterTest {
    @Test
    public void writesHeaderAndRows() throws Exception {
        long ts = Instant.parse("2026-12-26T09:00:03Z").toEpochMilli();
        StepRecord r = new StepRecord(ts, 42L, 60_000L, 180, "2026-12-26");
        StringWriter out = new StringWriter();
        CsvExporter.writeStepsCsv(out, Collections.singletonList(r));
        String[] lines = out.toString().split("\n");
        assertEquals(2, lines.length);
        assertEquals(CsvExporter.HEADER, lines[0]);
        assertEquals("2026-12-26T09:00:03Z,2026-12-26T12:00:03+03:00,180," + ts + ",42,60000", lines[1]);
    }

    @Test
    public void writesHeaderForEmptyList() throws Exception {
        StringWriter out = new StringWriter();
        CsvExporter.writeStepsCsv(out, Collections.<StepRecord>emptyList());
        assertEquals(CsvExporter.HEADER + "\n", out.toString());
    }

    @Test
    public void handlesZeroStepsAndNegativeOffset() throws Exception {
        long ts = Instant.parse("2026-12-26T09:00:00Z").toEpochMilli();
        StepRecord r = new StepRecord(ts, 0L, 59_500L, -300, "2026-12-26");
        StringWriter out = new StringWriter();
        CsvExporter.writeStepsCsv(out, Arrays.asList(r));
        String body = out.toString().split("\n")[1];
        assertTrue(body.contains(",0,59500"));
        assertTrue(body.contains("-05:00"));
    }
}
