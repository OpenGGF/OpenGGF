package com.openggf.game.sonic3k.ending;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.objects.ObjectServices;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;

/** Shared sub_5B18E entry, used from the owning S3K level ScreenEvent. */
public final class S3kEndingCoordinator {
    private S3kEndingCoordinator() { }
    public static Optional<S3kEndingState> current(ZoneRuntimeRegistry registry) {
        if (registry == null) return Optional.empty();
        if (registry.current() instanceof EndingZoneRuntimeState state) return Optional.of(state.ending());
        if (registry.current() instanceof SszZoneRuntimeState state) return Optional.of(state.ending());
        return Optional.empty();
    }
    public static S3kEndingState state(ObjectServices services) {
        return current(services.zoneRuntimeRegistry()).orElseThrow(
                () -> new IllegalStateException("The active level has no native ending owner"));
    }
    public static void initializeProgress(ObjectServices services) {
        var state = state(services);
        state.nativePlayer().ensure(services);
        if (!state.initialized()) state.initializeProgress(services.gameState().getEmeraldCount(),
                services.gameState().hasAllSuperEmeralds() ? 7 : 0);
    }
    public static void beginCredits(ObjectServices services) {
        var state = state(services);
        if (state.credits().active()) return;
        initializeProgress(services);
        try {
            state.credits().initialize(services.romReader(),
                    ((S3kZoneRuntimeState) services.zoneRuntimeState()).playerCharacter(), state.progress(),
                    "PAL".equalsIgnoreCase(services.configuration().getString(SonicConfiguration.REGION)));
            services.camera().setY((short) 0); services.camera().setYCopy((short) 0);
            state.art().loadRaw(services, S3kEndingResources.CREDIT_FONT, S3kEndingResources.CREDIT_TILE);
            var provider = Sonic3kObjectArtProvider.of(services.levelManager().getGameModule().getObjectArtProvider());
            provider.refreshSheetPatterns(S3kEndingArt.FONT, S3kEndingArt.font(services.rom()));
            provider.ensurePatternsCached(services.graphicsManager(), PatternAtlasRange.OBJECTS.base());
            // loc_5B1D2 writes only these two palette cells; the island palette survives.
            paletteWord(services, 0, 1, 0xEEE);
            paletteWord(services, 1, 1, 0x0EE);
            if(services.zoneRuntimeState() instanceof SszZoneRuntimeState)
                services.objectManager().createDynamicObject(()->SongFadeTransitionInstance.transitionTo(Sonic3kMusic.CREDITS_SK.id));
        } catch (IOException failure) { throw new UncheckedIOException(failure); }
    }
    public static boolean updateCredits(ObjectServices services) {
        var state = state(services);
        if (!state.credits().active()) { beginCredits(services); return false; }
        state.art().service(services);
        try {
            int previousRoutine=state.credits().routine();
            boolean completed = state.credits().step(services.romReader());
            if(previousRoutine==2&&state.credits().routine()==4) {
                loadPostCreditsArt(services, state);
            }
            // loc_5B204 writes Camera_Y_pos only (sonic3k.asm:121568-121574); ScreenEvents
            // already published this frame's Camera_Y_pos_copy before the event handler.
            services.camera().setYAfterRenderCopy((short) (state.credits().scroll() >> 16));
            if(completed)services.levelGamestate().setTimerFrames(0);
            if(completed&&services.zoneRuntimeState() instanceof EndingZoneRuntimeState ending)
                ending.screen().foregroundSignal=true; // loc_5B29E, shared Events_fg_4
            if (completed && services.zoneRuntimeState() instanceof SszZoneRuntimeState ssz) {
                ssz.setEventsFg4(0xFFFF); // loc_5B29E
                if (state.progress() >= 0) beginPostCredits(services); // loc_5B2B8
                else {
                    // loc_5B2CE clears only _unkFAB9. Existing clouds retain
                    // both velocity words and naturally leave the native window.
                    var clouds=state.clouds();
                    clouds.configure(0,clouds.xVelocity(),clouds.yVelocity());
                }
            }
            return completed;
        } catch (IOException failure) { throw new UncheckedIOException(failure); }
    }

    private static void loadPostCreditsArt(ObjectServices services, S3kEndingState state) {
        var art = state.art();
        art.queueModule(services, S3kEndingResources.AND_KNUCKLES, 0x3EF);
        // All locked-on rows of off_5B472 reach sub_5B4E8
        // (sonic3k.asm:121846-121930). Knuckles' successful endings
        // fall through loc_5B4DE after loading the pose. loc_5B4F8 for
        // Sonic and Tails queues the banner before the raw graphics.
        var character = ((S3kZoneRuntimeState) services.zoneRuntimeState()).playerCharacter();
        boolean knuckles = character == PlayerCharacter.KNUCKLES;
        int progress = state.progress();
        if (knuckles && progress >= 0) {
            if (progress > 0) {
                art.loadRaw(services, S3kEndingResources.S3_ENDING_GRAPHICS, 0x45D);
            }
            art.loadRaw(services, S3kEndingResources.KNUCKLES_POSE, 0x2C1);
        }
        art.queueModule(services, S3kEndingResources.S3_BANNER, 0x415);
        if (!knuckles && progress > 0) {
            art.loadRaw(services, S3kEndingResources.S3_ENDING_GRAPHICS, 0x45D);
        }
    }

    public static void beginPostCredits(ObjectServices services) {
        var state = state(services);
        if (state.postCreditsStarted()) return;
        var object = services.objectManager().createDynamicObject(S3kPostCreditsObjectInstance::new);
        if (object != null) state.markPostCreditsStarted();
    }
    /**
     * One Title_Screen entry pass (044fa46 sonic3k.asm:5106-5116): Pal_FadeToBlack's loop waits for
     * the V-int and then runs Pal_ToBlack over all 64 colours, $15+1 times. Its VInt_12
     * (871) runs Do_ControllerPal (948-964): the Normal_palette written by the previous pass,
     * the unchanged Sprite_table and the H-scroll buffer go out before this pass's Pal_ToBlack.
     */
    public static boolean stepTitleEntryFade(S3kEndingState state, ObjectServices services) {
        // The last level pass's table (built after loc_5F314 skipped the holder's Draw_Sprite).
        com.openggf.level.LevelSpritePresentation.publishPreparedScene(services.levelManager());
        com.openggf.graphics.PaletteUploadPresentation.publishAndLatch(services.graphicsManager());
        S3kEndingPalette.toBlackAll(services);
        return state.consumeTitleEntryPass() <= 0;
    }
    public static void paletteWord(ObjectServices services, int line, int color, int word) {
        S3kPaletteWriteSupport.applyContiguousPatch(services.paletteOwnershipRegistryOrNull(), services.currentLevel(),
                services.graphicsManager(), "s3k-ending", S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                line, color, new byte[] {(byte) (word >>> 8), (byte) word});
    }
}
