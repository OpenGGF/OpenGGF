package com.openggf.level.objects;

import java.util.Objects;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import com.openggf.game.mutators.HudPresentationRuntime;
import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;

/** Engine-internal bridge for destination-scoped HUD profile installation. */
public final class HudProfileAccess {
    private static final String READOUT_PREFIX = "native-hud-readout:";
    private HudProfileAccess() {
    }

    public static void install(HudRenderManager hud, HudProfile profile) {
        Objects.requireNonNull(hud, "hud").installProfile(profile);
    }

    /** Internal ROM topology installation; the creator-facing HudStaticArt shape stays unchanged. */
    public static void installSatLayout(HudRenderManager hud, com.openggf.game.internal.HudSatLayout layout) {
        Objects.requireNonNull(hud, "hud").setSatLayout(layout);
    }

    public static void setHostLives(HudRenderManager hud, int lives) {
        if (hud != null) hud.hostLives = lives;
    }

    public static boolean hasHostLives(HudRenderManager hud) {
        return hud != null && hud.hostLives >= 0;
    }

    /** A run's presentation override. Null reveals the current destination's profile. */
    public static void setHostProfile(HudRenderManager hud, HudProfile profile) {
        if (hud != null) hud.installHostProfile(profile);
    }

    /** Native HUD origin for the overlay's logical viewport, without changing HUD state. */
    public static int nativeOriginX(GraphicsManager graphics, int width) {
        var pipeline = graphics.getUiRenderPipeline();
        var hud = pipeline == null ? null : pipeline.getHudRenderManager();
        return hud == null ? Math.max(0, (width - 320) / 2) : hud.nativeOriginX(width);
    }

    /** Native 320-frame origin measured from the picture's left edge. */
    public static int nativeOriginX(int width, boolean screenLeftAnchor) {
        return screenLeftAnchor ? 0 : (Math.max(320, width) - 320) / 2;
    }

    /** Camera-relative origin, including NATIVE draw mode's picture margin. */
    public static int cameraRelativeOriginX(int width, boolean screenLeftAnchor,
                                            com.openggf.camera.Camera camera) {
        return nativeOriginX(width, screenLeftAnchor)
                - com.openggf.camera.CameraPresentationAccess.inset(camera);
    }

    public static void setScreenLeftAnchorEnabled(HudRenderManager hud, boolean enabled) {
        Objects.requireNonNull(hud, "hud").setScreenLeftAnchorEnabled(enabled);
    }

    public static void installWarningPolicy(HudRenderManager hud,
            com.openggf.game.internal.HudWarningPolicyProvider policy, java.util.function.IntSupplier clock) {
        Objects.requireNonNull(hud, "hud").setWarningPolicy(
                Objects.requireNonNull(policy, "policy"), Objects.requireNonNull(clock, "clock"));
    }

    public static void drawVBlankCounters(HudRenderManager hud, com.openggf.game.LevelState state,
            com.openggf.game.PlayableEntity player, boolean advanceTimer) {
        drawVBlankCounters(hud, state, player, advanceTimer, false);
    }

    public static void drawVBlankCounters(HudRenderManager hud, com.openggf.game.LevelState state,
            com.openggf.game.PlayableEntity player, boolean advanceTimer, boolean heldByStop) {
        Objects.requireNonNull(hud, "hud").drawForCounterPublication(state, player, advanceTimer, heldByStop);
    }

    /**
     * The profile a run draws: {@code profile} itself, or with its lives rows hidden when the
     * run's policy draws no lives counter (fast death restarts take no lives).
     */
    public static HudProfile forRunPolicy(HudProfile profile, com.openggf.game.session.GameplayRunPolicy policy) {
        if (policy.livesCounter()) {
            return profile;
        }
        List<HudRow> rows = new ArrayList<>(profile.rows().size());
        for (HudRow row : profile.rows()) {
            boolean lives = row.label() == HudLabel.LIVES || row.metric() == HudMetric.LIVES;
            rows.add(lives ? new HudRow(false, row.label(), row.metric(), row.labelX(), row.labelY(),
                    row.valueRightX(), row.valueY(), row.maxDigits(), row.warning()) : row);
        }
        return new HudProfile(rows);
    }

