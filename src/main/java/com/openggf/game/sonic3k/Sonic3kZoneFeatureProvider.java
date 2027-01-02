package com.openggf.game.sonic3k;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.render.AdvancedRenderFrameState;
import com.openggf.game.render.AdvancedRenderMode;
import com.openggf.game.render.AdvancedRenderModeContext;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.sonic3k.features.AizBattleshipRenderFeature;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.scroll.SwScrlMhz;
import com.openggf.game.sonic3k.scroll.SwScrlSsz;
import com.openggf.game.sonic3k.features.AizTransitionRenderFeature;
import com.openggf.game.sonic3k.render.HczBgHighPriorityForegroundOverlayEffect;
import com.openggf.game.sonic3k.render.HczWallChaseBgOverlayEffect;
import com.openggf.game.sonic3k.render.FbzBossPlaneRenderMode;
import com.openggf.game.sonic3k.render.DdzForegroundPlaneRenderMode;
import com.openggf.game.sonic3k.bonusstage.slots.S3kSlotMachinePanelAnimator;
import com.openggf.game.sonic3k.features.HCZWaterSkimHandler;
import com.openggf.game.sonic3k.features.HCZWaterTunnelHandler;
import com.openggf.game.sonic3k.objects.AizPlaneIntroInstance;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesAiz1Instance;
import com.openggf.game.sonic3k.render.IczBigSnowPileBackgroundEffect;
import com.openggf.game.sonic3k.render.LrzRockSpriteRenderer;
import com.openggf.game.sonic3k.render.IczBigSnowPilePriorityMaskEffect;
import com.openggf.game.sonic3k.runtime.AizZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.CnzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.HczZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.sonic3k.events.Sonic3kCNZEvents;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.scroll.M68KMath;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Zone feature provider for Sonic 3 &amp; Knuckles.
 * Handles AIZ intro ocean phase detection, title card suppression,
 * and other S3K-specific zone features.
 */
public class Sonic3kZoneFeatureProvider implements com.openggf.game.internal.BackgroundBuildProjectionSource, com.openggf.game.internal.BackgroundColumnProjectionSource, com.openggf.game.internal.LevelStartCameraPosition, com.openggf.game.internal.ForegroundVerticalScrollSplit, com.openggf.game.internal.ForegroundDescriptorOverride, com.openggf.game.internal.NativeArenaCameraFraming, com.openggf.game.internal.BackgroundColumnRemap, com.openggf.game.internal.BackgroundDescriptorOverride, ZoneFeatureProvider, com.openggf.game.internal.ZoneTumbleAnimationPolicy, com.openggf.game.internal.GroundWallResponsePolicy, com.openggf.level.render.PriorityBucketSpriteSource {

    @Override
    public int groundWallResponseAngle(int rotatedAngle) {
        // Both Sonic/Knuckles loc_1137E and Tails loc_14BA8 decrement a negative
        // byte angle in SOZ before response rounding, after the wall probe.
        // sonic3k.asm:22764-22781,28014-28031. This can change the correction axis.
        int angle = rotatedAngle & 0xFF;
        return getFeatureZoneId() == Sonic3kZoneIds.ZONE_SOZ && (angle & 0x80) != 0
                ? (angle - 1) & 0xFF : angle;
    }

    @Override
    public void initializePositionedLevelStartCamera(Camera camera, AbstractPlayableSprite player,
                                                     int zone, int act,
                                                     com.openggf.game.session.LevelEntryProvenance provenance) {
        // Unknown pose provenance may describe a post-terrain or pre-spawn body.
        // Keep its existing camera; never infer ordering from coordinates or a manifest.
        if (!provenance.hasPostSpawnCameraOrigin()) return;
        // Get_LevelSizeStart loc_1BF74 (sonic3k.asm:38286-38316) precedes
        // SpawnLevelMainSprites loc_6B42 (sonic3k.asm:8415-8423). Only a declared
        // post-SpawnPlayers body authorizes undoing Tails-alone's later +4.
        boolean tails = com.openggf.game.CharacterKey.TAILS.equals(player.characterKey());
        if (tails && zone == Sonic3kZoneIds.ZONE_ICZ && act == 0 && !provenance.isReturn()) {
            Sonic3kLevelStartCamera.initializeIcz1Tails(camera);
            return;
        }
        int focusX = player.getCentreX();
        int focusY = player.getCentreY();
        if (provenance.isReturn()) {
            // Load_Starpost_Settings restores Saved_X/Y_pos into Player_1 and
            // loc_1BE46 focuses on that body (sonic3k.asm:38187-38194); only
            // Tails-alone's later SpawnPlayers +4 has to be undone.
            if (tails) focusY -= 4;
        } else {
            // Fresh entry: loc_1BE5E/loc_1BE7A (sonic3k.asm:38196-38227) focus on
            // the Sonic/Knux start-location entry (with the AIZ1 intro override),
            // before SpawnPlayers or any load-time object such as the DDZ
            // fly-in moves the body.
            int[] start = romStartLocation(zone, act);
            focusX = start[0];
            focusY = start[1];
        }
        Sonic3kLevelStartCamera.initialize(camera, focusX, focusY,
                com.openggf.game.CharacterKey.KNUCKLES.equals(player.characterKey()),
                zone, act, provenance.isReturn(), Sonic3kCartridgePolicy.isStandaloneSk());
    }

