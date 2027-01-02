package com.openggf.game.sonic3k.events;

import com.openggf.camera.Camera;
import com.openggf.game.RuntimeArtAdmissionPolicy;
import com.openggf.game.TitleCardResetGates;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.resources.S3kKosRamDestinations;
import com.openggf.game.sonic3k.resources.S3kKosTransitionPreflight;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.level.LevelReloadPreparationAccess;
import com.openggf.level.LevelContinuationCarry;
import java.io.IOException;

import com.openggf.game.sonic3k.objects.LrzDomeLavaPlatformObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.mutation.LayoutMutationContext;
import com.openggf.game.mutation.LevelMutationSurface;
import com.openggf.game.sonic3k.Sonic3kZoneFeatureProvider;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.render.LrzRockSpriteRenderer;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.game.mutation.MutationEffects;

/**
 * Lava Reef screen and background events for {@code $900}, {@code $901} and the boss act
 * {@code $1600}.
 *
 * <p>{@code LRZ1_ScreenEvent} (sonic3k.asm:115245-115260) and {@code LRZ2_ScreenEvent}
 * (115670-115673) both start by adding {@code Screen_shake_offset} to {@code Camera_Y_pos_copy},
 * and every background-event exit tail-calls {@code ShakeScreen_Setup} (115318, 115364, 115388,
 * 115682) to produce the next frame's offset. The engine runs that setup once at the head of its
 * screen-event pass, exactly as it does for Hidden Palace, so the word this frame's event and
 * {@code SwScrlLrz} read is the one the previous setup left in
 * {@link LrzZoneRuntimeState#appliedScreenShakeOffset()}.
 *
 * <p>Act 1 also answers {@code Events_bg+$0C}, the rock crusher's chunk-edit request: a negative
 * word selects the {@code $44/$00/$4A} and {@code $3E/$00/$4B} edits at {@code loc_56B2C} and a
 * positive one the single {@code $9C} write, and either way {@code loc_56B54} clears the word and
 * redraws the screen directly. The crusher and those edits are slice 3d; the request word already
 * lives in the runtime state so rewind captures it before the writer exists.
 *
 * <p>Still to arrive, by slice: the {@code LRZ1_BackgroundEvent} stage machine and the seamless
 * {@code $901} handover ({@code loc_56CAA}), the dome regions ({@code sub_56DCA}), and the whole
 * {@code $1600} branch (screen stages, flash sequence, autoscroll, end boss).
 */
public class Sonic3kLRZEvents extends Sonic3kZoneEvents {

