package com.openggf.game.soniccd.fmv;

import com.openggf.game.soniccd.program.CdProgramScreenRenderer;

/** Disc-backed video playback owned by a single menu or ending visit. */
public interface CdVideoProgram {
    void frame(int pad);
    boolean done();
    CdProgramScreenState screen();

    /** What a window wider than the native picture shows beside it now, or null for the plain backdrop. */
    default CdProgramScreenRenderer.SideCells sideCells() { return null; }
}