    private static int[] romStartLocation(int zone, int act) {
        if (!(GameServices.level().getGame()
                instanceof com.openggf.game.DynamicStartPositionProvider provider)) {
            throw new IllegalStateException("S3K level has no ROM start-location table");
        }
        try {
            int[] start = provider.getStartPosition(zone, act);
            if (start == null || start.length < 2) {
                throw new IllegalStateException(
                        "No ROM start location for zone " + zone + " act " + act);
            }
            return start;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Override
    public void initializeLevelStartCamera(Camera camera, AbstractPlayableSprite player,
                                           int zone, int act, boolean retainedPlayerStart) {
        if (!retainedPlayerStart && zone == Sonic3kZoneIds.ZONE_ICZ && act == 0
                && com.openggf.game.CharacterKey.TAILS.equals(player.characterKey())) {
            // loc_1BEC6 (sonic3k.asm:38228-38251) writes the alternate start,
            // y_pos=$1E0 (38243-38244). SpawnPlayers' loc_6B42 (8415-8422)
            // adds Tails-alone's four later, in the ordinary init step.
            com.openggf.sprites.NativePositionOps.writeXPosPreserveSubpixel(player, 0x3780);
            com.openggf.sprites.NativePositionOps.writeYPosPreserveSubpixel(player, 0x1E0);
            Sonic3kLevelStartCamera.initializeIcz1Tails(camera);
            return;
        }
        boolean standaloneSk = Sonic3kCartridgePolicy.isStandaloneSk();
        boolean knuckles = com.openggf.game.CharacterKey.KNUCKLES.equals(player.characterKey());
        Sonic3kLevelStartCamera.initialize(camera, player.getCentreX(), player.getCentreY(),
                knuckles, zone, act, retainedPlayerStart, standaloneSk);
        if (standaloneSk && zone == Sonic3kZoneIds.ZONE_MHZ && act == 0) {
            // MHZ1_ScreenInit / loc_54AE0 (sonic3k.asm:112215-112249).
            // This precedes initial placement, so the native Knuckles intro is
            // admitted in its real camera window rather than a locked-on window.
            camera.setMinX((short) 0x680);
            camera.setMinXTarget((short) 0x680);
            if (!retainedPlayerStart) {
                if (!knuckles) {
                    com.openggf.sprites.NativePositionOps.writeXPosPreserveSubpixel(player, 0x718);
                    com.openggf.sprites.NativePositionOps.writeYPosPreserveSubpixel(player, 0x62D);
                }
                camera.setX((short) (knuckles ? 0x560 : 0x680));
                camera.setY((short) (knuckles ? 0x948 : 0x5CD));
                camera.setXCopy(camera.getX());
                camera.setYCopy(camera.getY());
            } else if (knuckles && GameServices.level().getCheckpointState() != null
                    && GameServices.level().getCheckpointState().getLastCheckpointIndex() == 1) {
                camera.setX((short) 0x680);
                camera.setXCopy(camera.getX());
            }
        }
    }

    @Override public java.util.OptionalInt lockedNativeHorizontalCamera() {
        if (!GameServices.hasRuntime()
                || com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull())) return java.util.OptionalInt.empty();
        int zone = getFeatureZoneId();
        if (zone == Sonic3kZoneIds.ZONE_AIZ) {
            var state = getAizState();
            return state != null ? state.lockedNativeHorizontalCamera(GameServices.camera())
                    : java.util.OptionalInt.empty();
        }
        if (zone == Sonic3kZoneIds.ZONE_SSZ && GameServices.level().getFeatureActId() == 0) {
            return S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry())
                    .map(com.openggf.game.sonic3k.runtime.SszZoneRuntimeState::lockedNativeHorizontalCamera)
                    .orElse(java.util.OptionalInt.empty());
        }
        if (zone != Sonic3kZoneIds.ZONE_DEZ) return java.util.OptionalInt.empty();
        return S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry())
                .map(com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState::lockedNativeHorizontalCamera)
                .orElse(java.util.OptionalInt.empty());
    }

    @Override public int lockedNativeHorizontalReach() {
        return getFeatureZoneId() != Sonic3kZoneIds.ZONE_DEZ ? 0
                : S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry())
                .map(com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState::lockedNativeHorizontalReach).orElse(0);
    }

    /** Races and recordings keep the camera they ran with. */
    @Override public boolean easesToLockedHorizontalCamera() {
        return getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ
                && !com.openggf.game.session.GameplayRunRouting.usesPublishedEventGates(
                com.openggf.level.LevelFrameRuntimeAccess.enteringEncounter(GameServices.levelOrNull()));
    }

    @Override public boolean centerNativeArenaCamera() {
        if (!GameServices.hasRuntime()
                || com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull())) return false;
        int zone = getFeatureZoneId();
        if (zone == Sonic3kZoneIds.ZONE_LBZ && GameServices.level().getFeatureActId() == 1) {
            return S3kRuntimeStates.currentLbz(GameServices.zoneRuntimeRegistry())
                    .map(com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState::centerNativeArenaCamera)
                    .orElse(false);
        }
        if (zone == Sonic3kZoneIds.ZONE_MHZ) {
            return S3kRuntimeStates.currentMhz(GameServices.zoneRuntimeRegistry())
                    .map(com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState::centerNativeArenaCamera)
                    .orElse(false);
        }
        // Get_LevelSizeStart initializes the destination camera before InitLevelEvents
        // replaces the old runtime state. The native ROM has no viewport projection;
        // our widescreen inset belongs only to the current final arena, not a stale
        // DEZ runtime during DDZ/other loads (a negative DDZ start wraps at $8000).
        if (zone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA
                && GameServices.level().getFeatureActId() == 0
                && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState) return true;
        if (zone == Sonic3kZoneIds.ZONE_LRZ
                || (zone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && GameServices.level().getFeatureActId() == 0)) {
            return S3kRuntimeStates.currentLrz(GameServices.zoneRuntimeRegistry())
                    .map(LrzZoneRuntimeState::centerNativeArenaCamera).orElse(false);
        }
        if (zone == Sonic3kZoneIds.ZONE_SSZ) {
            return S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry())
                    .map(com.openggf.game.sonic3k.runtime.SszZoneRuntimeState::centerNativeArenaCamera).orElse(false);
        }
        return zone == Sonic3kZoneIds.ZONE_DEZ
                && S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry())
                    .map(com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState::centerNativeArenaCamera)
                    .orElse(false);
    }

    /**
     * The final DEZ arena draws its own widescreen margins: the planet extension
     * ({@link com.openggf.game.sonic3k.render.DezPlanetBackground}), the floor ring and the
     * robot's authored body. Its native camera bounds lock to the 320px window for most of
     * the fight, so the shared bounds mask would otherwise grey out that extension.
     */
    @Override public boolean ownsWidescreenMargins() {
        if (!GameServices.hasRuntime()) return false;
        // sub_82920 (sonic3k.asm:175104-175118) advances the bounds with
        // the flight controller. Plane A is a separate window on the boss
        // body (loc_596BC, sonic3k.asm:119013-119022). Clipping it
        // against the distant flight camera removes the entire machine
        // in ordinary play as well as in Boss Rush.
        if (getFeatureZoneId() == Sonic3kZoneIds.ZONE_DDZ
                && GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState flight
                && flight.controllerPresent()) return true;
        // The ending scenes fill a wider picture themselves until their closing art on black.
        if (com.openggf.game.sonic3k.ending.EndingWidePlanes.fillsPicture(GameServices.zoneRuntimeState())) return true;
        return getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA
                && GameServices.level().getFeatureActId() == 0
                && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState;
    }

    /** Only the events that carry both bounds along with the scrolling scene. */
    @Override public boolean nativeBoundsFollowAutoScroll() {
        if (!GameServices.hasRuntime()) return false;
        return switch (getFeatureZoneId()) {
            // AIZ2_DoShipLoop (sonic3k.asm:105251-105272) advances both limits
            // by four pixels and wraps them with the camera every $200 pixels.
            case Sonic3kZoneIds.ZONE_AIZ -> {
                AizZoneRuntimeState aiz = getAizState();
                yield aiz != null && aiz.isBattleshipAutoScrollActive();
            }
            case Sonic3kZoneIds.ZONE_MHZ -> GameServices.zoneRuntimeState() instanceof MhzZoneRuntimeState mhz
                    && mhz.isEndBossAutoScrollActive();
            // loc_59F3C advances both limits with the camera. Keep the checkpoint
            // delay and the final room's restored bounds outside this exception.
            case Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ -> getFeatureActId() == 0
                    && GameServices.zoneRuntimeState() instanceof LrzZoneRuntimeState lrz
                    && lrz.bossAct().autoscrollRoutine() >= 0 && GameServices.camera().getFrozen();
            default -> false;
        };
    }

    /**
     * Width of the raster being drawn. Gameplay uses its camera width, but trace capture keeps
     * the native 320px camera and widens only the raster to the camera's right.
     */
    private static int presentationWidth() {
        return Math.max(GameServices.camera().getWidth(),
                GameServices.configuration().getInt(com.openggf.configuration.SonicConfiguration.SCREEN_WIDTH_PIXELS));
    }

    /** Draw_TileColumn keeps $150 pixels of the band current behind its leading column. */
    private static final int DEZ_FINAL_BAND_DRAWN = 0x150;

    private static boolean dezFinalFloorLeft() {
        return com.openggf.level.LevelFrameRuntimeAccess.runwayFloorShown(GameServices.levelOrNull());
    }

    /**
     * End, as an offset from the native band's draw position, of the wide right margin whose
     * floor has not yet been drawn; 0 when there is none. The 512px ring also holds the left
     * margin, so the presented span stops short of it (528/800 keep the ring's own cells).
     */
    private static int dezFinalFloorAheadEnd(com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
        int width = presentationWidth();
        if (width <= 320 || !state.screenInitApplied()) return 0;
        var camera = GameServices.camera();
        int inset = NativeViewportFraming.inset(camera.getWidth());
        var level = GameServices.levelOrNull();
        // The step that starts a hosted exit moves the camera without drawing the band again.
        int nativeX = com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(level)
                ? NativeViewportFraming.nativeLeft(
                        com.openggf.level.LevelFrameRuntimeAccess.shownCameraX(level), camera.getWidth())
                : com.openggf.game.sonic3k.runtime.DezFinalCamera.nativeCopyX(camera);
        int nativeOffset = (nativeX - state.arenaPlane().drawnX()) & 0x1FF;
        // Visible right edge, and the first whole cell before the left margin's ring offset.
        int end = Math.min(nativeOffset + width - inset, (0x200 - inset + nativeOffset) & ~7);
        return end > DEZ_FINAL_BAND_DRAWN ? end : 0;
    }

    @Override public java.util.OptionalInt presentationNativeHorizontalOrigin() {
        if (!GameServices.hasRuntime()) return java.util.OptionalInt.empty();
        var state = GameServices.zoneRuntimeState();
        // Obj_5D86A owns native screen coordinates throughout $0D01. SSZ2
        // loc_58B7C clears Camera_X_pos before loc_58B9E's screen/credits plane,
        // retaining the old gameplay bounds. Those words cannot mask this plane.
        boolean screenScene = state instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState
                || (state instanceof com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz
                && ssz.actIndex() == 1 && ssz.foregroundRoutine() >= 0x10);
        if (!screenScene || com.openggf.game.sonic3k.ending.EndingWidePlanes.fillsPicture(state))
            return java.util.OptionalInt.empty();
        var camera = GameServices.camera();
        return java.util.OptionalInt.of(
                com.openggf.game.sonic3k.ending.EndingScreenProjection.nativeHorizontalOrigin(camera));
    }

    @Override
    public boolean negativeTumbleUsesUnreflectedAngle(boolean facingLeft) {
        // Anim_Tumble / Anim_TumbleLeft (sonic3k.asm:24978-25024):
        // FBZ/DEZ retain the angle for both facings; MHZ does so only left.
        int zone = getFeatureZoneId();
        return zone == Sonic3kZoneIds.ZONE_FBZ || zone == Sonic3kZoneIds.ZONE_DEZ
                || (facingLeft && zone == Sonic3kZoneIds.ZONE_MHZ);
    }

    private static final Logger LOGGER = Logger.getLogger(Sonic3kZoneFeatureProvider.class.getName());
    private static final int VDP_BG_PLANE_WIDTH_PX = 512;

    private LrzRockSpriteRenderer lrzRockSpriteRenderer;
    private LrzRockSpriteRenderer lrzAct2RockRenderer;
    private final AizBattleshipRenderFeature aizBattleshipRenderFeature = new AizBattleshipRenderFeature();
    private final AizTransitionRenderFeature aizTransitionRenderFeature = new AizTransitionRenderFeature();
    private final SpecialRenderEffect hczBgHighPriorityForegroundOverlayEffect =
            new HczBgHighPriorityForegroundOverlayEffect();
    private final SpecialRenderEffect hczWallChaseBgOverlayEffect = new HczWallChaseBgOverlayEffect();
    private final SpecialRenderEffect iczBigSnowPileBackgroundEffect = new IczBigSnowPileBackgroundEffect();
    private final SpecialRenderEffect iczBigSnowPilePriorityMaskEffect = new IczBigSnowPilePriorityMaskEffect();
    private final AdvancedRenderMode fbzBossPlaneRenderMode = new FbzBossPlaneRenderMode();
    private final AdvancedRenderMode ddzForegroundPlaneRenderMode = new DdzForegroundPlaneRenderMode();
    private final AdvancedRenderMode mhzShipForegroundMode = new AdvancedRenderMode() {
        @Override public String id() { return "s3k-mhz2-ship-foreground"; }
        @Override public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            if (foregroundVerticalScrollSplit() != null || (GameServices.hasRuntime()
                    && GameServices.zoneRuntimeState() instanceof
                    com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState state
                    && state.isEndBossArenaBackgroundActive())) {
                // sub_5550C also replaces Plane A's first $30 scroll words in the chase.
                builder.enablePerLineForegroundScroll();
            }
        }
    };

    @Override public com.openggf.graphics.ForegroundScrollSplit foregroundVerticalScrollSplit() {
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState state && state.isShipSequenceActive()) {
            // loc_55486 starts Plane A at _unkEE9C. HInt6 restores Camera_Y_pos_copy
            // at $80; sub_5550C supplies the ship HScroll above that split. The ROM
            // streams these authored rows through its 512x256 name table. Our full
            // ROM layout samples the two source bands directly, preserving tile
            // priority in the visible passes and sprite mask rather than drawing
            // the ship as a sprite overlay. Camera/player coordinates do not move.
            return new com.openggf.graphics.ForegroundScrollSplit(
                    state.shipHIntCounter(), (short) state.shipEffectiveBgY());
        }
        return null;
    }

    private final AdvancedRenderMode sszAct2ForegroundMode = new AdvancedRenderMode() {
        @Override public String id() { return "s3k-ssz2-foreground"; }
        @Override public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            // ApplyFGDeformation writes the plane-A half of H_scroll_buffer.
            builder.enablePerLineForegroundScroll();
        }
    };
    private final AdvancedRenderMode dezFinalForegroundMode = new AdvancedRenderMode() {
        @Override public String id() { return "s3k-dez-final-foreground-plane"; }
        @Override public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            if (context.zoneIndex() == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && context.actIndex() == 0
                    && GameServices.hasRuntime() && !com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull())
                    && GameServices.zoneRuntimeState() instanceof
                    com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
                // loc_5A734 writes the boss Plane A HScroll and absolute VScroll.
                // Sprite camera words remain independent, including when Plane A Y is zero.
                builder.enablePerLineForegroundScroll().setForegroundVScrollOverride((short) state.planeY());
            }
        }
    };
    private final AdvancedRenderMode sozForegroundHeatHazeMode = new AdvancedRenderMode() {
        @Override
        public String id() {
            return "soz-foreground-heat-haze";
        }

        @Override
        public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            // SOZ1 loc_55DF2 / MakeFGDeformArray supplies the foreground half
            // of H_scroll_buffer. Consume that ROM wave through the same tile
            // rendering path as AIZ2; SOZ2 does not use this deformation.
            if (context.zoneIndex() == Sonic3kZoneIds.ZONE_SOZ && context.actIndex() == 0) {
                builder.enableForegroundHeatHaze();
            }
        }
    };
    private final AdvancedRenderMode slotMachineForegroundScrollMode = new AdvancedRenderMode() {
        @Override
        public String id() {
            return "s3k-slot-machine-foreground-scroll";
        }

        @Override
        public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            if (context.zoneIndex() == Sonic3kZoneIds.ZONE_SLOT_MACHINE) {
                builder.enablePerLineForegroundScroll();
            }
        }
    };
    private final AdvancedRenderMode mgzCollapseForegroundVScrollMode = new AdvancedRenderMode() {
        @Override
        public String id() {
            return "s3k-mgz2-collapse-foreground-vscroll";
        }

        @Override
        public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            if (context.zoneIndex() != Sonic3kZoneIds.ZONE_MGZ || context.actIndex() != 1) {
                return;
            }
            if (!(GameServices.module().getLevelEventProvider() instanceof Sonic3kLevelEventManager manager)
                    || manager.getMgzEvents() == null) {
                return;
            }

            short[] override = manager.getMgzEvents()
                    .buildCollapseForegroundVScrollOverride(context.camera().getX());
            if (override != null) {
                builder.setForegroundPerColumnVScrollOverride(override);
            }
        }
    };
    private final AdvancedRenderMode lbzEndingCollapseForegroundVScrollMode = new AdvancedRenderMode() {
        @Override
        public String id() {
            return "s3k-lbz1-ending-collapse-foreground-vscroll";
        }

        @Override
        public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            if (context.zoneIndex() != Sonic3kZoneIds.ZONE_LBZ || context.actIndex() != 0) {
                return;
            }
            if (!(GameServices.module().getLevelEventProvider() instanceof Sonic3kLevelEventManager manager)
                    || manager.getLbzEvents() == null) {
                return;
            }

            short[] override = manager.getLbzEvents()
                    .buildEndingCollapseForegroundVScrollOverride(context.camera().getX());
            if (override != null) {
                builder.setForegroundPerColumnVScrollOverride(override);
            }
        }
    };
    private Sonic3kWaterSurfaceManager waterSurfaceManager;
    private final InitialWaveSplashSstOwner initialWaveSplashSstOwner =
            new InitialWaveSplashSstOwner() {
                @Override
                public boolean isRegistered() {
                    return waterSurfaceManager != null && waterSurfaceManager.isInitialized();
                }

                @Override
                public void processInitialWaveSplash(
                        com.openggf.sprites.managers.ProcessSpritesEpoch epoch) {
                    if (!isRegistered()) {
                        throw new IllegalStateException("wave splash fixed SST owner is not registered");
                    }
                    waterSurfaceManager.processInitialSstSlot(epoch);
                }
            };
    private final Set<AbstractPlayableSprite> forcedAizForestFrontBucketSprites = new HashSet<>();
    private S3kSlotMachinePanelAnimator slotMachinePanelAnimator;

    /**
     * S3K default is full-width BG (a single big tilemap copy of the layout's
     * BG layer). That works for zones whose BG interesting content lives in
     * the first 4 blocks (512px), but some S3K background routines refresh the
     * 64-cell VDP plane from an explicit BG source X.
     *
     * <p>Flipping those zones to the S2 wrap model (512px tilemap, rebuilt when
     * {@code bgTilemapBaseX} shifts) lets {@link SwScrlMgz#getBgCameraX()}
     * during state 8 relocate the 512px window so terrain cols come into
     * view. ICZ1's opening mountain BG similarly uses {@code d1=$1880} in
     * {@code ICZ1_BackgroundInit} before {@code Refresh_PlaneFull}.
     */
    @Override
    public boolean bgWrapsHorizontally() {
        var levelManager = GameServices.levelOrNull();
        if (levelManager == null) {
            return false;
        }
        int zoneId = levelManager.getFeatureZoneId();
        return GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState
                || zoneId == Sonic3kZoneIds.ZONE_MGZ
                || zoneId == Sonic3kZoneIds.ZONE_FBZ
                || zoneId == Sonic3kZoneIds.ZONE_ICZ
                || isHcz2BackgroundPlaneWindowActive(zoneId)
                || isCnzBossBackgroundWindowActive(zoneId)
                || isSozEventBackgroundWindowActive(zoneId)
                || isLrzBossBackgroundWindowActive(zoneId)
                || isSszCloudBackgroundWindowActive(zoneId)
                || extendedDezInterior();
    }

    /**
     * Sky Sanctuary act 1 runs the 512-pixel Plane B wrap model in <em>both</em> its background
     * modes, and the scroll handler publishes the layout X for each.
     *
     * <p>Cloud mode is the same shape as MGZ state 8 and the ICZ1 opening: {@code loc_5786A},
     * {@code loc_57946} and {@code loc_5799A} refresh the plane from a literal
     * {@code move.w #$1C00,d1} instead of {@code Camera_X_pos_BG_copy}, which {@code sub_57A60}
     * never writes.
     *
     * <p>Plain mode is camera-derived on the cartridge — {@code sub_57A60} writes
     * {@code Camera_X_pos_BG_copy = Camera_X + $28} and {@code Reset_TileOffsetPositionEff} refills
     * the plane from it — but "camera-derived" still means a 512-pixel nametable that moves with
     * the camera, not a plane pinned at layout X 0. Leaving the wrap model off here sent
     * {@code LevelManager.applyBackgroundTilemapWindowSelection} down its base-0 branch, so the
     * scroll word wrapped inside layout columns 0-3 and the act's distant structures never
     * reached the screen (s3k-known-bugs #41).
     *
     * <p>Act 2 is excluded: {@code SSZ2_BackgroundInit} is a different layer entirely and slice 9
     * owns it.
     */
    private boolean isSszCloudBackgroundWindowActive(int zoneId) {
        return zoneId == Sonic3kZoneIds.ZONE_SSZ && GameServices.hasRuntime()
                && SwScrlSsz.backgroundWindowActive();
    }

    private final com.openggf.game.sonic3k.render.DezPlanetBackground dezPlanetBackground =
            new com.openggf.game.sonic3k.render.DezPlanetBackground();

    @Override public com.openggf.game.internal.BackgroundColumnRemap.Columns backgroundColumns() {
        if (!GameServices.hasRuntime()) return null;
        var manager = GameServices.level();
        if (GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
            // sub_5A508 keeps the planet fixed above source Y=$E0 and scrolls
            // the floor below it. The ROM's 320px crop has no complete planet
            // sides: reuse its surface pixels along the inferred curve only
            // above that split. Floor holes/scroll remain the retained ROM plane.
            // The tile pass starts at the aligned scroll Y; the column-remap
            // cutoff is measured in that FBO, not in the original name table.
            int tileHeight = com.openggf.level.LevelConstants.CHUNK_HEIGHT;
            // Measure the split in the FBO being drawn: the shake alternates the live
            // word each frame, and a stale origin moves the cutoff by a whole 16px row.
            var displayed = com.openggf.level.LevelSpritePresentation.backgroundScrollForDraw(manager);
            int scrollY = displayed != null ? Math.round(displayed.y()) : state.screenY();
            int originY = Math.floorDiv(scrollY, tileHeight) * tileHeight;
            // The planet stays centred in the picture even when the simulation is 320px.
            // A trace that widens only the output raster still has no left margin.
            return dezPlanetBackground.columns(manager, presentationWidth(),
                    NativeViewportFraming.inset(CameraPresentationAccess.width(GameServices.camera())),
                    0xE0 - originY);
        }
        return manager.getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ && manager.getFeatureActId() == 1
                ? dezPlanetBackground.columns(manager, CameraPresentationAccess.width(GameServices.camera())) : null;
    }

    @Override
    public com.openggf.game.internal.BackgroundColumnProjection captureBackgroundColumns() {
        if (!GameServices.hasRuntime()) return null;
        var manager = GameServices.level();
        if (GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
            int tileHeight = com.openggf.level.LevelConstants.CHUNK_HEIGHT;
            int originY = Math.floorDiv(state.screenY(), tileHeight) * tileHeight;
            return dezPlanetBackground.captureProjection(manager, 0xE0 - originY);
        }
        return manager.getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ && manager.getFeatureActId() == 1
                ? dezPlanetBackground.captureProjection(manager, Integer.MAX_VALUE) : null;
    }

    private com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState mhzChasePlaneState() {
        return GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState state
                && state.isEndBossArenaBackgroundActive() ? state : null;
    }

    @Override public int foregroundLinesFollowingBackground() {
        var mhz = mhzChasePlaneState();
        // sub_5550C puts the forest scroll on Plane A. Plane B's own top
        // lines can already contain the independent pillar ramp.
        return mhz != null && !mhz.isShipSequenceActive()
                && !com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(GameServices.levelOrNull())
                ? SwScrlMhz.CANOPY_LINES : 0;
    }

    @Override public long foregroundDescriptorRevision() {
        if(!GameServices.hasRuntime())return 0;
        var mhz = mhzChasePlaneState();
        if (mhz != null) return showChasePillars(mhz) ? 2 : 1;
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (ending != null && (ending.credits().active() || (ending.postCreditsStarted() && ending.flag(3)))) {
            int origin=GameServices.camera().getX()+com.openggf.game.sonic3k.ending.EndingWideStage.margin(GameServices.camera());
            return Long.MIN_VALUE|((long)ending.credits().clearedRows()<<32)
                    |(ending.flag(3)?1L<<31:0)|(origin&0xFFFFL);
        }
        if (GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState endingZone
                && endingZone.ending().scene().foreground().revision() != 0)
            return com.openggf.game.sonic3k.ending.EndingWidePlanes.foregroundRevision(endingZone, GameServices.camera());
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz && ssz.actIndex() == 1)
            return ssz.endingPlane().revision();
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state
                && state.screenInitApplied()
                && !com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull())) {
            int nativeLeft = state.retainedPlaneX() != 0 ? state.retainedPlaneX() : state.planeX();
            // Extra columns switch from ROM layout to retained cells when they
            // enter the native view, even before the next 16px drawing step.
            int tileBoundary = (nativeLeft >>> 3) * 2 + ((nativeLeft & 7) == 0 ? 0 : 1);
            return ((long) state.plane().revision() << 32)
                    | ((long) state.displayedWindowBase() << 16) | tileBoundary;
        }
        return 0;
    }

    /**
     * sub_5B18E scrolls Camera_Y_pos to $1CA0 over Plane A, a 32-row name table the VDP
     * wraps every 256 lines; {@link #foregroundDescriptorAt} repeats it the same way. The
     * tile pass must wrap that ring, not the SSZ2/D01 layout: SSZ2's 19-chunk (304-row)
     * layout is not a whole number of rings, which put part two 16 rows (128px) off.
     */
    @Override public int foregroundDescriptorRingRows() {
        if(!GameServices.hasRuntime())return 0;
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistry()).orElse(null);
        return ending != null && ending.credits().active() && !ending.flag(3)
                ? com.openggf.game.sonic3k.ending.S3kCreditsState.PLANE_ROWS : 0;
    }

    @Override public int foregroundDescriptorAt(int sourceX, int sourceY) {
        if(!GameServices.hasRuntime())return 0;
        var mhz = mhzChasePlaneState();
        if (mhz != null) {
            // loc_55380 streams the $180..$1AF canopy at layout X=$4000
            // into Plane A's $80..$AF ring rows. Camera Y=$280 exposes it
            // above the chase; sub_5550C scrolls that band with the forest.
            boolean canopy = sourceY >= 0x280 && sourceY < 0x280 + SwScrlMhz.CANOPY_LINES;
            return GameServices.level().getForegroundTileDescriptorAtWorld(
                    canopy ? 0x4000 + (sourceX & 0x1FF) : sourceX,
                    canopy ? sourceY - 0x100 : sourceY);
        }
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (ending != null && (ending.credits().active() || (ending.postCreditsStarted() && ending.flag(3)))) {
            if(ending.flag(3))return 0;
            var camera=GameServices.camera();
            int relativeX=sourceX-camera.getX()-com.openggf.game.sonic3k.ending.EndingWideStage.margin(camera);
            if(relativeX<0||relativeX>=320)return 0;
            // loc_5B276 writes real $347-based descriptors to Plane A. The
            // normal foreground and tile-priority passes must own them, so
            // low sprites sit behind text and high sprites remain above it.
            return ending.credits().tile(relativeX>>3,sourceY>>3);
        }
        if (GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState endingZone)
            return com.openggf.game.sonic3k.ending.EndingWidePlanes.foreground(endingZone,
                    GameServices.camera(), GameServices.level()::getForegroundTileDescriptorAtWorld, sourceX, sourceY);
        if (GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz && ssz.actIndex() == 1)
            return ssz.endingPlane().descriptor(sourceX, sourceY);
        if (!(GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state)) return 0;
        // loc_80058 (sonic3k.asm:171312-171322) puts the chest $40 left of
        // the camera. sub_5A76C (sonic3k.asm:120637-120656) therefore scrolls
        // Plane A to $700. The 512px destination wraps at $800, but the source
        // layout continues through the visible $840 and the leading column.
        int firstX = state.displayedWindowBase() & ~0x1FF;
        if (sourceX < firstX) return 0;
        int nativeLeft = state.retainedPlaneX() != 0 ? state.retainedPlaneX() : state.planeX();
        int width = presentationWidth();
        boolean beyondBody = sourceX >= firstX + 512;
        // Draw_TileColumn (sonic3k.asm:102654-102678) includes one leading
        // block. Keep it beyond the right margin for sub-tile scrolling.
        if (beyondBody && sourceX >= nativeLeft + DEZ_FINAL_BAND_DRAWN + NativeViewportFraming.inset(width)) {
            return 0;
        }
        int descriptor;
        if (width > 320 && (sourceX + 8 <= nativeLeft || sourceX >= nativeLeft + 320)) {
            // DrawBGAsYouMove only refreshes the ROM's 320px view plus its
            // leading column. Newly exposed widescreen margins otherwise show
            // stale/blank retained cells, cutting the body off at that view.
            // Read the authored body in those margins only; overlapping native
            // tiles still use the exact retained plane, including staged redraws.
            int y = sourceY & 0xFFF;
            if ((y >>> 7) == 4 || (y >>> 7) == 31) y &= 0x7F;
            descriptor = GameServices.level().getForegroundTileDescriptorAtWorld(sourceX, y);
        } else {
            descriptor = state.plane().descriptor(sourceX, sourceY);
        }
        // Only the four laser patterns from sub_5A79E (sonic3k.asm:120663-120674)
        // continue past the body. Other retained cells can repeat the robot.
        int tile = descriptor & 0x7FF;
        return beyondBody && (tile < 0x208 || tile > 0x20B) ? 0 : descriptor;
    }

    @Override public com.openggf.game.internal.BackgroundBuildProjection captureBackgroundBuild() {
        var level = GameServices.levelOrNull();
        if (level == null) return new com.openggf.game.internal.BackgroundBuildProjection(0, null, ignored -> 0);
        int zone = level.getFeatureZoneId(), act = level.getFeatureActId();
        int introOffset = AizPlaneIntroInstance.getIntroScrollOffset();
        java.util.function.IntToDoubleFunction nametable = zone == 0 && act == 0
                ? cameraX -> introNametableBase(cameraX, introOffset) : ignored -> 0;
        long revision = backgroundDescriptorRevision();
        java.util.function.IntBinaryOperator descriptors = null;
        if (revision != 0) {
            var runtime = GameServices.zoneRuntimeState();
            if (revision == Long.MIN_VALUE || runtime instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState) {
                var grid = captureDescriptorGrid(512, 256, this::backgroundDescriptorAt);
                descriptors = grid::at;
            } else if (departingLrzPool()) {
                var grid = captureBackgroundGrid(level);
                descriptors = (x, y) -> y < LRZ_DEPARTING_POOL_Y ? grid.at(lrzMountainX(x, y), y)
                        : grid.at(lrzPoolX(x), y - LRZ_DEPARTING_POOL_SHIFT);
            } else if (extendedLrzMountains()) {
                var grid = captureBackgroundGrid(level);
                descriptors = (x, y) -> grid.at(lrzMountainX(x, y), y);
            } else if (extendedDezInterior()) {
                var grid = captureBackgroundGrid(level);
                int width = GameServices.camera().getWidth();
                descriptors = (x, y) -> {
                    var tile = com.openggf.game.sonic3k.render.DezInteriorBackground.tile(x, width);
                    return grid.at(tile.x(), y) ^ (tile.flip() ? 0x800 : 0);
                };
            } else if (runtime instanceof com.openggf.game.sonic3k.runtime.SozZoneRuntimeState soz
                    && extendedSozPyramid(soz)) {
                var grid = captureBackgroundGrid(level);
                descriptors = (x, y) -> grid.at(sozPyramidColumn(x), y);
            } else if (runtime instanceof com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz
                    && ssz.actIndex() == 1 && ssz.endingBackgroundPlane().revision() != 0) {
                // backgroundDescriptorAt already stands the plane beside the sprites; the last
                // island column it holds is the native edge plus the margin.
                int margin = com.openggf.game.sonic3k.ending.EndingWideStage.margin(GameServices.camera());
                int edge = ((ssz.backgroundCameraX() + 319) & ~7) + margin;
                int width = Math.max(Math.max(512, level.getCurrentLevel().getLayerWidthBlocks(1)
                        * level.getCurrentLevel().getBlockPixelSize()), edge + 8);
                var grid = captureDescriptorGrid(width, 256, this::backgroundDescriptorAt);
                boolean[] foregroundRows = new boolean[32];
                for (int row = 0; row < 32; row++) foregroundRows[row] = ssz.endingBackgroundPlane().foregroundRow(row * 8);
                descriptors = (x, y) -> grid.at(foregroundRows[Math.floorMod(Math.floorDiv(y, 8), 32)]
                        ? x & 0x1ff : margin > 0 ? Math.min(x, edge) : x, y);
            } else if (runtime instanceof com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz
                    && sszIslandPlaneProjected(ssz)) {
                var grid = captureBackgroundGrid(level);
                int margin = com.openggf.game.sonic3k.ending.EndingWideStage.margin(GameServices.camera());
                int backgroundX = ssz.backgroundCameraX();
                descriptors = (x, y) -> grid.at(
                        com.openggf.game.sonic3k.ending.EndingWidePlanes.islandColumn(margin, backgroundX, x), y);
            } else {
                // These native retained Plane-B owners expose one complete 64x32 physical image.
                var grid = captureDescriptorGrid(512, 256, this::backgroundDescriptorAt);
                descriptors = grid::at;
            }
        }
        return new com.openggf.game.internal.BackgroundBuildProjection(revision, descriptors, nametable);
    }

    private record FrozenBackgroundGrid(int widthTiles, int heightTiles, int[] cells) {
        int at(int x, int y) {
            return cells[Math.floorMod(Math.floorDiv(y, 8), heightTiles) * widthTiles
                    + Math.floorMod(Math.floorDiv(x, 8), widthTiles)];
        }
    }

    private static FrozenBackgroundGrid captureBackgroundGrid(com.openggf.level.LevelManager level) {
        var source = level.getCurrentLevel();
        return captureDescriptorGrid(source.getLayerWidthBlocks(1) * source.getBlockPixelSize(),
                source.getLayerHeightBlocks(1) * source.getBlockPixelSize(), level::getBackgroundTileDescriptorAtWorld);
    }

    private static FrozenBackgroundGrid captureDescriptorGrid(int width, int height,
            java.util.function.IntBinaryOperator source) {
        int columns = Math.max(1, (width + 7) / 8), rows = Math.max(1, (height + 7) / 8);
        if ((long) columns * rows > 2 * 1024 * 1024)
            throw new IllegalArgumentException("Directed native descriptor snapshot exceeds eight MiB");
        int[] cells = new int[columns * rows];
        for (int row = 0; row < rows; row++) for (int column = 0; column < columns; column++)
            cells[row * columns + column] = source.applyAsInt(column * 8, row * 8);
        return new FrozenBackgroundGrid(columns, rows, cells);
    }

    // The chase's upper band belongs to pillars laid over the foreground
    // canopy. Once both leave, the continuous forest owns those rows too.
    private boolean showChasePillars(com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState state) {
        return state.isEndBossArenaForegroundRefreshActive()
                && !com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(GameServices.levelOrNull());
    }

    @Override public long backgroundDescriptorRevision() {
        if(!GameServices.hasRuntime())return 0;
        var mhz = mhzChasePlaneState();
        if (mhz != null) return showChasePillars(mhz) ? 2 : 1;
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (ending != null && ending.postCreditsStarted() && ending.flag(3)) return Long.MIN_VALUE;
        if (GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState endingZone
                && endingZone.ending().scene().background().revision() != 0)
            return com.openggf.game.sonic3k.ending.EndingWidePlanes.backgroundRevision(
                    endingZone.ending().scene().background(), GameServices.camera());
        if (GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz
                && ssz.actIndex() == 1 && ssz.endingBackgroundPlane().revision() != 0) {
            return ((long) ssz.endingBackgroundPlane().revision() << 32) | (1L << 31)
                    | GameServices.camera().getWidth();
        }
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz && sszIslandPlaneProjected(ssz)) {
            return ((long) ssz.endingPlane().revision() << 32)
                    | ((long) (ssz.backgroundCameraX() & 0xFFFF) << 16)
                    | GameServices.camera().getWidth();
        }
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
            if (dezFinalFloorLeft()) return -3L - state.arenaPlane().revision();
            int ahead = dezFinalFloorAheadEnd(state);
            // Presented floor cells ahead of the native band move with its draw position.
            return ahead == 0 ? state.arenaPlane().revision()
                    : ((long) state.arenaPlane().revision() << 32) | ((long) ahead << 16) | state.arenaPlane().drawnX();
        }
        if (GameServices.hasRuntime() && GameServices.level().getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ
                && GameServices.level().getFeatureActId() == 1) {
            return S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry())
                    .map(state -> (long) state.transitionPlane().revision()).orElse(0L);
        }
        if (departingLrzPool()) return -2L;
        if (extendedLrzMountains()) return -1L;
        if (extendedDezInterior()) return -0x100000000L - GameServices.camera().getWidth();
        if (!GameServices.hasRuntime() || GameServices.level().getFeatureZoneId() != Sonic3kZoneIds.ZONE_SOZ) return 0;
        return S3kRuntimeStates.currentSoz(GameServices.zoneRuntimeRegistry())
                .map(state -> extendedSozPyramid(state) ? -1L
                        : (long) state.events().postBossPlane().revision()).orElse(0L);
    }

    @Override public int backgroundDescriptorAt(int sourceX, int sourceY) {
        if(!GameServices.hasRuntime())return 0;
        var mhz = mhzChasePlaneState();
        if (mhz != null) {
            int rowY = sourceY & 0xFF;
            // loc_553B6 replaces the top $30 lines of Plane B from layout
            // X=$200,Y=$80. These are the ramp's source cells, not the forest.
            if (showChasePillars(mhz) && rowY >= 0x80 && rowY < 0xB0) {
                return GameServices.level().getBackgroundTileDescriptorAtWorld(0x200 + (sourceX & 0x1FF), rowY);
            }
            // sub_554B8 starts at BG Y=$180; Draw_TileRow fills the rest
            // from X=0, wrapping the physical 512x256 plane.
            return GameServices.level().getBackgroundTileDescriptorAtWorld(
                    sourceX & 0x1FF, rowY + (rowY < 0x80 ? 0x200 : 0x100));
        }
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (ending != null && ending.postCreditsStarted() && ending.flag(3)) return 0;
        if (GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState endingZone)
            return com.openggf.game.sonic3k.ending.EndingWidePlanes.background(
                    endingZone.ending().scene().background(), GameServices.camera(), sourceX, sourceY);
        if (GameServices.zoneRuntimeState() instanceof com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz
                && ssz.actIndex() == 1 && ssz.endingBackgroundPlane().revision() != 0) {
            // Background routine 4: each 16-line slot of the 256-line ring shows either
            // the island row it held at loc_58BBC or the Level_layout_main row that
            // Draw_TileRow (d1=0, d6=$20) last wrote there, across the 64-cell plane.
            var plane = ssz.endingBackgroundPlane();
            int y = plane.sourceY(sourceY);
            // The Level_layout_main rows repeat every 512 pixels; they move with the island rows.
            return plane.foregroundRow(sourceY)
                    ? GameServices.level().getForegroundTileDescriptorAtWorld((sourceX
                            - com.openggf.game.sonic3k.ending.EndingWideStage.margin(GameServices.camera())) & 0x1FF, y)
                    : sszIslandBackgroundDescriptor(ssz, sourceX, y);
        }
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz && sszIslandPlaneProjected(ssz)) {
            return sszIslandBackgroundDescriptor(ssz, sourceX, sourceY);
        }
        if (GameServices.hasRuntime() && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
            int row = sourceY & 0xFF;
            if (dezFinalFloorLeft() && (row >= 0xE0 || row < 0x10)) {
                // The repeating floor is Plane A's now. This plane stands still, so show the
                // rows that native collapse redraws put where the floor has gone.
                return com.openggf.game.sonic3k.events.DezFinalScreenEvents.arenaDescriptor(
                        GameServices.level(), sourceX, 0x1E0 + ((row - 0xE0) & 0x1F));
            }
            int ahead = dezFinalFloorAheadEnd(state);
            int offset = (sourceX - state.arenaPlane().drawnX()) & 0x1FF;
            if (ahead != 0 && (row >= 0xE0 || row < 0x10)
                    && offset >= DEZ_FINAL_BAND_DRAWN && offset < ahead) {
                // Draw_BGNoVert writes the floor's leading column only as it enters the 320px
                // view; until then a wide margin would show ring cells that broke up 512px
                // earlier. Present what that leading-edge draw will write there: it reads the
                // unwrapped layout column drawnX + offset, not the ring index.
                return com.openggf.game.sonic3k.events.DezFinalScreenEvents.arenaDescriptor(
                        GameServices.level(), state.arenaPlane().drawnX() + offset,
                        row < 0x10 ? row + 0x100 : row);
            }
            return state.arenaPlane().descriptor(sourceX, sourceY);
        }
        if (GameServices.level().getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ
                && GameServices.level().getFeatureActId() == 1) {
            var state = S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry()).orElseThrow();
            if (state.transitionPlane().revision() != 0) return state.transitionPlane().descriptor(sourceX, sourceY);
        }
        if (departingLrzPool()) {
            return sourceY < LRZ_DEPARTING_POOL_Y
                    ? GameServices.level().getBackgroundTileDescriptorAtWorld(lrzMountainX(sourceX, sourceY), sourceY)
                    : GameServices.level().getBackgroundTileDescriptorAtWorld(
                            lrzPoolX(sourceX), sourceY - LRZ_DEPARTING_POOL_SHIFT);
        }
        if (extendedLrzMountains()) {
            return GameServices.level().getBackgroundTileDescriptorAtWorld(lrzMountainX(sourceX, sourceY), sourceY);
        }
        if (extendedDezInterior()) {
            // Presentation extension only: retain the native 320px centre and
            // reflect 32px strips of the ROM wall art across the extra width.
            // Reflect descriptors as well as tile order so the joins are continuous.
            var tile = com.openggf.game.sonic3k.render.DezInteriorBackground.tile(
                    sourceX, GameServices.camera().getWidth());
            return GameServices.level().getBackgroundTileDescriptorAtWorld(tile.x(), sourceY)
                    ^ (tile.flip() ? 0x800 : 0);
        }
        var state = S3kRuntimeStates.currentSoz(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (state != null && extendedSozPyramid(state)) {
            return GameServices.level().getBackgroundTileDescriptorAtWorld(sozPyramidColumn(sourceX), sourceY);
        }
        return state != null && state.events().postBossPlane().revision() != 0
                ? state.events().postBossPlane().descriptor(sourceX, sourceY) : 0;
    }

    /**
     * The SSZ2 island Plane B. SSZ2_BackgroundEvent draws a 512px Plane B, displayed through
     * the ROM's 320px viewport. The island presentation never shows layout columns beyond
     * that right edge; widening our full-layout sampler exposes unrelated cloud strips.
     * Extend the last visible sky tile column instead. Native columns (including the partly
     * visible last tile), vertical sampling and the island's priority bits stay intact.
     */
    private static int sszIslandBackgroundDescriptor(com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz,
                                                     int sourceX, int sourceY) {
        return GameServices.level().getBackgroundTileDescriptorAtWorld(
                com.openggf.game.sonic3k.ending.EndingWidePlanes.islandColumn(
                        com.openggf.game.sonic3k.ending.EndingWideStage.margin(GameServices.camera()),
                        ssz.backgroundCameraX(), sourceX), sourceY);
    }

    /**
     * Whether Sky Sanctuary act 2's island Plane B is handed to the tile pass through
     * {@link com.openggf.game.sonic3k.ending.EndingWidePlanes#islandColumn}: in a wider picture,
     * from the island plane's first redraw as before, and now from the start of Knuckles'
     * ending, under the white screen of Mecha Sonic's final defeat.
     */
    private static boolean sszIslandPlaneProjected(com.openggf.game.sonic3k.runtime.SszZoneRuntimeState ssz) {
        return ssz.actIndex() == 1 && GameServices.camera().getWidth() > 320
                && (ssz.endingPlane().revision() != 0 || ssz.act2EndingActive());
    }

    private boolean extendedLrzMountains() {
        // sub_59D82 (sonic3k.asm:119649-119659) scrolls the distant view
        // at 1/16 speed. sub_59DA2 selects the separate lava pool and exit.
        // During the refill the displayed camera can still be the pool's.
        return GameServices.zoneRuntimeState() instanceof LrzZoneRuntimeState lrz
                && lrz.zoneIndex() == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && lrz.actIndex() == 0
                && CameraPresentationAccess.width(GameServices.camera()) > 320
                && lrz.backgroundCameraX() < 512;
    }

    /** A departing runner leaves the boss's lava pool and comes out under the mountains, so one
     * plane holds both. The mountains' view never reaches their empty last 128 rows. */
    private static boolean departingLrzPool() {
        return GameServices.zoneRuntimeState() instanceof LrzZoneRuntimeState lrz
                && lrz.zoneIndex() == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && lrz.actIndex() == 0
                && com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull());
    }

    /**
     * SOZ1's authored pyramid ends at BG column 15 ($780). Wider views
     * repeat its last 64px of plain masonry; keep the doorway in column 13
     * and all original descriptors untouched. This is a widescreen
     * presentation extension, not ROM terrain or collision data.
     */
    static int sozPyramidColumn(int x) {
        return x >= SOZ_PYRAMID_END ? 0x740 + Math.floorMod(x - SOZ_PYRAMID_END, 0x40) : x;
    }
    static final int SOZ_PYRAMID_END = 0x780;

    private static final int LRZ_DEPARTING_POOL_Y = 0x180;
    /** LRZ3's pool starts at row $110. */
    public static final int LRZ_DEPARTING_POOL_SHIFT = LRZ_DEPARTING_POOL_Y - 0x110;

    /** The layout has 768px of pool, which repeats every 128px. */
    private static int lrzPoolX(int x) { return 0x400 + Math.floorMod(x, 128); }

    private static int lrzMountainX(int x, int y) {
        if (x >= 0 && x < 512) return x;
        // LRZ3's first four layout columns hold a single Death Egg. Continue
        // just the clouds across the join and the complete rightmost peak
        // below it. The next layout columns are empty until the lava pool.
        int edge = x < 0 ? x : x - 512;
        if (y >= 160) return 352 + Math.floorMod(edge, 160);
        if (y >= 96) {
            // The lower clouds span 48px on each side of the plane seam.
            int cloud = Math.floorMod(edge, 96);
            return cloud < 48 ? cloud : 512 - 96 + cloud;
        }
        // Above the clouds the hull reaches both edges of that band.
        // Repeat the isolated 48px wisp and clear sky over each peak.
        int sky = Math.floorMod(edge, 160);
        return sky < 48 ? sky : 504;
    }

    private boolean extendedDezInterior() {
        return GameServices.hasRuntime()
                && GameServices.level().getFeatureZoneId() == Sonic3kZoneIds.ZONE_DEZ
                && GameServices.level().getFeatureActId() == 0
                && GameServices.camera().getWidth() > 320;
    }

    private boolean extendedSozPyramid(com.openggf.game.sonic3k.runtime.SozZoneRuntimeState state) {
        return state.actIndex() == 0 && state.backgroundPlaneWindowActive()
                && (com.openggf.camera.CameraPresentationAccess.width(GameServices.camera()) > 320
                // A hosted exit runs past the last column at any width.
                || com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull()));
    }

    /**
     * LRZ3 sub_59DA2 selects layout X = camera X - $700; DrawBGAsYouMove
     * and DrawTilesVDeform2 read that source directly. The boss pool is beyond
     * the initial 512px Death Egg strip, separated by empty layout columns.
     * Never wrap the pool source at the end of the mountain strip.
     */
    private boolean isLrzBossBackgroundWindowActive(int zoneId) {
        return zoneId == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ
                && GameServices.hasRuntime() && GameServices.level().getFeatureActId() == 0;
    }

    /** SOZ event DrawBGAsYouMove reads arena/room columns beyond the normal repeating strip. */
    private boolean isSozEventBackgroundWindowActive(int zoneId) {
        return zoneId == Sonic3kZoneIds.ZONE_SOZ && GameServices.hasRuntime()
                && S3kRuntimeStates.currentSoz(GameServices.zoneRuntimeRegistry())
                        .map(com.openggf.game.sonic3k.runtime.SozZoneRuntimeState::backgroundPlaneWindowActive)
                        .orElse(false);
    }

    /**
     * HCZ2 keeps Plane B a 512px VDP window through every act-2 BG state.
     * During the wall chase, {@code HCZ2BGE_WallMove} refreshes the plane with
     * {@code DrawBGAsYouMove} at the wall BG camera
     * ({@code Camera_X_pos_BG_copy = camX - $200 + wall offset}), so the engine
     * window must follow {@code getBgCameraX()}; the post-chase states rebuild
     * it from source X={@code $000} ({@code HCZ2BGE_NormalRefresh}), where the
     * window stays anchored at 0 and wraps at the VDP's 512px width.
     */
    private boolean isHcz2BackgroundPlaneWindowActive(int zoneId) {
        if (zoneId != Sonic3kZoneIds.ZONE_HCZ || !GameServices.hasRuntime()) {
            return false;
        }
        return GameServices.zoneRuntimeRegistry()
                .currentAs(HczZoneRuntimeState.class)
                .map(HczZoneRuntimeState::backgroundPlaneWindowActive)
                .orElse(false);
    }

    @Override
    public boolean foregroundWrapsHorizontally() {
        return isAizBattleshipForestLoopActive();
    }

    @Override
    public int foregroundWorldWrapOffset() {
        if (!isAizBattleshipForestLoopActive()) {
            return 0;
        }
        AizZoneRuntimeState aizState = getAizState();
        return aizState != null ? aizState.getLevelRepeatOffset() : 0;
    }

    /**
     * AIZ2 {@code AIZ2_DoShipLoop} post-bombing forest loop active (ROM state only:
     * the auto-scroll loop is running with the post-bombing $46C0 wrap boundary).
     */
    private boolean isAizBattleshipForestLoopActive() {
        if (getFeatureZoneId() != Sonic3kZoneIds.ZONE_AIZ || !GameServices.hasRuntime()) {
            return false;
        }
        AizZoneRuntimeState aizState = getAizState();
        return aizState != null && aizState.isBattleshipForestLoopActive();
    }

    private boolean isCnzBossBackgroundWindowActive(int zoneId) {
        if (zoneId != Sonic3kZoneIds.ZONE_CNZ) {
            return false;
        }
        return isCnzBossBackgroundWindowActive();
    }

    private boolean isCnzBossBackgroundWindowActive() {
        if (getFeatureZoneId() != Sonic3kZoneIds.ZONE_CNZ || !GameServices.hasRuntime()) {
            return false;
        }
        CnzZoneRuntimeState state = S3kRuntimeStates.currentCnz(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (state == null) {
            return false;
        }
        return state.bossBackgroundScrollActive()
                && !com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(GameServices.levelOrNull());
    }

    @Override
    public boolean useLinearBackgroundLayoutOverflow(int zoneIndex) {
        // HCZ2's BG layout stores the wall strip at X=$200..$3FF and zero-filled
        // columns beyond; DrawBGAsYouMove reads those rows raw, so once the wall
        // BG camera runs past the data the ROM plane shows blank chunks. Linear
        // overflow reproduces that instead of wrapping back into the normal strip.
        return isCnzBossBackgroundWindowActive()
                || isHcz2BackgroundPlaneWindowActive(zoneIndex)
                || isSozEventBackgroundWindowActive(zoneIndex)
                || isLrzBossBackgroundWindowActive(zoneIndex);
    }

    /**
     * CNZ {@code CNZ1BGE_Boss} (docs/skdisasm/sonic3k.asm:107544-107553) is the only
     * CNZ background phase that locks Plane B to a fixed 16-chunk band drawn from
     * layout Y={@code $200} and loops it via the VDP vertical scroll; the surrounding
     * {@code BossStart}/{@code AfterBoss}/refresh phases scroll the full layout via
     * {@code DrawBGAsYouMove}. Anchor the loop band only while the BG routine is
     * {@code BG_BOSS} so the looping carnival band excludes the room floor below it.
     */
    @Override
    public int backgroundLoopBandBaseY(int zoneIndex, int actIndex) {
        if (getFeatureZoneId() != Sonic3kZoneIds.ZONE_CNZ || !GameServices.hasRuntime()) {
            return -1;
        }
        CnzZoneRuntimeState state = S3kRuntimeStates.currentCnz(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (state == null || state.backgroundRoutine() != Sonic3kCNZEvents.BG_BOSS
                || com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(GameServices.levelOrNull())) {
            return -1;
        }
        return Sonic3kCNZEvents.CNZ_BOSS_BG_LOOP_BAND_BASE_Y;
    }

    @Override
    public boolean useFullWidthBackgroundTilemapWindow(int zoneIndex,
                                                       int actIndex,
                                                       int bgCameraX,
                                                       int cachedBgContiguousWidthPx) {
        return zoneIndex == Sonic3kZoneIds.ZONE_MGZ
                && actIndex == 1
                && GameServices.hasRuntime()
                && S3kRuntimeStates.currentMgz(GameServices.zoneRuntimeRegistry())
                .map(state -> state.hasRisingBgTerrain())
                .orElse(false)
                && bgCameraX != Integer.MIN_VALUE
                && cachedBgContiguousWidthPx > VDP_BG_PLANE_WIDTH_PX;
    }

    @Override
    public void initZoneFeatures(Rom rom, int zoneIndex, int actIndex, int cameraX) throws IOException {
        aizTransitionRenderFeature.onZoneInit(zoneIndex, actIndex);

        // Initialize water surface manager for HCZ (zone 1)
        // From sonic3k.asm:7809-7819: only HCZ loads Obj_HCZWaveSplash
        // Use a static zone check (not hasWater()) because the WaterSystem
        // is loaded in a later init phase (InitWater runs after InitZoneFeatures).
        if (zoneHasWaterSurface(zoneIndex)) {
            initWaterSurfaceManager(rom, zoneIndex, actIndex);
            // Init water skim handler (Obj_HCZWaterSplash subtype 1)
            // ROM: sonic3k.asm:7818-7819 — spawned alongside Obj_HCZWaveSplash at HCZ init
            HCZWaterSkimHandler.init(rom, actIndex);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_SLOT_MACHINE) {
            initSlotMachineRenderer(rom);
        }
        // LevelLoop calls Draw_LRZ_Special_Rock_Sprites only for Current_zone 9
        // (sonic3k.asm:7932-7935); the boss act's zone has no rock list.
        lrzRockSpriteRenderer = zoneIndex == Sonic3kZoneIds.ZONE_LRZ
                ? LrzRockSpriteRenderer.load(rom, actIndex)
                : null;
        lrzAct2RockRenderer = zoneIndex == Sonic3kZoneIds.ZONE_LRZ ? LrzRockSpriteRenderer.load(rom, 1) : null;
    }

    /** The zone's rock renderer, or {@code null} outside Lava Reef acts 1 and 2. */
    public LrzRockSpriteRenderer lrzRockSpriteRenderer() {
        return lrzRockSpriteRenderer;
    }

    /**
     * {@code Render_Sprites_NextLevel} (sonic3k.asm:36426-36430) appends the Lava Reef rocks while
     * the sprite-table pointer is still on priority level 0, so they sit behind everything already
     * in that level and in front of every later one. The Slot Machine layout follows the last
     * level instead ({@link #appendSlotLayoutSprites}).
     */
    @Override
    public void appendSpritesAfterPriorityBucket(int bucket) {
        if (bucket == com.openggf.graphics.RenderPriority.MAX && GameServices.hasRuntime()) {
            appendSlotLayoutSprites();
        }
        if (bucket == CutsceneKnucklesAiz1Instance.PRIORITY_BUCKET && GameServices.hasRuntime()
                && getFeatureZoneId() == Sonic3kZoneIds.ZONE_AIZ && getFeatureActId() == 0
                && GameServices.module().getLevelEventProvider() instanceof Sonic3kLevelEventManager manager
                && manager.getAizEvents() != null) {
            manager.getAizEvents().drawKnucklesRunOff(GameServices.graphics());
        }
        if (bucket == 6 && GameServices.hasRuntime() && getFeatureZoneId() == Sonic3kZoneIds.ZONE_SSZ) {
            com.openggf.game.sonic3k.render.SszMasterEmeraldPreview.draw(GameServices.camera().getWidth(),
                    S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry()).orElse(null),
                    GameServices.level(), GameServices.graphics());
        }
        LrzRockSpriteRenderer renderer = lrzRockSpriteRenderer;
        // The rock list belongs to the original arena. These sprites
        // bypass ordinary object retirement and otherwise float over the strip.
        if (renderer == null || bucket != com.openggf.graphics.RenderPriority.MIN
                || !GameServices.hasRuntime()
                || com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(GameServices.levelOrNull())) {
            return;
        }
        LrzZoneRuntimeState state =
                S3kRuntimeStates.currentLrz(GameServices.zoneRuntimeRegistry()).orElse(null);
        if (state == null) {
            return;
        }
        Camera camera = GameServices.camera();
        GraphicsManager graphics = GameServices.graphics();
        int shift = com.openggf.level.LevelFrameRuntimeAccess.runwayRoomShift(GameServices.levelOrNull());
        int joined = com.openggf.game.sonic3k.events.LrzAct2Opening.LEFT;
        boolean onward = state.act2Opening().compareTo(LrzZoneRuntimeState.Act2Opening.READY) >= 0
                && com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull());
        renderer.draw(graphics, state, camera.getXCopy(), camera.getYCopy(), shift, onward ? joined : Integer.MAX_VALUE,
                graphics.getViewportWidth(), graphics.getViewportHeight());
        if (onward) {
            lrzAct2RockRenderer.drawJoined(graphics, joined + shift, camera.getXCopy(), camera.getYCopy(),
                    graphics.getViewportWidth(), graphics.getViewportHeight());
        }
    }

    private void initSlotMachineRenderer(Rom rom) {
        if (slotMachinePanelAnimator == null) {
            slotMachinePanelAnimator = new S3kSlotMachinePanelAnimator();
        }
        slotMachinePanelAnimator.init(rom);
    }

    @Override
    public void update(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        ObjectPlayerQuery playerQuery = playerQueryFromRuntime(player);
        if (zoneIndex == Sonic3kZoneIds.ZONE_AIZ
                && GameServices.module().getLevelEventProvider()
                instanceof Sonic3kLevelEventManager mgr) {
            var events = mgr.getAizEvents();
            if (events != null) {
                events.releaseBattleshipScrollLockCamera();
            }
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_HCZ && player != null && !player.getDead()) {
            var levelManager = GameServices.levelOrNull();
            int act = levelManager != null ? levelManager.getFeatureActId() : 0;
            // The approach replaces the tunnel with a walkable extension.
            // Its current must not seize a runner still on the outgoing bank.
            if (!com.openggf.level.LevelFrameRuntimeAccess.beforeRunwayEntrance(levelManager, player.getCentreX())) {
                HCZWaterTunnelHandler.update(act);
            }
        }
        for (PlayableEntity participant :
                playerQuery.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (participant instanceof AbstractPlayableSprite playable) {
                updateAizForestFrontPriority(playable, zoneIndex);
                // LevelLoop: DeformBgLayer -> ScreenEvents -> Handle_Onscreen_Water_Height.
                // SOZ sub_730C must change Y/radii only after the camera has tracked this frame.
                if (zoneIndex == Sonic3kZoneIds.ZONE_SOZ
                        && GameServices.module().getLevelEventProvider() instanceof Sonic3kLevelEventManager mgr) {
                    mgr.ensureZoneRuntimeStateInstalled();
                    var events = mgr.getSozEvents();
                    if (events != null) events.updateSlideTerrainAfterPlayablePhysics(playable);
                }
            }
        }
        // BEGIN HCZ1_DIRECT_FF_ORDINARY: supplied physical camera, after this water phase and before animation.
        var manager = GameServices.levelOrNull();
        var world = manager != null ? manager.getWorldSession() : null;
        if (world != null && manager.getZoneFeatureProvider() == this
                && com.openggf.game.session.WorldPlcLifecycleAccess.owned(world)
                instanceof Sonic3kLevelTitlePlcService plc)
            plc.recordOrdinaryWaterSchedule(manager, cameraX, zoneIndex);
        // END HCZ1_DIRECT_FF_ORDINARY
    }

    private ObjectPlayerQuery playerQueryFromRuntime(AbstractPlayableSprite player) {
        var spriteManager = GameServices.spritesOrNull();
        List<AbstractPlayableSprite> sidekicks = spriteManager != null
                ? List.copyOf(spriteManager.getSidekicks())
                : List.of();
        return new ObjectPlayerQuery(
                () -> player,
                () -> sidekicks);
    }

    @Override
    public void updatePrePhysics(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        var levelManager = GameServices.levelOrNull();
        if (zoneIndex == Sonic3kZoneIds.ZONE_AIZ && player != null) {
            int act = levelManager != null ? levelManager.getFeatureActId() : 0;
            if (GameServices.module().getLevelEventProvider()
                    instanceof Sonic3kLevelEventManager mgr) {
                boolean dead = player.getDead();
                if (!dead) mgr.ensureZoneRuntimeStateInstalled();
                var events = mgr.getAizEvents();
                if (events != null) {
                    events.updatePrePhysics(act, dead);
                }
            }
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_HCZ && player != null && !player.getDead()) {
            HCZWaterSkimHandler.beginFrame();
            if (GameServices.module().getLevelEventProvider()
                    instanceof Sonic3kLevelEventManager mgr) {
                mgr.ensureZoneRuntimeStateInstalled();
            }
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_MGZ && player != null && !player.getDead()) {
            int act = levelManager != null ? levelManager.getFeatureActId() : 0;
            if (GameServices.module().getLevelEventProvider()
                    instanceof Sonic3kLevelEventManager mgr) {
                mgr.ensureZoneRuntimeStateInstalled();
                var events = mgr.getMgzEvents();
                if (events != null) {
                    events.updatePrePhysics(act);
                }
            }
        }
    }

    @Override
    public void updateAfterPlayablePhysics(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        if (player == null || player.getDead()
                || (zoneIndex != Sonic3kZoneIds.ZONE_HCZ && zoneIndex != Sonic3kZoneIds.ZONE_ICZ)) {
            return;
        }
        var levelManager = GameServices.levelOrNull();
        int act = levelManager != null ? levelManager.getFeatureActId() : 0;
        if (GameServices.module().getLevelEventProvider()
                instanceof Sonic3kLevelEventManager mgr) {
            mgr.ensureZoneRuntimeStateInstalled();
            if (zoneIndex == Sonic3kZoneIds.ZONE_HCZ) {
                HCZWaterSkimHandler.updateAfterPlayablePhysics(player);
            }
        }
    }

    @Override
    public void updateAfterObjectExecution(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        if (player == null || player.getDead() || zoneIndex != Sonic3kZoneIds.ZONE_HCZ) {
            return;
        }
        var levelManager = GameServices.levelOrNull();
        int act = levelManager != null ? levelManager.getFeatureActId() : 0;
        if (GameServices.module().getLevelEventProvider()
                instanceof Sonic3kLevelEventManager mgr) {
            mgr.ensureZoneRuntimeStateInstalled();
            var events = mgr.getHczEvents();
            if (events != null) {
                events.updateSlideTerrainAfterPlayablePhysics(act, player);
            }
        }
    }

    protected int getFeatureZoneId() {
        var levelManager = GameServices.levelOrNull();
        return levelManager != null ? levelManager.getFeatureZoneId() : -1;
    }

    private void updateAizForestFrontPriority(AbstractPlayableSprite player, int zoneIndex) {
        if (zoneIndex != Sonic3kZoneIds.ZONE_AIZ || getFeatureActId() != 1 || player == null) {
            return;
        }

        AizZoneRuntimeState aizState = getAizState();
        boolean forestFrontPhaseActive = aizState != null && aizState.isBattleshipForestFrontPhaseActive();

        // During the post-boss cutscene (egg capsule, results, walk-right,
        // bridge collapse), keep the engine display bucket in front of the
        // forest sprites. Obj_PathSwap owns the independent ROM art_tile bit.
        boolean postBossCutsceneActive = com.openggf.game.sonic3k.objects
                .Aiz2BossEndSequenceState.isCutsceneOverrideObjectsActive()
                || (aizState != null && !aizState.isBossFlagActive()
                    && com.openggf.game.sonic3k.objects.Aiz2BossEndSequenceState
                            .isBridgeDropTriggered());

        if (forestFrontPhaseActive || postBossCutsceneActive) {
            player.setPriorityBucket(RenderPriority.MIN);
            forcedAizForestFrontBucketSprites.add(player);
            return;
        }

        if (forcedAizForestFrontBucketSprites.contains(player)
                && canReleaseAizForestFrontBucket(player)) {
            player.setPriorityBucket(RenderPriority.PLAYER_DEFAULT);
            forcedAizForestFrontBucketSprites.remove(player);
        }
    }

    private boolean canReleaseAizForestFrontBucket(AbstractPlayableSprite player) {
        return !player.getDead()
                && !player.isHurt()
                && !player.isDrowningPreDeath()
                && !player.isDrowningDeath();
    }

    private void initWaterSurfaceManager(Rom rom, int zoneIndex, int actIndex) {
        try {
            RomByteReader reader = RomByteReader.fromRom(rom);
            waterSurfaceManager = new Sonic3kWaterSurfaceManager(rom, reader, zoneIndex, actIndex);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to initialize S3K water surface manager", e);
            waterSurfaceManager = null;
        }
    }

    @Override
    public void reset() {
        aizBattleshipRenderFeature.reset();
        aizTransitionRenderFeature.reset();
        waterSurfaceManager = null;
        forcedAizForestFrontBucketSprites.clear();
        if (slotMachinePanelAnimator != null) {
            slotMachinePanelAnimator.cleanup();
            slotMachinePanelAnimator = null;
        }
        HCZWaterTunnelHandler.reset();
        HCZWaterSkimHandler.reset();
    }

    @Override
    public boolean hasCollisionFeatures(int zoneIndex) {
        return false;
    }

    @Override
    public boolean hasWater(int zoneIndex) {
        // Static check: HCZ is the only S3K zone with water surface sprites.
        // Must not query WaterSystem here because this method may be called
        // before InitWater has run (e.g. from initZoneFeatures).
        // ROM: CheckLevelForWater (sonic3k.asm:9790) — zone 1 (HCZ) has water.
        return zoneHasWaterSurface(zoneIndex);
    }

    /**
     * Static check for zones that have water surface rendering.
     * Unlike {@link #hasWater(int)}, this never queries runtime state,
     * so it is safe to call during any init phase.
     */
    private static boolean zoneHasWaterSurface(int zoneIndex) {
        return zoneIndex == Sonic3kZoneIds.ZONE_HCZ;
    }

    public InitialWaveSplashSstOwner initialWaveSplashSstOwner() {
        return initialWaveSplashSstOwner;
    }

    @Override
    public int getWaterLevel(int zoneIndex, int actIndex) {
        WaterSystem waterSystem = GameServices.water();
        return waterSystem.getWaterLevelY(zoneIndex, actIndex);
    }

    @Override
    public void render(Camera camera, int frameCounter) {
        if (waterSurfaceManager != null && waterSurfaceManager.isInitialized()) {
            com.openggf.level.LevelFrameRuntimeAccess.drawWaterSurface(GameServices.levelOrNull(), GameServices.graphics(),
                    () -> waterSurfaceManager.render(camera, frameCounter));
        }
        // Render water skim splash sprites (at water level, following player)
        HCZWaterSkimHandler.render(camera);
        var levelManager = GameServices.levelOrNull();
        if (levelManager == null || levelManager.getCurrentZone() != Sonic3kZoneIds.ZONE_SLOT_MACHINE) {
            return;
        }
        if (!(GameServices.module().getBonusStageProvider() instanceof Sonic3kBonusStageCoordinator coordinator)) {
            return;
        }
        if (coordinator.activeSlotRuntime() == null) {
            return;
        }
        if (slotMachinePanelAnimator != null && slotMachinePanelAnimator.isInitialized()) {
            coordinator.activeSlotRuntime().syncSlotMachinePanel(slotMachinePanelAnimator);
        }
        // The rotated layout is not drawn here: it belongs to the sprite table
        // (see appendSpritesAfterPriorityBucket) and is displayed with its iteration.
    }

    /**
     * Slots_RenderLayout (sonic3k.asm:98204-98315) runs after Render_Sprites in LevelLoop
     * (sonic3k.asm:7943-7947) and continues the same {@code Sprite_table} from
     * {@code Sprites_drawn}, so the layout pieces follow every Render_Sprites entry
     * (behind them) and the next VBlank publishes them with that iteration's player and
     * objects.
     */
    private void appendSlotLayoutSprites() {
        var levelManager = GameServices.levelOrNull();
        if (levelManager == null || levelManager.getCurrentZone() != Sonic3kZoneIds.ZONE_SLOT_MACHINE
                || !(GameServices.module().getBonusStageProvider() instanceof Sonic3kBonusStageCoordinator coordinator)
                || coordinator.activeSlotRuntime() == null) {
            return;
        }
        coordinator.activeSlotRuntime().renderSlotLayout(GameServices.camera());
    }

    @Override
    public com.openggf.graphics.ForegroundWindow foregroundWindow() {
        var levelManager = GameServices.levelOrNull();
        if (levelManager != null && levelManager.getCurrentZone() == Sonic3kZoneIds.ZONE_LBZ
                && levelManager.getFeatureActId() == 1
                && GameServices.module().getLevelEventProvider() instanceof Sonic3kLevelEventManager manager
                && manager.getLbzEvents() != null) {
            return manager.getLbzEvents().foregroundWindow();
        }
        return null;
    }

    @Override
    public void renderAfterBackground(Camera camera, int frameCounter) {
        var level = GameServices.levelOrNull();
        if (level == null || !com.openggf.level.LevelFrameRuntimeAccess.planesExchangedShown(level)
                || S3kRuntimeStates.currentFbz(GameServices.zoneRuntimeRegistry()).isEmpty()) return;
        com.openggf.game.sonic3k.render.FbzDepartingInterior.draw(
                new com.openggf.game.render.SpecialRenderEffectContext(camera, frameCounter, level, GameServices.graphics()));
    }

    @Override
    public void renderAfterForeground(Camera camera) {
        var levelManager = GameServices.levelOrNull();
        if (levelManager == null) {
            return;
        }
        if (levelManager.getCurrentZone() != Sonic3kZoneIds.ZONE_SLOT_MACHINE) {
            return;
        }
        if (!(GameServices.module().getBonusStageProvider() instanceof Sonic3kBonusStageCoordinator coordinator)) {
            return;
        }
        if (coordinator.activeSlotRuntime() == null) {
            return;
        }
        coordinator.activeSlotRuntime().renderSlotMachineFaceForeground();
    }

    protected int resolveSlotDisplayOriginX(Camera camera) {
        var parallax = GameServices.parallaxOrNull();
        int[] hScroll = parallax != null ? parallax.getHScroll() : null;
        if (hScroll != null && hScroll.length > 0) {
            return -M68KMath.unpackFG(hScroll[0]);
        }
        return camera != null ? camera.getX() : 0;
    }

    protected int resolveSlotDisplayOriginY(Camera camera) {
        var parallax = GameServices.parallaxOrNull();
        if (parallax != null) {
            return parallax.getVscrollFactorFG();
        }
        return camera != null ? camera.getY() : 0;
    }

    @Override
    public void registerSpecialRenderEffects(SpecialRenderEffectRegistry registry, int zoneIndex, int actIndex) {
        if (zoneIndex == Sonic3kZoneIds.ZONE_AIZ) {
            registry.register(aizTransitionRenderFeature);
            if (actIndex == 1) {
                registry.register(aizBattleshipRenderFeature);
            }
        }
        if(zoneIndex==0x0D&&actIndex==1)
            registry.register(new com.openggf.game.sonic3k.render.EndingBackgroundPriorityEffect());
        if (zoneIndex == Sonic3kZoneIds.ZONE_SOZ) {
            registry.register(new com.openggf.game.sonic3k.render.SozBgHighPriorityForegroundOverlayEffect());
            registry.register(com.openggf.game.sonic3k.render.SozBgHighPriorityForegroundOverlayEffect.spritePriorityMask());
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_SSZ) {
            registry.register(new com.openggf.game.sonic3k.render.SszBackgroundPriorityEffect(false));
            registry.register(new com.openggf.game.sonic3k.render.SszBackgroundPriorityEffect(true));
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && actIndex == 0)
            registry.register(new com.openggf.game.sonic3k.render.DezFinalBackgroundPriorityEffect());
        if (zoneIndex == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && actIndex == 0) {
            registry.register(new com.openggf.game.sonic3k.render.LrzBossBackgroundPriorityEffect(false));
            registry.register(new com.openggf.game.sonic3k.render.LrzBossBackgroundPriorityEffect(true));
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_HCZ) {
            registry.register(hczBgHighPriorityForegroundOverlayEffect);
            registry.register(hczWallChaseBgOverlayEffect);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_ICZ && actIndex == 0) {
            registry.register(iczBigSnowPileBackgroundEffect);
            registry.register(iczBigSnowPilePriorityMaskEffect);
        }
    }

    @Override
    public void registerAdvancedRenderModes(AdvancedRenderModeController controller, int zoneIndex, int actIndex) {
        if (zoneIndex == Sonic3kZoneIds.ZONE_AIZ) {
            controller.register(aizTransitionRenderFeature);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_SOZ && actIndex == 0) {
            controller.register(sozForegroundHeatHazeMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_SLOT_MACHINE) {
            controller.register(slotMachineForegroundScrollMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_MGZ && actIndex == 1) {
            controller.register(mgzCollapseForegroundVScrollMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_LBZ && actIndex == 0) {
            controller.register(lbzEndingCollapseForegroundVScrollMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_FBZ && actIndex == 1) {
            controller.register(fbzBossPlaneRenderMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_MHZ && actIndex == 1) {
            controller.register(mhzShipForegroundMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_SSZ && actIndex == 1) {
            controller.register(sszAct2ForegroundMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_DDZ) {
            controller.register(ddzForegroundPlaneRenderMode);
        }
        if (zoneIndex == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && actIndex == 0) {
            controller.register(dezFinalForegroundMode);
        }
    }

    @Override
    public int ensurePatternsCached(GraphicsManager graphicsManager, int baseIndex) {
        if (waterSurfaceManager != null) {
            baseIndex = waterSurfaceManager.ensurePatternsCached(graphicsManager, baseIndex);
        }
        baseIndex = HCZWaterSkimHandler.ensurePatternsCached(graphicsManager, baseIndex);
        return baseIndex;
    }

    @Override
    public boolean isIntroOceanPhaseActive(int zoneIndex, int actIndex) {
        if (zoneIndex != 0 || actIndex != 0) {
            return false;
        }
        AizZoneRuntimeState state = getAizState();
        if (state != null && state.isMainLevelPhaseActive()) {
            return false;
        }
        return !GameServices.camera().isLevelStarted();
    }

    @Override
    public float getVdpNametableBase(int zoneIndex, int actIndex, int cameraX, int tilemapWidthTiles) {
        if (zoneIndex != 0 || actIndex != 0) {
            return 0.0f;
        }
        return introNametableBase(cameraX, AizPlaneIntroInstance.getIntroScrollOffset());
    }

    private static float introNametableBase(int cameraX, int introOffset) {
        if (introOffset < 0) {
            return 0.0f;  // Pure ocean phase: no positions overwritten
        }
        // Overflow = total number of nametable column overwrites since scrolling began.
        // BG tile = cameraX / 16 (BG at half speed, 8px/tile).
        // First overwrite when bgTile = VDP_WRAP(64) - SCREEN_TILES(40) + 1 = 25.
        // NOT clamped: the shader decomposes overflow into gen/partial to handle
        // multiple wrap cycles (each position gets overwritten every 64 scroll steps).
        int bgTile = Math.floorDiv(cameraX, 16);
        return Math.max(0.0f, (float) (bgTile - 24));
    }

    @Override
    public boolean shouldSuppressHud(int zoneIndex, int actIndex) {
        // Level loc_6460 clears Level_started_flag for this scene;
        // Render_Sprites skips Render_HUD at loc_1AD4A (sonic3k.asm:36366).
        if (Sonic3kLevelResourceProfile.isHpzSanctuary(zoneIndex, actIndex)) return true;
        if(zoneIndex==0x0D&&actIndex==1)return true; // Level loc_6460 disables the native HUD timer.
        var ending = com.openggf.game.sonic3k.ending.S3kEndingCoordinator
                .current(GameServices.zoneRuntimeRegistryOrNull()).orElse(null);
        if (ending != null && ending.initialized()) return true;
        if (zoneIndex != 0 || actIndex != 0) {
            return false;
        }
        // Hide HUD during AIZ intro until Camera marks level as started
        return !GameServices.camera().isLevelStarted();
    }

    @Override
    public boolean shouldSuppressInitialTitleCard(int zoneIndex, int actIndex) {
        // Obj_TitleCardInit: $D01 is a scene, so delete before art submission.
        if (zoneIndex == 0x0D && actIndex == 1) return true;
        // The ROM's $1701 arena restart bypasses Obj_TitleCard explicitly.
        if (zoneIndex == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && actIndex == 1) {
            return true;
        }
        if (zoneIndex != 0 || actIndex != 0) {
            return false;
        }
        // A saved origin takes the title branch (sonic3k.asm:7734-7740)
        // even for Sonic. loc_62B6 (sonic3k.asm:7762-7767) installs
        // the title whose teardown still owns LoadEnemyArt.
        if (Sonic3kBootstrapResolver.hasSavedOrigin(zoneIndex)) {
            return false;
        }
        SonicConfigurationService configService = GameServices.configuration();
        if (configService.getBoolean(SonicConfiguration.S3K_SKIP_INTROS)
                || !com.openggf.game.session.GameplayRunRouting.currentPolicy().zoneIntros()) {
            return false;
        }
        return Sonic3kBootstrapResolver.isSonicMain(configService);
    }

    @Override
    public boolean shouldSuppressUnderwaterPalette(int zoneIndex, int actIndex) {
        if (zoneIndex != Sonic3kZoneIds.ZONE_HCZ) {
            return false;
        }
        // HCZ1 keeps real water gameplay and a visible surface from the start, but the
        // underwater palette split does not engage until the first water-height switch.
        WaterSystem ws = GameServices.water();
        return actIndex == 0 && ws != null && ws.getWaterLevelY(zoneIndex, actIndex) == 0x0500;
    }

    @Override
    public float getWaterlineOffset(int zoneIndex, int actIndex) {
        // S3K Handle_Onscreen_Water_Height uses Water_level - Camera_Y_pos
        // directly; object placement and foreground masking must align to that.
        return 0.0f;
    }

    @Override
    public boolean useSpriteSatMasking(int zoneIndex) {
        // SOZ uses Map_SOZ1EndDoor's sand-surface mask, the placed Obj_SpriteMask,
        // and the end-boss laser mask. Their marker/companion pairs require the
        // same SAT post-pass as Gumball; ordinary painter rendering drops them.
        // SSZ loc_65B24 sets Spritemask_flag for the stationary Death Egg mask
        // (Map_SpriteMask frame $C), hiding the rising egg below the skyline.
        return zoneIndex == Sonic3kZoneIds.ZONE_GUMBALL || zoneIndex == Sonic3kZoneIds.ZONE_SOZ
                || zoneIndex == Sonic3kZoneIds.ZONE_SSZ
                || zoneIndex == Sonic3kZoneIds.ZONE_LRZ
                || zoneIndex == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ;
    }

    protected AizZoneRuntimeState getAizState() {
        return GameServices.hasRuntime()
                ? S3kRuntimeStates.currentAiz(GameServices.zoneRuntimeRegistry()).orElse(null)
                : null;
    }

    protected int getFeatureActId() {
        var levelManager = GameServices.levelOrNull();
        return levelManager != null ? levelManager.getFeatureActId() : 0;
    }

}
