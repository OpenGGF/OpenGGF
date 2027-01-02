package com.openggf.game.internal;

import com.openggf.level.Pattern;

import java.util.function.IntUnaryOperator;

/**
 * Game service: the game's HUD is drawn by its own level objects (Sonic CD's {@code ObjHUD}), so
 * the level manager installs no shared overlay HUD. Heroes mode changes its life icon here.
 */
public interface ObjectDrawnHud {
    /** The lives piece the last stage load built (a new one per load), or {@code null} without one. */
    Object lifeIconIdentity();

    /** The stage's own life icon as four tiles, or {@code null} without one. */
    Pattern[] nativeLifeIcon();

    /**
     * Shows {@code face}'s four tiles on {@code line}'s palette line (null keeps the HUD's own line).
     * A null face restores the starting character's icon.
     */
    void showLifeIcon(Pattern[] face, IntUnaryOperator line);
}
