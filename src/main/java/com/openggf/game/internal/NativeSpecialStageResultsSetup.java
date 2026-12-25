package com.openggf.game.internal;

import com.openggf.game.ResultsScreen;

/** A special-stage program that prepares its own results before the first results VSync. */
public interface NativeSpecialStageResultsSetup {
    int whiteoutPassesPerChannel();
    boolean prepareResultsSetup();
    boolean hasPendingResultsSetup();
    ResultsScreen resumeResultsSetup();
}
