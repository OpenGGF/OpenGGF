package com.openggf.game.session;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.camera.Camera;
import com.openggf.game.CharacterKey;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.internal.ObjectDrawnHud;
import com.openggf.game.internal.ScriptedTeamFlight;
import com.openggf.game.internal.TeamLifeIconArt;
import com.openggf.game.presentation.CharacterIconPalette;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.presentation.StageCharacterPresentation;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameStateManager;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.NoOpBonusStageProvider;
import com.openggf.level.LevelHudCoverAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.SuperStateInternalAccess;
import com.openggf.sprites.playable.SuperState;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;

/**
 * Heroes mode: hands the controlled-leader role between members of the sidekick team.
 *
 * <p>Engine feature divergence, not ROM behaviour. No shipped game gives Player 1's role to the
 * follower AI's body; bodies keep their state and positions, only control moves. The closest
 * native operation, the S2 two-player teleport swap ({@code swap_players}, s2.asm:26003-26190),
 * swaps body state between fixed slots instead.
 *
 * <p>Presses commit at the level frame boundary, before held input is published, so the whole
 * frame (level events, movement, objects) sees one leader. A press that cannot commit waits
 * {@link #BUFFER_FRAMES} frames, then drops with the refusal sound. Cycling skips members that
 * cannot take control now.
 *
 * <p>Replay: X/Z travel with recorded input. The legacy keyboard shortcuts and programmatic
 * requests also need a history for live rewind. Each resolved press is logged against
 * {@link SpriteManager#getFrameCounter()}, which the sprites rewind snapshot captures.
 * A replayed frame (logical input override) re-applies the logged press.
 * A new live press discards logged presses from its frame on, the same way new input overwrites
 * the rewind tape's future. Rewind never crosses a level load (the load resets the history), so
 * the log is cleared when the level changes.
 */
public final class HeroesModeRuntime {
    /** Frames a refused press keeps retrying before it drops (about 0.3 s). */
    public static final int BUFFER_FRAMES = 18;
    /** Leader-to-leader distance from which the camera cuts instead of panning. */
    static final int CUT_DISTANCE_X = 160;
    static final int CUT_DISTANCE_Y = 112;

    /** What the last frame boundary did with a switch request. */
    public enum OutcomeKind { COMMITTED, WAITING, DROPPED }

    /** One frame-boundary result; {@code refusal} names the gate that blocked a waiting or dropped press. */
    public record Outcome(OutcomeKind kind, AbstractPlayableSprite oldLeader, AbstractPlayableSprite newLeader,
                          String refusal, boolean cameraCut) {
    }

    private final GameplayModeContext gameplay;
    private final SonicConfigurationService config;
    private final AudioManager audio;
    private final TreeMap<Integer, Integer> pressLog = new TreeMap<>();
    /** The level the press log belongs to; the log is scoped to it, as the rewind history is. */
    private Object pressLogLevel;
    private final TeamSuperShield teamShield = new TeamSuperShield();
    /** Life icon presentation: the HUD it was applied to (a level load builds a new one). */
    private Object iconHud;
    private HudStaticArt startHudArt;
    private AbstractPlayableSprite iconLeader;
    private String iconRefusal;
    private int requested;
    private Outcome lastOutcome;
    /**
     * The setting, latched at the session's first level frame: the setting applies from the next
     * game ({@link com.openggf.configuration.SettingTiming#NEXT_GAME}), so a mid-session change
     * can never strand a switched leader. Null until latched.
     */
    private Boolean enabled;
    /** Whether switching was ever admitted this session; only then can team grants exist. */
    private boolean everActive;

    public HeroesModeRuntime(GameplayModeContext gameplay, SonicConfigurationService config, AudioManager audio) {
        this.gameplay = Objects.requireNonNull(gameplay, "gameplay");
        this.config = config;
        this.audio = audio;
    }

