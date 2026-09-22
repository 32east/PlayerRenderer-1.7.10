package com.playerrenderer.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActivityTrackerTest {
    @Test
    void hiddenUntilSomethingHappens() {
        ActivityTracker tracker = new ActivityTracker();
        assertFalse(tracker.update(false, 1_000));
        assertFalse(tracker.update(false, 5_000));
    }

    @Test
    void showsAtOnceAndLingersHalfASecond() {
        ActivityTracker tracker = new ActivityTracker();
        assertTrue(tracker.update(true, 1_000));
        assertTrue(tracker.update(false, 1_100), "stopped 0 ms ago");
        assertTrue(tracker.update(false, 1_599), "stopped 499 ms ago");
        assertFalse(tracker.update(false, 1_600), "stopped 500 ms ago");
        assertFalse(tracker.update(false, 3_000));
    }

    @Test
    void resumingActivityRestartsTheLinger() {
        ActivityTracker tracker = new ActivityTracker();
        tracker.update(true, 1_000);
        tracker.update(false, 1_100);
        assertTrue(tracker.update(true, 1_400));
        assertTrue(tracker.update(false, 1_500));
        assertTrue(tracker.update(false, 1_900), "the half second counts from the second stop");
        assertFalse(tracker.update(false, 2_000));
    }
}
