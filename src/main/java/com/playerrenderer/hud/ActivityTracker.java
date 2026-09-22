package com.playerrenderer.hud;

/**
 * "Visible during activity": shows the doll the moment an activity starts and keeps it for half a second after
 * the activity ends, so a short stop does not make it flicker. Same timing as the 1.21 version.
 */
public final class ActivityTracker {
    public static final long LINGER_MILLIS = 500;

    private long lastInactiveTime = 0;
    private boolean previousState = false;

    /**
     * @param active whether the player is doing something that shows the doll this frame
     * @param nowMillis the current time; must be positive, 0 is the "not set" marker
     * @return whether the doll should show
     */
    public boolean update(boolean active, long nowMillis) {
        if (active) {
            previousState = true;
            lastInactiveTime = 0;
        } else {
            if (previousState && lastInactiveTime == 0) {
                lastInactiveTime = nowMillis;
            }
            if (lastInactiveTime > 0 && nowMillis - lastInactiveTime >= LINGER_MILLIS) {
                previousState = false;
                lastInactiveTime = 0;
            }
        }
        return previousState;
    }

    public void reset() {
        lastInactiveTime = 0;
        previousState = false;
    }
}