    /** Requests a switch at the next frame boundary, exactly as a press of the switch control. */
    public void requestSwitch(int direction) {
        requested = Integer.signum(direction);
    }

    /** The result of the most recent frame boundary that handled a request, or {@code null}. */
    public Outcome lastOutcome() {
        return lastOutcome;
    }

    /** Whether this session plays Heroes mode: the setting as it stood when the session first ran. */
    public boolean enabled() {
        if (enabled == null) enabled = config != null && config.getBoolean(SonicConfiguration.HEROES_MODE);
        return enabled;
    }

    /** Keep the same touch layout through temporary lockouts without latching settings at draw time. */
    public boolean usesSwitchControls() {
        return everActive;
    }

    /** Whether switching is admitted for this run and moment. */
    public boolean active() {
        SpriteManager sprites = gameplay.getSpriteManager();
        return sprites != null
                && enabled()
                && gameplay.getRunPolicy().teamSwitch()
                && !SpriteManagerInternalAccess.liveInputProtected(sprites)
                && gameplay.getActiveBonusStageProvider() == NoOpBonusStageProvider.INSTANCE
                && (SpriteManagerInternalAccess.teamOrder(sprites).size() > 1 || flight() != null);
    }

    // A team may have just one eligible flyer. Its ring clock remains the team's.
    private ScriptedTeamFlight flight() {
        var registry = gameplay.getZoneRuntimeRegistry();
        return registry != null && registry.current() instanceof ScriptedTeamFlight flight && flight.teamInFlight()
                ? flight : null;
    }

    /** The team in cycle order: the session's main first, then the sidekicks by chain slot. */
    public List<AbstractPlayableSprite> team() {
        return SpriteManagerInternalAccess.teamOrder(gameplay.getSpriteManager());
    }

    void onFrameBoundary(InputHandler input) {
        // With the setting off nothing runs: no press, no team list, no body is touched.
        if (!enabled()) return;
        SpriteManager sprites = gameplay.getSpriteManager();
        int counter = sprites.getFrameCounter();
        int press = takePress(input, counter);
        if (!active()) {
            SpriteManagerInternalAccess.setPendingSwitch(sprites, 0, 0);
            if (everActive) {
                releaseTeamSuper(sprites);
                // A zone can retire the followers but keep the switched leader and build a fresh HUD.
                syncLifeIcon(sprites);
            }
            return;
        }
        everActive = true;
        if (press != 0) SpriteManagerInternalAccess.setPendingSwitch(sprites, press, BUFFER_FRAMES);
        int direction = SpriteManagerInternalAccess.pendingSwitchDirection(sprites);
        // A monitor can hand a shield to a leader who is already swimming, and so can a switch.
        PlayableSpriteInternalAccess.putOutShieldUnderwater(sprites.getMainPlayable());
        if (direction != 0) {
            attempt(sprites, direction);
            PlayableSpriteInternalAccess.putOutShieldUnderwater(sprites.getMainPlayable());
        }
        coordinateTeamSuper(sprites);
        syncLifeIcon(sprites);
    }

    // ------------------------------------------------------------------
    // HUD life icon
    // ------------------------------------------------------------------

    /** A restore can change the leader, and held rewind draws without running a level frame. */
    void afterRewindRestore() {
        if (everActive) syncLifeIcon(gameplay.getSpriteManager());
    }

