package com.openggf.level;

import com.openggf.game.internal.SpriteTablePublication;
import com.openggf.game.internal.StagePaletteWait;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.rewind.RewindPresentationProbeAccess;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.SpriteMotionProjection.Offset;
import com.openggf.graphics.SpritePresentation;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.managers.SpriteManager;

/** Internal lifecycle/rewind bridge; the level renderer owns both CPU and published tables. */
public final class LevelSpritePresentation {
    private LevelSpritePresentation() { }

    /** The act continues beyond the sign even after the sign object unloads. */
    public interface SignpostContinuation {
        boolean continuesPastSign();
        int corridorMaxX();
    }

    /** A running finish closes the camera behind the player, without enclosing an arena. */
    public interface WalkOffSignpost extends com.openggf.level.objects.ObjectInstance {
        default boolean endsInWalkOff() { return true; }
        default int groundY() { return getY(); }
    }

    /** Screen-space tally admitted with the objects but shown above the widescreen cover. */
    public interface ActResults { }

    /** Immutable displayed SAT, read by captured presentation consumers independently of GPU drawing. */
    public static SpritePresentation.Frame published(LevelManager level) {
        var renderer = level == null ? null : level.spritePresentationRenderer();
        return renderer == null ? SpritePresentation.Frame.empty() : renderer.spriteTables.published();
    }

    /** Immutable background registers/buffers selected by the active level draw. */
    public record BackgroundScroll(int[] horizontal, float y, short[] columns, int period) {
        public BackgroundScroll {
            horizontal = horizontal.clone();
            columns = columns == null ? null : columns.clone();
        }
        @Override public int[] horizontal() { return horizontal.clone(); }
        @Override public short[] columns() { return columns == null ? null : columns.clone(); }
    }

    /** Internal effect bridge: overlays must replay the generation used by both tile passes. */
    public static BackgroundScroll backgroundScrollForDraw(LevelManager level) {
        var renderer = level == null ? null : level.spritePresentationRenderer();
        return renderer == null ? null : renderer.backgroundScrollForDraw();
    }

    /** Native drawing dimensions; cinematic composition tiles this viewport without resizing gameplay. */
    public static int viewportWidth(LevelManager level) { return level.camera.getWidth(); }
    public static int viewportHeight(LevelManager level) { return level.camera.getHeight(); }

    /** Internal directed-render scope. The callback must flush its drawing before returning. */
    public static void withCinematicCamera(LevelManager level, int x, int y, Runnable draw) {
        level.spritePresentationRenderer().withCinematicCamera(x, y, draw);
    }

    /**
     * Internal full-view director scope. Only cinematic passes omit native 320px boundary wings;
     * ordinary draws, camera constraints and captured native mask state retain their owners.
     * Flush the directed drawing before returning. Nested and failed scopes restore prior policy.
     */
    public static void withoutCinematicBoundsMask(LevelManager level, Runnable draw) {
        level.spritePresentationRenderer().withoutCinematicBoundsMask(draw);
    }

    /** One immutable full-raster projection; native-size tiles consume slices inside this scope. */
    public static void withCinematicView(LevelManager level, com.openggf.level.scroll.ScrollView view,
                                         Runnable draw) {
        level.spritePresentationRenderer().withCinematicView(view.cameraX(), view.cameraY(), view.width(), view.height(), draw);
    }

    public static void withCinematicView(LevelManager level, int x, int y, int width, int height,
                                         Runnable draw) {
        withCinematicView(level, new com.openggf.level.scroll.ScrollView(x, y, width, height), draw);
    }

    public static void withCinematicTile(LevelManager level, int left, int top, int width, int height,
                                         Runnable draw) {
        level.spritePresentationRenderer().withCinematicTile(left, top, width, height, draw);
    }

    /** Draw-only adjunct from the active directed background phase; null preserves native drawing. */
    public static com.openggf.level.scroll.ScrollSpritePosition spritePositionForDraw(LevelManager level,
            com.openggf.level.scroll.ScrollSpriteKey key) {
        return level == null ? null : level.spritePresentationRenderer().spritePositionForDraw(key);
    }

    record HeldPicture(SpritePresentation.Frame sprites, LevelScrollPresentation scroll) { }

