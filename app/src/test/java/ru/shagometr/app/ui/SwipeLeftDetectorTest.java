package ru.shagometr.app.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwipeLeftDetectorTest {
    private SwipeLeftDetector detector() {
        return new SwipeLeftDetector(8f, 72f);
    }

    @Test
    public void horizontalSwipeLeftTriggers() {
        SwipeLeftDetector d = detector();
        d.onDown(300f, 200f);
        d.onMove(200f, 202f);
        assertTrue(d.onUp(100f, 205f));
    }

    @Test
    public void rightSwipeAndShortLeftSwipeDoNotTrigger() {
        SwipeLeftDetector right = detector();
        right.onDown(100f, 200f);
        right.onMove(200f, 202f);
        assertFalse(right.onUp(300f, 205f));

        SwipeLeftDetector shortSwipe = detector();
        shortSwipe.onDown(300f, 200f);
        shortSwipe.onMove(280f, 201f);
        assertFalse(shortSwipe.onUp(240f, 202f));
    }

    @Test
    public void verticalScrollAndMostlyVerticalDiagonalDoNotTrigger() {
        SwipeLeftDetector vertical = detector();
        vertical.onDown(200f, 100f);
        vertical.onMove(198f, 250f);
        assertFalse(vertical.onUp(195f, 400f));

        SwipeLeftDetector diagonal = detector();
        diagonal.onDown(300f, 200f);
        diagonal.onMove(240f, 260f);
        assertFalse(diagonal.onUp(200f, 300f));
    }

    @Test
    public void cancelAndPointerDownDoNotLeaveGestureActive() {
        SwipeLeftDetector d = detector();
        d.onDown(300f, 200f);
        d.cancel();
        assertFalse(d.onUp(100f, 200f));

        d.onDown(300f, 200f);
        d.onMove(200f, 200f);
        d.cancel();
        assertFalse(d.onUp(100f, 200f));
    }

    @Test
    public void nextGestureIsTrackedFromScratch() {
        SwipeLeftDetector d = detector();
        d.onDown(300f, 200f);
        d.onMove(200f, 200f);
        assertTrue(d.onUp(100f, 201f));
        d.onDown(100f, 200f);
        d.onMove(200f, 200f);
        assertFalse(d.onUp(300f, 200f));
        d.onDown(300f, 200f);
        d.onMove(150f, 200f);
        assertTrue(d.onUp(100f, 201f));
    }
}