    /** Without art keep the starting character's icon. Nothing is loaded for a native starter who keeps the lead. */
    private void syncLifeIcon(SpriteManager sprites) {
        var level = gameplay.getLevelManager();
        var module = level != null ? level.getGameModule() : null;
        if (module == null) return;
        var drawn = module.getGameService(ObjectDrawnHud.class);
        Object hud = drawn != null ? drawn.lifeIconIdentity() : LevelHudCoverAccess.hudIdentity(level);
        if (hud == null) return;
        AbstractPlayableSprite main = SpriteManagerInternalAccess.builtInMainBody(sprites);
        // The level load can give a borrowed starter the host's own face, so theirs is always applied.
        boolean borrowedStart = main != null && main.characterKey().isBuiltin()
                && CrossGameFeatureInternalAccess.artGame(main) != null;
        if (hud != iconHud) {
            // A fresh HUD shows the starting character's icon, as the level load cached it.
            iconHud = hud;
            startHudArt = LevelHudCoverAccess.staticArt(level);
            iconLeader = borrowedStart ? null : main;
        }
        AbstractPlayableSprite leader = sprites.getMainPlayable();
        if (leader == null || leader == iconLeader) return;
        iconLeader = leader;
        // Two Sonics can come from different games.
        boolean starting = main != null && !borrowedStart && leader.characterKey().equals(main.characterKey())
                && Objects.equals(CrossGameFeatureInternalAccess.artGame(leader), CrossGameFeatureInternalAccess.artGame(main));
        boolean shown = !starting && showLeaderIcon(level, drawn, leader);
        iconRefusal = starting || shown ? null : "no-icon:" + leader.characterKey();
        if (shown) return;
        if (drawn != null) drawn.showLifeIcon(null, null);
        else LevelHudCoverAccess.showLifeIcon(level, startHudArt, null);
    }

