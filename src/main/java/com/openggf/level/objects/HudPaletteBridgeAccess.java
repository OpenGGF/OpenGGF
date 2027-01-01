package com.openggf.level.objects;

/** Engine-only access for selecting the HUD palette upload path. */
public final class HudPaletteBridgeAccess {
    private HudPaletteBridgeAccess() {
    }

    public static void setCharacterLifeIcon(HudRenderManager hud, boolean enabled) {
        hud.setCharacterLifeIcon(enabled);
    }

    /** Lets the lives row follow a level that recolours the main character. */
    public static void setLevelLookLine(HudRenderManager hud, java.util.function.IntUnaryOperator line) {
        hud.setLevelLookLine(line);
    }

    public static void setFaceLine(HudRenderManager hud, java.util.function.IntUnaryOperator line) {
        hud.setFaceLine(line);
    }

    public static void installLivesNumbers(HudRenderManager hud,
                                           com.openggf.game.internal.HudLivesNumberProvider provider) {
        if (provider != null) hud.installLivesNumbers(provider);
    }

    /** Heroes mode: shows another character's life icon; see {@link HudRenderManager#replaceStaticHudArt}. */
    public static boolean replaceStaticHudArt(HudRenderManager hud, HudStaticArt art,
                                              java.util.function.IntUnaryOperator iconLine) {
        return hud.replaceStaticHudArt(art, iconLine);
    }

    /** The static art the HUD currently draws. */
    public static HudStaticArt staticHudArt(HudRenderManager hud) {
        return hud.staticHudArt();
    }

    public static void routeLivesPaletteOverrideThroughOwnership(HudRenderManager hud,
                                                                 boolean routed) {
        hud.setRouteLivesPaletteOverrideThroughOwnership(routed);
    }
}
