package com.openggf.game.sonic2.objects;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.sonic2.competition.view.Sonic2NativeDisplaySource;
import com.openggf.game.sonic2.competition.view.Sonic2CompetitionDisplayInputs.*;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.audio.GameMusic;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.resources.Sonic2PlcService;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.level.objects.BoxObjectInstance;

import com.openggf.camera.Camera;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.sonic2.Sonic2CharacterPresentation;
import com.openggf.game.sonic2.Sonic2TeamFinishArt;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.game.presentation.CharacterSignRenderer;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.competition.Sonic2CompetitionObjectAccess;
import com.openggf.game.sonic2.competition.Sonic2CompetitionSession;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.logging.Logger;

/**
 * End of level signpost (Object 0D).
 * <p>
 * Behavior from s2.asm:
 * <ol>
 * <li>Wait for player to pass (Obj0D_Main)</li>
 * <li>On pass: lock screen, play signpost sound, start spinning
 * (Obj0D_Main_State2)</li>
 * <li>Spawn sparkle effects while spinning</li>
 * <li>When spin completes, lock player controls (Obj0D_Main_State3)</li>
 * <li>Player walks off-screen automatically</li>
 * <li>Spawn results screen (Obj3A), play end-level jingle</li>
 * </ol>
 */
public class SignpostObjectInstance extends BoxObjectInstance implements Sonic2NativeDisplaySource, RewindRecreatable, ObjectVisualFacing.NonDirectional {
    // Obj0D owns a rotating sign and sparkles/results, not a horizontally facing body.

    public static final String AUTHORED_GOAL_KEY = "openggf:authored-goal";
    private static final Logger LOGGER = Logger.getLogger(SignpostObjectInstance.class.getName());

    // Routine states (matching ROM)
    private static final int STATE_IDLE = 0;
    private static final int STATE_SPINNING = 2;
    private static final int STATE_WALK_OFF = 4;
    private static final int STATE_DONE = 6;

    // Animation IDs from Ani_obj0D.
    private static final int ANIM_IDLE = 0;
    private static final int ANIM_SPIN_1 = 1;
    private static final int ANIM_SPIN_2 = 2;
    private static final int ANIM_FINAL_SONIC = 3;
    private static final int ANIM_FINAL_TAILS = 4;

    // Mapping frame 2 is Eggman front-face in the signpost mapping table.
    private static final int FRAME_EGGMAN = 2;

    // ROM: Obj0D_Main_State2 resets obj0D_spinframe to 60 after every expiry.
    // Because the counter starts at 0 on activation, the first step happens on
    // the activation frame, then the next two advances occur 61 frames apart.
    private static final int SPIN_CYCLE_FRAMES = 60;

    // ROM: Obj0D_Main_State3 - player must pass Camera_Max_X_pos + $128 to trigger results
    private static final int WALK_OFF_OFFSET = 0x128;

    // Sparkle effect timing and positions (from s2.asm Obj0D_RingSparklePositions)
    private static final int SPARKLE_SPAWN_DELAY = 11;
    private static final int[][] SPARKLE_POSITIONS = {
            { -24, -16 }, { 8, 8 }, { -16, 0 }, { 24, -8 },
            { 0, -8 }, { 16, 0 }, { -24, 8 }, { 24, 16 }
    };

    private int routineState = STATE_IDLE;
    private final transient CharacterSignRenderer characterSign = new CharacterSignRenderer();
    private int mappingFrame = FRAME_EGGMAN;
    private int competitionPreviousFrame = -1;
    private ObjectAnimationState animationState;
    private int currentAnimId = ANIM_IDLE;
    private int finalAnimId = ANIM_FINAL_SONIC;
    private int spinTimer = 0;
    private int sparkleTimer = 0;
    private int sparkleIndex = 0;

    private boolean resultsSpawned = false;
    private boolean initialized;

