package com.openggf.level;

import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.level.objects.CreationProgress;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static com.openggf.game.modzone.ModLevelSettings.Rule.*;

/** Per-load settings. All clocks and encounter counts live in the existing rewind owners. */
public final class AuthoredRules {
    private AuthoredRules() { }
    public static void install(AbstractLevel level, ModLevelSettings settings) {
        level.authoredSettings = settings;
    }
    public static ModLevelSettings settings(Level level) {
        return level instanceof AbstractLevel base ? base.authoredSettings : ModLevelSettings.DEFAULT;
    }
    /** The zone of the game a level looks and works as: its own, or the one an authored level was made from. */
    public static int homeZone(Level level) {
        var source = settings(level).source();
        return source != null ? source.zone() : level.getZoneIndex();
    }
    /** The zone of the game that objects look and work as in, see {@link #homeZone(Level)}. */
    public static int homeZone(com.openggf.level.objects.ObjectServices services) {
        var source = settings(services.currentLevel()).source();
        return source != null ? source.zone() : services.currentZone();
    }
    /** The act that belongs to {@link #homeZone(com.openggf.level.objects.ObjectServices)}. */
    public static int homeAct(com.openggf.level.objects.ObjectServices services) {
        var source = settings(services.currentLevel()).source();
        return source != null ? source.act() : services.currentAct();
    }
    /** The act that belongs to {@link #homeZone(Level)} in the level that {@code manager} has loaded. */
    public static int homeAct(LevelManager manager) {
        var source = settings(manager.getCurrentLevel()).source();
        return source != null ? source.act() : manager.getCurrentAct();
    }
    /**
     * Whether the loaded level has the art {@code key}. Always true in the game's own levels, where a thing
     * without its art is a fault that has to show.
     */
    public static boolean hasArt(com.openggf.level.objects.ObjectServices services, String key) {
        return settings(services.currentLevel()).source() == null || services.renderManager() == null
                || services.renderManager().getRendererKeys().contains(key);
    }
    /** The colours that this frame's colour cycles have to leave as they are; null for nearly every level. */
    static int[] holdColors(Level level) {
        var source = level == null ? null : settings(level).source();
        if (source == null || !source.movingTiles() || source.steadyColors().isEmpty()) return null;
        int[] held = new int[source.steadyColors().size()];
        for (int i = 0; i < held.length; i++) {
            int cell = source.steadyColors().get(i);
            held[i] = rgb(level.getPalette(cell >> 4).getColor(cell & 15));
        }
        return held;
    }
    /** Puts back what the colour cycles wrote over the colours of {@link #holdColors}. */
    static void releaseColors(Level level, int[] held, com.openggf.graphics.GraphicsManager graphics) {
        if (held == null) return;
        int changed = 0;
        for (int i = 0; i < held.length; i++) {
            int cell = settings(level).source().steadyColors().get(i);
            var color = level.getPalette(cell >> 4).getColor(cell & 15);
            if (rgb(color) == held[i]) continue;
            color.r = (byte) (held[i] >> 16);
            color.g = (byte) (held[i] >> 8);
            color.b = (byte) held[i];
            changed |= 1 << (cell >> 4);
        }
        for (int line = 0; line < 4; line++) if ((changed >> line & 1) != 0 && graphics.isGlInitialized())
            com.openggf.graphics.PaletteUploadPresentation.cacheLevelPalette(graphics, level.getPalette(line), line);
    }
    private static int rgb(Palette.Color color) { return (color.r & 255) << 16 | (color.g & 255) << 8 | color.b & 255; }
    public static boolean disabled(AbstractPlayableSprite sprite, ModLevelSettings.Rule rule) {
        var manager = sprite.currentLevelManagerIfAvailable();
        return manager!=null && settings(manager.getCurrentLevel()).value(rule)==1;
    }
    public static boolean lowGravity(AbstractPlayableSprite sprite) {
        var manager = sprite.currentLevelManagerIfAvailable();
        return manager!=null && settings(manager.getCurrentLevel()).value(LOW_GRAVITY)==1;
    }
    static void start(Level level, LevelState state) {
        var rules=settings(level);
        if (rules.rules().isEmpty()) return;
        if (state instanceof LevelGamestate nativeState) nativeState.getTimer().setLimitSeconds(rules.value(TIME));
    }
    /** Check before relinquishing control. A tally may subsequently spend the rings.
     * Include a final pickup or enemy in the same atomic interaction as its finish action. */
    public static boolean tryGoal(com.openggf.level.objects.ObjectServices services) {
        return tryGoal(services,0,0);
    }

    /** The goal with these gains counted, without telling the player what is missing. */
    public static boolean goalMet(com.openggf.level.objects.ObjectServices services, int rings, int enemies) {
        if (services==null) return true;
        var rules=settings(services.currentLevel());
        if (rules.value(FINISH_RINGS)==0 && rules.value(FINISH_ENEMIES)==0) return true;
        return services.levelGamestate().getRings()+rings>=rules.value(FINISH_RINGS)
                && CreationProgress.get(services.objectManager()).defeated()+enemies>=rules.value(FINISH_ENEMIES);
    }

    public static boolean tryGoal(com.openggf.level.objects.ObjectServices services, int rings, int enemies) {
        if (goalMet(services,rings,enemies)) return true;
        var objects=services.objectManager();
        var progress=CreationProgress.get(objects);
        int now=objects.getFrameCounter();
        if (progress.warningUntil()<=now) progress.warn(now).install(objects);
        return false;
    }

    /** Whether a custom boss holds the screen, so that its music has to play on. */
    public static boolean bossFight(LevelManager manager) {
        return manager!=null && manager.objectManager!=null && manager.level instanceof AbstractLevel base
                && !base.creations().isEmpty() && CreationProgress.get(manager.objectManager).arena()!=null;
    }

    static void tick(LevelManager manager, AbstractPlayableSprite player) {
        if (manager.objectManager==null) return;
        com.openggf.level.objects.creation.CreationArena.release(manager.objectManager.getObjectServices());
        if (player==null || player.getDead()) return;
        var progress=CreationProgress.get(manager.objectManager);
        if (progress.finish()) {
            progress.requestFinish(false).install(manager.objectManager);
            manager.objectManager.getObjectServices().advanceToNextLevel();
            return;
        }
        int wind=settings(manager.level).value(WIND);
        if (wind!=0 && player.getAir() && !player.isObjectControlled() && !player.isHurt()
                && wind*player.getXSpeed()<0x500)
            player.setXSpeed((short)(player.getXSpeed()+wind*4));
    }
}