    static final class Tables implements RewindSnapshottable<Tables.State> {
        /**
         * One checkpoint of the CPU tables. Frames are held packed (see {@link SpriteFrameRewindPack});
         * the accessors return the frames directly, retaining each tile's subject identity. Aliased
         * tables (a lag frame's prepared and published SAT) share one packed frame.
         */
        record State(SpriteFrameRewindPack.Packed preparedTiles, SpriteFrameRewindPack.Packed publishedTiles,
                     SpriteFrameRewindPack.Packed counterTiles, LevelScrollPresentation preparedScroll,
                     LevelScrollPresentation publishedScroll,
                     PaletteUploadPresentation.DisplayedFade displayedFade,
                     SpriteFrameRewindPack.Packed heldTiles, LevelScrollPresentation heldScroll) {
            SpritePresentation.Frame prepared() { return preparedTiles.decode(); }
            SpritePresentation.Frame published() { return publishedTiles.decode(); }
            SpritePresentation.Frame counters() { return counterTiles.decode(); }
            HeldPicture heldPicture() {
                return heldTiles == null ? null : new HeldPicture(heldTiles.decode(), heldScroll);
            }
        }
        HeldPicture heldPicture;
        private SpritePresentation.Frame prepared = SpritePresentation.Frame.empty();
        private SpritePresentation.Frame published = SpritePresentation.Frame.empty();
        private SpritePresentation.Frame counters = SpritePresentation.Frame.empty();
        private LevelScrollPresentation preparedScroll, publishedScroll;
        private final SpriteFrameRewindPack packer = new SpriteFrameRewindPack();
        // Frames are immutable: the last checkpoint's live frames map to their packed form, so an
        // unchanged table (or one published from the last prepared) is not packed again, and
        // unchanged arrays are shared with the previous checkpoint.
        private static final int SLOTS = 4;
        private final SpritePresentation.Frame[] packedFrames = new SpritePresentation.Frame[SLOTS * 2];
        private final SpriteFrameRewindPack.Packed[] packs = new SpriteFrameRewindPack.Packed[SLOTS * 2];
        void prepare(SpritePresentation.Frame frame) { prepare(frame, null); }
        void prepare(SpritePresentation.Frame frame, LevelScrollPresentation scroll) {
            prepared = frame;
            preparedScroll = scroll;
        }
        LevelScrollPresentation publishedScroll() { return publishedScroll; }
        void publish() {
            // S3K VInt / VInt_8_Cont publish VSRAM, H_scroll_buffer and SAT
            // from the completed CPU loop. Single-player VInt_0 retains them.
            published = prepared;
            publishedScroll = preparedScroll;
        }
        /** Draw live until the next publication. The completed loop's scroll stays prepared for it. */
        void withdraw() { publishedScroll = null; }
        void publishCounters(SpritePresentation.Frame frame) { counters = frame; }
        SpritePresentation.Frame counters() { return counters; }
        SpritePresentation.Frame published() { return published; }
        SpritePresentation.Frame prepared() { return prepared; }
        void invalidateScrollForActReload() {
            // SAT coordinates are already screen-relative. Scroll presentation
            // addresses the engine's full level layout, which Load_Level replaces;
            // rebuild those addresses from the rebased destination camera.
            preparedScroll = null;
            publishedScroll = null;
        }
        void reset() {
            prepared = SpritePresentation.Frame.empty();
            published = prepared;
            counters = prepared;
            preparedScroll = null;
            publishedScroll = null;
            heldPicture = null;
            java.util.Arrays.fill(packedFrames, null);
            java.util.Arrays.fill(packs, null);
        }
        @Override public String key() { return "level-sprite-presentation"; }
        @Override public State capture() {
            // The displayed CRAM fade belongs to the same V-int publication as the SAT and scroll.
            var graphics = com.openggf.game.GameServices.hasRuntime() ? com.openggf.game.GameServices.graphics() : null;
            var held = heldPicture;
            var preparedTiles = pack(0, prepared);
            var publishedTiles = pack(1, published);
            var counterTiles = pack(2, counters);
            var heldTiles = held == null ? null : pack(3, held.sprites());
            retainPacked();
            return new State(preparedTiles, publishedTiles, counterTiles, preparedScroll, publishedScroll,
                    PaletteUploadPresentation.captureDisplayedFade(graphics), heldTiles,
                    held == null ? null : held.scroll());
        }
        /** Slots {@code 0..SLOTS-1} are the last checkpoint's frames; this capture fills {@code SLOTS+slot}. */
        private SpriteFrameRewindPack.Packed pack(int slot, SpritePresentation.Frame frame) {
            SpriteFrameRewindPack.Packed packed = null;
            for (int i = 0; i < packedFrames.length && packed == null; i++) {
                if (packedFrames[i] == frame) packed = packs[i];
            }
            if (packed == null) packed = packer.pack(frame, packs);
            packedFrames[SLOTS + slot] = frame;
            packs[SLOTS + slot] = packed;
            return packed;
        }
        private void retainPacked() {
            System.arraycopy(packedFrames, SLOTS, packedFrames, 0, SLOTS);
            System.arraycopy(packs, SLOTS, packs, 0, SLOTS);
            java.util.Arrays.fill(packedFrames, SLOTS, SLOTS * 2, null);
            java.util.Arrays.fill(packs, SLOTS, SLOTS * 2, null);
        }
        private SpritePresentation.Frame unpack(int slot, SpriteFrameRewindPack.Packed packed) {
            var frame = packed.decode();
            packedFrames[SLOTS + slot] = frame;
            packs[SLOTS + slot] = packed;
            return frame;
        }
        @Override public void restore(State state) {
            // A restore redraws without a V-int publication: upload any latched palette
            // lines now; the next ordinary publication resumes latching.
            if (com.openggf.game.GameServices.hasRuntime()) {
                var graphics = com.openggf.game.GameServices.graphics();
                PaletteUploadPresentation.release(graphics);
                // Lines redraw from their restored owners at once, but the fade CRAM displayed
                // with this restored publication is the captured generation, not the restored
                // owners' newer request (which reaches CRAM at the next V-int).
                PaletteUploadPresentation.restoreDisplayedFade(graphics, state.displayedFade());
            }
            java.util.Arrays.fill(packedFrames, SLOTS, SLOTS * 2, null);
            java.util.Arrays.fill(packs, SLOTS, SLOTS * 2, null);
            prepared = unpack(0, state.preparedTiles());
            published = unpack(1, state.publishedTiles());
            counters = unpack(2, state.counterTiles());
            heldPicture = state.heldTiles() == null ? null
                    : new HeldPicture(unpack(3, state.heldTiles()), state.heldScroll());
            preparedScroll = state.preparedScroll();
            publishedScroll = state.publishedScroll();
            retainPacked();
        }
        @Override public void resetForMissingSnapshot() { reset(); }
    }

