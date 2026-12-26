package ru.shagometr.app.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.StringWriter;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import javax.xml.parsers.DocumentBuilderFactory;

import ru.shagometr.app.data.LocationPoint;

public class GpxExporterTest {
    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")));
    }

    @Test
    public void writesValidGpxGroupedByLocalDay() throws Exception {
        long t1 = Instant.parse("2026-12-26T09:00:03Z").toEpochMilli();
        long t2 = Instant.parse("2026-12-26T09:05:03Z").toEpochMilli();
        // 23:30 UTC 26-го при +03:00 — это уже 27 декабря по локальному времени.
        long t3 = Instant.parse("2026-12-26T21:30:00Z").toEpochMilli();
        LocationPoint p1 = new LocationPoint(t1, 55.7558261, 37.6172999, 12.34, 156.7, "gps", 180);
        LocationPoint p2 = new LocationPoint(t2, 55.7560000, 37.6180000, null, null, "network", 180);
        LocationPoint p3 = new LocationPoint(t3, 55.7600000, 37.6200000, 800.0, null, "network", 180);

        StringWriter out = new StringWriter();
        GpxExporter.writeGpx(out, Arrays.asList(p1, p2, p3), t1);
        String xml = out.toString();
        Document doc = parse(xml);
        Element root = doc.getDocumentElement();
        assertEquals("gpx", root.getLocalName());
        assertEquals("1.1", root.getAttribute("version"));
        assertEquals("Шагометр", root.getAttribute("creator"));
        assertEquals("http://www.topografix.com/GPX/1/1", root.getNamespaceURI());

        NodeList tracks = doc.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trk");
        assertEquals(2, tracks.getLength());
        assertEquals("Шагометр 26.12.2026", ((Element) tracks.item(0)).getElementsByTagNameNS(
                "http://www.topografix.com/GPX/1/1", "name").item(0).getTextContent());
        assertEquals("Шагометр 27.12.2026", ((Element) tracks.item(1)).getElementsByTagNameNS(
                "http://www.topografix.com/GPX/1/1", "name").item(0).getTextContent());

        NodeList pts = doc.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trkpt");
        assertEquals(3, pts.getLength());
        Element first = (Element) pts.item(0);
        assertEquals("55.7558261", first.getAttribute("lat"));
        assertEquals("37.6172999", first.getAttribute("lon"));
        assertEquals("156.7", first.getElementsByTagNameNS(
                "http://www.topografix.com/GPX/1/1", "ele").item(0).getTextContent());
        assertEquals("2026-12-26T09:00:03Z", first.getElementsByTagNameNS(
                "http://www.topografix.com/GPX/1/1", "time").item(0).getTextContent());

        Element second = (Element) pts.item(1);
        assertEquals(0, second.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "ele").getLength());

        NodeList accuracy = doc.getElementsByTagNameNS("https://shagometr.app/gpx/1", "accuracy");
        assertEquals(2, accuracy.getLength());
        assertEquals("12.3", accuracy.item(0).getTextContent());
        assertEquals("800.0", accuracy.item(1).getTextContent());
        assertTrue(xml.contains("<trkseg>"));
        assertFalse(xml.contains("null"));
    }

    @Test
    public void emptyListStillProducesValidGpx() throws Exception {
        StringWriter out = new StringWriter();
        GpxExporter.writeGpx(out, Collections.<LocationPoint>emptyList(), 1_767_000_000_000L);
        Document doc = parse(out.toString());
        assertEquals("gpx", doc.getDocumentElement().getLocalName());
        assertEquals(0, doc.getElementsByTagNameNS("http://www.topografix.com/GPX/1/1", "trk").getLength());
    }
}