    public SignpostObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name, 24, 40, 0.3f, 0.8f, 0.3f, false);
    }

    @Override
    public SignpostObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new SignpostObjectInstance(ctx.spawn(), "Signpost");
    }

    private Sonic2CompetitionSession competitionSession() {
        // Authored goals use campaign completion even when the host exposes a competition session.
        return AUTHORED_GOAL_KEY.equals(spawn.objectKey()) ? null
                : Sonic2CompetitionObjectAccess.session(services());
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;

        var competition = competitionSession();
        if (competition != null) {
            // Obj0D_Init's native branch bypasses ordinary act-two suppression.
            competition.initializeSignpost();
            var art = services().gameService(com.openggf.game.sonic2.competition.view.Sonic2CompetitionArtResidency.class);
            if (art != null) art.initializeSignpostPole();
        }

        // ROM: loc_19208 (s2.asm:34650-34656)
        // Signpost is disabled in Act 2+ except for MTZ Act 2
        // ROM sets x_pos to 0, causing MarkObjGone to delete it and clear respawn bit
        int currentAct = services().currentAct();
        int currentZone = services().currentZone();

        // ROM check: if (Current_Act != 0 && Current_ZoneAndAct != metropolis_zone_act_2)
        // metropolis_zone_act_2 = (7 << 8) | 1 = 0x0701
        // A host-owned authored goal explicitly chooses completion in this
        // campaign slot; numeric stock signposts keep the native act gate.
        if (competition == null && !AUTHORED_GOAL_KEY.equals(spawn.objectKey()) && currentAct > 0) {
            boolean isMTZAct2 = (currentZone == Sonic2ZoneConstants.ROM_ZONE_MTZ && currentAct == 1);
            if (!isMTZAct2) {
                // Mark as remembered to prevent respawning, then destroy
                // This prevents the spawn-destroy cycle every frame
                ObjectManager objMgr = services().objectManager();
                ObjectLifetimeOps.markSpawnRemembered(objMgr, spawn);
                setDestroyed(true);
            }
        }

        finalAnimId = resolveFinalAnimId();
        ObjectRenderManager renderManager = services().renderManager();
        animationState = new ObjectAnimationState(
                renderManager != null ? renderManager.getSignpostAnimations() : null,
                ANIM_IDLE,
                FRAME_EGGMAN);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        ensureInitialized();
        var competition = competitionSession();
        if (competition != null) {
            updateCompetition(competition, vIntRunCount);
            return;
        }
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        // Don't update if destroyed (disabled in Act 2+)
        if (isDestroyed()) {
            return;
        }

        if (player == null) {
            return;
        }

        switch (routineState) {
            case STATE_IDLE -> {
                // Obj0D_Main falls through into Obj0D_Main_State2 on the same
                // frame that the signpost is activated.
                if (checkPlayerPass(player)) {
                    updateSpinning(vIntRunCount);
                }
            }
            case STATE_SPINNING -> updateSpinning(vIntRunCount);
            // ExecuteObjects runs after the player slots, so this update already
            // sees Sonic's post-movement state.
            case STATE_WALK_OFF -> {
                // Obj0D_Main_State3 (s2.asm:34815-34817) defers the walk-off while placing.
                if (!LevelDebugPlacement.blocksObjectInteractions(tryServices())) updateWalkOff(player);
            }
            case STATE_DONE -> {
                // ROM: Obj0D_Main_StateNull. The signpost remains visible but
                // no longer drives control or spawns follow-up objects.
            }
        }

        if (animationState != null) {
            animationState.update();
            mappingFrame = animationState.getMappingFrame();
        }
    }

    private void updateCompetition(Sonic2CompetitionSession session, int vIntRunCount) {
        if (session.phase() == Sonic2CompetitionSession.Phase.ACT) {
            // Obj0D_Main (s2.asm:34671-34740): an accepted P1 crossing jumps
            // straight to dispatch. P2 is sampled only if P1 did not arrive.
            boolean firstArrival = session.firstFinisher() < 0;
            int loserSubsecond = session.loserTimeLeft() & 0xFF;
            boolean arrived = observeCompetitionGoal(session, 0);
            if (!arrived) arrived = observeCompetitionGoal(session, 1);
            if (arrived) {
                services().playMusicMailboxNativeRequest(Sonic2Sfx.SIGNPOST.id);
                if (loserSubsecond <= 0xC)
                    services().playMusicMailboxNativeRequest(services().getCurrentLevelMusicId());
                if (firstArrival) services().playSfx(Sonic2Sfx.SIGNPOST_2P.id);
                routineState = STATE_SPINNING;
                spinTimer = 0;
                finalAnimId = session.signpostFace();
                setAnimationId(ANIM_IDLE);
                // ROM retains the sparkle countdown/index across a second arrival.
            }
            if (routineState == STATE_SPINNING) {
                updateSpinning(vIntRunCount);
            } else if (routineState == STATE_WALK_OFF) {
                // Obj0D_Main_State4 (s2.asm:34900-34914) holds the final face
                // for the remaining 60..0 countdown before checking results.
                if (--spinTimer < 0) {
                    routineState = STATE_DONE;
                    session.completeSignpostSpin();
                }
            }
        }
        if (animationState != null) {
            animationState.update();
            mappingFrame = animationState.getMappingFrame();
        }
        // PLCLoad_Signpost follows AnimateSprite, once per changed frame.
        if (mappingFrame != competitionPreviousFrame) {
            competitionPreviousFrame = mappingFrame;
            var art = services().gameService(com.openggf.game.sonic2.competition.view.Sonic2CompetitionArtResidency.class);
            if (art != null) art.loadSignpostFrame(mappingFrame);
        }
    }

    private boolean observeCompetitionGoal(Sonic2CompetitionSession session, int slot) {
        var player = session.player(slot);
        if (player == null) return false;
        // sub.w / bcs rejects borrow even if modular subtraction would be small.
        int dx = (player.getCentreX() & 0xFFFF) - (spawn.x() & 0xFFFF);
        return dx >= 0 && dx < 0x20 && session.observeGoal(slot, player.getCentreX(), spawn.x());
    }

    /**
     * ROM: Obj0D_Main (s2.asm:34671-34678)
     * move.w x_pos(a1),d0 ; player center X
     * sub.w  x_pos(a0),d0 ; d0 = player_center - signpost_center
     * bcs.s  ...           ; skip if negative (player left of signpost)
     * cmpi.w #$20,d0
     * bhs.s  ...           ; skip if >= $20 (player too far past)
     */
    private boolean checkPlayerPass(AbstractPlayableSprite player) {
        // Obj0D_Main: sub.w / bcs rejects unsigned underflow before the unsigned $20 test.
        int dx = (player.getCentreX() & 0xFFFF) - (spawn.x() & 0xFFFF);
        if (dx >= 0 && dx < 0x20 && com.openggf.level.AuthoredRules.tryGoal(tryServices())) {
            activateSignpost();
            return true;
        }
        return false;
    }

    private void activateSignpost() {
        LOGGER.info("Signpost activated at X=" + spawn.x());

        try {
            services().playSfx(Sonic2Sfx.SIGNPOST.id);
        } catch (Exception e) {
            LOGGER.warning("Failed to play signpost sound: " + e.getMessage());
        }

        lockCamera();

        // Freeze the level timer when passing the signpost
        var levelGamestate = services().levelGamestate();
        if (levelGamestate != null) {
            levelGamestate.pauseTimer();
        }

        // Raise the game-agnostic act-completion signal for observers such as time
        // attack. S2 must NOT set the ROM Level_end_flag (endOfLevelActive): shared
        // physics reads that flag for the strict right-boundary clamp, but the S2 ROM
        // keeps the player running past the signpost with no such clamp. This separate
        // signal is not consumed by physics. Cleared on level load via resetForLevel().
        if (services().gameState() != null) {
            services().gameState().setActCompletionSignalActive(true);
        }

        routineState = STATE_SPINNING;
        spinTimer = 0;
        sparkleTimer = 0;
        sparkleIndex = 0;
        setAnimationId(ANIM_IDLE);
    }

    /**
     * ROM: move.w (Camera_Max_X_pos).w,(Camera_Min_X_pos).w
     * Sets Camera_Min to Camera_Max, locking the camera at the level's right boundary.
     * Camera_Max_X_pos is NOT changed — the player's right movement limit in
     * Sonic_LevelBound still uses the original level boundary value.
     */
    private void lockCamera() {
        Camera camera = services().camera();
        if (camera != null) {
            camera.setMinX(camera.getMaxX());
            LOGGER.fine("Camera locked: minX set to maxX=" + camera.getMaxX());
        }
    }

    private void updateSpinning(int vIntRunCount) {
        // ROM: subq.w #1,obj0D_spinframe(a0) / bpl.s ...
        spinTimer--;
        if (spinTimer < 0) {
            spinTimer = SPIN_CYCLE_FRAMES;
            int nextAnimId = currentAnimId + 1;
            if (nextAnimId >= ANIM_FINAL_SONIC) {
                routineState = STATE_WALK_OFF;
                setAnimationId(finalAnimId);
                LOGGER.fine("Signpost spin complete, entering walk-off state");
            } else {
                setAnimationId(nextAnimId);
            }
        }

        // ROM continues into the sparkle countdown even on the frame that
        // routine_secondary advances out of State2.
        updateSparkleCountdown();
    }

    private void updateSparkleCountdown() {
        // ROM: subq.w #1,objoff_32(a0) / move.w #$B,objoff_32(a0) when expired.
        sparkleTimer--;
        if (sparkleTimer >= 0) {
            return;
        }
        sparkleTimer = SPARKLE_SPAWN_DELAY;

        int[] offset = SPARKLE_POSITIONS[sparkleIndex];
        int sparkleX = spawn.x() + offset[0];
        int sparkleY = spawn.y() + offset[1];

        spawnFreeChild(() -> new Sonic2SignpostSparkleObjectInstance(new ObjectSpawn(
                sparkleX,sparkleY,0x25,0,0,false,0)));

        // ROM stores the byte offset into Obj0D_RingSparklePositions, so
        // addq.b #2 / andi.b #$E advances through the eight x/y pairs.
        sparkleIndex = (sparkleIndex + 1) % SPARKLE_POSITIONS.length;
    }

    private void setAnimationId(int animId) {
        currentAnimId = animId;
        if (animationState != null) {
            animationState.setAnimId(animId);
            animationState.resetFrameIndex();
        }
    }

    private int resolveFinalAnimId() {
        return ActiveGameplayTeamResolver.resolvePlayerCharacter(services().configuration())
                == PlayerCharacter.TAILS_ALONE ? ANIM_FINAL_TAILS : ANIM_FINAL_SONIC;
    }

    /**
     * ROM: Obj0D_Main_State3 (s2.asm:34815-34843)
     * <p>
     * Each frame:
     * 1. If player is airborne, skip the Control_Locked / forced-right writes
     *    (fixBugs = 0 branch) but still run the x_pos test
     * 2. Otherwise set Control_Locked and force right input
     * 3. Check: player_center_x >= Camera_Max_X_pos + $128 → trigger end of act
     */
    private void updateWalkOff(AbstractPlayableSprite player) {
        // fixBugs conditional (docs/s2disasm/s2.asm:34815-34838). The
        // disassembly is built with fixBugs = 0 (s2.asm:27), which is what the
        // shipped REV01 ROM does, so the engine takes the UNFIXED branch:
        //
        //   fixBugs = 0 (taken): "btst #status.player.in_air,... / bne.s
        //       loc_19434" -- an airborne player skips ONLY the Control_Locked /
        //       Ctrl_1_Logical writes and falls straight through to the x_pos
        //       test, so Load_EndOfAct can and does trigger mid-air.
        //   fixBugs = 1 (not taken): "bne.w return_194D0" -- returns outright,
        //       so both the control lock and the results trigger wait for a
        //       landing. The fix exists because the un-fixed path lets the
        //       player dodge the control lock by jumping at the right edge.
        //
        // The engine previously returned early here, i.e. it implemented the
        // bug-fixed branch, which deferred Load_EndOfAct until Sonic landed.
        if (!player.getAir()) {
            // Obj0D runs after Sonic's own slot in ExecuteObjects, so its
            // Control_Locked / Ctrl_1_Logical writes affect the next frame's
            // player control pass, not the current one.
            player.queueForceInputRightForNextFrame(true);
            CutsceneControl.takingInput(player);
            player.queueControlLockedForNextFrame(true);
        }

        // ROM: move.w (MainCharacter+x_pos).w,d0
        //      move.w (Camera_Max_X_pos).w,d1
        //      addi.w #$128,d1
        //      cmp.w  d1,d0
        //      blo.w  return
        Camera camera = services().camera();
        if (camera != null && !resultsSpawned) {
            // Obj0D_Main_State3: addi.w truncates before the unsigned cmp.w / blo.
            int triggerX = ((camera.getMaxX() & 0xFFFF) + WALK_OFF_OFFSET) & 0xFFFF;
            if ((player.getCentreX() & 0xFFFF) >= triggerX) {
                spawnResultsScreen(player);
            }
        }
    }

    private void spawnResultsScreen(AbstractPlayableSprite player) {
        if (!queueResultsPlc()) {
            return;
        }
        resultsSpawned = true;
        routineState = STATE_DONE;
        LOGGER.info("Player off-screen, triggering end of act sequence");

        // ROM Obj0D_Main_State3 sets global Control_Locked and Ctrl_1_Logical
        // to force the walk-off, then jumps straight into Load_EndOfAct without
        // clearing either latch. The forced-right deceleration therefore
        // persists into the first results frames until later gameplay code
        // overwrites the logical pad state. Keep the engine's stored walk-off
        // state latched here instead of clearing it at results spawn.

        try {
            services().playMusic(GameMusic.ACT_CLEAR);
        } catch (Exception e) {
            LOGGER.warning("Failed to play stage clear music: " + e.getMessage());
        }
        var levelGamestate = services().levelGamestate();
        int elapsedSeconds = levelGamestate != null ? levelGamestate.getElapsedSeconds() : 0;
        int ringCount = com.openggf.game.coop.CoopRoster.from(services().worldSession()) != null
                && levelGamestate != null ? levelGamestate.getRings() : player.getRingCount();
        int actNumber = services().currentAct() + 1; // 1-indexed for display
        boolean allRingsCollected = services().areAllRingsCollected();

        // Spawn the results screen
        if (services().objectManager() != null) {
            spawnFreeChild(() -> new ResultsScreenObjectInstance(
                    elapsedSeconds, ringCount, actNumber, allRingsCollected));
            LOGGER.info("Results screen spawned");
        }
    }

    private boolean queueResultsPlc() {
        try {
            Sonic2PlcService plc = services().gameModule().getGameService(Sonic2PlcService.class);
            if (plc != null) {
                Sonic2LevelEventManager events = services().gameModule()
                        .getGameService(Sonic2LevelEventManager.class);
                plc.transact(Sonic2PlcService.replaceOperation(events != null && events.getPlayerCharacter() == PlayerCharacter.TAILS_ALONE
                        ? 66 : 38));
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // loc_19208 (s2.asm:34650-34656) runs before the first DisplaySprite.
        // A prepared arrival can render before this object's first dispatch.
        if (!initialized) return;
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            super.appendRenderCommands(commands);
            return;
        }
        PatternSpriteRenderer renderer = renderManager.getSignpostRenderer();
        if (renderer == null || !renderer.isReady()) {
            super.appendRenderCommands(commands);
            return;
        }
        // A switch may happen after Obj0D was loaded. Keep native/competition animation state
        // intact and project only the held face (Ani_obj0D scripts 3 and 4) onto the new leader.
        var leader = SpriteManagerInternalAccess.controlledLeaderOverride(services().spriteManager());
        int face = leader != null && currentAnimId >= ANIM_FINAL_SONIC
                ? (Sonic2CharacterPresentation.tailsLeads(services().spriteManager(), services().configuration())
                        ? 1 : 0) : mappingFrame;
        if (characterSign.draw(services(), com.openggf.game.CharacterPresentation.Host.S2,
                renderManager.getSignpostSheet(), face, 0, 1, 3, 4, 5,
                spawn.x(), spawn.y())) return;
        if (face == 0 && leader != null && drawBorrowedBoard(renderManager, leader)) return;
        renderer.drawFrameIndex(face, spawn.x(), spawn.y(), false, false);
    }

    private boolean drawBorrowedBoard(ObjectRenderManager manager, AbstractPlayableSprite leader) {
        var art = Sonic2TeamFinishArt.forLeader(manager, leader);
        if (art == null || art.board() == null) return false;
        var sheet = CharacterSignRenderer.compose(manager.getSignpostSheet(), 0, art.board(),
                art.paletteLine(leader), null);
        var graphics = services().graphicsManager();
        var renderer = new PatternSpriteRenderer(sheet, graphics);
        renderer.ensurePatternsCached(graphics, graphics.objectHeadFragmentBase());
        renderer.drawFrameIndex(0, spawn.x(), spawn.y(), false, false);
        return true;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(4);
    }

    public int getCenterX() {
        return spawn.x();
    }

    public int getCenterY() {
        return spawn.y();
    }

    // Obj0D_Init (s2.asm:34636-34648); loc_1922C (s2.asm:34662-34669): native 2P uses its own mapping table.
    @Override public ObjectSlot nativeDisplaySlot() {
        return isDestroyed() ? null : new ObjectSlot(0x0D,4,spawn.x()&0xFFFF,spawn.y()&0xFFFF,
                24,0,new Mapping(0x19656,mappingFrame),0x02F4,null);
    }

}