    public static HudProfile current(HudRenderManager hud) {
        return Objects.requireNonNull(hud, "hud").currentProfile();
    }

    static void withReadout(GraphicsManager graphics, int id, Runnable draw) {
        var runtime=runtime(graphics);
        if(runtime==null||!runtime.tags()) { draw.run();return; }
        SpritePresentation.withSubject(graphics,
                new SpritePresentation.Subject(READOUT_PREFIX + id, SpritePresentation.Part.WORLD, false), draw);
    }

    /** Layout is sampled by the world runtime only on an active presentation. */
    public static List<HudPresentationRuntime.Readout> presentationReadouts(GraphicsManager graphics) {
        var pipeline = graphics.getUiRenderPipeline();
        var hud = pipeline == null ? null : pipeline.getHudRenderManager();
        return hud == null ? List.of() : hud.presentationReadouts();
    }

    public static void bindWorld(HudRenderManager hud,WorldSession world) { hud.presentationWorld=world; }

    /**
     * Caches the two ring hunger dial sets (see {@link HudHungerDial}) at {@code base}: the
     * ordinary set in the RINGS label ink, the warning set in the warning palette line's red,
     * each ringed by a light band (the digit fill, or the warning line's lightest entry) inside
     * its line's darkest entry. Without ink the dial stays undrawn; without a palette the warning set reuses
     * the ordinary inks on the warning line.
     */
    public static void installHungerDial(HudRenderManager hud, com.openggf.graphics.GraphicsManager graphics,
                                         com.openggf.level.Pattern[] digits, HudStaticArt labels,
                                         com.openggf.level.Palette textLine, com.openggf.level.Palette warningLine,
                                         int base) {
        if (hud == null || graphics == null) return;
        com.openggf.level.Pattern[] labelTiles = null;
        if (labels != null && labels.ringsFrame() != null && labels.patterns() != null) {
            var tiles = new java.util.ArrayList<com.openggf.level.Pattern>();
            for (var piece : labels.ringsFrame().pieces())
                for (int t = 0; t < piece.widthTiles() * piece.heightTiles(); t++)
                    if (piece.tileIndex() + t >= 0 && piece.tileIndex() + t < labels.patterns().length)
                        tiles.add(labels.patterns()[piece.tileIndex() + t]);
            labelTiles = tiles.toArray(com.openggf.level.Pattern[]::new);
        }
        int[] ordinary = HudHungerDial.ordinaryInks(labelTiles, digits);
        if (ordinary == null) { hud.setHungerDialPatternIndex(-1); return; }
        int ordinaryEdge = HudHungerDial.darkest(textLine, ordinary[0], ordinary[1]);
        int ordinaryLight = HudHungerDial.digitFill(digits, ordinary[0],
                HudHungerDial.lightest(textLine, ordinary[0], ordinaryEdge));
        int[] warning = HudHungerDial.warningInks(warningLine);
        var first = HudHungerDial.build(ordinary[0], ordinaryLight, ordinaryEdge);
        var second = warning == null ? HudHungerDial.build(ordinary[0], ordinaryLight, ordinaryEdge)
                : HudHungerDial.build(warning[0], HudHungerDial.lightest(warningLine, warning[0], warning[1]), warning[1]);
        for (int i = 0; i < first.length; i++) graphics.cachePatternTexture(first[i], base + i);
        for (int i = 0; i < second.length; i++) graphics.cachePatternTexture(second[i], base + HudHungerDial.SET_SIZE + i);
        hud.setHungerDialPatternIndex(base);
    }

