package ru.shagometr.app.export;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ru.shagometr.app.data.LocationPoint;

/**
 * Экспорт точек геолокации в GPX 1.1 (треки по локальным дням).
 * Файл подходит для импорта в OsmAnd и другие программы.
 */
public final class GpxExporter {
    private static final String GPX_NS = "http://www.topografix.com/GPX/1/1";
    private static final String EXT_NS = "https://shagometr.app/gpx/1";
    private static final DateTimeFormatter TRACK_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT);

    private GpxExporter() {
    }

    public static void writeGpx(Writer writer, List<LocationPoint> points, long generatedAtMs) throws IOException {
        writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        writer.write("<gpx version=\"1.1\" creator=\"Шагометр\" xmlns=\"" + GPX_NS + "\""
                + " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xsi:schemaLocation=\"" + GPX_NS + " " + GPX_NS + "/gpx.xsd\">\n");
        writer.write("  <metadata>\n");
        writer.write("    <name>Шагометр — геолокация</name>\n");
        writer.write("    <desc>Экспорт точек геолокации из приложения Шагометр</desc>\n");
        writer.write("    <time>" + DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(generatedAtMs)) + "</time>\n");
        writer.write("  </metadata>\n");

        // Группируем точки в треки по локальному дню, в котором они были записаны.
        Map<String, List<LocationPoint>> tracks = new LinkedHashMap<>();
        for (LocationPoint p : points) {
            ZoneOffset offset = ZoneOffset.ofTotalSeconds(p.tzOffsetMin * 60);
            String day = Instant.ofEpochMilli(p.timestampMs).atOffset(offset).toLocalDate().format(TRACK_DATE);
            List<LocationPoint> track = tracks.get(day);
            if (track == null) {
                track = new ArrayList<>();
                tracks.put(day, track);
            }
            track.add(p);
        }

        for (Map.Entry<String, List<LocationPoint>> entry : tracks.entrySet()) {
            writer.write("  <trk>\n");
            writer.write("    <name>Шагометр " + entry.getKey() + "</name>\n");
            writer.write("    <trkseg>\n");
            for (LocationPoint p : entry.getValue()) {
                writeTrkpt(writer, p);
            }
            writer.write("    </trkseg>\n");
            writer.write("  </trk>\n");
        }
        writer.write("</gpx>\n");
        writer.flush();
    }

    private static void writeTrkpt(Writer writer, LocationPoint p) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("      <trkpt lat=\"").append(String.format(Locale.ROOT, "%.7f", p.lat))
                .append("\" lon=\"").append(String.format(Locale.ROOT, "%.7f", p.lon)).append("\">\n");
        if (p.altitudeM != null && !p.altitudeM.isNaN() && !p.altitudeM.isInfinite()) {
            sb.append("        <ele>").append(String.format(Locale.ROOT, "%.1f", p.altitudeM)).append("</ele>\n");
        }
        sb.append("        <time>")
                .append(DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(p.timestampMs)))
                .append("</time>\n");
        sb.append("        <extensions>\n");
        if (p.accuracyM != null && !p.accuracyM.isNaN() && !p.accuracyM.isInfinite()) {
            sb.append("          <accuracy xmlns=\"").append(EXT_NS).append("\">")
                    .append(String.format(Locale.ROOT, "%.1f", p.accuracyM)).append("</accuracy>\n");
        }
        sb.append("        </extensions>\n");
        sb.append("      </trkpt>\n");
        writer.write(sb.toString());
    }
}
