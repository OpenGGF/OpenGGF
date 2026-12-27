package com.openggf.game;

/**
 * Tracks the time spent in the current level.
 * Handles frame counting, time string formatting, and Time Over logic.
 */
public class LevelTimer {
    private static final int MAX_MINUTES = 10;
    private int limitSeconds = MAX_MINUTES*60;

    public void setLimitSeconds(int seconds) { limitSeconds = seconds==0 ? MAX_MINUTES*60 : seconds; }
    /** A level may switch the time limit off, and its clock then runs on past 9:59. */
    public boolean isUnlimited() { return limitSeconds<0; }
    private static final int FLASH_SECONDS = 60;

    // 60 frames per second
    private long totalFrames;
    private boolean paused;

    public LevelTimer() {
        reset();
    }

    public void reset() {
        totalFrames = 0;
        paused = false;
    }

    /**
     * Pauses the timer. Time will not increment until a new level is loaded.
     * This is called when Sonic passes the end-of-stage signpost.
     */
    public void pause() {
        paused = true;
    }

    /**
     * Resumes the timer after a pause.
     * Called when returning from a bonus stage (ROM: Update_HUD_timer = 1).
     */
    public void resume() {
        paused = false;
    }

    public boolean isPaused() {
        return paused;
    }

    /**
     * Gets the raw total frame count.
     * @return total frames elapsed since reset
     */
    public long getTotalFrames() {
        return totalFrames;
    }

    /**
     * Sets the raw total frame count.
     * Used for state restoration (e.g. bonus stage exit).
     * @param totalFrames new frame count
     */
    public void setTotalFrames(long totalFrames) {
        this.totalFrames = totalFrames;
    }

    public void update() {
        if (paused) {
            return;
        }
        // Technically we can keep counting beyond 10 mins if needed,
        // but the display logic clamps it.
        totalFrames++;
    }

    public int getMinutes() {
        return (int) (totalFrames / 3600); // 60 fps * 60 seconds
    }

    public int getSeconds() {
        return (int) ((totalFrames / 60) % 60);
    }

    public int getCentiseconds() {
        // Sonic 2 uses actual frames for the "centiseconds" part in debug/time attack
        // usually,
        // but standard HUD doesn't show centiseconds.
        // If we needed it: (totalFrames % 60) * 100 / 60
        return (int) ((totalFrames % 60) * 100 / 60);
    }

    public boolean isTimeOver() {
        return limitSeconds>0 && totalFrames>=60L*limitSeconds;
    }

    /**
     * returns formatted time string "M:SS".
     * If time is over 9:59, it stays at 9:59 for display purposes until reset
     * (though actual logic triggers death at 10:00).
     */
    public String getDisplayTime() {
        return displayTime(totalFrames, false);
    }

    /**
     * {@code frames} (60 per second) as the HUD shows it: "M:SS", or "M:SS.HH" with hundredths
     * as Sonic CD shows them. Over 9:59 it holds at 9:59 (9:59.99), as the HUD does until the
     * act's own time-over at 10:00.
     */
    public static String displayTime(long frames, boolean hundredths) {
        long clamped = Math.max(0, frames);
        int minutes = (int) (clamped / 3600);
        int seconds = (int) ((clamped / 60) % 60);
        int centis = (int) ((clamped % 60) * 100 / 60);
        if (minutes >= MAX_MINUTES) {
            minutes = 9;
            seconds = 59;
            centis = 99;
        }
        // Read every frame by the HUD: build the ASCII digits directly instead of
        // through a Formatter (which allocated a parser, builder and boxed values).
        char[] text = new char[hundredths ? 7 : 4];
        text[0] = (char) ('0' + minutes);
        text[1] = ':';
        text[2] = (char) ('0' + seconds / 10);
        text[3] = (char) ('0' + seconds % 10);
        if (hundredths) {
            text[4] = '.';
            text[5] = (char) ('0' + centis / 10);
            text[6] = (char) ('0' + centis % 10);
        }
        return new String(text);
    }

    /**
     * Determines if the time display should flash red/yellow.
     * Logic: Flash if minutes == 9.
     * Flash rate: Usually toggles every 16 frames or so (approx 4Hz blink).
     * 
     * @return true if the red text should be shown (or alternate color)
     */
    public boolean shouldFlash() {
        if (limitSeconds<0 || getElapsedSeconds()<limitSeconds-Math.min(FLASH_SECONDS,limitSeconds/10)) {
            return false;
        }
        return getFlashCycle();
    }

    public boolean getFlashCycle() {
        // Simple blink: ON for 8 frames, OFF for 8 frames (faster blink)
        return (totalFrames / 8) % 2 == 0;
    }

    /**
     * Gets the total elapsed time in seconds.
     * @return elapsed seconds (truncated, not rounded)
     */
    public int getElapsedSeconds() {
        return (int) (totalFrames / 60);
    }
}