    /** See {@link com.openggf.level.LevelHudCoverAccess}. */
    public static void setCoveredByHost(HudRenderManager hud, boolean covered) {
        if (hud != null) hud.coveredByHost = covered;
    }

    public static boolean coveredByHost(HudRenderManager hud) { return hud != null && hud.coveredByHost; }

    /** Display settings read when a level's HUD is built: the widescreen anchor and hundredths in TIME. */
    public static void applyDisplaySettings(HudRenderManager hud,
                                            com.openggf.configuration.SonicConfigurationService config) {
        if (hud == null || config == null) return;
        hud.setScreenLeftAnchorEnabled("LEFT_EDGE".equals(
                config.getString(com.openggf.configuration.SonicConfiguration.DISPLAY_HUD_ANCHOR)));
        hud.timeHundredths = config.getBoolean(com.openggf.configuration.SonicConfiguration.DISPLAY_HUD_TIME_HUNDREDTHS);
    }

    /** Measure the colon and cache its lower dot without overlapping the ink and shadow. */
    public static void installTimeSeparators(HudRenderManager hud, GraphicsManager graphics,
                                             com.openggf.level.Pattern[] digits, int pointIndex) {
        hud.separatorInkLeft = hud.separatorInkRight = -1;
        hud.timePointPatternIndex = -1;
        if (digits.length <= 21 || digits[20] == null || digits[21] == null) return;
        // Art_Hud (sonic.asm:4339-4340) and Art_Hud (s2.asm:88564-88566)
        // match ArtUnc_HUDDigits (sonic3k.asm:18241-18243). The lower dot
        // spans the tile boundary, with ink on rows 7–8 and shadow on row 9.
        var point = new com.openggf.level.Pattern();
        for (int x = 0; x < 8; x++) {
            point.setPixel(x, 0, digits[20].getPixel(x, 7));
            point.setPixel(x, 1, digits[21].getPixel(x, 0));
            point.setPixel(x, 2, digits[21].getPixel(x, 1));
            if ((point.getPixel(x, 0) | point.getPixel(x, 1) | point.getPixel(x, 2)) != 0) {
                if (hud.separatorInkLeft < 0) hud.separatorInkLeft = x;
                hud.separatorInkRight = x;
            }
        }
        if (hud.separatorInkLeft < 0) return;
        graphics.cachePatternTexture(point, pointIndex);
        hud.timePointPatternIndex = pointIndex;
    }

    /** See {@link com.openggf.level.LevelHudCoverAccess#setRunTime}. */
    public static void setHostTime(HudRenderManager hud, long frames, boolean hundredths) {
        if (hud == null) return;
        hud.hostTimeFrames = frames;
        hud.hostTimeHundredths = hundredths;
    }

    public static long hostTimeFrames(HudRenderManager hud) { return hud == null ? -1 : hud.hostTimeFrames; }

    public static boolean timeHundredths(HudRenderManager hud) {
        return hud != null && (hud.timeHundredths || hud.hostTimeHundredths);
    }
    static HudPresentationRuntime runtime(GraphicsManager graphics) {
        var pipeline=graphics.getUiRenderPipeline();
        var hud=pipeline==null?null:pipeline.getHudRenderManager();
        return hud!=null&&hud.presentationWorld!=null?WorldSessionPolicyAccess.getService(hud.presentationWorld,HudPresentationRuntime.class):null;
    }

    /** Called once at replay entry, after native SAT/counter publication and before drawing. */
    public static SpritePresentation.Frame projectPresentation(GraphicsManager graphics, SpritePresentation.Frame frame) {
        return projectPresentation(runtime(graphics), frame, 0);
    }

    /** Explicit world bridge for owned offscreen consumers that do not install a global session. */
    public static SpritePresentation.Frame projectPresentation(WorldSession world, GraphicsManager graphics,
                                                                SpritePresentation.Frame frame) {
        return projectPresentation(world, frame, 0);
    }