    static boolean enabled(LevelManager level) {
        return level != null && level.gameModule != null
                && level.gameModule.getLevelInitProfile() instanceof SpriteTablePublication;
    }

    static boolean collectsOnService(LevelManager level) {
        return level != null && level.gameModule != null
                && level.gameModule.getLevelInitProfile() instanceof SpriteTablePublication.OnService;
    }

    // The hosted strip and its private actor move together on the runway clock.
    // The editor also supplies a live camera independently of gameplay service.
    static boolean usesServicePicture(LevelManager level) {
        return collectsOnService(level) && !level.authoringView && !level.runway.onStrip();
    }

    /** Applied to the displayed body and its attachments after native sprite admission. */
    public static Offset runOffOffset(LevelManager level, AbstractPlayableSprite player) {
        var renderer = level == null ? null : level.spritePresentationRenderer();
        return renderer == null ? Offset.ZERO : renderer.runOff.offset(player, level.getFrameCounter());
    }

    public static void prepare(LevelManager level, SpriteManager sprites) {
        if (level != null && level.camera != null) {
            level.spritePresentationRenderer().runOff.prepare(level, sprites);
            LevelScrollPresentation.advanceArenaMask(level, level.spritePresentationRenderer().boundsMask);
        }
        if (enabled(level)) {
            level.spritePresentationRenderer().prepareSpritePresentation(sprites);
            // Render_Sprites also places sprite-object title-card pieces in this table.
            com.openggf.game.internal.TitleCardVintPublication.prepare(level.gameModule.getTitleCardProvider());
        } else if (usesServicePicture(level)) {
            // Keep the completed scroll. The player pattern bank still belongs to
            // the previous picture until the next service retires its queued art.
            var renderer = level.spritePresentationRenderer();
            renderer.spriteTables.prepare(SpritePresentation.Frame.empty(), renderer.captureLevelScroll());
        }
    }

    /** Retains the completed loop's picture before an object can enter a blocking fade. */
    public static void retainForPaletteWait(LevelManager level, SpriteManager sprites) {
        level.spritePresentationRenderer().retainForPaletteWait(sprites);
    }

    public static void releasePaletteWaitPicture(LevelManager level) {
        level.spritePresentationRenderer().spriteTables.heldPicture = null;
    }

