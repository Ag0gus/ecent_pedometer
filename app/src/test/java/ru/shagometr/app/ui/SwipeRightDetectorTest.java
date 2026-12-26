package ru.shagometr.app.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwipeRightDetectorTest {
    private SwipeRightDetector detector() {
        return new SwipeRightDetector(8f, 72f);
    }

    @Test
    public void horizontalSwipeRightTriggers() {
        SwipeRightDetector d = detector();
        d.onDown(100f, 200f);
        d.onMove(220f, 202f);
        assertTrue(d.onUp(320f, 205f));
    }

    @Test
    public void leftSwipeAndShortRightSwipeDoNotTrigger() {
        SwipeRightDetector left = detector();
        left.onDown(300f, 200f);
        left.onMove(200f, 202f);
        assertFalse(left.onUp(100f, 205f));

        SwipeRightDetector shortSwipe = detector();
        shortSwipe.onDown(100f, 200f);
        shortSwipe.onMove(130f, 201f);
        assertFalse(shortSwipe.onUp(160f, 202f));
    }

    @Test
    public void verticalScrollAndMostlyVerticalDiagonalDoNotTrigger() {
        SwipeRightDetector vertical = detector();
        vertical.onDown(200f, 100f);
        vertical.onMove(202f, 250f);
        assertFalse(vertical.onUp(205f, 400f));

        SwipeRightDetector diagonal = detector();
        diagonal.onDown(200f, 200f);
        diagonal.onMove(260f, 260f);
        assertFalse(diagonal.onUp(300f, 300f));
    }

    @Test
    public void cancelAndPointerDownDoNotLeaveGestureActive() {
        SwipeRightDetector d = detector();
        d.onDown(100f, 200f);
        d.cancel();
        assertFalse(d.onUp(300f, 200f));

        d.onDown(100f, 200f);
        d.onMove(180f, 200f);
        d.cancel();
        assertFalse(d.onUp(300f, 200f));
    }

    @Test
    public void nextGestureIsTrackedFromScratch() {
        SwipeRightDetector d = detector();
        d.onDown(100f, 200f);
        d.onMove(200f, 200f);
        assertTrue(d.onUp(300f, 201f));
        d.onDown(300f, 200f);
        d.onMove(200f, 200f);
        assertFalse(d.onUp(100f, 200f));
        d.onDown(100f, 200f);
        d.onMove(250f, 200f);
        assertTrue(d.onUp(300f, 201f));
    }
}