    /**
     * The host supplies the leader's name and layout. Borrowed and creator faces draw on the leader's
     * own palette context, as a sidekick body does.
     */
    private static boolean showLeaderIcon(LevelManager level, ObjectDrawnHud drawn, AbstractPlayableSprite leader) {
        var icons = ObjectArtOverlayProvider.owner(level.getGameModule().getObjectArtProvider())
                instanceof TeamLifeIconArt owner ? owner : null;
        if (drawn == null && icons == null) return false;
        Pattern[] face;
        HudStaticArt art = null;
        IntUnaryOperator line;
        try {
            if (leader.characterKey().isBuiltin()) {
                Pattern[] donor = CrossGameFeatureInternalAccess.borrowedLifeArt(leader);
                String game = CrossGameFeatureInternalAccess.artGame(leader);
                face = donor;
                // A donor without icons leaves the host's face, which is drawn in the host's colours.
                line = donor == null && game != null ? fallback -> fallback
                        : fallback -> ownPaletteLine(leader, fallback, donor != null);
                if (drawn == null) {
                    art = icons.hudStaticArtForLifeIcon(leader.characterKey().persisted(), donor, game);
                } else if (donor == null && CharacterKey.SONIC.equals(leader.characterKey())) {
                    face = drawn.nativeLifeIcon();
                }
            } else {
                var creator = StageCharacterPresentation.of(leader.characterKey());
                var icon = CharacterIconPalette.hudIcon(creator);
                if (icon == null) return false;
                face = CharacterNameComposer.tiles(icon);
                line = fallback -> CharacterIconPalette.line(leader, fallback);
                if (drawn == null) art = icons.hudStaticArtForCreator(creator);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (IllegalArgumentException failure) {
            // The host's counter may not fit or spell a creator's name. Only its own launch reports that.
            if (leader.characterKey().isBuiltin()) throw failure;
            return false;
        }
        if (drawn != null) {
            if (face == null) return false;
            drawn.showLifeIcon(face, line);
            return true;
        }
        if (art != null && face != null) art = withBorrowedFace(art, face);
        return art != null && LevelHudCoverAccess.showLifeIcon(level, art, line);
    }

    /** Replaces the lives frame's 2x2 face with the donor's; the name stays the host's. */
    private static HudStaticArt withBorrowedFace(HudStaticArt art, Pattern[] face) {
        var patterns = art.patterns().clone();
        System.arraycopy(face, 0, patterns, art.livesFrame().pieces().getFirst().tileIndex(), 4);
        return new HudStaticArt(patterns, art.scoreFrame(), art.debugScoreFrame(),
                art.timeFrame(), art.timeFlashFrame(), art.ringsFrame(), art.ringsFlashFrame(), art.livesFrame());
    }

    /** The palette line a body's own palette context gives logical line 0, or {@code fallback}. */
    private static int ownPaletteLine(AbstractPlayableSprite body, int fallback, boolean borrowedFace) {
        var renderer = body.getSpriteRenderer();
        var context = renderer != null ? renderer.getRenderContext() : null;
        // A donor can share a palette between Sonic and Tails without allocating a sidekick row.
        return context != null && (borrowedFace || com.openggf.graphics.RenderContext.getSidekickContexts().contains(context))
                ? context.getEffectivePaletteLine(fallback) : fallback;
    }


    // ------------------------------------------------------------------
    // Team Super
    // ------------------------------------------------------------------

    /**
     * Super is a team state in Heroes mode: when any member takes a Super form, every member
     * transforms under its own form rules, and each member's palette cycle writes its own palette
     * (the main character's line 0, or a sidekick's own palette context). Sonic becomes Super or
     * Hyper Sonic, Knuckles Super or Hyper Knuckles, and Tails with the Super Emeralds becomes
     * Super Tails with his Flickies, whoever leads. With the Chaos Emeralds he shares
     * the team's powered movement and colours. Members without a form get Super
     * invincibility and the gold shield ({@link TeamSuperShield}).
     */
    private void coordinateTeamSuper(SpriteManager sprites) {
        List<AbstractPlayableSprite> team = team();
        for (AbstractPlayableSprite member : team) {
            SuperStateInternalAccess.setTeamFormMember(member.getSuperStateController(), true);
            SuperStateInternalAccess.setTeamDrainSuppressed(member.getSuperStateController(), true);
        }
        AbstractPlayableSprite leader = sprites.getMainPlayable();
        AbstractPlayableSprite owner = null;
        for (AbstractPlayableSprite member : team) {
            if (inSuperForm(member) && (owner == null || member == leader)) owner = member;
        }
        if (owner == null) {
            // No member holds a Super form: invincibility granted for the team ends.
            for (AbstractPlayableSprite member : team) {
                if (member.isSuperSonic()) member.setSuperSonic(false);
            }
            teamShield.release();
            return;
        }
        // Every controller carries the same rewind-captured countdown. Tick once here,
        // even if a switch changes which bodies run ordinary control this frame.
        // Heroes uses one second, unlike SonicKnux_SuperHyper (sonic3k.asm:23615-23629),
        // whose shipped FixBugs=0 branch includes zero and takes 61 ticks.
        int sharedDrainCounter = SuperStateInternalAccess.getTeamRingDrainCounter(owner.getSuperStateController());
        // A scripted return can skip the partner's native control pass. Observe
        // the same timer stop here before a still-powered body can restart the
        // others' transformations, even if no member ran physics.
        var level = owner.currentLevelState();
        boolean timerStopped = level != null && level.isTimerPaused();
        if (!timerStopped && owner.getRingCount() > 0 && --sharedDrainCounter <= 0) {
            owner.addRings(-1);
            sharedDrainCounter = 60;
        }
        if (timerStopped || owner.getRingCount() <= 0) {
            for (AbstractPlayableSprite member : team) {
                SuperStateInternalAccess.revertWithTeam(member.getSuperStateController());
                if (member.isSuperSonic() && !inSuperForm(member)) member.setSuperSonic(false);
            }
            return;
        }
        for (AbstractPlayableSprite member : team) {
            var form = member.getSuperStateController();
            if (!inSuperForm(member) && !member.getDead()
                    && !SuperStateInternalAccess.startTeamTransformation(form) && !member.isSuperSonic()) {
                member.setSuperSonic(true);
            }
            if (inSuperForm(member)) {
                SuperStateInternalAccess.setTeamRingDrainCounter(form, sharedDrainCounter);
            }
        }
    }

    /**
     * Switching became unavailable (a recording, demo or playback started, a bonus stage, a
     * one-member team): the team's Super grants end. Members that joined without a form lose
     * their invincibility, followers leave the forms the team gave them, and the leader keeps its
     * own form and drains the rings itself. Heroes rules still apply, so a CPU follower cannot
     * start a form of its own meanwhile. Derived from body state each frame, like the grants.
     */
    private void releaseTeamSuper(SpriteManager sprites) {
        AbstractPlayableSprite leader = sprites.getMainPlayable();
        for (AbstractPlayableSprite member : team()) {
            var form = member.getSuperStateController();
            SuperStateInternalAccess.setTeamFormMember(form, false);
            SuperStateInternalAccess.setTeamDrainSuppressed(form, false);
            if (member != leader) SuperStateInternalAccess.revertWithTeam(form);
            if (joinedWithoutForm(member)) member.setSuperSonic(false);
        }
        teamShield.release();
    }

    /**
     * Draws a playable's body and, for a member that joined the team's Super state without a
     * form of its own, the gold team shield in front of it (a shield object's priority, $80,
     * is ahead of the player's $100). Presentation only.
     */
    void drawMember(AbstractPlayableSprite body, Runnable drawBody) {
        if (!joinedWithoutForm(body) || body.isHidden() || !enabled()) {
            drawBody.run();
            return;
        }
        var graphics = com.openggf.game.GameServices.graphics();
        // Sprite-table collection submits front-first; painter rendering back-first.
        boolean frontFirst = graphics != null && graphics.isSpriteSatCollectionActive();
        if (!frontFirst) drawBody.run();
        var level = gameplay.getLevelManager();
        teamShield.draw(body, level != null ? level.getGameModule() : null,
                level != null ? level.getCurrentLevel() : null, graphics,
                gameplay.getSpriteManager().getFrameCounter());
        if (frontFirst) drawBody.run();
    }


    /** The session ended: the gold shield returns its private palette rows. */
    void release() {
        teamShield.release();
    }


    /** A member with the team's Super invincibility but no Super form of its own. */
    static boolean joinedWithoutForm(AbstractPlayableSprite body) {
        return body.isSuperSonic() && !inSuperForm(body);
    }

    private static boolean inSuperForm(AbstractPlayableSprite body) {
        var controller = body.getSuperStateController();
        return controller != null && controller.isSuper();
    }

    private int takePress(InputHandler input, int counter) {
        int programmatic = requested;
        requested = 0;
        // A level load resets the rewind history, so no replay can reach a press logged before it.
        var levelManager = gameplay.getLevelManager();
        Object level = levelManager != null ? levelManager.getCurrentLevel() : null;
        if (level != pressLogLevel) {
            pressLog.clear();
            pressLogLevel = level;
        }
        boolean replaying = input == null || input.hasLogicalOverride();
        int press = programmatic != 0 ? programmatic
                : input == null ? 0 : input.heroesSwitchPress(config.getInt(SonicConfiguration.HEROES_SWITCH_BACK_KEY),
                        config.getInt(SonicConfiguration.HEROES_SWITCH_FORWARD_KEY));
        if (replaying && programmatic == 0) {
            return pressLog.getOrDefault(counter, press);
        }
        pressLog.tailMap(counter, true).clear();
        // Preserve a cancellation with the opposite keyboard shortcut when replay only carries X/Z.
        if (press != 0 || input != null && (input.logical().player1().actionPressed(PlayerInputState.Action.X)
                || input.logical().player1().actionPressed(PlayerInputState.Action.Z))) {
            pressLog.put(counter, press);
        }
        return press;
    }

    private void attempt(SpriteManager sprites, int direction) {
        AbstractPlayableSprite leader = sprites.getMainPlayable();
        var flight = flight();
        String refusal = flight == null ? leaderRefusal(leader) : null;
        AbstractPlayableSprite candidate = null;
        if (refusal == null) {
            List<AbstractPlayableSprite> order = team();
            int index = order.indexOf(leader);
            if (index < 0) {
                refusal = "leader:not-in-team";
            } else {
                for (int step = 1; step < order.size() && candidate == null; step++) {
                    AbstractPlayableSprite next = order.get(Math.floorMod(index + direction * step, order.size()));
                    String reason = flight == null ? candidateRefusal(sprites, next)
                            : flight.canTransferControl(leader, next) ? null : "script:flight-locked";
                    if (reason == null) candidate = next;
                    else if (refusal == null) refusal = reason;
                }
            }
        }
        if (candidate != null) {
            SpriteManagerInternalAccess.setPendingSwitch(sprites, 0, 0);
            boolean cut = commit(sprites, leader, candidate);
            lastOutcome = new Outcome(OutcomeKind.COMMITTED, leader, candidate, null, cut);
            playSfx(GameSound.TEAM_SWITCH);
            return;
        }
        int framesLeft = SpriteManagerInternalAccess.pendingSwitchFrames(sprites) - 1;
        if (framesLeft < 0) {
            SpriteManagerInternalAccess.setPendingSwitch(sprites, 0, 0);
            lastOutcome = new Outcome(OutcomeKind.DROPPED, leader, null, refusal, false);
            playSfx(GameSound.TEAM_SWITCH_REFUSED);
        } else {
            SpriteManagerInternalAccess.setPendingSwitch(sprites, direction, framesLeft);
            lastOutcome = new Outcome(OutcomeKind.WAITING, leader, null, refusal, false);
        }
    }

    private void playSfx(GameSound sound) {
        if (audio != null) audio.playSfx(sound);
    }

    // ------------------------------------------------------------------
    // Eligibility
    // ------------------------------------------------------------------

    /** A local human takes the lead without joining or leaving the follower chain. */
    public static boolean canLeadParty(GameStateManager state, AbstractPlayableSprite candidate) {
        return !candidate.isCpuControlled() && leaderRefusal(state, candidate) == null;
    }

    /** Refusal reason for the current leader handing over now, or {@code null}. */
    String leaderRefusal(AbstractPlayableSprite leader) {
        return leaderRefusal(gameplay.getGameStateManager(), leader);
    }

    private static String leaderRefusal(GameStateManager state, AbstractPlayableSprite leader) {
        if (leader == null) return "leader:none";
        String reason = bodyRefusal(leader);
        if (reason != null) return "leader:" + reason;
        if (state != null && NativeGameStateOps.isBossFightUndecided(state)) return "global:boss";
        if (state != null && state.isEndOfLevelActive()) return "global:end-of-level";
        if (carrying(leader)) return "global:carry";
        return null;
    }

    /** Refusal reason for {@code candidate} taking control now, or {@code null}. Off-screen members may. */
    String candidateRefusal(SpriteManager sprites, AbstractPlayableSprite candidate) {
        if (!candidate.isCpuControlled()) return "follower:not-following";
        String reason = bodyRefusal(candidate);
        if (reason != null) return "follower:" + reason;
        SidekickCpuController controller = candidate.getCpuController();
        if (controller == null) return "follower:no-controller";
        SidekickCpuController.State state = controller.getState();
        // Tails_CPU_routine 6/8 (normal follow / panic): the body is on the field and steerable.
        if (state != SidekickCpuController.State.NORMAL && state != SidekickCpuController.State.PANIC) {
            return "follower:state-" + state;
        }
        if (controller.isController2SignedLocked()) return "follower:ctrl2-locked";
        if (!sprites.getSidekicks().contains(candidate)) return "follower:suppressed";
        if (carrying(candidate)) return "follower:carry";
        return null;
    }

    /**
     * Per-body gate, both sides of a switch: ROM routine below 4 (not hurt or dead),
     * {@code obj_control} clear, controls unlocked, plus engine states that own the body
     * (debug, forced input, move lock, pinball, hidden, mid-transformation).
     *
     * <p>Air: only the last two seconds before drowning (air below 2, after the "0" countdown
     * bubble is due) and the drowning animation refuse. The rest of the countdown admits a
     * switch because the countdown music follows the leader (see {@link #commit}).
     */
    private static String bodyRefusal(AbstractPlayableSprite body) {
        if (body.getDead()) return "dead";
        if (body.isHurt()) return "hurt";
        if (body.isDebugMode()) return "debug";
        if (body.isObjectControlled()) return "object-control";
        if (body.isControlLocked()) return "control-lock";
        if (body.getForcedInputMask() != 0 || body.isForceInputRight()) return "forced-input";
        if (body.getMoveLockTimer() != 0) return "move-lock";
        if (body.getPinballMode() || body.getPinballSpeedLock()) return "pinball";
        if (body.isHidden()) return "hidden";
        var superState = body.getSuperStateController();
        if (superState != null && superState.getState() == SuperState.TRANSFORMING) return "transforming";
        var drowning = body.getDrowningController();
        if (body.isDrowningPreDeath() || (drowning != null && body.isInWater() && drowning.getRemainingAir() < 2)) {
            return "drowning";
        }
        return null;
    }

    private static boolean carrying(AbstractPlayableSprite body) {
        return body.getTailsCarryController().isCarryingMainCharacter();
    }

    // ------------------------------------------------------------------
    // Commit
    // ------------------------------------------------------------------

    /** Moves control to {@code next}; returns whether the camera cut. */
    private boolean commit(SpriteManager sprites, AbstractPlayableSprite old, AbstractPlayableSprite next) {
        Camera camera = gameplay.getCamera();
        int dx = next.getCentreX() - old.getCentreX();
        int dy = next.getCentreY() - old.getCentreY();
        var flight = flight();
        boolean cut = flight == null && camera != null && (!camera.isOnScreen(next)
                || Math.abs(dx) >= CUT_DISTANCE_X || Math.abs(dy) >= CUT_DISTANCE_Y);
        var view = camera != null ? camera.capture() : null;

        SpriteManagerInternalAccess.commitLeaderRole(sprites, old, next);
        if (flight != null) flight.transferControl(old, next);
        // ROM Reset_Player_Position_Array (sonic3k.asm:22202-22215): the new leader's follow
        // trail restarts at its own position with cleared input/status bytes, so followers do
        // not replay presses recorded while this body was CPU driven.
        next.resetPositionAndStatTableHistory();
        var level = gameplay.getLevelManager();
        ObjectManagerInternalAccess.handOverTouchResponseMainRole(
                level != null ? level.getObjectManager() : null, old, next);
        handOverShield(old, next);
        PlayableSpriteInternalAccess.handOverCountdownAudio(old, next);

        if (camera != null) {
            camera.restore(view, next);
            // The same reset callers clear the horizontal scroll delay.
            camera.setHorizScrollDelay(0);
            if (cut) {
                camera.setX((short) clamp(view.x() + dx, camera.getMinX(), camera.getMaxX()));
                camera.setY((short) clamp(view.y() + dy, camera.getMinY(), camera.getMaxY()));
            }
        }
        return cut;
    }

    /**
     * The shield belongs to whoever leads. It normally comes from the old leader. One that reached
     * a teammate some other way, such as a mod's pickup, comes to the new leader here instead.
     */
    private void handOverShield(AbstractPlayableSprite old, AbstractPlayableSprite next) {
        if (old.hasShield()) {
            PlayableSpriteInternalAccess.exchangeShields(old, next);
        } else if (!next.hasShield()) {
            for (AbstractPlayableSprite member : team()) {
                if (!member.hasShield()) continue;
                PlayableSpriteInternalAccess.exchangeShields(member, next);
                return;
            }
        }
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) return value;
        return Math.max(min, Math.min(max, value));
    }
}
