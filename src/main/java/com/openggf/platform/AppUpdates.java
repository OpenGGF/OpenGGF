package com.openggf.platform;

/** A process-owned update survives switching games and rebuilding the start screen. */
public interface AppUpdates {
    enum Mode { ASK, AUTOMATIC, MANUAL }
    enum Step { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, OFFLINE, INVALID, BLOCKED, FAILED }

    record Status(Mode mode, Step step, String current, String version, boolean newLine, long size, int percent) { }

    Status status();
    void setMode(Mode mode);
    void check();
    void download();
    void cancel();

    /** At most one announcement for this run. The menu is still available afterwards. */
    boolean takeNotice();
}