    /**
     * {@code ShakeScreen_Setup} followed by {@code LRZ1_ScreenEvent}/{@code LRZ2_ScreenEvent}'s
     * {@code move.w (Screen_shake_offset).w,d0 / add.w d0,(Camera_Y_pos_copy).w}. The copy is the
     * sprite and foreground vertical scroll source, so this is the only place the Lava Reef shake
     * enters the camera.
     *
     * @param frameCounter ROM {@code Level_frame_counter} as {@code ShakeScreen_Setup} reads it
     * @param playerDeadOrRestarting ROM {@code Player_1+routine >= 6}
     */
    public void advanceScreenShakeAndApplyToCameraCopy(int frameCounter,
                                                       boolean playerDeadOrRestarting) {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null) {
            return;
        }
        lrz.advanceScreenShake(frameCounter, playerDeadOrRestarting);
        applyScreenEventShake(camera(), lrz.appliedScreenShakeOffset());
    }

    /** {@code add.w d0,(Camera_Y_pos_copy).w}. */
    static void applyScreenEventShake(Camera camera, int screenShakeOffset) {
        camera.setYCopy((short) (camera.getYCopy() + screenShakeOffset));
    }

    /**
     * {@code LRZ1_ScreenEvent}'s chunk edits (sonic3k.asm:115247-115270). {@code a3} is
     * {@code Level_layout_main} (the {@code ScreenEvents} preamble at :102283 loads it), whose
     * entries are longs -- {@code Layout_row_index_mask} is {@code $7C} (:102253) -- so the
     * {@code movea.w} at {@code $38(a3)}, {@code $3C(a3)} and {@code $40(a3)} reads the FOREGROUND
     * row pointer of layout rows 14, 15 and 16, and {@code lea $1D(a1)} indexes column 29 of that
     * row. The rock crusher's own bridge positions confirm the reading independently: subtype 0
     * drops slabs at {@code ($F00,$760)} and {@code ($F80,$760)}, which are columns 30 and 31 of
     * row 14, and the other subtype at {@code ($540,$860)}, column 10 of row 16.
     *
     * <p>The engine calls the ROM's {@code $80 x $80} unit a <em>block</em>, so each write is one
     * {@code setBlockInMap(0, column, row, id)} on the foreground layer.
     */
    private static final int CRUSHER_EDIT_FIRST_COLUMN = 29;
    private static final int CRUSHER_EDIT_ROW_A = 14;
    private static final int CRUSHER_EDIT_ROW_B = 15;
    private static final int CRUSHER_EDIT_ROW_C = 16;
    /** {@code move.b #$44 / #0 / #$4A} at {@code loc_56B2C} (:115257-115260). */
    private static final int[] CRUSHER_EDIT_ROW_A_IDS = {0x44, 0x00, 0x4A};
    /** {@code move.b #$3E / #0 / #$4B} at {@code loc_56B2C} (:115262-115265). */
    private static final int[] CRUSHER_EDIT_ROW_B_IDS = {0x3E, 0x00, 0x4B};
    /** {@code move.b #$9C,$A(a1)} on the positive branch (:115253). */
    private static final int CRUSHER_EDIT_POSITIVE_COLUMN = 10;
    private static final int CRUSHER_EDIT_POSITIVE_ID = 0x9C;

    /**
     * {@code LRZ1_BackgroundInit} (sonic3k.asm:115285-115288): with {@code Player_mode} 3
     * (Knuckles) it takes the background layout's row 1 pointer and writes {@code $F6}
     * ({@code move.b #-$A,4(a1)}) into its column 4 -- one chunk, once, before the first
     * deformation. Everything else in that routine is the row-0 repeat the engine's plane period
     * already gives and the first {@code LRZ1_Deform}.
     */
    private static final int KNUCKLES_BG_CHUNK_LAYER = 1;
    private static final int KNUCKLES_BG_CHUNK_ROW = 1;
    private static final int KNUCKLES_BG_CHUNK_COLUMN = 4;
    private static final int KNUCKLES_BG_CHUNK_ID = 0xF6;

    /** {@code move.w #$C,(Events_routine_bg)} at {@code loc_56BD2} (sonic3k.asm:115338). */
    public static final int BG_STAGE_ACT_CHANGE = 0x0C;
    /** {@code LRZ2_128x128_Secondary_Kos} and {@code LRZ2_16x16_Secondary_Kos} (sonic3k.asm:202272-202280). */
    private static final int ACT2_SECONDARY_CHUNK_SOURCE = 0x1BC738;
    private static final int ACT2_SECONDARY_BLOCK_SOURCE = 0x1B8A96;
    /** {@code Chunk_table+$180} and {@code Block_table+$128} (sonic3k.asm:115325-115330). */
    private static final int ACT2_SECONDARY_CHUNK_OFFSET = 0x180;
    private static final int ACT2_SECONDARY_BLOCK_OFFSET = 0x128;
    /** {@code ArtKosM_LRZ2_Secondary} (sonic3k.lst: ROM {@code $1B97D6}). */
    private static final int ACT2_SECONDARY_ART_SOURCE = 0x1B97D6;
    /** {@code move.w #tiles_to_bytes($090),d2} at {@code loc_56BD2} (sonic3k.asm:115332). */
    private static final int ACT2_SECONDARY_ART_TILE = 0x090;
    /** {@code moveq #$30,d0 / jsr (Load_PLC)} at {@code loc_56BD2} (sonic3k.asm:115334-115335). */
    private static final int ACT2_PLC = 0x30;
    /** {@code move.w #$2C00,d0} at {@code loc_56CAA} (sonic3k.asm:115407). */
    private static final int ACT2_REBASE_X = 0x2C00;
    /** {@code Dynamic_object_RAM+object_size}, the first slot {@code Offset_ObjectsDuringTransition} walks. */
    private static final int FIRST_ROM_WORLD_OFFSET_SLOT = 4;
    /** {@code Breathing_bubbles}: the {@code dbf} count ends exclusive here. */
    private static final int LAST_ROM_WORLD_OFFSET_SLOT_EXCLUSIVE = 94;

    /** {@code PalLoad_Line1} writes {@code Normal_palette_line_2}: engine line 1. */
    private static final int MINIBOSS_PALETTE_FIRST_LINE = 1;
    /** One Genesis palette line: sixteen words. */
    private static final int PALETTE_LINE_BYTES = 0x20;
    /** Pal_LRZBossFire (sonic3k.asm:161641-161644), three successive rows. */
    private static final int BOSS_FIRE_PALETTE = 0x79726;

    @com.openggf.game.rewind.RewindTransient(reason = "decoded ROM art; the captured opening stage decides whether it shows")
    private Pattern[] openingArt;
    @com.openggf.game.rewind.RewindTransient(reason = "act 1's pixels under that art, held only while it shows")
    private Pattern[] residentArt;

    // LRZ1_/LRZ2_BackgroundInit's one-shot marks live in LrzZoneRuntimeState so rewind restores
    // them. LRZ2_BackgroundInit (skdisasm 044fa46 sonic3k.asm:115750-115763) runs on a direct $901 load and leaves
    // Events_routine_bg on 8. The seamless change does not run it at all -- loc_56CAA calls
    // Load_Level, not the background initializer, and ends on clr.w (Events_routine_bg) -- so
    // requestAct2Reload marks act 2's new state and it starts on LRZ2_BackgroundEvent's stage 0.

    @Override
    public void update(int act, int frameCounter) {
        if (state() != null && state().zoneIndex() == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && act == 0) {
            advanceBossScreen();
            LrzBossBackgroundStageMachine.advance(state(),camera().getX(),camera().getY(),camera().getMaxY(),()-> {
                camera().setMaxX((short)0xA00); camera().setMinY(camera().getY());
                // loc_59C8C fixes the native 320px arena at Camera_X=$A00.
                // Widescreen presents that same arena in the viewport centre;
                // bounds remain native because they also constrain the players.
                // This projection starts only after the native entry gate passes.
                state().setCenterNativeArenaCamera(true);
                camera().setX((short) com.openggf.camera.NativeViewportFraming.visibleLeft(
                        0xA00, camera().getWidth()));
                levelManager().getObjectManager().createDynamicObject(
                        com.openggf.game.sonic3k.objects.LrzEndBossObjectInstance::new);
            });
            return;
        }
        // LRZ1_ScreenEvent reads Events_bg+$0C before anything else draws (:115247-115250); with
        // no pending edit it is loc_56B5E, DrawTilesAsYouMove only, which the engine's own tile
        // streaming already does. The stage machines arrive with their slices.
        applyBackgroundInit(act);
        applyPendingChunkEdit(act);
        if (state() != null) publishOpeningArt(state());
        if (advanceSeamlessActChange(act)) {
            // loc_56BD2 and loc_56CAA both leave through loc_56D16, so the frame still draws;
            // what they do not do is run sub_56DCA, the dome-region test.
            advanceRockSpriteWindow();
            return;
        }
        advanceDomeRegions(act);
        advanceAct2Background(act);
        advanceRockSpriteWindow();
    }

    /**
     * SwScrlLrz3 returns to the distant view at sub_59D82
     * (sonic3k.asm:119649-119659) on a hosted exit. The checkpoint at
     * loc_59A9A (sonic3k.asm:119360-119368) and the flash at loc_7944C
     * (sonic3k.asm:161378-161387) stage the same fire colours.
     * Obj_LRZEndBoss (sonic3k.asm:161646-161659) replaces all 16 display
     * colours in line 2 via PalLoad_Line1 (sonic3k.asm:180128-180136).
     * AnPal_LRZ3 (sonic3k.asm:3929-3961) cycles lines 3 and 4. The capsule
     * script at word_78EAA (sonic3k.asm:160963-160969) also writes line 3.
     */
    public void restoreMountainPalette() {
        var registry = paletteRegistryOrNull();
        byte[] colours = registry == null ? fireLine(1) : registry.targetSegaData(1, 0, 16);
        S3kPaletteWriteSupport.applyLine(registry, levelManager().getCurrentLevel(), graphics(),
                S3kPaletteOwners.LRZ_BOSS_FIRE, S3kPaletteOwners.PRIORITY_ZONE_EVENT, 1, colours, true);
    }

    private byte[] fireLine(int line) {
        try {
            return rom().readBytes(BOSS_FIRE_PALETTE + (line - 1) * PALETTE_LINE_BYTES, PALETTE_LINE_BYTES);
        } catch (IOException failure) {
            throw new IllegalStateException("LRZ3 fire palette", failure);
        }
    }

    /** LRZ3_ScreenInit, after player/camera load and before the first object pass. */
    public void initializeBossScreen() {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ
                || lrz.actIndex() != 0 || lrz.bossAct().initialized()) return;
        var player = spriteManager().getMainPlayable();
        if (player == null) return;
        var boss = lrz.bossAct();
        boss.markInitialized();
        allocateBossLavaSurface();
        camera().setMaxX((short) 0);
        if ((player.getCentreX() & 0xFFFF) >= 0x480) {
            // loc_59A9A stages the fire palette in Target_palette before entry fade.
            var registry = paletteRegistryOrNull();
            for (int line = 1; line <= 3; line++) {
                byte[] patch = fireLine(line);
                if (registry != null) registry.applyTargetPatch(S3kPaletteOwners.LRZ_BOSS_FIRE, line, 0, patch);
                // Entry uses an opaque overlay. Publish its revealed palette as FBZ does.
                S3kPaletteWriteSupport.applyLine(registry, levelManager().getCurrentLevel(), graphics(),
                        S3kPaletteOwners.LRZ_BOSS_FIRE, S3kPaletteOwners.PRIORITY_ZONE_EVENT, line, patch, true);
            }
            S3kPaletteWriteSupport.resolvePendingWritesNow(registry, levelManager().getCurrentLevel(), graphics());
            // FixBugs=0: the two .offset writes target Stack_contents+$10/$14
            // ($FD10/$FD14), not Player_1. They do not reposition the player.
            camera().setX((short) 0x920); camera().setMinX((short) 0x920); camera().setMaxX((short) 0x920);
            camera().setY((short) 0x2F0); camera().setMinY((short) 0x2F0); camera().setMaxY((short) 0x2F0);
            camera().setMaxYTarget((short) 0x2F0);
            // clr.w (Camera_X_pos+2).w / clr.w (Camera_Y_pos+2).w
            com.openggf.camera.CameraSubpixelAccess.setXFraction(camera(), 0);
            boss.setCameraFractionY(0);
            boss.setAutoscrollRoutine(0x10);
            boss.setAutoscrollDelay(0x2D);
            boss.setForegroundRoutine(0xC);
        }
        levelManager().resetTileOffsetPositionActualForFullRefresh();
        refreshPlaneFull();
    }

    private void allocateBossLavaSurface() {
        // LRZ3_BackgroundInit (sonic3k.asm:119492-119498) allocates Obj_59FC4
        // before Load_Sprites.
        var objects = levelManager().getObjectManager();
        if (objects != null && objects.activeObjectsOfType(
                com.openggf.game.sonic3k.objects.LrzBossLavaSurfaceObjectInstance.class).isEmpty()) {
            objects.createDynamicObject(com.openggf.game.sonic3k.objects.LrzBossLavaSurfaceObjectInstance::new);
        }
    }

    private void advanceBossScreen() {
        initializeBossScreen();
        var boss = state().bossAct();
        if (boss.foregroundRoutine() == 0) {
            LevelContinuationCarry.restoreCounters(levelManager());
            boss.setForegroundRoutine(4); // loc_59B42 falls through to loc_59B46.
        }
        if (boss.foregroundRoutine() == 4) {
            if (boss.consumeForegroundRequest()) {
                int[] ids = {0x16, 0x15, 0x16, 0x15, 0x16};
                for (int column = 0; column < ids.length; column++) applyLayoutWrite(0, 9, column, ids[column]);
                boss.setForegroundRoutine(8);
                refreshPlaneFull();
                return; // Refresh_PlaneScreenDirect replaces the common tail.
            }
            if (camera().getY() == camera().getMaxY()) camera().setMinY(camera().getY());
        } else if (boss.foregroundRoutine() == 8 && boss.consumeForegroundRequest()) {
            // clr.w (Camera_X_pos+2).w / clr.w (Camera_Y_pos+2).w
            com.openggf.camera.CameraSubpixelAccess.setXFraction(camera(), 0);
            boss.setCameraFractionY(0);
            boss.setAutoscrollRoutine(0);
            boss.setForegroundRoutine(0xC);
        }
        if (boss.chunkEditX() != 0) {
            int column = boss.chunkEditX() >>> 7, row = boss.chunkEditY() >>> 7;
            applyLayoutWrite(0, row, column, 0x17);
            applyLayoutWrite(0, row, column + 1, 0x17);
            boss.clearChunkEdit();
        }
    }

    /** SpecialEvents precedes the native player slots, independently of ScreenEvents. */
    public void updateBossSpecialEvents() {
        var lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ || lrz.actIndex() != 0) return;
        // loc_59E46 (sonic3k.asm:119749-119760) owns the delay as well as the scroll.
        if (stockDeathHoldsSpecialEvents()) return;
        LrzBossAutoscroll.advance(lrz.bossAct(), camera(), spriteManager().getMainPlayable(),
                spriteManager().getSidekicks());
    }

    /**
     * {@code LRZ2_BackgroundInit} (sonic3k.asm:115701-115714) and then
     * {@code LRZ2_BackgroundEvent} (:115722-115784), which act 2 dispatches every frame in place
     * of act 1's.
     *
     * <p>The initializer is skipped for the seamless change on purpose: {@code loc_56CAA} runs
     * {@code Load_Level}, which does not re-enter the background initializer, and leaves the
     * routine word clear, so the act-2 event's stage 0 is what refills plane B after the change.
     */
    private void advanceAct2Background(int act) {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ || act != 1) {
            return;
        }
        if (!lrz.act2BackgroundInitialised()) {
            lrz.markAct2BackgroundInitialised();
            spawnDeathEggBackground();
            // loc_56FD2: Events_routine_bg = 8, sub_57082, Reset_TileOffsetPositionEff,
            // Refresh_PlaneFull, ApplyDeformation. The deformation is SwScrlLrz's already.
            lrz.setBackgroundRoutine(Lrz2BackgroundStageMachine.BG_STAGE_STEADY);
            resetEffectiveTileOffsets();
            refreshPlaneFull();
            return;
        }
        if (lrz.backgroundRoutine() == Lrz2BackgroundStageMachine.BG_STAGE_ARM_REFRESH) {
            spawnDeathEggBackground();
        }
        Lrz2BackgroundStageMachine.advance(lrz, this::resetEffectiveTileOffsets);
    }

    /** LRZ2_BackgroundInit / loc_5700C each attempt AllocateObject once, without retry. */
    private void spawnDeathEggBackground() {
        var manager = levelManager() == null ? null : levelManager().getObjectManager();
        if (manager != null) manager.createDynamicObject(() ->
                new com.openggf.game.sonic3k.objects.LrzDeathEggBackgroundInstance(
                        new ObjectSpawn(0, 0, 0, 0, 0, false, 0)));
    }

    /** ROM {@code Reset_TileOffsetPositionEff}. */
    private void resetEffectiveTileOffsets() {
        LevelManager manager = levelManager();
        if (manager != null) {
            manager.resetTileOffsetPositionEffectiveForFullRefresh();
        }
    }

    /** ROM {@code Refresh_PlaneFull}, from {@code LRZ2_BackgroundInit}'s {@code moveq #0,d1}. */
    private void refreshPlaneFull() {
        LevelManager manager = levelManager();
        if (manager != null) {
            manager.refreshFullTilemapPlanesFromCurrentLayout(0);
            // LRZ2 loc_5705C follows Refresh_PlaneFull with Draw_TileRow;
            // LRZ3 uses DrawBGAsYouMove (and later DrawTilesVDeform2).
            // Our source-window renderer supplies those streamed layout rows.
            // Retaining the initial 64x32 image instead wraps source Y=$100
            // to row zero, cutting the cavern background across the screen.
            manager.getTilemapManager().resetBgIncrementalShiftBaseline();
        }
    }

    /**
     * {@code LRZ1_BackgroundEvent} stage 0's {@code Events_fg_5} branch ({@code loc_56BD2},
     * sonic3k.asm:115320-115339) and stage {@code $C}, the act change itself ({@code loc_56CAA},
     * sonic3k.asm:115393-115420).
     *
     * <p>The two halves exist together on purpose: stage 0 advancing {@code Events_routine_bg} to
     * {@code $C} with no stage {@code $C} behind it would leave the background event pointing at a
     * stage that never draws again.
     *
     * @return true when this frame belonged to the change, so the dome-region test does not run
     */
    private boolean advanceSeamlessActChange(int act) {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ || act != 0) {
            return false;
        }
        if (lrz.backgroundRoutine() == BG_STAGE_ACT_CHANGE) {
            if (lrz.act2Opening().compareTo(LrzZoneRuntimeState.Act2Opening.READY) >= 0) colourAct2Opening(lrz);
            else applyActChangeWhenArtIsReady(lrz);
            return true;
        }
        // Only stage 0 (loc_56BD2) reads Events_fg_5: stages 4 (loc_56C6E) and 8 (loc_56C88)
        // never look at the word (LRZ1_BackgroundEvent_Index, sonic3k.asm:115310-115317).
        if (lrz.backgroundRoutine() != LrzBackgroundStageMachine.BG_STAGE_NORMAL) {
            return false;
        }
        // tst.w (Events_fg_5) / beq loc_56C28: with the word clear this is the ordinary stage 0.
        if (lrz.eventsFg5() == 0) {
            return false;
        }
        armActChange(lrz);
        return true;
    }

    /**
     * {@code loc_56BD2}: clear {@code Events_fg_5}, queue the act-2 secondary resources and PLC
     * {@code $30}, and step the background routine to {@code $C}. The two direct table jobs
     * precede the module job in {@code loc_56BD2} (sonic3k.asm:115320-115339).
     */
    private void armActChange(LrzZoneRuntimeState lrz) {
        try {
            var rom = rom();
            var directQueue = directKosQueue();
            var moduleQueue = moduleKosQueue();
            S3kKosTransitionPreflight.validate(rom, directQueue, moduleQueue,
                    ACT2_SECONDARY_CHUNK_SOURCE, ACT2_SECONDARY_BLOCK_SOURCE, ACT2_SECONDARY_ART_SOURCE);
            lrz.setEventsFg5(0);
            lrz.setAct2ChunkJobOrdinal(directQueue.queueStandardKos(rom, ACT2_SECONDARY_CHUNK_SOURCE,
                    S3kKosRamDestinations.CHUNK_TABLE + ACT2_SECONDARY_CHUNK_OFFSET).ordinal());
            lrz.setAct2BlockJobOrdinal(directQueue.queueStandardKos(rom, ACT2_SECONDARY_BLOCK_SOURCE,
                    S3kKosRamDestinations.blockTableOffset(ACT2_SECONDARY_BLOCK_OFFSET)).ordinal());
            lrz.setAct2ArtJobOrdinal(moduleQueue.queue(
                    rom, ACT2_SECONDARY_ART_SOURCE, ACT2_SECONDARY_ART_TILE).ordinal());
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot queue the Lava Reef act 2 secondary resources", failure);
        }
        if (lrz.act2Opening() == LrzZoneRuntimeState.Act2Opening.NONE) {
            LevelReloadPreparationAccess.prepareResidentActTransition(levelManager(),
                    Sonic3kZoneIds.ZONE_LRZ, 1, null, false);
            applyPlc(ACT2_PLC);
        }
        lrz.setBackgroundRoutine(BG_STAGE_ACT_CHANGE);
    }

    /**
     * {@code loc_56CAA}: {@code tst.b (Kos_modules_left) / bne} holds the change until the queued
     * art has landed, and then the whole swap happens on one frame.
     */
    private void applyActChangeWhenArtIsReady(LrzZoneRuntimeState lrz) {
        if (lrz.act2ArtJobOrdinal() < 0) {
            // Stage $C is only ever entered from armActChange, which always leaves an ordinal.
            // Changing the act from here would skip tst.b (Kos_modules_left) and leave act 2
            // running on act 1's patterns at tile $090, silently and only visually.
            throw new IllegalStateException(
                    "Lava Reef stage $C reached with no queued act 2 art job");
        }
        if (publishReadyAct2Terrain(lrz.act2ChunkJobOrdinal(), true)) {
            lrz.setAct2ChunkJobOrdinal(-1);
        }
        if (publishReadyAct2Terrain(lrz.act2BlockJobOrdinal(), false)) {
            lrz.setAct2BlockJobOrdinal(-1);
        }
        var handle = hardwareTiming().pendingHandle(HardwareWorkKind.KOS_MODULE_QUEUE,
                lrz.act2ArtJobOrdinal()).orElseThrow();
        if (!moduleKosQueue().isReady(handle)) {
            return;
        }
        if (lrz.act2ChunkJobOrdinal() >= 0 || lrz.act2BlockJobOrdinal() >= 0) {
            throw new IllegalStateException("Lava Reef act 2 module passed its direct terrain jobs");
        }
        byte[] art = moduleKosQueue().claim(handle);
        lrz.setAct2ArtJobOrdinal(-1);
        if (lrz.act2Opening() == LrzZoneRuntimeState.Act2Opening.LOADING) {
            openingArt = LrzActTransitionHandoff.decode(art);
            lrz.setAct2Opening(LrzZoneRuntimeState.Act2Opening.READY);
            publishOpeningArt(lrz);
            return;
        }
        requestAct2Reload(art);
    }

    /**
     * A hosted fight has no results to set {@code Events_fg_5}, and runs on into another act. It loads act 2's
     * blocks and art as the game does, but keeps act 1 and only shows the columns that lead out of the arena.
     */
    public void openAct2() {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.act2Opening() != LrzZoneRuntimeState.Act2Opening.NONE) return;
        lrz.setAct2Opening(LrzZoneRuntimeState.Act2Opening.LOADING);
        setEventsFg5(true);
    }

    /** Null until {@link #openAct2} has brought in everything those columns show. */
    public com.openggf.game.internal.HostedEncounterEntry.Onward act2Opening() {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.act2Opening() != LrzZoneRuntimeState.Act2Opening.READY
                || !(levelManager().getCurrentLevel() instanceof Sonic3kLevel level)) return null;
        try {
            return LrzAct2Opening.columns(rom(), level, com.openggf.camera.CameraPresentationAccess.width(camera()));
        } catch (IOException failure) {
            throw new IllegalStateException("Lava Reef act 2 layout", failure);
        }
    }

    /** A rewind restores the blocks but not the pixels, so a step back before the load returns act 1's own. */
    private void publishOpeningArt(LrzZoneRuntimeState lrz) {
        boolean wanted = lrz.act2Opening().compareTo(LrzZoneRuntimeState.Act2Opening.READY) >= 0;
        if (openingArt == null || wanted == (residentArt != null)) return;
        var shown = wanted ? openingArt : residentArt;
        if (wanted) {
            var level = levelManager().getCurrentLevel();
            residentArt = new Pattern[openingArt.length];
            for (int tile = 0; tile < residentArt.length; tile++) {
                residentArt[tile] = new Pattern();
                residentArt[tile].copyFrom(level.getPattern(ACT2_SECONDARY_ART_TILE + tile));
            }
        } else residentArt = null;
        LrzActTransitionHandoff.publish(shown, ACT2_SECONDARY_ART_TILE, this);
        levelManager().flushQueuedLayoutMutations();
    }

    /**
     * {@code loc_78B08} (sonic3k.asm:160612-160628) also stops the view from going back past the change. A hosted
     * exit leaves the way back open, so the rocks get the fight's colours back before they return to the picture.
     */
    private void colourAct2Opening(LrzZoneRuntimeState lrz) {
        var level = levelManager();
        int left = com.openggf.camera.CameraPresentationAccess.leftWithShake(camera())
                + com.openggf.level.LevelFrameRuntimeAccess.runwayTravel(level);
        boolean cave = LrzAct2Opening.rocksLeft(left) || com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(level);
        if (cave == (lrz.act2Opening() == LrzZoneRuntimeState.Act2Opening.COLOURED)) return;
        if (!cave) {
            byte[] rocks = lrz.leaveAct2Colours();
            for (int line = 1; line <= 3; line++) {
                S3kPaletteWriteSupport.applyLine(paletteRegistryOrNull(), level.getCurrentLevel(), graphics(),
                        S3kPaletteOwners.ZONE_EVENT_PALETTE_LOAD, S3kPaletteOwners.PRIORITY_ZONE_EVENT, line,
                        java.util.Arrays.copyOfRange(rocks, (line - 1) * PALETTE_LINE_BYTES, line * PALETTE_LINE_BYTES), true);
            }
            return;
        }
        var rocks = java.nio.ByteBuffer.allocate(LrzZoneRuntimeState.ROCK_COLOUR_BYTES);
        for (int colour = 16; colour < 64; colour++) {
            rocks.putShort((short) com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(
                    level.getCurrentLevel().getPalette(colour >> 4).getColor(colour & 15)));
        }
        lrz.showAct2Colours(rocks.array());
        loadPalette(1, Sonic3kConstants.PAL_LRZ2_ADDR);
        loadPalette(2, Sonic3kConstants.PAL_LRZ_MINIBOSS_3_ADDR);
        loadPalette(3, Sonic3kConstants.PAL_LRZ_MINIBOSS_3_ADDR + PALETTE_LINE_BYTES);
    }

    private boolean publishReadyAct2Terrain(long ordinal, boolean chunkTable) {
        if (ordinal < 0) {
            return false;
        }
        var handle = hardwareTiming().pendingHandle(HardwareWorkKind.KOS_DECOMPRESSION_QUEUE,
                ordinal).orElseThrow();
        var queue = directKosQueue();
        if (!queue.isReady(handle)) {
            return false;
        }
        var manager = levelManager();
        if (!(manager.getCurrentLevel() instanceof Sonic3kLevel level)) {
            throw new IllegalStateException("Lava Reef transition needs an active S3K level");
        }
        byte[] payload = queue.claim(handle);
        zoneLayoutMutationPipeline().applyImmediately(context -> {
            // The engine's block IDs index the ROM chunk table, and its chunk IDs index
            // the ROM block table. Publish the completed writes while the LRZ1 layout is live.
            if (chunkTable) {
                level.applyBlockOverlay(payload, ACT2_SECONDARY_CHUNK_OFFSET, false);
            } else if (state().act2Opening() == LrzZoneRuntimeState.Act2Opening.NONE) {
                level.applyChunkOverlay(payload, ACT2_SECONDARY_BLOCK_OFFSET, false);
            } else {
                applyOpeningChunks(level, payload);
            }
            return MutationEffects.redrawAllTilemaps();
        }, new LayoutMutationContext(LevelMutationSurface.forLevel(level), manager::applyMutationEffects));
        return true;
    }

    private void applyOpeningChunks(Sonic3kLevel level, byte[] payload) {
        try {
            LrzAct2Opening.applyChunks(rom(), level, payload, ACT2_SECONDARY_BLOCK_OFFSET);
        } catch (IOException failure) {
            throw new IllegalStateException("Lava Reef act 2 floor shapes", failure);
        }
    }

    /**
     * The reload half of {@code loc_56CAA}. It is applied <b>synchronously</b> because the ROM
     * runs {@code Load_Level}, {@code LoadSolids} and the {@code -$2C00} rebase inside this
     * background-event dispatch; deferring it to the next loop iteration would leave one frame
     * drawn from the old act. {@code SozAct1Events.requestAct2Reload} is the precedent.
     */
    private void requestAct2Reload(byte[] act2SecondaryArt) {
        var handoff = seamlessTransitionResourceHandoffs().register(
                new LrzActTransitionHandoff(act2SecondaryArt, ACT2_SECONDARY_ART_TILE, this));
        Camera camera = camera();
        SeamlessLevelTransitionRequest request = SeamlessLevelTransitionRequest.builder(
                        SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .targetZoneAct(Sonic3kZoneIds.ZONE_LRZ, 1)
                .deactivateLevelNow(false)
                .preserveMusic(true)
                .preserveLevelGamestate(true)
                // loc_56CAA (sonic3k.asm:115393-115416) keeps the live results
                // and end-sign state through Load_Level.
                .preserveEndOfLevelState(true)
                // loc_56CAA allocates no Obj_TitleCard. loc_56BD2 already queued
                // the act's secondary art and PLC before reaching this reload.
                .showInLevelTitleCard(false)
                // The carried results owner becomes Obj_TitleCard at loc_2DD06
                // (sonic3k.asm:62753-62765). Its movement gate owns the reset.
                .resetLevelGamestateAtInLevelTitleCardDisplay(true)
                .inLevelTitleCardResetAdditionalDispatches(TitleCardResetGates.NATIVE_WAIT_GATE)
                // loc_56CAA (sonic3k.asm:115393-115406) reloads the level and solids.
                // The resident enemy art stays in place.
                .runtimeArtAdmissionPolicy(RuntimeArtAdmissionPolicy.PRESERVE_CURRENT)
                .objectSurvivalPolicy(
                        SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.ALL_LIVE_SST)
                .preserveOffsetCameraPosition(true)
                // sub.w d0,(Player_1+x_pos) / (Player_2+x_pos) (sonic3k.asm:115409-115410) and
                // jsr (Offset_ObjectsDuringTransition) (:115411), which walks
                // Dynamic_object_RAM+object_size up to Breathing_bubbles -- ROM SST slots 4 to 94
                // exclusive (sonic3k.constants.asm:310-318) -- and subtracts d0/d1 from every
                // entry whose render_flags bit 2 says it is in world coordinates.
                .playerOffset(-ACT2_REBASE_X, 0)
                .romWorldObjectOffsetRange(FIRST_ROM_WORLD_OFFSET_SLOT,
                        LAST_ROM_WORLD_OFFSET_SLOT_EXCLUSIVE)
                // sub.w d0,(Camera_X_pos) / (Camera_X_pos_copy) (:115391-115392).
                .cameraOffset(-ACT2_REBASE_X, 0)
                // sub.w d0,(Camera_min_X_pos) / (Camera_max_X_pos) (:115393-115394). loc_56CAA
                // touches no Y word at all and Load_Level writes no camera word, so the Y bounds
                // the arena left behind have to be carried across unchanged rather than taking
                // act 2's own. Change_Act2Sizes releases Y after the title; the two
                // LRZ-specific post-defeat workers only advance min-X.
                .postTransitionMinX((int) camera.getMinX() - ACT2_REBASE_X)
                .postTransitionMaxX((int) camera.getMaxX() - ACT2_REBASE_X)
                .postTransitionMinXTarget((int) camera.getMinXTarget() - ACT2_REBASE_X)
                .postTransitionMaxXTarget((int) camera.getMaxXTarget() - ACT2_REBASE_X)
                .postTransitionMinY((int) camera.getMinY())
                .postTransitionMaxY((int) camera.getMaxY())
                .postTransitionMinYTarget((int) camera.getMinYTarget())
                .postTransitionMaxYTarget((int) camera.getMaxYTarget())
                .resourceHandoff(handoff)
                .build();
        // jsr (Clear_Switches) at :115380 runs BEFORE jsr (Load_Level) at :115384, so a trigger
        // bit an act-2 initializer sets during the reload must survive. FBZ does the same.
        com.openggf.game.sonic3k.Sonic3kLevelTriggerManager.reset();
        // loc_56CAA never calls LRZ2_BackgroundInit: the act 2 background arrives through
        // LRZ2_BackgroundEvent's stage 0 (loc_5700C), which the cleared routine word selects.
        boolean centeredArena = state().centerNativeArenaCamera();
        levelManager().applySynchronousScreenEventTransition(request);
        state().markAct2BackgroundInitialised();
        // Carry the presentation choice with the native bounds/position rebase;
        // clearing it here would jump the wide view right by half its excess width.
        state().setCenterNativeArenaCamera(centeredArena);
        restoreFightPaletteAcrossTheChange();
        // The synchronous reload has finished: this is the first legal post-change rewind state.
        if (hasRuntime()) {
            levelManager().markSynchronousSeamlessTransitionBoundary();
        }
    }


    /**
     * {@code Load_Level} (sonic3k.asm:38787-38801) copies the level layout and nothing else: no
     * palette. So the ROM carries the fight's own lines -- {@code Pal_LRZMiniboss1} on
     * {@code Normal_palette_line_2} and {@code Pal_LRZMiniboss2} on {@code line_3} and the line
     * after it -- straight through the act change, and only {@code loc_78B08} replaces them, once
     * the act 2 camera has reached {@code $2C0}.
     *
     * <p>The engine's reload installs the target level's palette, which the ROM's does not, so the
     * three lines the fight owns are written back here. Measured on a native BizHawk capture of
     * the recorded movie ({@code ~/Videos/OGGF/lrz-bring-up/native-lrz2-bg/run1}, movie frame
     * 416433 = trace row 26450): 893 frames after its own change the ROM still draws act 2's
     * blocks gold, in the miniboss palette, not blue.
     */
    private void restoreFightPaletteAcrossTheChange() {
        loadPalette(MINIBOSS_PALETTE_FIRST_LINE, Sonic3kConstants.PAL_LRZ_MINIBOSS_1_ADDR);
        loadPalette(MINIBOSS_PALETTE_FIRST_LINE + 1, Sonic3kConstants.PAL_LRZ_MINIBOSS_2_ADDR);
        loadPalette(MINIBOSS_PALETTE_FIRST_LINE + 2,
                Sonic3kConstants.PAL_LRZ_MINIBOSS_2_ADDR + PALETTE_LINE_BYTES);
    }

    /** {@code Obj_Results}' {@code st (Events_fg_5)} for Lava Reef (sonic3k.asm:62655-62662). */
    public void setEventsFg5(boolean flag) {
        LrzZoneRuntimeState lrz = state();
        // Obj_Results' own gate is zone and act, not handler: tst.b (Apparent_act) / bne and the
        // Angel Island / Ice Cap exclusions (sonic3k.asm:62655-62662). The Lava Reef runtime
        // state is shared with the boss act, so without this the word latches there and is
        // carried in rewind with nothing to consume it.
        if (lrz != null && lrz.zoneIndex() == Sonic3kZoneIds.ZONE_LRZ && lrz.actIndex() == 0) {
            lrz.setEventsFg5(flag ? 0xFFFF : 0);
        }
    }

    /**
     * {@code sub_56DCA} (sonic3k.asm:115503-115543), which {@code LRZ1_BackgroundEvent} runs from
     * both its stage 0 ({@code loc_56C28}) and its stage 4 ({@code loc_56C6E}).
     *
     * <p>What lands here is the state half: {@code Events_bg+$00} and {@code Obj_56EA0}. The
     * background half of {@code loc_56E40}/{@code loc_56E66} -- {@code Events_routine_bg}
     * stepping to 4 and then 8, {@code Reset_TileOffsetPositionEff}, the saved
     * {@code Events_bg+$02/$04} camera copies and the {@code Draw_delayed_rowcount $F} bottom-up
     * refresh on the way out -- is not wired yet and is recorded as owed in the plan.
     */
    private void advanceDomeRegions(int act) {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ || act != 0) {
            return;
        }
        AbstractPlayableSprite player1 = spriteManager() != null
                ? spriteManager().getMainPlayable() : null;
        if (player1 == null) {
            return;
        }
        LrzBackgroundStageMachine.advance(lrz, player1.getCentreX(), player1.getCentreY(),
                this::spawnDomeLavaPlatform);
    }

    /** {@code LRZ1_BackgroundInit}'s Knuckles-only background chunk, run once per act 1 load. */
    private void applyBackgroundInit(int act) {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ || act != 0) {
            return;
        }
        if (lrz.act1BackgroundInitialised()) {
            return;
        }
        lrz.markAct1BackgroundInitialised();
        if (lrz.playerCharacter() != PlayerCharacter.KNUCKLES) {
            return;
        }
        applyLayoutWrite(KNUCKLES_BG_CHUNK_LAYER, KNUCKLES_BG_CHUNK_ROW,
                KNUCKLES_BG_CHUNK_COLUMN, KNUCKLES_BG_CHUNK_ID);
    }

    private void spawnDomeLavaPlatform() {
        ObjectManager objects = levelManager() != null ? levelManager().getObjectManager() : null;
        if (objects == null) {
            return;
        }
        boolean alreadyLive = objects.getActiveObjects().stream()
                .anyMatch(o -> o instanceof LrzDomeLavaPlatformObjectInstance);
        if (alreadyLive) {
            return;
        }
        objects.createDynamicObject(() -> new LrzDomeLavaPlatformObjectInstance(
                new ObjectSpawn(LrzDomeLavaPlatformObjectInstance.FIXED_X,
                        LrzDomeLavaPlatformObjectInstance.SURFACE_BASE_Y,
                        0, 0, 0, false, 0)));
    }

    /**
     * {@code LRZ1_ScreenEvent} {@code loc_56B2C}/{@code loc_56B54} (sonic3k.asm:115247-115270).
     * {@code tst.w} on the request word: zero does nothing, negative takes the two-row opening,
     * and positive the single {@code $9C} write. Either way {@code loc_56B54} clears the word and
     * redraws the screen directly, which is what consuming the request and letting the mutation
     * pipeline publish a foreground redraw does here.
     */
    private void applyPendingChunkEdit(int act) {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ || act != 0) {
            return;
        }
        short request = (short) lrz.chunkEditRequest();
        if (request == 0) {
            return;
        }
        lrz.consumeChunkEditRequest();
        if (request < 0) {
            applyLayoutWrites(CRUSHER_EDIT_ROW_A, CRUSHER_EDIT_ROW_A_IDS);
            applyLayoutWrites(CRUSHER_EDIT_ROW_B, CRUSHER_EDIT_ROW_B_IDS);
            return;
        }
        applyLayoutWrite(0, CRUSHER_EDIT_ROW_C, CRUSHER_EDIT_POSITIVE_COLUMN,
                CRUSHER_EDIT_POSITIVE_ID);
    }

    private void applyLayoutWrites(int row, int[] ids) {
        for (int i = 0; i < ids.length; i++) {
            applyLayoutWrite(0, row, CRUSHER_EDIT_FIRST_COLUMN + i, ids[i]);
        }
    }

    private void applyLayoutWrite(int layer, int row, int column, int blockId) {
        LevelManager manager = levelManager();
        Level level = manager != null ? manager.getCurrentLevel() : null;
        if (level == null) {
            return;
        }
        // The foreground redraw rewrites only the cells whose layout changed
        // (LevelTilemapManager), not the whole level image (a 10-60 ms frame).
        LayoutMutationContext context = new LayoutMutationContext(
                LevelMutationSurface.forLevel(level), manager::applyMutationEffects);
        zoneLayoutMutationPipeline().applyImmediately(
                ctx -> ctx.surface().setBlockInMap(layer, column, row, blockId), context);
    }

    /**
     * {@code LevelLoop} calls {@code Draw_LRZ_Special_Rock_Sprites} once a frame, right after
     * {@code ScreenEvents} and {@code Load_Rings} and only while {@code Current_zone} is 9
     * (sonic3k.asm:7931-7935). It reads {@code Camera_X_pos}, not the copy the renderer later
     * subtracts, and leaves the two placement pointers in the runtime state for
     * {@code sub_1CB68} to walk during {@code Render_Sprites}.
     */
    private void advanceRockSpriteWindow() {
        LrzZoneRuntimeState lrz = state();
        if (lrz == null || lrz.zoneIndex() != Sonic3kZoneIds.ZONE_LRZ) {
            return;
        }
        LrzRockSpriteRenderer renderer = rockSpriteRenderer();
        if (renderer == null) {
            return;
        }
        renderer.advanceWindow(lrz, camera().getX() - com.openggf.level.LevelFrameRuntimeAccess.runwayRoomShift(levelManager()));
    }

    private LrzRockSpriteRenderer rockSpriteRenderer() {
        return levelManager() != null
                && levelManager().getZoneFeatureProvider()
                        instanceof Sonic3kZoneFeatureProvider provider
                ? provider.lrzRockSpriteRenderer()
                : null;
    }

    private LrzZoneRuntimeState state() {
        return hasRuntime()
                ? S3kRuntimeStates.currentLrz(zoneRuntimeRegistry()).orElse(null)
                : null;
    }
}