    /** Converts the picture-space plaque back to the camera-relative published table. */
    public static SpritePresentation.Frame projectPresentation(WorldSession world, SpritePresentation.Frame frame,
                                                                int rasterOffsetX) {
        return projectPresentation(WorldSessionPolicyAccess.getService(world, HudPresentationRuntime.class),
                frame, rasterOffsetX);
    }

    public static SpritePresentation.Frame projectPresentation(GraphicsManager graphics, SpritePresentation.Frame frame,
                                                                int rasterOffsetX) {
        return projectPresentation(runtime(graphics), frame, rasterOffsetX);
    }

    private static SpritePresentation.Frame projectPresentation(HudPresentationRuntime runtime,
                                                                SpritePresentation.Frame frame, int rasterOffsetX) {
        if (runtime == null || !runtime.active()) return frame;
        var counterLeft = new HashMap<Integer, Float>();
        var labelLeft = new HashMap<Integer, Float>();
        for (var tile : frame.tiles()) {
            int id = readoutId(tile);
            if (id >= 0 && tile.layer() == SpritePresentation.Layer.HUD_COUNTERS)
                counterLeft.merge(id, tile.x(), Math::min);
            else if (id >= 0 && tile.layer() == SpritePresentation.Layer.HUD)
                labelLeft.merge(id, tile.x(), Math::min);
        }
        var tiles = new com.openggf.graphics.SpriteMotionInternalAccess.Replacements(frame);
        int[] retainedBefore = new int[frame.tileCount() + 1];
        boolean changed = false;
        for (int index = 0; index < frame.tileCount(); index++) {
            retainedBefore[index] = tiles.size();
            var tile = frame.tile(index); int id = readoutId(tile);
            var pair = id < 0 ? null : runtime.pair(id);
            if (pair == null) { tiles.replacement(index, tile); continue; }
            changed = true;
            if (runtime.hidden()) continue;
            var row = pair.readout(); float scale = (float)pair.scale();
            boolean counter = tile.layer() == SpritePresentation.Layer.HUD_COUNTERS;
            float localX = counter ? row.labelWidth() + (row.labelWidth() == 0 ? 0 : 4)
                    + tile.x() - counterLeft.get(id) : tile.x() - labelLeft.get(id);
            float localY = tile.y() - row.top();
            tiles.replacement(index, new SpritePresentation.Tile(tile.layer(), tile.patternId(), tile.palette(), tile.hFlip(), tile.vFlip(),
                    tile.priority(), (float)pair.x() + rasterOffsetX + localX * scale, (float)pair.y() + localY * scale,
                    tile.width() * scale, tile.height() * scale, tile.priorityShader(), tile.occlusionMask(),
                    tile.ghost(), tile.ghostAlpha(), tile.rowStart(), tile.rowEnd(),
                    new SpritePresentation.Subject("projected-" + tile.subject().id(), tile.subject().part(),
                            tile.subject().suppressed(), tile.subject().headScalePercent(), tile.subject().head()),
                    tile.ghostColour(), tile.pixelOperation()));
        }
        if (!changed) return frame;
        retainedBefore[frame.tileCount()] = tiles.size();
        var primitives = new ArrayList<SpritePresentation.Primitive>();
        for (var primitive : frame.primitives()) primitives.add(new SpritePresentation.Primitive(
                retainedBefore[primitive.beforeTile()], primitive.layer(), primitive.primitive(), primitive.subject()));
        return tiles.frame(primitives, frame.patternVersions());
    }

    private static int readoutId(SpritePresentation.Tile tile) {
        if (!tile.layer().isHud() || !tile.subject().id().startsWith(READOUT_PREFIX)) return -1;
        try { return Integer.parseInt(tile.subject().id().substring(READOUT_PREFIX.length())); }
        catch (NumberFormatException ignored) { return -1; }
    }
}
