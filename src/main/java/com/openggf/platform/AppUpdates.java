package com.openggf.platform;

/** A process-owned update survives switching games and rebuilding the start screen. */
public interface AppUpdates {
    enum Mode { ASK, AUTOMATIC, MANUAL }
    enum Step { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, OFFLINE, INVALID, BLOCKED, FAILED }

    record Highlights(String text, int bugsFixed, int performanceFixes, int newFeatures) {
        public static final Highlights NONE = new Highlights("", 0, 0, 0);
        public boolean hasCounts() { return bugsFixed > 0 || performanceFixes > 0 || newFeatures > 0; }
    }

    record Status(Mode mode, Step step, String current, String version, boolean newLine, long size,
                  int percent, Highlights highlights) { }

    Status status();
    void setMode(Mode mode);
    void check();
    void download();
    void cancel();

    /** At most one announcement for this run. The menu is still available afterwards. */
    boolean takeNotice();
}
