package ru.shagometr.app.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ChartViewportTest {
    @Test
    public void defaultShowsWholeSeries() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(180);
        assertFalse(v.isZoomed());
        assertEquals(1f, v.getZoom(), 0.0001f);
        assertEquals(180, v.getVisibleCount());
        assertEquals(0, v.getStartIndex());
        assertEquals(-1, v.getSelectedIndex());
    }

    @Test
    public void pinchZoomsAroundFocalPoint() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(180);
        int before = v.indexAtFraction(0.5f);
        assertEquals(90, before);
        v.zoomBy(2f, 0.5f);
        assertEquals(2f, v.getZoom(), 0.0001f);
        assertTrue(v.isZoomed());
        assertEquals(90, v.getVisibleCount());
        assertEquals(45, v.getStartIndex());
        assertEquals(before, v.indexAtFraction(0.5f));
        assertEquals(45, v.indexAtFraction(0f));
        assertEquals(134, v.indexAtFraction(0.999f));
    }

    @Test
    public void zoomIsClampedAndResetReturnsToWholeSeries() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(24);
        v.zoomBy(1000f, 0.5f);
        assertEquals(12f, v.getZoom(), 0.0001f);
        assertEquals(2, v.getVisibleCount());
        v.panByBuckets(1000f);
        assertEquals(22, v.getStartIndex());
        v.panByBuckets(-1000f);
        assertEquals(0, v.getStartIndex());
        v.zoomBy(0.0001f, 0.5f);
        assertEquals(1f, v.getZoom(), 0.0001f);
        assertEquals(24, v.getVisibleCount());
        assertEquals(0, v.getStartIndex());
    }

    @Test
    public void panIsIgnoredWhenNotZoomedAndLimitedWhenZoomed() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(180);
        v.panByBuckets(50f);
        assertEquals(0, v.getStartIndex());
        v.zoomBy(10f, 0.5f);
        assertEquals(18, v.getVisibleCount());
        int start = v.getStartIndex();
        v.panByBuckets(10000f);
        assertEquals(162, v.getStartIndex());
        v.panByBuckets(-10000f);
        assertEquals(0, v.getStartIndex());
        v.panByBuckets(3.4f);
        assertEquals(Math.round(3.4f), v.getStartIndex());
        assertTrue(start > 0);
    }

    @Test
    public void selectionMapsToBucketAndClearsWhenPannedOutOfView() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(10);
        v.selectAtFraction(0f);
        assertEquals(0, v.getSelectedIndex());
        v.selectAtFraction(0.999f);
        assertEquals(9, v.getSelectedIndex());
        v.zoomBy(5f, 0.5f);
        assertEquals(2, v.getVisibleCount());
        assertEquals(-1, v.getSelectedIndex());
        v.selectAtFraction(0.5f);
        assertEquals(5, v.getSelectedIndex());
        v.panByBuckets(100f);
        assertEquals(-1, v.getSelectedIndex());
        v.selectAtFraction(0f);
        int selected = v.getSelectedIndex();
        v.panByBuckets(-1f);
        assertEquals(selected, v.getSelectedIndex());
        v.panByBuckets(-1f);
        assertEquals(-1, v.getSelectedIndex());
        assertTrue(selected >= 0);
    }

    @Test
    public void shortestSeriesCannotZoomBelowTwoPoints() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(2);
        assertEquals(1f, v.getMaxZoom(), 0.0001f);
        v.zoomBy(10f, 0.5f);
        assertEquals(1f, v.getZoom(), 0.0001f);
        assertEquals(2, v.getVisibleCount());

        v.setTotalCount(3);
        assertEquals(1.5f, v.getMaxZoom(), 0.0001f);
        v.zoomBy(10f, 0.5f);
        assertEquals(1.5f, v.getZoom(), 0.0001f);
        assertEquals(2, v.getVisibleCount());
    }

    @Test
    public void invalidInputDoesNotBreakViewport() {
        ChartViewport v = new ChartViewport();
        v.setTotalCount(60);
        v.zoomBy(Float.NaN, 0.5f);
        v.zoomBy(0f, 0.5f);
        v.zoomBy(2f, Float.NaN);
        assertEquals(2f, v.getZoom(), 0.0001f);
        v.panByBuckets(Float.NaN);
        int start = v.getStartIndex();
        assertTrue(start >= 0 && start <= 30);
        v.reset();
        assertFalse(v.isZoomed());
        assertEquals(-1, v.getSelectedIndex());
    }
}