    public static void publish(LevelManager level, PlcLifecyclePhase phase) {
        if (enabled(level) && ((SpriteTablePublication) level.gameModule.getLevelInitProfile())
                .publishesSpriteTable(phase)) {
            var profile = (SpriteTablePublication) level.gameModule.getLevelInitProfile();
            level.spritePresentationRenderer().spriteTables.publish();
            // Sprite-object title cards reach the screen through the same SAT upload.
            com.openggf.game.internal.TitleCardVintPublication.publish(level.gameModule.getTitleCardProvider());
            PaletteUploadPresentation.publishAndLatch(level.graphicsManager);
            if (profile.updatesHudCounters(phase)) {
                if (!level.isHudSuppressed()) {
                    com.openggf.game.LevelRingDisplay.publish(level.getLevelGamestate());
                }
                level.spritePresentationRenderer().publishHudCounters(profile.advancesHudTimer(phase));
            }
        } else if (level != null && level.gameModule != null
                && level.gameModule.getLevelInitProfile() instanceof SpriteTablePublication.OnService service
                && service.collectsLevelPicture(phase) && usesServicePicture(level) && level.level != null) {
            // The lifecycle claim has serviced the patterns, before movement and
            // object execution. The first wait may precede any completed scroll.
            var renderer = level.spritePresentationRenderer();
            var scroll = renderer.spriteTables.preparedScroll;
            if (scroll != null) {
                renderer.prepareSpritePresentation(level.spriteManager, scroll);
                renderer.spriteTables.publish();
            }
            PaletteUploadPresentation.publishAndLatch(level.graphicsManager);
        } else if (level != null) {
            PaletteUploadPresentation.release(level.graphicsManager);
        }
    }

    /**
     * A creator hold runs no level service, so an {@link SpriteTablePublication.OnService} picture
     * would stay on screen and hide what the hold draws, such as a menu. Draw the parked level live
     * instead; the next executed row collects and publishes its picture as usual.
     */
    public static void presentHeldRow(LevelManager level) {
        if (!usesServicePicture(level)) return;
        level.spritePresentationRenderer().spriteTables.withdraw();
        PaletteUploadPresentation.release(level.graphicsManager);
    }

    /**
     * Publishes the prepared table for a scene that runs the level's VInt outside the ordinary
     * level phases (S3K {@code SpecialStage_Results} over the rebuilt HPZ sanctuary). Phase-gated
     * {@link #publish} deliberately never publishes for a special-stage results screen, whose
     * parked level table is stale.
     */
    public static void publishPreparedScene(LevelManager level) {
        if (enabled(level)) level.spritePresentationRenderer().spriteTables.publish();
        if (level != null) {
            PaletteUploadPresentation.release(level.graphicsManager);
        }
    }

    /** A hosted install presents a complete first picture without advancing its clock. */
    public static void publishHostedEntry(LevelManager level, SpriteManager sprites) {
        prepare(level, sprites);
        publishPreparedScene(level);
        if (enabled(level) && !level.isHudSuppressed()) {
            com.openggf.game.LevelRingDisplay.publish(level.getLevelGamestate());
            level.spritePresentationRenderer().publishHudCounters(false);
        }
    }

    public static void register(LevelManager level, RewindRegistry registry) {
        if (level != null) com.openggf.game.LevelRingDisplay.register(level, registry);
        else com.openggf.game.LevelRingDisplay.unregister(registry);
        registry.deregister("level-sprite-presentation");
        registry.deregisterPostRestoreCallback("level-motion-presentation");
        registry.deregister(ActEndRunOff.KEY);
        registry.deregister("level-bounds-mask");
        registry.deregister("camera-boundary-presentation");
        var renderer = level == null ? null : level.spritePresentationRenderer();
        // Registration can precede renderer attachment (including headless sessions).
        // Remove the previous scene's adapters even when this scene has none yet.
        if (renderer == null) return;
        registry.registerPostRestoreCallback("level-motion-presentation", () -> {
            // A dormant-object probe rolls back before the same service collects
            // the picture. Keep its motion request and the preceding sample.
            if (collectsOnService(level) && RewindPresentationProbeAccess.isProbeRestore(registry)) return;
            renderer.invalidateMotion();
        });
        registry.register(renderer.boundsMask);
        registry.register(renderer.runOff);
        if (level.camera != null) {
            registry.register(com.openggf.camera.CameraBoundaryPresentation.rewindAdapter(level.camera));
        }
        if (enabled(level) || collectsOnService(level) || StagePaletteWait.supported(level)) {
            registry.register(renderer.spriteTables);
        }
    }
}
