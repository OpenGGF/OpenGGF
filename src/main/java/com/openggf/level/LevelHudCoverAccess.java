package com.openggf.level;

import com.openggf.level.objects.HudProfileAccess;

/**
 * Engine-only: a hosted run's scene covering the level with its menu hides the stock HUD.
 * Presentation only, unlike HUD suppression, which also stops the act timer. A level load
 * builds a fresh HUD manager, so the run host re-applies the cover every frame.
 */
public final class LevelHudCoverAccess {
    private LevelHudCoverAccess() { }

    /** Draw the visible join at level resolution, after the actors and before the HUD. */
    @FunctionalInterface
    public interface JoinPainter {
        void draw(com.openggf.graphics.GraphicsManager graphics, int width, int height,
                  com.openggf.graphics.ArenaMaskState drawnMask);
    }

    public static void setJoinPainter(LevelManager level, JoinPainter painter) {
        var renderer = level.spritePresentationRenderer();
        if (renderer != null) renderer.runwayJoinPainter = painter;
    }

    public static void setRunLives(LevelManager level, int lives) {
        HudProfileAccess.setHostLives(level.hudRenderManager, lives);
    }

    public static void setCovered(LevelManager level, boolean covered) {
        HudProfileAccess.setCoveredByHost(level.hudRenderManager, covered);
    }

    public static boolean covered(LevelManager level) {
        return HudProfileAccess.coveredByHost(level.hudRenderManager);
    }

    /** Applies an already run-policy-filtered presentation override; null restores zone rows. */
    public static void setRunProfile(LevelManager level, com.openggf.level.objects.HudProfile profile) {
        HudProfileAccess.setHostProfile(level.hudRenderManager, profile);
    }

    /**
     * A hosted run's own clock in the HUD's TIME ({@code frames}, or -1 for the act timer), with
     * hundredths when asked. Presentation only: the act timer, its time-over and its warning flash
     * are unchanged. Re-applied every frame, like the cover, because a level load builds a new HUD.
     */
    public static void setRunTime(LevelManager level, long frames, boolean hundredths) {
        HudProfileAccess.setHostTime(level.hudRenderManager, frames, hundredths);
    }

    /** Heroes mode: the HUD manager the last level load built (a new one per load), or null. */
    public static Object hudIdentity(LevelManager level) {
        return level.hudRenderManager;
    }

    /** The static HUD art (with the lives icon) currently drawn, or null without a HUD. */
    public static com.openggf.level.objects.HudStaticArt staticArt(LevelManager level) {
        return level.hudRenderManager == null ? null
                : com.openggf.level.objects.HudPaletteBridgeAccess.staticHudArt(level.hudRenderManager);
    }

    /**
     * Heroes mode: shows another character's life icon (presentation only), its face drawn on
     * {@code iconLine}'s palette line; false when there is no HUD or the art does not fit.
     */
    public static boolean showLifeIcon(LevelManager level, com.openggf.level.objects.HudStaticArt art,
                                       java.util.function.IntUnaryOperator iconLine) {
        return level.hudRenderManager != null
                && com.openggf.level.objects.HudPaletteBridgeAccess.replaceStaticHudArt(
                        level.hudRenderManager, art, iconLine);
    }
}
