package com.openggf.game.sonic3k;

import com.openggf.audio.GameMusic;
import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.LevelEventRewindResolver;
import com.openggf.game.internal.NativeGameModuleLineage;
import com.openggf.game.internal.NativeSuperReversionPolicy;
import com.openggf.game.internal.PoweredSpindashReleaseProfile;
import com.openggf.game.GameServices;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.ShieldType;
import com.openggf.game.internal.OrdinarySuperControl;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.SuperState;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.playable.SuperStateInternalAccess;
import com.openggf.sprites.playable.Tails;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.game.sonic3k.objects.HyperSonicStarsObjectInstance;
import com.openggf.game.sonic3k.objects.SuperStarsObjectInstance;
import com.openggf.game.sonic3k.objects.SuperTailsFlickyFlockObjectInstance;
import com.openggf.level.Palette;
import com.openggf.level.WaterSystem;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * S3K-specific Super Sonic state controller.
 *
 * <p>Palette cycling uses ROM data from {@code PalCycle_SuperSonic} (0x398E).
 * The 60-byte table contains 10 frames of 6 bytes each (3 Mega Drive colors per frame).
 * Colors are written to palette line 0, color indices 2-4 (Sonic's body colors).
 *
 * <p>Palette states:
 * <ul>
 *   <li>0 = off (normal palette)</li>
 *   <li>1 = fading in (transformation) - timer 1, advance 6 bytes, complete at offset $24</li>
 *   <li>-1 = cycling (active Super Sonic) - timer 6, advance 6 bytes, wrap at $36 back to $24</li>
 *   <li>2 = fading out (reverting) - timer 3, retreat 6 bytes, stop at 0</li>
 * </ul>
 */
public class Sonic3kSuperStateController extends SuperStateController implements com.openggf.game.internal.RuntimeArtRefreshParticipant, com.openggf.game.internal.EndingFormController, PoweredSpindashReleaseProfile, OrdinarySuperControl, NativeSuperReversionPolicy {
    private static final Logger LOGGER = Logger.getLogger(Sonic3kSuperStateController.class.getName());

    private static final short[] SUPER_TAILS_SPINDASH_SPEEDS = {
        0x0A00, 0x0A80, 0x0B00, 0x0B80, 0x0C00, 0x0C80, 0x0D00, 0x0D80, 0x0E00
    };

    /** Palette fade state: 0=off, 1=fading in, -1=cycling, 2=fading out. */
    private int paletteState;
    /** Current palette frame byte offset into the cycling data (increments by 6). */
    private int paletteFrame;
    /** Countdown timer between palette frame advances. */
    private int paletteTimer;

    /** Raw ROM palette data (60 bytes: 10 frames x 3 colors x 2 bytes). */
    private byte[] paletteData;
    private byte[] hyperPaletteData;
    private byte[] superTailsPaletteData;
    private byte[] superKnucklesPaletteData;
    private byte[] superKnucklesRevertPaletteData;
    private byte[] activePaletteData;
    private int activeCycleStart = 0x24;
    private int activeCycleEnd = 0x36;
    private int activeCycleTimer = 6;
    private int activeWrapCycleTimer = 6;
    /** Tails also advances the shared Super-Sonic/Flicky palette in parallel. */
    private int superTailsCompanionPaletteFrame;
    private int superTailsCompanionPaletteTimer;
    private boolean transformationPaletteAdvancedThisFrame;
    private byte[] savedNormalPalette;
    private byte[] savedNormalUnderwaterPalette;

    /** Retained for lazy loads of the zone's underwater cycle table. */
    private RomByteReader romReader;
    /** Underwater cycle tables, keyed by ROM address. */
    private final Map<Integer, byte[]> underwaterPaletteData = new HashMap<>();

    /** Super Sonic animation set (loaded from ROM). */
    private SpriteAnimationSet superAnimSet;
    @com.openggf.game.rewind.RewindTransient(reason = "ROM resources for the selected Sonic sheet, rebound on level load")
    private BorrowedSuperSonic borrowedSonic;
    /** Normal animation set (saved on activation, restored on revert). */
    private SpriteAnimationSet normalAnimSet;

    /** Super Sonic sprite renderer (loaded from ROM, uses Map_SuperSonic / PLC_SuperSonic). */
    private PlayerSpriteRenderer superRenderer;
    private SpriteArtSet superArtSet;
    /** Normal sprite renderer (saved on activation, restored on revert). */
    private PlayerSpriteRenderer normalRenderer;

    /** Form selected when transformation starts; never inferred during rendering. */
    private S3kFormTier activeFormTier = S3kFormTier.NORMAL;
    /** Debug activation selects the character's strongest form without changing progression. */
    private boolean debugFormActivation;
    /** The transformation being started now was forced by the Doomsday controller ({@code loc_8160A}). */
    private boolean doomsdayActivation;
    /**
     * The active form came from {@code loc_8160A}, which starts no music. Captured in the rewind
     * snapshot's transformation word as {@link #DOOMSDAY_FORM_SNAPSHOT_BIT}.
     */
    private boolean doomsdayForm;
    private static final int DOOMSDAY_FORM_SNAPSHOT_BIT = 0x100;
    /** Native ending-script ownership, distinct from gameplay and Doomsday. */
    private boolean endingSceneForm;
    private boolean endingReunionForm;
    private boolean endingRescueRevertMappingsPending;
    private static final int ENDING_FORM_SNAPSHOT_BIT = 0x200;
    private static final int ENDING_REUNION_SNAPSHOT_BIT = 0x400;
    private static final int ENDING_REVERT_MAPPINGS_SNAPSHOT_BIT = 0x800;
    // S3K's existing transformation word owns flags8..11 and otherwise has no
    // countdown. Retain companion Palette_timer's high nibble in unused12..15;
    // ordinary0..15 snapshots keep their exact previous representation.
    private static final int COMPANION_TIMER_HIGH_SNAPSHOT_SHIFT = 12;
    private final HyperKnucklesWallQuake wallQuake = new HyperKnucklesWallQuake();
    private int hyperFlashFrames;
    private boolean hyperFlashRestorePending;

    /** Palette line index where Sonic's colors reside. */
    private static final int SONIC_PALETTE_INDEX = 0;
    /** First color index to write (palette+4 bytes = color index 2). */
    private static final int FIRST_COLOR_INDEX = 2;
    /** Number of colors written per frame (S3K uses 3, vs S2's 4). */
    private static final int COLORS_PER_FRAME = 3;
    /** Bytes per palette frame (3 colors x 2 bytes). */
    private static final int BYTES_PER_FRAME = 6;
    /** Byte offset at which fade-in is complete (6 frames x 6 bytes = $24). */
    private static final int FADE_COMPLETE_OFFSET = 0x24;
    /** Byte offset at which cycling wraps ($36 = 9 frames x 6 bytes). */
    private static final int CYCLE_WRAP_OFFSET = 0x36;
    /** {@code move.b #$F,(Palette_timer).w} in every transformation routine. */
    private static final int TRANSFORM_PALETTE_TIMER = 0xF;

    public Sonic3kSuperStateController(AbstractPlayableSprite player) {
        super(player);
    }

    @Override
    public void reset() {
        if (activeFormTier != null && activeFormTier != S3kFormTier.NORMAL) {
            restoreCharacterPresentationImmediately();
        }
        super.reset();
        doomsdayForm = false;
        endingSceneForm = false;
        endingReunionForm = false;
        endingRescueRevertMappingsPending = false;
        paletteState = 0;
        paletteFrame = 0;
        paletteTimer = 0;
        superTailsCompanionPaletteFrame = 0;
        superTailsCompanionPaletteTimer = 0;
        transformationPaletteAdvancedThisFrame = false;
        activeFormTier = S3kFormTier.NORMAL;
        if (wallQuake != null) {
            wallQuake.restore(new HyperKnucklesWallQuake.Snapshot(0));
        }
        hyperFlashFrames = 0;
        hyperFlashRestorePending = false;
    }

    @Override
    public boolean runsBeforeAnimation() {
        // loc_10C36 and loc_10C62 (sonic3k.asm:22030-22046) run
        // SonicKnux_SuperHyper after Sonic_Display and before Animate_Sonic.
        // Tails and Knuckles call the equivalent routine in their control body
        // (sonic3k.asm:26278-26294, 30476-30492).
        return !endingSceneForm && !doomsdayForm;
    }

    @Override
    public void update() {
        update(false);
    }

    @Override
    public void updateAfterControl() {
        update(true);
    }

    private void update(boolean controlAlreadyRan) {
        if (endingSceneForm) {
            updateEndingForm();
            return;
        }
        if (player.getDead() && isSuper()) {
            debugDeactivate();
            return;
        }
        // loc_122BE (sonic3k.asm:24479-24506) bypasses the ordinary
        // powered control routine, even on the pass that lands from hurt.
        // The active powered palette still advances in AnPal_Load.
        if (controlAlreadyRan) {
            SuperStateInternalAccess.updateStatusAfterOrdinaryControl(this);
        } else if (!doomsdayForm && getState() == SuperState.SUPER && player.getHurtAtFrameStart()) {
            updateSuperPalette();
            updatePostRevertEffects();
        } else {
            super.update();
        }
        if (isSuperTailsFormActive() && player instanceof Tails) {
            LevelManager levelManager = player.currentLevelManagerIfAvailable();
            ensureSuperTailsFlickies(
                    levelManager != null ? levelManager.getObjectManager() : null);
        }
    }

    @Override
    public void debugActivate() {
        debugFormActivation = true;
        try {
            super.debugActivate();
        } finally {
            debugFormActivation = false;
        }
    }

    /**
     * ROM {@code loc_8160A} (sonic3k.asm:173387-173403): the Doomsday flight controller turns Player 1
     * Super without {@code Sonic_Transform}. It adds 50 rings and writes the same
     * {@code Super_palette_status}, {@code Palette_timer}, {@code Super_Sonic_Knux_flag = 1},
     * {@code Super_frame_count = 60}, mappings, transformation animation, top speed and
     * invincibility fields, then plays {@code sfx_Whistle} instead of {@code sfx_SuperTransform} and
     * starts no music. The form is always Super here: {@code loc_8167C} upgrades it to Hyper after the
     * palette fade releases {@code object_control}, when all seven Super Emeralds are held.
     *
     * <p>The internal script entry starts the common transformation without a ring award.
     * This owner preserves the ROM's silent ring write; {@link #onTransformationStarted()}
     * applies the Doomsday palette and control differences.
     */
    public void startDoomsdayTransformation() {
        doomsdayActivation = true;
        try {
            if (com.openggf.sprites.playable.PlayableSpriteInternalAccess.activateScriptedSuperForm(this)) {
                // loc_8160A adds 50 directly to Ring_count, without GiveRing's
                // life thresholds or Update_HUD_ring_count. UpdateHUD retains
                // its digits until another producer requests a redraw.
                var levelState = player.currentLevelState();
                // A positioned encounter supplied its own entry loadout.
                if (!player.isCpuControlled() && levelState != null && !com.openggf.level.LevelFrameRuntimeAccess.enteringEncounter(
                        player.currentLevelManagerIfAvailable())
                        && com.openggf.game.mutators.LevelMutatorPolicyAccess.mainLevelRingRestore(
                        player.currentLevelManagerIfAvailable(), 1) != 0) {
                    com.openggf.game.LevelRingDisplay.writeWithoutRefresh(levelState,
                            (levelState.getRings() + 50) & 0xFFFF);
                }
            }
        } finally {
            doomsdayActivation = false;
        }
    }

    /**
     * {@code AnPal_Load} (sonic3k.asm:3137-3138) advances the fade before
     * the object pass in {@code LevelLoop} (sonic3k.asm:7916-7926). This keeps
     * {@code object_control} set for the entire preceding object pass.
     * The active Doomsday cycle also runs here and uses only Super_palette_status
     * (SuperHyper_PalCycle, sonic3k.asm:4640-4645). Palette_rotation_disable
     * gates Run_PalRotationScript (sonic3k.asm:180167-180170).
     */
    void advanceSuperPaletteAtAnPal() {
        if (doomsdayForm && paletteState == -1) {
            updateActivePaletteCycle();
            return;
        }
        if (getState() != SuperState.TRANSFORMING) return;
        if (!doomsdayForm) {
            var animation = levelTransformationPalettePhase();
            // Animate_Palette (sonic3k.asm:5050-5063) calls AnPal_Load at fade timer zero.
            if (animation == null || animation.paletteFadeTimerRunning()) return;
        }
        if (advanceTransformationPalette()) {
            transformationPaletteAdvancedThisFrame = true;
            SuperStateInternalAccess.finishNativeTransformationAfterPalette(this);
            if (doomsdayForm && player.isCpuControlled()) {
                // The palette fade releases object control before the flight controller's slot.
                // Wingmen must never run ground physics between those two passes.
                com.openggf.sprites.playable.ObjectControlState.nativeBit7FullControl().applyTo(player);
            } else if (doomsdayForm && (SuperStateInternalAccess.isTeamFormMember(this)
                    || com.openggf.level.LevelFrameRuntimeAccess.enteringEncounter(
                    player.currentLevelManagerIfAvailable()))) {
                // loc_8167C (sonic3k.asm:173403-173415) observes the release.
                // A positioned flight is already outside the collision map.
                // Suppress the intervening ground pass until it takes over.
                com.openggf.sprites.playable.ObjectControlState.movementSuppressedOnly().applyTo(player);
            }
        }
    }

    private Sonic3kLevelAnimationManager levelTransformationPalettePhase() {
        if (endingSceneForm || !usesSonicFormPresentation()) return null;
        LevelManager level = player.currentLevelManagerIfAvailable();
        var sprites = GameServices.spritesOrNull();
        if (level != null && level.getCurrentLevel() != null
                && level.getGameModule() != null
                // The player tick must still run the fade if a mod replaces the level events.
                && LevelEventRewindResolver.resolve(level.getGameModule().getLevelEventProvider(),
                        level.getCurrentZone()) instanceof Sonic3kLevelEventManager
                && level.getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager animation
                && sprites != null && sprites.getMainPlayable() == player) {
            return animation;
        }
        return null;
    }

    /**
     * ROM {@code sub_5FCCE} (sonic3k.asm:126710-126714) as {@code loc_8167C} calls it: set
     * {@code Super_Sonic_Knux_flag} to -1, restart {@code Palette_frame} at 0 with the fade marked
     * done and {@code Palette_timer} 0, then install {@code Obj_HyperSonic_Stars} and the after-image
     * trail.
     */
    public void upgradeDoomsdayFormToHyper() {
        if (!isSuper() || player instanceof Tails || player instanceof Knuckles) {
            return;
        }
        activeFormTier = S3kFormTier.HYPER;
        configurePaletteForActiveTier();
        paletteState = -1;
        paletteFrame = 0;
        paletteTimer = 0;
        LevelManager levelManager = player.currentLevelManagerIfAvailable();
        ensureHyperSonicStars(levelManager != null ? levelManager.getObjectManager() : null);
    }

    /** {@code move.w #$7FFF,(Super_frame_count).w} in the Doomsday exit ({@code loc_82E2C}). */
    public void holdDoomsdayRingDrain() {
        RewindState current = captureRewindState();
        restoreCoreRewindState(new RewindState(current.state(), 0x7FFF, current.paletteState(), current.paletteFrame(),
                current.paletteTimer(), current.transformFramesRemaining(), current.presentationTier(),
                current.savedNormalPalette(), current.savedNormalUnderwaterPalette()));
    }

    /** {@code clr.b (Super_palette_status).w} in the Doomsday exit ({@code loc_81C70}): the cycle stops. */
    public void clearDoomsdayPalette() {
        paletteState = 0;
    }

    /**
     * {@code clr.b (Super_palette_status).w} in the post-credits {@code Obj_5EF68}
     * (044fa46 sonic3k.asm:125566): the cycle stops and the form flag is left as it was.
     */
    public void clearEndingPaletteStatus() {
        paletteState = 0;
    }

    /** Native rescue {@code sub_5FC8E}: active Super palette/mappings, no transformation. */
    public void initializeEndingSuperSonic() {
        initializeEndingForm(S3kFormTier.SUPER);
        player.setForcedAnimationId(-1);
        player.setAnimationId(0);
        paletteFrame = 0x24;
        paletteTimer = 0;
        installPoweredMappingPresentation();
    }

    /** {@code sub_5FCCE}: the same mapping owner with a negative Hyper flag and frame zero. */
    public void initializeEndingHyperSonic() {
        initializeEndingForm(S3kFormTier.HYPER);
        paletteFrame = 0;
        paletteTimer = 0;
        installPoweredMappingPresentation();
    }

    /** {@code sub_5FCB4}: reset both palette cursors; neither timer nor flock is written. */
    public void initializeEndingSuperTails() {
        initializeEndingForm(S3kFormTier.SUPER_TAILS);
        paletteFrame = 0;
        superTailsCompanionPaletteFrame = 0;
    }

    /** Obj_5D86A wrapper / loc_5E4E2: hold Sonic/Flicky Palette_timer, not Tails' body timer. */
    public void holdEndingTailsCompanionPaletteTimer() {
        superTailsCompanionPaletteTimer = 0x7F;
    }

    /** {@code loc_5E70E}: powered Knuckles flight keeps its cursor and writes timer $F. */
    public void initializeEndingKnucklesFlight() {
        int previousFrame = paletteFrame;
        initializeEndingForm(S3kFormTier.SUPER);
        paletteFrame = previousFrame;
        paletteTimer = 0xF;
        holdEndingRingDrain();
        // The flight scene writes neither Hyper nor its trail pointer, mappings,
        // animation, motion, physics, control, invincibility, rings or audio.
    }

    private void initializeEndingForm(S3kFormTier tier) {
        if (activeFormTier == S3kFormTier.NORMAL) captureNormalPalette();
        endingSceneForm = true;
        endingReunionForm = false;
        endingRescueRevertMappingsPending = false;
        doomsdayForm = false;
        activeFormTier = tier;
        configurePaletteForActiveTier();
        paletteState = -1;
        player.setSuperSonic(true);
        setEndingCoreState(SuperState.SUPER, captureRewindState().ringDrainCounter());
        // These routines write no speed, control, ring or audio field. The
        // rescue owner loc_5D8BC owns its scripted motion and $81 control.
    }

    /** {@code loc_5D8BC}: the rescue caller's explicit Super_frame_count write. */
    public void holdEndingRingDrain() {
        setEndingCoreState(getState(), 0x7FFF);
    }

    /** {@code loc_5FDE0}: expiry of the caller-owned 119-decrement rescue helper. */
    public void beginEndingRescueRevert() {
        endingSceneForm = true;
        endingReunionForm = false;
        endingRescueRevertMappingsPending = true;
        player.setSuperSonic(false);
        player.setForcedAnimationId(-1);
        player.setAnimationId(com.openggf.game.sonic3k.constants.Sonic3kAnimationIds.FLOAT2);
        paletteState = 2;
        paletteFrame = 0x1E;
        activeFormTier = S3kFormTier.NORMAL;
        setEndingCoreState(SuperState.NORMAL, captureRewindState().ringDrainCounter());
        if (normalAnimSet != null) player.setAnimationSet(normalAnimSet);
        // Native ending reversion does not clear object_control, restore
        // physics or seed invincibility_timer=1 (the gameplay music-return path).
        // Palette_timer is retained; Map_Sonic belongs to the following dispatch.
    }

    /** {@code loc_5FE10}: the next helper dispatch installs Map_Sonic and retires. */
    public void completeEndingRescueRevertMappings() {
        endingRescueRevertMappingsPending = false;
        restoreNormalMappingPresentation();
    }

    /** {@code loc_5E9E2}: offscreen Knuckles flight clears form without touching the actor. */
    public void beginEndingKnucklesFlightRevert() {
        endingSceneForm = true;
        endingReunionForm = false;
        endingRescueRevertMappingsPending = false;
        player.setSuperSonic(false);
        paletteState = 2;
        paletteFrame = 0x1E;
        activeFormTier = S3kFormTier.NORMAL;
        setEndingCoreState(SuperState.NORMAL, captureRewindState().ringDrainCounter());
        // No animation, mappings, control, palette timer, motion or physics write.
    }

    /**
     * {@code loc_5E39E -> Ending_Give_SuperSonic}: post-credits reunion transformation.
     * FixBugs=0 forces Sonic Hyper without his trail; Knuckles remains flagged
     * Super while still receiving the Hyper trail. The fixed branches repair both.
     */
    public void startEndingReunionTransformation() {
        if (activeFormTier == S3kFormTier.NORMAL) captureNormalPalette();
        endingSceneForm = true;
        endingReunionForm = true;
        endingRescueRevertMappingsPending = false;
        doomsdayForm = false;
        activeFormTier = player instanceof Tails ? S3kFormTier.SUPER_TAILS
                : player instanceof Knuckles ? S3kFormTier.SUPER : S3kFormTier.HYPER;
        int tailsTimer = paletteTimer;
        int tailsFrame = paletteFrame;
        configurePaletteForActiveTier();
        paletteState = 1;
        if (player instanceof Tails) {
            // Palette_timer_Tails is not written by Ending_Give_SuperSonic.
            paletteTimer = tailsTimer;
            paletteFrame = tailsFrame;
            superTailsCompanionPaletteFrame = 0; // loc_5E39E clears shared Palette_frame.
            superTailsCompanionPaletteTimer = 0xF;
        } else {
            paletteFrame = 0;
            paletteTimer = 0xF;
        }
        var levelState = player.currentLevelState();
        if (levelState != null) {
            // loc_5E39E (sonic3k.asm:124549-124553) enables Update_HUD_timer.
            levelState.resumeTimer();
            com.openggf.game.LevelRingDisplay.writeWithoutRefresh(levelState,
                    (levelState.getRings() + 50) & 0xFFFF);
        }
        player.setSuperSonic(true);
        player.applyExternalPhysicsProfile(getSuperProfile());
        player.setForcedAnimationId(getTransformationAnimationId());
        player.setAnimationId(getTransformationAnimationId());
        player.setInvincibleFrames(0);
        player.setObjectMappingFrameControl(false); // object_control=$81 clears its bit-1 mapping gate.
        com.openggf.sprites.playable.ObjectControlState.nativeBit7FullControl().applyTo(player);
        setEndingCoreState(SuperState.TRANSFORMING, getInitialRingDrainCounter());
        installPoweredMappingPresentation();
        var level = player.currentLevelManagerIfAvailable();
        ObjectManager objects = level != null ? level.getObjectManager() : null;
        if (player instanceof Tails) {
            if (objects != null) ensureSuperTailsFlickies(objects);
            else if (player.getPowerUpSpawner() != null) {
                player.getPowerUpSpawner().registerObject(new SuperTailsFlickyFlockObjectInstance(player));
            }
        } else if (!(player instanceof Knuckles)) {
            ensureHyperSonicStars(objects);
        }
        // No whistle, transform SFX, Super music or emerald eligibility check.
    }

    private void updateEndingForm() {
        if(!endingPaletteUsesAnPalClock())advanceEndingPaletteAtAnPal();
        if (endingReunionForm && isSuper()) {
            updateReunionRingDrain();
        }
        if (endingReunionForm && isSuperTailsFormActive()) {
            var level = player.currentLevelManagerIfAvailable();
            ensureSuperTailsFlickies(level != null ? level.getObjectManager() : null);
        }
        // P1 retains its ending auxiliary/form owners; AnPal owns the palette dispatch.
    }

    private void updateReunionRingDrain() {
        var level = player.currentLevelState();
        if (level == null) return;
        int remaining = captureRewindState().ringDrainCounter();
        if (!level.isTimerPaused()) {
            // SonicKnux_SuperHyper (sonic3k.asm:23615-23652), also called by Tails_Super.
            // FixBugs=0 uses bpl after the decrement, so a reload of 60 lasts 61 ticks.
            // The fixed branch uses bhi and drains on the zero edge.
            if (--remaining >= 0) {
                setEndingCoreState(getState(), remaining);
                return;
            }
            remaining = getRingDrainInterval();
            if (level.getRings() != 0) {
                level.setRings(level.getRings() - 1);
            }
            if (level.getRings() != 0) {
                setEndingCoreState(getState(), remaining);
                return;
            }
        }

        // SonicKnux_SuperHyper.revertToNormal (sonic3k.asm:23652-23674)
        // keeps the ending director's object_control and the current palette timer.
        endingReunionForm = false;
        player.setSuperSonic(false);
        player.setForcedAnimationId(-1);
        player.getAnimationManager().publishPreviousAnimationId(1);
        player.setInvincibleFrames(1);
        player.applyExternalPhysicsProfile(getNormalProfile());
        restoreNormalMappingPresentation();
        activeFormTier = S3kFormTier.NORMAL;
        paletteState = 2;
        paletteFrame = 0x1E;
        setEndingCoreState(SuperState.NORMAL, remaining);
    }

    /** Native ending palettes/transformation release at AnPal_Load, before Process_Sprites. */
    public void advanceEndingPaletteAtAnPal() {
        if(!endingSceneForm)return;
        if (getState() == SuperState.TRANSFORMING) {
            boolean finished;
            if (player instanceof Tails) {
                finished = --superTailsCompanionPaletteTimer < 0;
                if (finished) {
                    superTailsCompanionPaletteTimer = 1;
                    superTailsCompanionPaletteFrame = 0;
                    paletteFrame = 0;
                    paletteState = -1;
                }
            } else if (player instanceof Knuckles) {
                finished = --paletteTimer < 0;
                if (finished) {
                    paletteTimer = 1;
                    paletteFrame = 0;
                    paletteState = -1;
                }
            } else {
                updatePaletteFade();
                finished = paletteState == -1;
            }
            if (finished) {
                setEndingCoreState(SuperState.SUPER, captureRewindState().ringDrainCounter());
                player.setObjectMappingFrameControl(false); // SuperHyper_PalCycle writes the entire control byte to zero.
                com.openggf.sprites.playable.ObjectControlState.none().applyTo(player);
                player.setForcedAnimationId(-1);
            }
        } else {
            updateSuperPalette();
            updateEndingRevertPalette();
        }
    }

    private boolean endingPaletteUsesAnPalClock() {
        var level=player.currentLevelManagerIfAvailable();
        if(level==null||!(level.getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager))return false;
        var registry=GameServices.zoneRuntimeRegistryOrNull();
        return registry!=null && com.openggf.game.sonic3k.ending.S3kEndingCoordinator.current(registry)
                .map(com.openggf.game.sonic3k.ending.S3kEndingState::initialized).orElse(false);
    }

    private void updateEndingRevertPalette() {
        if (paletteState != 2) return;
        if (!usesSonicFormPresentation()) {
            // SuperHyper_PalCycle_RevertNotSonic pops both cursors to zero
            // without changing either timer, even when the caller wrote $1E.
            paletteState = 0;
            paletteFrame = 0;
            superTailsCompanionPaletteFrame = 0;
            applyNonSonicRevertPalette();
            return;
        }
        advanceSonicPaletteRevert();
    }

    private void advanceSonicPaletteRevert() {
        if (--paletteTimer >= 0) return;
        paletteTimer = 3;
        int frameOffset = paletteFrame;
        paletteFrame -= BYTES_PER_FRAME;
        if (paletteFrame < 0) {
            // SuperHyper_PalCycle_Revert (sonic3k.asm:4697-4722), FixBugs=0:
            // clear only the high byte after underflow ($FFFA -> $00FA).
            // The fixed branch clears the whole word.
            paletteFrame &= 0xFF;
            paletteState = 0;
        }
        applyPaletteFrame(frameOffset, true);
    }

    private void setEndingCoreState(SuperState state, int ringCounter) {
        var current = captureRewindState();
        restoreCoreRewindState(new RewindState(state, ringCounter, current.paletteState(),
                current.paletteFrame(), current.paletteTimer(), current.transformFramesRemaining(),
                current.presentationTier(), current.savedNormalPalette(), current.savedNormalUnderwaterPalette()));
    }

    private void installPoweredMappingPresentation() {
        if (!usesSonicFormPresentation()) return;
        if (CrossGameFeatureInternalAccess.separateMoveArt(player)
                && (borrowedSonic == null || borrowedSonic.scripts() == null)) return;
        if (superAnimSet != null) {
            if (normalAnimSet == null) normalAnimSet = player.getAnimationSet();
            player.setAnimationSet(effectiveSuperAnimSet());
        }
        if (superRenderer != null) {
            if (normalRenderer == null) normalRenderer = player.getSpriteRenderer();
            ensurePoweredPatternBank();
            player.setSpriteRenderer(superRenderer);
        }
    }

    private void restoreNormalMappingPresentation() {
        if (normalAnimSet != null) player.setAnimationSet(normalAnimSet);
        if (normalRenderer != null) player.setSpriteRenderer(normalRenderer);
    }

    @Override
    public RewindState captureRewindState() {
        int companionState = ((superTailsCompanionPaletteFrame / BYTES_PER_FRAME) & 0xF)
                | ((superTailsCompanionPaletteTimer & 0xF) << 4);
        return createRewindState(paletteState, paletteFrame, paletteTimer,
                (doomsdayForm ? DOOMSDAY_FORM_SNAPSHOT_BIT : 0)
                        | (endingSceneForm ? ENDING_FORM_SNAPSHOT_BIT : 0)
                        | (endingReunionForm ? ENDING_REUNION_SNAPSHOT_BIT : 0)
                        | (endingRescueRevertMappingsPending ? ENDING_REVERT_MAPPINGS_SNAPSHOT_BIT : 0)
                        | (((superTailsCompanionPaletteTimer >>> 4) & 0xF) << COMPANION_TIMER_HIGH_SNAPSHOT_SHIFT),
                activeFormTier.ordinal()
                        | (wallQuake.capture().framesRemaining() << 8)
                        | ((hyperFlashFrames | (hyperFlashRestorePending ? 0x80 : 0)) << 16)
                        | (companionState << 24),
                packPalette(savedNormalPalette),
                packPalette(savedNormalUnderwaterPalette));
    }

    /**
     * Rebinds rebuilt normal art without replacing the native form/palette clocks.
     * The initializer has just installed normal resources; retain these for the
     * eventual reversion and republish the active form's mapping presentation.
     */
    @Override
    public void rebindAfterArtRefresh() {
        normalRenderer = player.getSpriteRenderer();
        normalAnimSet = player.getAnimationSet();
        if (superArtSet != null) {
            // Refresh rebuilt the team bank allocation and palette contexts too.
            superRenderer = new PlayerSpriteRenderer(superArtSet);
            superRenderer.setRenderContext(normalRenderer.getRenderContext());
        }
        // An ordinary art refresh owns no normal-form physics reset (for
        // example a live speed-shoes profile). Powered forms need their
        // animation profile and mappings republished after normal art setup.
        if (getState() != SuperState.NORMAL || endingRescueRevertMappingsPending) {
            reconcileRewindPresentation(getState());
        }
    }

    @Override
    public void restoreRewindState(RewindState rewindState) {
        if (rewindState == null) {
            return;
        }
        restoreCoreRewindState(rewindState);
        paletteState = rewindState.paletteState();
        paletteTimer = rewindState.paletteTimer();
        doomsdayForm = (rewindState.transformFramesRemaining() & DOOMSDAY_FORM_SNAPSHOT_BIT) != 0;
        endingSceneForm = (rewindState.transformFramesRemaining() & ENDING_FORM_SNAPSHOT_BIT) != 0;
        endingReunionForm = (rewindState.transformFramesRemaining() & ENDING_REUNION_SNAPSHOT_BIT) != 0;
        endingRescueRevertMappingsPending =
                (rewindState.transformFramesRemaining() & ENDING_REVERT_MAPPINGS_SNAPSHOT_BIT) != 0;
        savedNormalPalette = unpackPalette(rewindState.savedNormalPalette());
        savedNormalUnderwaterPalette = unpackPalette(rewindState.savedNormalUnderwaterPalette());
        activeFormTier = formTierFromSnapshot(rewindState.presentationTier() & 0xFF);
        wallQuake.restore(new HyperKnucklesWallQuake.Snapshot(
                Math.max(0, (rewindState.presentationTier() >>> 8) & 0xFF)));
        int flashState = (rewindState.presentationTier() >>> 16) & 0xFF;
        hyperFlashFrames = flashState & 0x7F;
        hyperFlashRestorePending = (flashState & 0x80) != 0;
        int companionState = (rewindState.presentationTier() >>> 24) & 0xFF;
        superTailsCompanionPaletteFrame =
                (companionState & 0xF) * BYTES_PER_FRAME;
        superTailsCompanionPaletteTimer = ((companionState >>> 4) & 0xF)
                | (((rewindState.transformFramesRemaining() >>> COMPANION_TIMER_HIGH_SNAPSHOT_SHIFT) & 0xF) << 4);
        transformationPaletteAdvancedThisFrame = false;
        configurePaletteForActiveTier();
        paletteFrame = rewindState.paletteFrame();
        reconcileRewindPresentation(rewindState.state());
    }

    @Override
    public void loadRomData(RomByteReader reader) {
        int addr = Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ADDR;
        int len = Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_COUNT
                * Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_SIZE;
        if (addr == 0 || addr + len > reader.size()) {
            LOGGER.warning("S3K Super Sonic palette data not available at ROM address 0x"
                    + Integer.toHexString(addr));
            return;
        }
        paletteData = reader.slice(addr, len);
        hyperPaletteData = reader.slice(
                Sonic3kConstants.PAL_CYCLE_HYPER_SONIC_ADDR,
                Sonic3kConstants.PAL_CYCLE_HYPER_SONIC_FRAME_COUNT * BYTES_PER_FRAME);
        superTailsPaletteData = reader.slice(
                Sonic3kConstants.PAL_CYCLE_SUPER_TAILS_ADDR,
                Sonic3kConstants.PAL_CYCLE_SUPER_TAILS_FRAME_COUNT * BYTES_PER_FRAME);
        superKnucklesPaletteData = reader.slice(
                Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_ADDR,
                Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_FRAME_COUNT * BYTES_PER_FRAME);
        superKnucklesRevertPaletteData = reader.slice(
                Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_REVERT_ADDR,
                BYTES_PER_FRAME);
        activePaletteData = paletteData;
        romReader = reader;
        underwaterPaletteData.clear();
        LOGGER.fine("Loaded S3K Super Sonic palette data: " + len + " bytes from ROM 0x"
                + Integer.toHexString(addr));

        // Tails and Knuckles use the palette tables above but keep their
        // normal sheets. Match the gate in installPoweredMappingPresentation.
        if (!usesSonicFormPresentation()) return;

        borrowedSonic = BorrowedSuperSonic.load(player);
        if (borrowedSonic != null) {
            superAnimSet = borrowedSonic.scripts();
            return; // The earlier game's normal renderer already owns the entire sheet.
        }
        Sonic3kPlayerArt playerArt = new Sonic3kPlayerArt(reader);
        superAnimSet = playerArt.loadSuperSonicAnimationSet();
        if (superAnimSet != null) {
            LOGGER.fine("Loaded S3K Super Sonic animation set");
        }

        try {
            superArtSet = playerArt.loadFormArtSet("sonic", S3kFormTier.SUPER);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not load Super Sonic art", failure);
        }
        if (superArtSet != null) {
            superRenderer = new PlayerSpriteRenderer(superArtSet);
            if (CrossGameFeatureInternalAccess.donatedArt(player)) {
                superRenderer.setRenderContext(player.currentCrossGameFeatures().getDonorRenderContext());
            }
            LOGGER.fine("Loaded S3K Super Sonic sprite renderer");
        }
    }

    @Override
    protected int getRingDrainInterval() {
        return Sonic3kConstants.SUPER_SONIC_RING_DRAIN_INTERVAL;
    }

    @Override
    protected int getSuperRunSpeedThreshold() {
        // Animate_Tails loc_15960 (sonic3k.asm:29510-29523) and Animate_Knuckles
        // loc_17E2E (sonic3k.asm:33177-33186) keep $600 in powered forms.
        // Animate_Sonic loc_12766 (sonic3k.asm:24925-24932) uses $800.
        return usesSonicFormPresentation() ? super.getSuperRunSpeedThreshold() : 0x600;
    }

    @Override
    protected int getInitialRingDrainCounter() {
        // Sonic_Transform, Tails_Transform and Knux_Transform each write 60 to
        // Super_frame_count before setting the powered-form flag
        // (sonic3k.asm:23522-23533,28713-28720,32632-32643).
        return getRingDrainInterval();
    }

    @Override
    protected int getMinRingsToTransform() {
        return Sonic3kConstants.SUPER_SONIC_MIN_RINGS;
    }

    @Override
    protected boolean usesAutomaticJumpTrigger() {
        return false;
    }

    @Override
    protected boolean usesExplicitAirAbilityTrigger() {
        return true;
    }

    @Override
    public boolean activateFromAirAbility() {
        if (!super.activateFromAirAbility()) return false;
        if (activeFormTier != S3kFormTier.SUPER || teamTailsForm()) return true;

        // Sonic_Transform (sonic3k.asm:23521-23539) and Knux_Transform
        // (sonic3k.asm:32631-32647) write Super_stars in Player 1's dispatch.
        // Slot 96 is outside AllocateObject's pool (sonic3k.constants.asm:310-321).
        // Process_Sprites (sonic3k.asm:36005-36032) reaches it in the same pass.
        LevelManager level = player.currentLevelManagerIfAvailable();
        if (level == null || !(NativeGameModuleLineage.root(level.getGameModule()) instanceof Sonic3kGameModule)
                || GameServices.sprites().getMainPlayable() != player) {
            return true;
        }
        ObjectManager objects = level.getObjectManager();
        int slot = player.getGameRules().powerUp().superStarsFixedSlotIndex();
        if (objects != null && slot >= 0 && objects.objectIdInSlot(slot) < 0) {
            var stars = new SuperStarsObjectInstance(new ObjectSpawn(0, 0, 0, 0, 0, false, 0));
            ObjectLifetimeOps.addDynamicAtReservedSlot(objects, stars, slot);
        }
        return true;
    }

    @Override
    protected int getTransformationAnimationId() {
        if (borrowedSonic != null && borrowedSonic.scripts() != null) return super.getTransformationAnimationId();
        // A sheet without a transformation script keeps its current pose.
        if (CrossGameFeatureInternalAccess.separateMoveArt(player)) return player.getAnimationId();
        return player instanceof Tails ? 0x29 : super.getTransformationAnimationId();
    }

    @Override
    protected boolean hasTransformationEmeralds() {
        return getEligibleFormTier() != S3kFormTier.NORMAL;
    }

    /**
     * Selects the form permitted by current ROM progression state.
     * This is consulted for activation only; active presentation uses
     * {@link #getActiveFormTier()}.
     */
    public S3kFormTier getEligibleFormTier() {
        var eligibility = com.openggf.game.internal.HostedSuperForm.forPlayer(player);
        if (eligibility != null) {
            return eligibility.canTransform(player) ? S3kFormTier.SUPER : S3kFormTier.NORMAL;
        }
        var gameState = player.currentGameState();
        if (player instanceof Tails) {
            if (!gameState.hasAllSuperEmeralds()) {
                // Heroes grants the team speed and colours with the Chaos Emeralds.
                // Only SUPER_TAILS owns the flock (Tails_Test_For_Flight and
                // Tails_Transform, sonic3k.asm:28669-28678,28712-28723).
                return SuperStateInternalAccess.isTeamFormMember(this) && gameState.hasAllEmeralds()
                        && !gameState.isEmeraldsConverted() ? S3kFormTier.SUPER : S3kFormTier.NORMAL;
            }
            return isFormLeadTails()
                    ? S3kFormTier.SUPER_TAILS
                    : S3kFormTier.NORMAL;
        }
        if (gameState.hasAllSuperEmeralds()) {
            return S3kFormTier.HYPER;
        }
        if (gameState.hasAllEmeralds() && !gameState.isEmeraldsConverted()) {
            return S3kFormTier.SUPER;
        }
        return S3kFormTier.NORMAL;
    }

    public S3kFormTier getActiveFormTier() {
        return activeFormTier;
    }

    @Override
    public boolean isHyperFormActive() {
        return isSuper() && activeFormTier == S3kFormTier.HYPER;
    }

    @Override
    public boolean isSuperTailsFormActive() {
        return isSuper() && activeFormTier == S3kFormTier.SUPER_TAILS;
    }

    @Override
    public short[] poweredSpindashReleaseSpeeds() {
        // loc_152A8 (sonic3k.asm:28792-28800) selects word_15320 for the
        // native Super_Tails_flag. Sonic and Knuckles share word_11D04.
        return isSuperTailsFormActive() || teamTailsForm() ? SUPER_TAILS_SPINDASH_SPEEDS.clone() : null;
    }

    @Override
    public void triggerPoweredAirDashEffects(ObjectManager objectManager) {
        if (isHyperFormActive() && !(player instanceof Knuckles) && objectManager != null) {
            objectManager.poweredAttacks().apply(player);
            HyperSonicStarsObjectInstance stars = ensureHyperSonicStars(objectManager);
            if (stars != null) {
                stars.triggerDashSparks();
            }
            hyperFlashFrames = 4;
            hyperFlashRestorePending = false;
        }
    }

    @Override
    public boolean triggerPoweredWallImpact(int preZeroGroundSpeed) {
        if (!isHyperFormActive() || !(player instanceof Knuckles)
                || (preZeroGroundSpeed & 0xFFFF) < 0x480) {
            return false;
        }
        LevelManager levelManager = player.currentLevelManagerIfAvailable();
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager != null) {
            objectManager.poweredAttacks().apply(player);
        }
        wallQuake.trigger();
        return true;
    }

    public boolean triggerHyperKnucklesWallImpact(int preZeroGroundSpeed) {
        return triggerPoweredWallImpact(preZeroGroundSpeed);
    }

    public void applyHyperKnucklesWallQuake(com.openggf.camera.Camera camera) {
        wallQuake.updateCopiedCamera(camera);
    }

    public HyperFormTrailSample currentTrailSample(int levelFrameCounter) {
        boolean trailActive = endingSceneForm
                ? endingReunionForm && isSuper() && player instanceof Knuckles
                : isHyperFormActive();
        if (!trailActive || player instanceof Tails) return null;
        return HyperFormTrailSample.sample(player, levelFrameCounter);
    }

    private HyperSonicStarsObjectInstance ensureHyperSonicStars(ObjectManager objectManager) {
        if (objectManager == null || player instanceof Knuckles || player instanceof Tails) {
            return null;
        }
        for (var object : objectManager.getActiveObjects()) {
            if (object instanceof HyperSonicStarsObjectInstance stars && stars.isBoundTo(player)
                    && !stars.isDestroyed()) {
                return stars;
            }
        }
        HyperSonicStarsObjectInstance stars = new HyperSonicStarsObjectInstance(player);
        // The host reserves its own invincibility slot. Borrowed stars can belong to any teammate.
        boolean nativeEffects = CrossGameFeatureInternalAccess.movesFor(player) == null;
        if (nativeEffects && SuperStateInternalAccess.isTeamFormMember(this)) {
            int slot = freeTeamEffectSlot(objectManager);
            if (slot >= 0) {
                ObjectLifetimeOps.addDynamicAtReservedSlot(objectManager, stars, slot);
                return stars.isDestroyed() ? null : stars;
            }
        } else if (nativeEffects && player.getPowerUpSpawner() != null) {
            player.getPowerUpSpawner().registerObject(stars);
            return stars.isDestroyed() ? null : stars;
        }
        return objectManager.createDynamicObject(() -> stars);
    }

    /** Whether the VInt_8 Hyper flash branch (or its palette restore) is live for this V-int's palette upload. */
    boolean hyperFlashStateLive() {
        return hyperFlashFrames > 0 || hyperFlashRestorePending;
    }

    void onPaletteUploadVInt() {
        if (hyperFlashFrames > 0) {
            uploadHyperFlashPalette();
            hyperFlashFrames--;
            hyperFlashRestorePending = hyperFlashFrames == 0;
            return;
        }
        if (hyperFlashRestorePending && uploadCurrentPalette()) {
            hyperFlashRestorePending = false;
        }
    }

    private void uploadHyperFlashPalette() {
        LevelManager levelManager = GameServices.levelOrNull();
        Level level = levelManager != null ? levelManager.getCurrentLevel() : null;
        if (level == null) {
            return;
        }
        for (int line = 0; line < level.getPaletteCount(); line++) {
            Palette palette = buildHyperFlashUpload(level.getPalette(line), line);
            GameServices.graphics().cachePaletteTexture(palette, line);
        }
    }

    private boolean uploadCurrentPalette() {
        LevelManager levelManager = GameServices.levelOrNull();
        Level level = levelManager != null ? levelManager.getCurrentLevel() : null;
        if (level == null) {
            return false;
        }
        for (int line = 0; line < level.getPaletteCount(); line++) {
            GameServices.graphics().cachePaletteTexture(level.getPalette(line), line);
        }
        return true;
    }

    static Palette buildHyperFlashUpload(Palette livePalette, int paletteLine) {
        Palette upload = livePalette.deepCopy();
        for (int color = 0; color < Palette.PALETTE_SIZE; color++) {
            // VInt_8 fills CRAM colors 0-31, preserves global color 32 as
            // black, then fills colors 33-63. Color 32 is line 2 color 0.
            byte component = (byte) (paletteLine == 2 && color == 0 ? 0 : 0xFF);
            upload.setColor(color, new Palette.Color(component, component, component));
        }
        return upload;
    }


    @Override
    public void renderPoweredTrail() {
        HyperFormTrailRenderer.draw(player, this);
    }

    @Override
    protected boolean passesGameSpecificTransformGates() {
        if (player instanceof Tails) {
            return isFormLeadTails();
        }
        if (player instanceof Knuckles) {
            return true;
        }
        ShieldType shield = player.getShieldType();
        boolean elementalShield = shield == ShieldType.FIRE
                || shield == ShieldType.LIGHTNING
                || shield == ShieldType.BUBBLE;
        return !elementalShield && player.getInvincibleFrames() <= 0;
    }

    @Override
    protected PhysicsProfile getSuperProfile() {
        // S3K Super Tails: max=$800, accel=$18, decel=$C0 (sonic3k.asm:26365-26367)
        // S3K Super Sonic: max=$A00, accel=$30, decel=$100 (sonic3k.asm:22120-22122)
        if (player instanceof Tails) {
            return PhysicsProfile.SONIC_3K_SUPER_TAILS;
        }
        if (player instanceof Knuckles) {
            return PhysicsProfile.SONIC_3K_SUPER_KNUCKLES;
        }
        return PhysicsProfile.SONIC_3K_SUPER_SONIC;
    }

    @Override
    protected PhysicsProfile getNormalProfile() {
        // On revert, use canonical "reset" values — NOT init (Character_Speeds) values.
        // ROM: speed shoes expire code sets $600/$C/$80 for all characters.
        if (player instanceof Tails) {
            return PhysicsProfile.SONIC_2_TAILS;
        }
        if (player instanceof Knuckles) {
            return PhysicsProfile.SONIC_3K_KNUCKLES;
        }
        return PhysicsProfile.SONIC_2_SONIC;
    }

    @Override
    public boolean usesPlayerSlotTransformationLock() {
        // Sonic_Transform, Tails_Transform, and Knux_Transform write $81
        // (sonic3k.asm:23521-23527,28712-28718,32631-32636).
        // The player has entered movement already, but TouchResponse reads
        // the high control bit at the end of that same dispatch.
        return !endingSceneForm && !doomsdayForm;
    }

    @Override
    protected void onTransformationStarted() {
        endingSceneForm = false;
        endingReunionForm = false;
        endingRescueRevertMappingsPending = false;
        doomsdayForm = doomsdayActivation;
        if (doomsdayActivation) {
            // Native flight always enters as Super Sonic. Heroes retains each flyer’s own tier.
            activeFormTier = SuperStateInternalAccess.isTeamFormMember(this) ? getEligibleFormTier() : S3kFormTier.SUPER;
            if (activeFormTier == S3kFormTier.NORMAL) activeFormTier = S3kFormTier.SUPER;
        } else {
            activeFormTier = debugFormActivation ? getDebugFormTier() : getEligibleFormTier();
        }
        if (usesSonicFormPresentation() && !doomsdayForm) {
            // Sonic_Transform (sonic3k.asm:23521-23539) writes the animation
            // byte and mappings immediately. A curled landing can replace
            // that byte in Player_TouchFloor (sonic3k.asm:24375-24388)
            // before Animate_Sonic (sonic3k.asm:24773-24791) reads it.
            player.setForcedAnimationId(-1);
            player.setAnimationId(getTransformationAnimationId());
            installPoweredMappingPresentation();
        } else if (player instanceof Knuckles && !doomsdayForm) {
            // Knux_Transform (sonic3k.asm:32631-32636) also writes only the
            // plain anim byte. Knux_Stand_Freespace (sonic3k.asm:30698-30713)
            // then reaches SonicKnux_DoLevelCollision, and a curled landing's
            // Knux_TouchFloor (sonic3k.asm:32869-32879) stores anim 0 over $1F
            // in the same pass; object_control $81 then keeps that Walk byte.
            player.setForcedAnimationId(-1);
            player.setAnimationId(getTransformationAnimationId());
        }
        if (activeFormTier == S3kFormTier.HYPER && !(player instanceof Knuckles)) {
            LevelManager levelManager = player.currentLevelManagerIfAvailable();
            ensureHyperSonicStars(levelManager != null ? levelManager.getObjectManager() : null);
        }
        if (activeFormTier == S3kFormTier.SUPER_TAILS && player instanceof Tails) {
            if (BorrowedSuperTails.usesEarlierSheet(player)) resetFlickyPalette();
            LevelManager levelManager = player.currentLevelManagerIfAvailable();
            ObjectManager objectManager =
                    levelManager != null ? levelManager.getObjectManager() : null;
            if (objectManager != null) {
                ensureSuperTailsFlickies(objectManager);
            } else if (player.getPowerUpSpawner() != null) {
                player.getPowerUpSpawner().registerObject(
                        new SuperTailsFlickyFlockObjectInstance(player));
            }
        }
        // A new transformation can interrupt the previous fade back to normal.
        // Only a finished fade leaves the surface and underwater colours safe to save.
        if (paletteState == 0) {
            captureNormalPalette();
        }
        // Sonic_Transform leaves Palette_frame intact, including the residue
        // from a previous fade-out (sonic3k.asm:23521-23539).
        int initialPaletteFrame = usesSonicFormPresentation() && !doomsdayForm ? paletteFrame : 0;
        configurePaletteForActiveTier();
        // Sonic_Transform, Tails_Transform, Knux_Transform and loc_8160A all write
        // Super_palette_status = 1 and Palette_timer = $F (sonic3k.asm:23522-23524,
        // 28673-28674, 32592-32593, 173302-173303).
        paletteState = 1;
        paletteFrame = initialPaletteFrame;
        paletteTimer = TRANSFORM_PALETTE_TIMER;
        superTailsCompanionPaletteFrame = 0;
        // The non-Sonic fade-in branch leaves Palette_timer at one before
        // NormalTails falls through to the shared Super-Sonic cycle.
        superTailsCompanionPaletteTimer = 1;
        if (doomsdayActivation) {
            // loc_8160A: "This is not the normal Super transformation SFX".
            if (!player.isCpuControlled()) playDoomsdaySfx();
            return;
        }
        try {
            CrossGameFeatureInternalAccess.playTransformationSound(player,
                    CrossGameFeatureInternalAccess.movesFor(player), Sonic3kSfx.SUPER_TRANSFORM.id);
        } catch (IllegalStateException | UncheckedIOException failure) {
            LOGGER.fine("Could not play transformation SFX: " + failure.getMessage());
        }
    }

    private void playDoomsdaySfx() {
        try {
            GameServices.audio().playSfx(Sonic3kSfx.WHISTLE.id);
        } catch (Exception e) {
            LOGGER.fine("Could not play Doomsday transformation SFX: " + e.getMessage());
        }
    }

    private S3kFormTier getDebugFormTier() {
        if (com.openggf.game.internal.HostedSuperForm.forPlayer(player) != null) {
            return S3kFormTier.SUPER;
        }
        if (player instanceof Tails) {
            return isMainPlayerTails() ? S3kFormTier.SUPER_TAILS : S3kFormTier.NORMAL;
        }
        return S3kFormTier.HYPER;
    }

    SuperTailsFlickyFlockObjectInstance ensureSuperTailsFlickies(
            ObjectManager objectManager) {
        if (objectManager == null || !isMainPlayerTails()) {
            return null;
        }
        for (var object : objectManager.getActiveObjects()) {
            if (object instanceof SuperTailsFlickyFlockObjectInstance flickies
                    && flickies.isBoundTo(player) && !flickies.isDestroyed()) {
                return flickies;
            }
        }
        return objectManager.createDynamicObject(() -> {
            var flock = new SuperTailsFlickyFlockObjectInstance(player);
            // Tails_Transform starts the four birds at Invincibility_stars.
            // sonic3k.asm:28713-28719; sonic3k.constants.asm:310-330.
            // A foreign host uses this slot for ordinary objects.
            if (CrossGameFeatureInternalAccess.movesFor(player) == null) {
                int slot = SuperStateInternalAccess.isTeamFormMember(this) ? freeTeamEffectSlot(objectManager) : 102;
                if (slot >= 0) flock.setSlotIndex(slot);
            }
            return flock;
        });
    }

    // Sonic_Transform and Tails_Transform write the same four slots on
    // cartridge (sonic3k.asm:23532,28719). Heroes can have both effects at
    // once. Give each aggregate a separate dispatch in that block so neither
    // overwrites the other. Extra team members use normal dynamic admission.
    private static int freeTeamEffectSlot(ObjectManager objects) {
        for (int slot = 102; slot < 106; slot++) {
            if (objects.objectIdInSlot(slot) < 0) return slot;
        }
        return -1;
    }

    private boolean isMainPlayerTails() {
        return player instanceof Tails && isFormLeadTails();
    }

    /**
     * Tails_Test_For_Flight reaches Tails_Transform only with Player_mode 2, Tails alone
     * (sonic3k.asm:28669-28678). Heroes mode is an engine feature divergence: a switchable team
     * member keeps its own form rules wherever it stands, so Tails with the Super Emeralds becomes
     * Super Tails whoever leads.
     */
    private boolean isFormLeadTails() {
        return GameServices.sprites().getMainPlayable() == player
                || SuperStateInternalAccess.isTeamFormMember(this);
    }

    /**
     * {@code SuperHyper_PalCycle}'s fading branch (sonic3k.asm:4640-4692), the pass that releases
     * {@code object_control}. {@code Palette_timer} counts down from {@code $F}; each expiry reloads
     * it with 1. Tails and Knuckles (Player_mode 2 and 3) finish on the first expiry. Sonic applies
     * one {@code PalCycle_SuperSonic} fade frame per expiry and finishes on the one that brings
     * {@code Palette_frame} to at least {@code $24}. Native Sonic's fade runs from the level's
     * AnPal phase. The player tick still serves controllers outside that phase.
     */
    @Override
    protected boolean updateTransformationAnimation() {
        if (doomsdayForm || levelTransformationPalettePhase() != null) return false;
        transformationPaletteAdvancedThisFrame = true;
        return advanceTransformationPalette();
    }

    @Override
    public boolean advanceTransformationPalette() {
        if (!usesSonicFormPresentation()) {
            paletteTimer--;
            if (paletteTimer >= 0) {
                return false;
            }
            paletteTimer = 1;
            applyPaletteFrame(paletteFrame);
            advanceActivePaletteFrame();
            return true;
        }
        updatePaletteFade();
        return paletteState == -1;
    }

    @Override
    protected void onSuperActivated() {
        paletteState = -1;
        // SuperHyper_PalCycle_FadeIn leaves Sonic's incremented cursor and
        // timer intact for the first active cycle (sonic3k.asm:4657-4672).
        if (!usesSonicFormPresentation() && !doomsdayForm) {
            paletteTimer = activeCycleTimer;
        }
        // Play invincibility music (S3K Super Sonic uses mus_Invincibility).
        // loc_8160A does not call Sonic_Transform, so a Doomsday form keeps mus_DDZ.
        if (!doomsdayForm && com.openggf.game.internal.HostedSuperForm.prepareMusic(player)) {
            var source = CrossGameFeatureInternalAccess.movesFor(player);
            try {
                if (source == null) GameServices.audio().playMusic(GameMusic.SUPER);
                else GameServices.audio().playDonorMusic(source.getDonorGameId(), GameMusic.SUPER);
            } catch (IllegalStateException | UncheckedIOException failure) {
                LOGGER.fine("Could not play Super Sonic music: " + failure.getMessage());
            }
        }
        player.setInvincibleFrames(0);
        installPoweredMappingPresentation();
        player.setShieldVisible(false);
        LOGGER.info("Super Sonic activated (S3K)");
    }

    @Override
    protected void updateSuperPalette() {
        if (transformationPaletteAdvancedThisFrame) {
            transformationPaletteAdvancedThisFrame = false;
            return;
        }
        if (doomsdayForm) return; // AnPal_Load already handled this cycle.
        var paletteRegistry = GameServices.paletteOwnershipRegistryOrNull();
        if (paletteRegistry != null && paletteRegistry.isPaletteRotationDisabled()) {
            return;
        }
        if (paletteState != -1) return;

        updateActivePaletteCycle();
        if (activeFormTier == S3kFormTier.SUPER_TAILS) {
            updateSuperTailsCompanionPaletteCycle();
        }
    }

    private void updateActivePaletteCycle() {
        paletteTimer--;
        if (paletteTimer >= 0) return;

        int frameOffset = paletteFrame;
        applyPaletteFrame(frameOffset);
        paletteTimer = activeCycleTimer;
        advanceActivePaletteFrame();
    }

    private void resetFlickyPalette() {
        applyFlickyPalette(0);
        if (BorrowedSuperTails.usesEarlierSheet(player)) {
            BorrowedSuperTails.applyFurFrame(player, superTailsPaletteData, 0);
        }
    }

    private void applyFlickyPalette(int offset) {
        if (BorrowedSuperTails.usesEarlierSheet(player)) {
            BorrowedSuperTails.applyFlickyFrame(player, romReader, paletteData, offset, this::sonicUnderwaterPaletteTable);
        } else {
            applyPaletteFrameData(paletteData, offset, new int[] {2, 3, 4}, true);
        }
    }

    private void updateSuperTailsCompanionPaletteCycle() {
        superTailsCompanionPaletteTimer--;
        if (superTailsCompanionPaletteTimer >= 0) {
            return;
        }
        applyFlickyPalette(superTailsCompanionPaletteFrame);
        superTailsCompanionPaletteTimer = 6;
        superTailsCompanionPaletteFrame += BYTES_PER_FRAME;
        if (superTailsCompanionPaletteFrame >= CYCLE_WRAP_OFFSET) {
            superTailsCompanionPaletteFrame = FADE_COMPLETE_OFFSET;
        }
    }

    private SpriteAnimationSet effectiveSuperAnimSet() {
        if (superAnimSet == null) {
            return null;
        }
        if (!CrossGameFeatureInternalAccess.donatedArt(player)) {
            return superAnimSet;
        }
        if (normalAnimSet == null && player != null && getState() != com.openggf.sprites.playable.SuperState.SUPER) {
            normalAnimSet = player.getAnimationSet();
        }
        return CrossGameFeatureInternalAccess.adaptSuperAnimationSet(
                player != null ? player.currentCrossGameFeatures() : GameServices.crossGameFeatures(),
                superAnimSet, normalAnimSet);
    }

    @Override
    public boolean preservesActiveObjectControl() {
        // SonicKnux_SuperHyper.revertToNormal resets the form, mappings,
        // animation history and speed profile (sonic3k.asm:23650-23676).
        // A capsule's Set_PlayerEndingPose still owns object_control until
        // the level event calls Restore_PlayerControl.
        return true;
    }

    @Override
    public boolean preservesCurrentAnimation() {
        // SonicKnux_SuperHyper.revertToNormal writes prev_anim only
        // (sonic3k.asm:23650-23664). The current ability still owns anim,
        // including a glide broken by a hit in the previous player slot.
        return true;
    }

    @Override
    protected void onRevertStarted() {
        boolean sonicRevert = usesSonicFormPresentation();
        paletteState = sonicRevert ? 2 : 0;
        paletteFrame = FADE_COMPLETE_OFFSET - BYTES_PER_FRAME;
        paletteTimer = 3;
        // SonicKnux_SuperHyper.revertToNormal (sonic3k.asm:23650-23666)
        // writes prev_anim before the ordinary animation dispatch.
        player.publishRunAsPreviousAnimation();
        // ROM: move.b #1,invincibility_timer(a0). Besides the one-frame grace
        // period, this is how SonicKnux_SuperHyper.revertToNormal restores the
        // zone music: it plays none itself and lets Sonic_ChkInvin re-issue
        // Current_music when the timer expires.
        // Sonic_ChkInvin decrements it only when Level_frame_counter & 7 is zero, so protection
        // lasts until that boundary (PowerUpRules.invincibilityTimerDecimation).
        player.setInvincibleFrames(1);
        if (normalAnimSet != null) {
            player.setAnimationSet(normalAnimSet);
        }
        // Restore normal sprite renderer
        if (normalRenderer != null) {
            player.setSpriteRenderer(normalRenderer);
        }
        if (!sonicRevert) {
            applyNonSonicRevertPalette();
            // The saved palette remains the terminal authority for modded
            // character palettes; canonical S3K values equal the ROM frames.
            restoreNormalPalette();
        }
        player.setShieldVisible(true);
        // SonicKnux_SuperHyper .revertToNormal also stores -1 in Player_prev_frame; Tails' revert does not.
        if (!(player instanceof com.openggf.sprites.playable.Tails)) {
            var level = player.currentLevelManagerIfAvailable();
            var objects = level != null ? level.getObjectManager() : null;
            if (objects != null && objects.getObjectServices().runtimeArtCoordinator()
                    instanceof com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator art) {
                art.vintDmaLedger().forcePlayerOneReload();
            }
        }
        LOGGER.info("Super Sonic deactivated (S3K)");
        activeFormTier = S3kFormTier.NORMAL;
    }

    private void applyNonSonicRevertPalette() {
        if (player instanceof Tails) {
            applyPaletteFrameData(superTailsPaletteData, 0, activePaletteColorIndices(), false);
            resetFlickyPalette();
        } else if (player instanceof Knuckles) {
            applyPaletteFrameData(superKnucklesRevertPaletteData, 0,
                    new int[] {2, 3, 4}, false);
        }
    }

    /**
     * Returns the exact ROM words consumed by the non-Sonic revert branch.
     * Tails applies its normal-color frame followed by the companion Flicky
     * frame; Knuckles applies the dedicated revert frame.
     */
    int[] nonSonicRevertWordsForTest() {
        if (player instanceof Tails) {
            int[] tailsWords = paletteWords(superTailsPaletteData, 0);
            int[] companionWords = paletteWords(paletteData, 0);
            int[] words = new int[tailsWords.length + companionWords.length];
            System.arraycopy(tailsWords, 0, words, 0, tailsWords.length);
            System.arraycopy(companionWords, 0, words, tailsWords.length,
                    companionWords.length);
            return words;
        }
        if (player instanceof Knuckles) {
            return paletteWords(superKnucklesRevertPaletteData, 0);
        }
        return new int[0];
    }

    private static int[] paletteWords(byte[] source, int frameOffset) {
        if (source == null || frameOffset < 0
                || frameOffset + BYTES_PER_FRAME > source.length) {
            return new int[0];
        }
        int[] words = new int[COLORS_PER_FRAME];
        for (int i = 0; i < words.length; i++) {
            int offset = frameOffset + i * 2;
            words[i] = ((source[offset] & 0xFF) << 8) | (source[offset + 1] & 0xFF);
        }
        return words;
    }

    private void ensurePoweredPatternBank() {
        PlayerSpriteRenderer normal = normalRenderer != null ? normalRenderer : player.getSpriteRenderer();
        var privateBanks = com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS;
        if (superArtSet != null && com.openggf.sprites.render.SharedPlayableArt.isShared(normal)) {
            // A follower drawing shared art draws the Super art from the same resident tiles
            // when they are already there (Super Sonic's art is Sonic's); otherwise it takes
            // a private bank below, as before followers shared art.
            if (com.openggf.sprites.render.SharedPlayableArt.samePool(normal, superRenderer)) return;
            PlayerSpriteRenderer derived = com.openggf.sprites.render.SharedPlayableArt.derive(normal, superArtSet);
            if (derived != null) {
                superRenderer = derived;
                superRenderer.setRenderContext(normal.getRenderContext());
                return;
            }
        }
        if (superArtSet == null || normal == null
                || !privateBanks.contains(normal.patternBankBase())
                || privateBanks.contains(superRenderer.patternBankBase())
                        && !com.openggf.sprites.render.SharedPlayableArt.isShared(superRenderer)) {
            return;
        }
        // Native Player_1 keeps ArtTile_Player_1 (0x680), including its Hyper trail.
        // Additional owners need their own full Super bank: its 33 tiles cannot
        // reuse a normal Sonic allocation, whose ROM DPLCs require only 29.
        int base = GameServices.level().reserveSidekickPatternBank(superArtSet.bankSize());
        var privateArt = new SpriteArtSet(superArtSet.artTiles(), superArtSet.mappingFrames(),
                superArtSet.dplcFrames(), superArtSet.paletteIndex(), base, superArtSet.frameDelay(),
                superArtSet.bankSize(), superArtSet.animationProfile(), superArtSet.animationSet());
        superRenderer = new PlayerSpriteRenderer(privateArt);
        if (SuperStateInternalAccess.hasOwnPaletteContext(this) && normal.getRenderContext() != null) {
            // A sidekick Sonic with its own palette context draws its Super art through the
            // context its Super palette cycle writes.
            superRenderer.setRenderContext(normal.getRenderContext());
        } else if (CrossGameFeatureInternalAccess.donatedArt(player)) {
            superRenderer.setRenderContext(player.currentCrossGameFeatures().getDonorRenderContext());
        }
    }

    /** A bound scene owns presentation before its first powered-flag writer runs. */
    protected boolean preservesScenePhysicsDuringRewind() { return false; }

    private void reconcileRewindPresentation(SuperState restoredState) {
        if (endingSceneForm || preservesScenePhysicsDuringRewind()) {
            // Player rewind already restored its captured physics scalars. The
            // scene binding and rescue flag writers never replace those values or release control.
            if (restoredState == SuperState.SUPER || restoredState == SuperState.TRANSFORMING
                    || endingRescueRevertMappingsPending) installPoweredMappingPresentation();
            else restoreNormalMappingPresentation();
            return;
        }
        boolean activeSuper = restoredState == SuperState.SUPER;
        reconcileRewindPhysicsAndAnimationProfile(activeSuper);
        boolean transforming = restoredState == SuperState.TRANSFORMING;
        if (transforming) {
            // The Super constants apply on the transformation frame.
            player.applyExternalPhysicsProfile(getSuperProfile());
        }
        if (activeSuper || transforming && !doomsdayForm && usesSonicFormPresentation()) {
            installPoweredMappingPresentation();
        } else {
            restoreNormalMappingPresentation();
        }
        player.setShieldVisible(!activeSuper);
    }

    private boolean usesSonicFormPresentation() {
        return !(player instanceof Tails) && !(player instanceof Knuckles);
    }

    private boolean teamTailsForm() {
        return player instanceof Tails && activeFormTier == S3kFormTier.SUPER
                && SuperStateInternalAccess.isTeamFormMember(this);
    }

    private void configurePaletteForActiveTier() {
        var paletteTier = teamTailsForm() ? S3kFormTier.SUPER_TAILS : activeFormTier;
        switch (paletteTier) {
            case SUPER -> {
                if (player instanceof Knuckles) {
                    activePaletteData = superKnucklesPaletteData;
                    activeCycleStart = 0;
                    activeCycleEnd = Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_FRAME_COUNT
                            * BYTES_PER_FRAME;
                    activeCycleTimer = 2;
                    activeWrapCycleTimer = 0xE;
                } else {
                    activePaletteData = paletteData;
                    activeCycleStart = FADE_COMPLETE_OFFSET;
                    // Keep the rewind cursor in host units, including during the six-step fade.
                    var donor = borrowedSonic == null ? null : borrowedSonic.presentation();
                    activeCycleEnd = donor == null ? CYCLE_WRAP_OFFSET : donor.endFrame() * BYTES_PER_FRAME;
                    activeCycleTimer = donor == null ? 6 : donor.timer();
                    activeWrapCycleTimer = activeCycleTimer;
                }
            }
            case HYPER -> {
                if (player instanceof Knuckles) {
                    activePaletteData = superKnucklesPaletteData;
                    activeCycleStart = 0;
                    activeCycleEnd = Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_FRAME_COUNT
                            * BYTES_PER_FRAME;
                    activeCycleTimer = 2;
                    activeWrapCycleTimer = 0xE;
                } else {
                    activePaletteData = hyperPaletteData;
                    activeCycleStart = 0;
                    activeCycleEnd = Sonic3kConstants.PAL_CYCLE_HYPER_SONIC_FRAME_COUNT
                            * BYTES_PER_FRAME;
                    activeCycleTimer = 4;
                    activeWrapCycleTimer = 4;
                }
            }
            case SUPER_TAILS -> {
                activePaletteData = superTailsPaletteData;
                activeCycleStart = 0;
                activeCycleEnd = Sonic3kConstants.PAL_CYCLE_SUPER_TAILS_FRAME_COUNT
                        * BYTES_PER_FRAME;
                activeCycleTimer = 0xB;
                activeWrapCycleTimer = 0xB;
            }
            case NORMAL -> {
                activePaletteData = paletteData;
                activeCycleStart = FADE_COMPLETE_OFFSET;
                activeCycleEnd = CYCLE_WRAP_OFFSET;
                activeCycleTimer = 6;
                activeWrapCycleTimer = 6;
            }
        }
        paletteFrame = activeCycleStart;
    }

    private void advanceActivePaletteFrame() {
        paletteFrame += BYTES_PER_FRAME;
        if (paletteFrame >= activeCycleEnd) {
            paletteFrame = activeCycleStart;
            paletteTimer = activeWrapCycleTimer;
        }
    }

    private static S3kFormTier formTierFromSnapshot(int ordinal) {
        S3kFormTier[] tiers = S3kFormTier.values();
        return ordinal >= 0 && ordinal < tiers.length ? tiers[ordinal] : S3kFormTier.NORMAL;
    }

    /**
     * Begin a palette fade-out from an external trigger (e.g. AIZ intro Knuckles hit).
     * Matches ROM: {@code move.b #2,(Super_palette_status)} + {@code move.w #$1E,(Palette_frame)}.
     *
     * @param startFrame byte offset into PalCycle_SuperSonic to start the backwards fade from
     */
    public void beginPaletteRevert(int startFrame) {
        // The intro turns only level line 0 gold. A player with a palette of their own still has
        // their normal colours here; the fade's last entry holds S3K Sonic's, in S3K's order.
        if (!recoloursLevelLine()) captureNormalPalette();
        paletteState = 2;
        paletteFrame = startFrame;
        paletteTimer = 3;
    }

    /** Whether this player's form colours go to level line 0 rather than to a palette of their own. */
    public boolean recoloursLevelLine() {
        PaletteTarget target = resolvePaletteTarget(SONIC_PALETTE_INDEX);
        return target != null && target.gpuLine() == SONIC_PALETTE_INDEX;
    }

    @Override
    protected void updatePostRevertEffects() {
        if (paletteState == 2) {
            updatePaletteFade();
        }
    }

    private void updatePaletteFade() {
        if (paletteState == 2) {
            advanceSonicPaletteRevert();
            if (paletteState == 0) {
                restoreNormalPalette();
            }
            return;
        }
        if (paletteState != 1 || --paletteTimer >= 0) return;

        paletteTimer = 1;
        int frameOffset = paletteFrame;
        paletteFrame += BYTES_PER_FRAME;
        if (paletteFrame >= FADE_COMPLETE_OFFSET) {
            paletteState = -1;
        }
        applyPaletteFrame(frameOffset, true);
    }

    private void applyPaletteFrame(int frameOffset) {
        applyPaletteFrame(frameOffset, false);
    }

    private void applyPaletteFrame(int frameOffset, boolean sonicFadeFrame) {
        byte[] source = sonicFadeFrame
                ? paletteData : activePaletteData;
        boolean useSonicUnderwaterTable = sonicFadeFrame
                || (usesSonicFormPresentation() && activeFormTier == S3kFormTier.SUPER);
        int romBase = 0;
        if (useSonicUnderwaterTable) {
            romBase = Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ADDR;
        } else if (usesSonicFormPresentation() && activeFormTier == S3kFormTier.HYPER) {
            romBase = Sonic3kConstants.PAL_CYCLE_HYPER_SONIC_ADDR;
        }
        applyPaletteFrameData(source, frameOffset, activePaletteColorIndices(),
                useSonicUnderwaterTable, romBase);
        if (source == superTailsPaletteData && BorrowedSuperTails.usesEarlierSheet(player)) {
            BorrowedSuperTails.applyFurFrame(player, superTailsPaletteData, frameOffset);
        }
    }

    private void applyPaletteFrameData(byte[] source, int frameOffset, int[] indices,
                                       boolean useSonicUnderwaterTable) {
        applyPaletteFrameData(source, frameOffset, indices, useSonicUnderwaterTable, 0);
    }

    private void applyPaletteFrameData(byte[] source, int frameOffset, int[] indices,
                                       boolean useSonicUnderwaterTable, int romBase) {
        byte[] patch = readPaletteFrame(source, frameOffset, romBase);
        if (patch == null) return;
        PaletteTarget target = resolvePaletteTarget(SONIC_PALETTE_INDEX);
        if (target == null) return;

        LevelManager levelManager = GameServices.levelOrNull();
        Level level = levelManager != null ? levelManager.getCurrentLevel() : null;
        applySurfacePalettePatch(target, level, patch, indices);
        applyUnderwaterPaletteFrameData(source, frameOffset, romBase, target.gpuLine(),
                levelManager, level, indices, useSonicUnderwaterTable);
    }

    private byte[] readPaletteFrame(byte[] source, int frameOffset, int romBase) {
        if (borrowedSonic != null && borrowedSonic.presentation() != null && source == paletteData) {
            byte[] donor = borrowedSonic.presentation().paletteFrame(frameOffset / BYTES_PER_FRAME);
            if (donor != null) return donor;
        }
        byte[] host = readHostPaletteFrame(source, frameOffset, romBase);
        return borrowedSonic != null && host != null ? BorrowedSuperSonic.expandHostRamp(host) : host;
    }

    private byte[] readHostPaletteFrame(byte[] source, int frameOffset, int romBase) {
        if (source == null || frameOffset < 0) return null;
        if (frameOffset + BYTES_PER_FRAME <= source.length) {
            byte[] patch = new byte[BYTES_PER_FRAME];
            System.arraycopy(source, frameOffset, patch, 0, patch.length);
            return patch;
        }
        // SuperHyper_PalCycle_SonicApply and _HyperSonicApply read from the
        // ROM base plus the retained cursor, even past the named table
        // (sonic3k.asm:4672-4692,4789-4802).
        int address = romBase + frameOffset;
        return romBase > 0 && romReader != null && address + BYTES_PER_FRAME <= romReader.size()
                ? romReader.slice(address, BYTES_PER_FRAME) : null;
    }

    private void applyUnderwaterPaletteFrameData(byte[] source, int frameOffset, int romBase, int gpuLine,
                                                 LevelManager levelManager, Level level,
                                                 int[] indices,
                                                 boolean useSonicUnderwaterTable) {
        if (borrowedSonic != null && player.getSpriteRenderer() != null) {
            // A donor with its own water row bypasses the GPU's derived surface tint.
            var context = player.getSpriteRenderer().getRenderContext();
            if (context != null && context.getUnderwaterPalette(0) instanceof Palette row) {
                SuperStateInternalAccess.bindTeamWater(this, row);
            }
        }
        var own = SuperStateInternalAccess.teamWater(this);
        if ((gpuLine != SONIC_PALETTE_INDEX && own == null) || levelManager == null || level == null) return;
        WaterSystem water = GameServices.waterOrNull();
        if (water == null) {
            return;
        }
        int zone = levelManager.getFeatureZoneId();
        int act = levelManager.getFeatureActId();
        if (!water.hasWater(zone, act)) return;
        // A borrowed controller reads its own ROM. Host table addresses only apply
        // when that ROM also owns the stage. Otherwise mirror the selected cycle.
        if (useSonicUnderwaterTable && CrossGameFeatureInternalAccess.movesFor(player) == null) {
            var waterData = GameServices.module().getWaterDataProvider();
            int waterBase = waterData != null ? waterData.getUnderwaterSuperPaletteCycleAddress(zone, act) : 0;
            source = sonicUnderwaterPaletteTable(waterBase);
            if (waterBase > 0) {
                romBase = waterBase;
            }
        }
        byte[] patch = readPaletteFrame(source, frameOffset, romBase);
        if (patch == null) return;
        for (int i = 0; i < indices.length; i++) {
            if (own != null) {
                own.current().getColor(indices[i]).fromSegaFormat(patch, i * 2);
                continue;
            }
            byte[] word = {patch[i * 2], patch[i * 2 + 1]};
            S3kPaletteWriteSupport.applyUnderwaterContiguousPatch(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics(),
                    S3kPaletteOwners.SUPER_PALETTE, S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    SONIC_PALETTE_INDEX, indices[i], word);
        }
    }

    /**
     * Returns the underwater cycle table for the zone/act, falling back to the
     * surface table when the zone declares no underwater variant.
     */
    private byte[] underwaterPaletteTable(int zone, int act, boolean sonicFadeFrame) {
        if (sonicFadeFrame && usesSonicFormPresentation()) {
            // Sonic and Hyper Sonic share the six-frame transformation fade.
        } else if (activeFormTier == S3kFormTier.HYPER) {
            return activePaletteData;
        }
        if (!usesSonicFormPresentation()) {
            return activePaletteData;
        }
        var waterData = GameServices.module().getWaterDataProvider();
        int addr = waterData != null
                ? waterData.getUnderwaterSuperPaletteCycleAddress(zone, act)
                : 0;
        if (addr <= 0 || romReader == null) {
            return paletteData;
        }
        return underwaterPaletteData.computeIfAbsent(addr, address -> {
            int len = Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_COUNT
                    * Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_SIZE;
            if (address + len > romReader.size()) {
                LOGGER.warning("S3K underwater Super Sonic palette data not available at ROM address 0x"
                        + Integer.toHexString(address));
                return paletteData;
            }
            return romReader.slice(address, len);
        });
    }

    private byte[] sonicUnderwaterPaletteTable(int addr) {
        if (addr <= 0 || romReader == null) {
            return paletteData;
        }
        return underwaterPaletteData.computeIfAbsent(addr, address -> {
            int len = Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_COUNT
                    * Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_SIZE;
            if (address + len > romReader.size()) {
                return paletteData;
            }
            return romReader.slice(address, len);
        });
    }

    private void applySurfacePalettePatch(PaletteTarget target, Level level, byte[] patch) {
        applySurfacePalettePatch(target, level, patch, activePaletteColorIndices());
    }

    private void applySurfacePalettePatch(PaletteTarget target, Level level, byte[] patch,
                                          int[] indices) {
        for (int i = 0; i < indices.length; i++) {
            byte[] word = {patch[i * 2], patch[i * 2 + 1]};
            S3kPaletteWriteSupport.applyContiguousPatchToPalette(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics(),
                    target.palette(), target.gpuLine(), S3kPaletteOwners.SUPER_PALETTE,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE, indices[i], word);
        }
    }

    private int[] activePaletteColorIndices() {
        if (borrowedSonic != null) return new int[] {2, 3, 4, 5};
        // Both Tails sheets share the brown shade. S2 uses 8 and 9 for greys.
        if (BorrowedSuperTails.usesEarlierSheet(player)) return new int[] {14, 15, 11};
        return player instanceof Tails ? new int[] {8, 9, 11} : new int[] {2, 3, 4};
    }

    java.util.List<Integer> activePaletteColorIndicesForTest() {
        return java.util.Arrays.stream(activePaletteColorIndices()).boxed().toList();
    }

    int activePaletteReloadForTest() {
        return activeCycleTimer;
    }

    int activePaletteWrapReloadForTest() {
        return activeWrapCycleTimer;
    }

    int activePaletteFrameCountForTest() {
        return (activeCycleEnd - activeCycleStart) / BYTES_PER_FRAME;
    }

    int superTailsCompanionPaletteFrameForTest() {
        return superTailsCompanionPaletteFrame;
    }

    int superTailsCompanionPaletteTimerForTest() {
        return superTailsCompanionPaletteTimer;
    }

    private static long packPalette(byte[] palette) {
        if (palette == null) {
            return -1L;
        }
        long packed = 0;
        for (byte value : palette) {
            packed = (packed << 8) | (value & 0xFFL);
        }
        return packed;
    }

    private byte[] unpackPalette(long packed) {
        if (packed == -1L) {
            return null;
        }
        byte[] palette = new byte[activePaletteColorIndices().length * 2];
        for (int i = palette.length - 1; i >= 0; i--) {
            palette[i] = (byte) packed;
            packed >>>= 8;
        }
        return palette;
    }

    private void captureNormalPalette() {
        PaletteTarget target = resolvePaletteTarget(SONIC_PALETTE_INDEX);
        if (target == null) {
            return;
        }
        int[] indices = activePaletteColorIndices();
        savedNormalPalette = new byte[indices.length * 2];
        for (int i = 0; i < indices.length; i++) {
            int word = com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(
                    target.palette().getColor(indices[i]));
            savedNormalPalette[i * 2] = (byte) (word >>> 8);
            savedNormalPalette[i * 2 + 1] = (byte) word;
        }
        captureNormalUnderwaterPalette(indices);
    }

    private void restoreNormalPalette() {
        if (savedNormalPalette == null) {
            return;
        }
        PaletteTarget target = resolvePaletteTarget(SONIC_PALETTE_INDEX);
        if (target == null) {
            return;
        }
        LevelManager levelManager = GameServices.levelOrNull();
        Level level = levelManager != null ? levelManager.getCurrentLevel() : null;
        int[] indices = activePaletteColorIndices();
        for (int i = 0; i < indices.length; i++) {
            byte[] word = {savedNormalPalette[i * 2], savedNormalPalette[i * 2 + 1]};
            S3kPaletteWriteSupport.applyContiguousPatchToPalette(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics(),
                    target.palette(), target.gpuLine(), S3kPaletteOwners.SUPER_PALETTE,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE, indices[i], word);
        }
        // A native body can revert between frames. Publish the final level-row
        // writes before the next beginFrame clears them, even without a draw.
        if (target.gpuLine() == SONIC_PALETTE_INDEX && BorrowedSuperTails.usesEarlierSheet(player)) {
            S3kPaletteWriteSupport.resolvePendingWritesNow(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics());
        }
        var own = SuperStateInternalAccess.teamWater(this);
        if (own != null) {
            for (int index : indices) own.restore(index);
        } else if (target.gpuLine() == SONIC_PALETTE_INDEX) {
            if (usesSonicFormPresentation()) {
                restoreNormalUnderwaterSonicPalette(levelManager, level);
            } else {
                restoreSavedNormalUnderwaterPalette(levelManager, level, indices);
            }
        }
        // Private rows are written directly. A host without a palette cycler
        // resolves level rows only on draw, so skipping this last fade frame
        // would lose the team's restore at the next beginFrame().
        if (target.gpuLine() == SONIC_PALETTE_INDEX && SuperStateInternalAccess.isTeamFormMember(this)) {
            S3kPaletteWriteSupport.resolvePendingWritesNow(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics());
        }
    }

    private void captureNormalUnderwaterPalette(int[] indices) {
        LevelManager levelManager = GameServices.levelOrNull();
        Level level = levelManager != null ? levelManager.getCurrentLevel() : null;
        WaterSystem water = GameServices.waterOrNull();
        if (level == null || water == null) {
            return;
        }
        Palette[] palettes = water.getUnderwaterPalette(level.getZoneIndex(), levelManager.getCurrentAct());
        if (palettes == null || palettes.length == 0 || palettes[0] == null) {
            return;
        }
        savedNormalUnderwaterPalette = new byte[indices.length * 2];
        for (int i = 0; i < indices.length; i++) {
            int word = com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(
                    palettes[0].getColor(indices[i]));
            savedNormalUnderwaterPalette[i * 2] = (byte) (word >>> 8);
            savedNormalUnderwaterPalette[i * 2 + 1] = (byte) word;
        }
    }

    private void restoreSavedNormalUnderwaterPalette(LevelManager levelManager, Level level, int[] indices) {
        if (savedNormalUnderwaterPalette == null || levelManager == null || level == null) {
            return;
        }
        for (int i = 0; i < indices.length; i++) {
            byte[] word = {
                    savedNormalUnderwaterPalette[i * 2],
                    savedNormalUnderwaterPalette[i * 2 + 1]
            };
            S3kPaletteWriteSupport.applyUnderwaterContiguousPatch(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics(),
                    S3kPaletteOwners.SUPER_PALETTE, S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    SONIC_PALETTE_INDEX, indices[i], word);
        }
    }

    private void restoreNormalUnderwaterSonicPalette(LevelManager levelManager, Level level) {
        if (!usesSonicFormPresentation() || levelManager == null || level == null || romReader == null) {
            return;
        }
        WaterSystem water = GameServices.waterOrNull();
        if (water == null || !water.hasWater(level.getZoneIndex(), levelManager.getCurrentAct())) {
            return;
        }
        var waterData = GameServices.module().getWaterDataProvider();
        int address = waterData != null
                ? waterData.getUnderwaterSuperPaletteCycleAddress(
                        level.getZoneIndex(), levelManager.getCurrentAct())
                : 0;
        byte[] patch = address > 0 && address + BYTES_PER_FRAME <= romReader.size()
                ? romReader.slice(address, BYTES_PER_FRAME)
                : paletteData != null ? java.util.Arrays.copyOf(paletteData, BYTES_PER_FRAME) : null;
        if (patch != null) {
            S3kPaletteWriteSupport.applyUnderwaterContiguousPatch(
                    GameServices.paletteOwnershipRegistryOrNull(), level, GameServices.graphics(),
                    S3kPaletteOwners.SUPER_PALETTE, S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    SONIC_PALETTE_INDEX, FIRST_COLOR_INDEX, patch);
        }
    }

    private void restoreCharacterPresentationImmediately() {
        player.setSuperSonic(false);
        com.openggf.sprites.playable.ObjectControlState.none().applyTo(player);
        player.setForcedAnimationId(-1);
        player.applyExternalPhysicsProfile(getNormalProfile());
        if (normalAnimSet != null) {
            player.setAnimationSet(normalAnimSet);
        }
        if (normalRenderer != null) {
            player.setSpriteRenderer(normalRenderer);
        }
        player.setShieldVisible(true);
        if (player instanceof Tails) {
            resetFlickyPalette();
        }
        restoreNormalPalette();
        // No music here: this is a presentation-only lifecycle reset (death,
        // level restart), and the caller that reset the player owns what plays
        // next. The ROM's own revert path plays no music either.
    }
}
