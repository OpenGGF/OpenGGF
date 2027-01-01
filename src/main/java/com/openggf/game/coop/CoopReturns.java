package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.game.GroundMode;
import com.openggf.game.competition.NativePlayerDeathPass;
import com.openggf.level.LevelManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;

import java.util.Arrays;
import java.util.List;

/** A returning human never acquires a follower controller or spends a life separately. */
final class CoopReturns implements NativePlayerDeathPass {
    static final int RECOVERY_TICKS = 120;
    static final int OUTSIDE_TICKS = 15;
    static final int FLIGHT_TICKS = 45;
    static final int SHARE_SPOT_TICK = FLIGHT_TICKS + 180;
    static final int DEATH_DELAY = 120 - FLIGHT_TICKS;

    enum Phase { PLAYING, CATCH_UP, LOST, LEFT }
    record Return(Phase phase, int outside, int age, int originX, int originY, CoopBossProgress boss, boolean needsHit) {
        static final Return PLAYING = new Return(Phase.PLAYING, 0, 0, 0, 0, CoopBossProgress.OPEN, false);
        static Return playing(int outside, CoopBossProgress boss) {
            return outside == 0 && boss == CoopBossProgress.OPEN ? PLAYING
                    : new Return(Phase.PLAYING, outside, 0, 0, 0, boss, false);
        }
        boolean away() { return phase != Phase.PLAYING; }
        int flightTick() { return age - (phase == Phase.LOST ? DEATH_DELAY : 0); }
    }
    record State(List<Return> players, boolean wipe, int strandedTicks, CoopEvent recovery, List<CoopLanding.Support> trail) { }

    private final CoopLanding landing = new CoopLanding();

    private final CoopRoster roster;
    private final Return[] players;
    private boolean wipe;
    private int strandedTicks;
    private CoopEvent recovery;

    CoopReturns(CoopRoster roster) {
        this.roster = roster;
        players = new Return[roster.seats().size()];
        reset();
    }

    boolean retired(int slot) { return players[slot].phase() == Phase.LEFT; }

    void retire(int slot) {
        players[slot] = new Return(Phase.LEFT, 0, 0, 0, 0, CoopBossProgress.OPEN, false);
        if (roster.members().isEmpty()) return;
        var actor = roster.members().get(slot);
        var level = actor.currentLevelManagerIfAvailable();
        if (level != null && level.getObjectManager() != null) level.getObjectManager().clearRidingObject(actor);
        actor.getTailsCarryController().releaseAfterCarrierHurt();
        actor.setOnObject(false);
        actor.setHidden(true);
        actor.setNativeSlotPresent(false);
        actor.clearQueuedControlState();
        ObjectControlState.nativeBit7FullControl().applyTo(actor);
    }

    void reset() {
        Arrays.fill(players, Return.PLAYING);
        for (int i = 1; i < players.length; i++) if (roster.vacant(i) || i == roster.pilot()) retire(i);
        wipe = false;
        strandedTicks = 0;
        recovery = null;
        landing.restore(List.of());
    }

    State capture() { return new State(List.of(players), wipe, strandedTicks, recovery, landing.capture()); }
    void restore(State state) {
        // A non-keyframe replay can cross a menu departure between two native ticks.
        // Reproduce its native side effects once, just as the local leave action would.
        for (int slot = 1; slot < players.length; slot++) {
            if (!retired(slot) && state.players().get(slot).phase() == Phase.LEFT) retire(slot);
        }
        state.players().toArray(players);
        wipe = state.wipe();
        strandedTicks = state.strandedTicks();
        recovery = state.recovery();
        landing.restore(state.trail());
    }
    Return at(int slot) { return players[slot]; }
    CoopEvent recovery() { return recovery; }
    boolean wipe() { return wipe; }

    @Override public boolean ownsDispatch(AbstractPlayableSprite actor) {
        int slot = roster.slotOf(actor);
        if (slot < 0) return false;
        // On a wipe only P1 enters the game's existing death countdown and checkpoint reload.
        return wipe ? slot != 0 : actor.getDead() || players[slot].away();
    }

    @Override public boolean runDeathPass(AbstractPlayableSprite actor) {
        if (!ownsDispatch(actor)) return false;
        if (!actor.getDead() && !wipe) actor.tickStatus();
        return true;
    }

    @Override public boolean animatesThisPass(AbstractPlayableSprite actor) { return false; }

    /** Resolve the complete set of hits first, including a simultaneous loss of all seats. */
    void afterObjects(LevelManager level, Camera camera) {
        if (wipe || recovery != null || roster.members().isEmpty() || level.isLevelInactiveForTransition()) return;
        // A flight controller owns the whole formation. It has no floor
        // for a recall. Only the pilot's native death can end this sequence.
        if (com.openggf.game.GameServices.zoneRuntimeState() instanceof
                com.openggf.game.internal.ScriptedTeamFlight flight && flight.teamInFlight()) {
            wipe = roster.members().getFirst().getDead();
            return;
        }
        boolean survivor = false;
        boolean lost = false;
        boolean timeOver = level.getLevelGamestate().isTimeOver();
        for (int i = 0; i < players.length; i++) {
            var actor = roster.members().get(i);
            if (retired(i)) continue;
            if (timeOver && !actor.getDead()) {
                actor.applyHurtOrDeath(0, com.openggf.game.DamageCause.TIME_OVER, false);
            }
            if (!players[i].away()) {
                var progress = players[i].boss().track(level, actor.currentGameState());
                if (progress != players[i].boss()) players[i] = Return.playing(players[i].outside(), progress);
            }
            if (actor.getDead() && players[i].phase() != Phase.LOST) {
                actor.currentLevelState().resetRingsForLoss();
                begin(i, level, camera, actor, Phase.LOST);
            }
            lost |= players[i].phase() == Phase.LOST;
            survivor |= !players[i].away();
        }
        if (!survivor) {
            // A separated, living player still counts. The last runner's verified
            // trail remains the target if they fall before a friend rejoins.
            AbstractPlayableSprite stranded = null;
            for (int i = 0; i < players.length; i++) {
                if (players[i].phase() == Phase.CATCH_UP) {
                    advance(i, level, camera, roster.camera().subject(), roster.members().get(i), true);
                    survivor |= !players[i].away();
                    if (stranded == null) stranded = roster.members().get(i);
                }
            }
            if (survivor) {
                strandedTicks = 0;
                roster.camera().advance(camera);
                return;
            }
            if (stranded != null) {
                if (++strandedTicks < RECOVERY_TICKS) {
                    var support = landing.recoveryTarget(level, camera, roster.camera().subject(), stranded);
                    if (support != null) roster.camera().reacquire(support.x(), support.feet() - 16);
                    return;
                }
                // Let the ordinary respawn consumer own the fade and the load.
                // Only native death dispatch may decrement the team's life count.
                recovery = new CoopEvent(roster.controls().tick(),
                        lost ? CoopEvent.Kind.TEAM_WIPE : CoopEvent.Kind.FREE_RESTART, -1);
                if (!lost) {
                    level.requestRespawn();
                    return;
                }
            }
            wipe = true;
            var primary = roster.members().getFirst();
            if (!primary.getDead()) primary.applyPitDeath();
            primary.setHidden(false);
            ObjectControlState.none().applyTo(primary);
            camera.setFrozen(true);
            return;
        }

        strandedTicks = 0;
        roster.camera().advance(camera);
        var runner = roster.camera().subject();
        if (camera.getFrozen() || runner.getDead() || runner.isDrowningPreDeath()) return;
        landing.observe(runner);
        if (level.getLevelGamestate().isTimerPaused()) return;
        for (int i = 0; i < players.length; i++) {
            var actor = roster.members().get(i);
            if (retired(i)) continue;
            if (actor == runner) {
                players[i] = Return.playing(0, players[i].boss());
            } else if (players[i].away()) {
                advance(i, level, camera, runner, actor, false);
            } else if (!outside(actor, camera) || !canRecall(level, actor)) {
                players[i] = Return.playing(0, players[i].boss());
            } else if (players[i].outside() + 1 >= OUTSIDE_TICKS) {
                begin(i, level, camera, actor, Phase.CATCH_UP);
            } else {
                players[i] = Return.playing(players[i].outside() + 1, players[i].boss());
            }
        }
    }

    private boolean outside(AbstractPlayableSprite actor, Camera camera) {
        int x = actor.getCentreX() - camera.getX();
        int y = CoopCamera.relativeY(camera, actor.getCentreY(), camera.getY());
        // Do not rescue a fall through the bottom kill plane. Let the normal
        // movement pass settle a landing, water entry or death first.
        if (actor.getAir() && actor.getYSpeed() > 0 && y > camera.getHeight() - actor.getYRadius()) return false;
        // A booster can throw the entire party above the level's upper camera
        // stop. Nobody fell behind if their arc is still over our picture.
        if (actor.getAir() && y < 0 && x >= 0 && x < camera.getWidth()) return false;
        return x + actor.getXRadius() < 0 || x - actor.getXRadius() >= camera.getWidth()
                || y + actor.getYRadius() < 0 || y - actor.getYRadius() >= camera.getHeight();
    }

    private static boolean canRecall(LevelManager level, AbstractPlayableSprite actor) {
        // Never pluck someone from a ride, a grab, a protected traversal or a committed hit.
        return !actor.getDead() && !actor.isDrowningPreDeath() && !actor.isHidden()
                && !actor.currentGameState().isReverseGravityActive()
                && !actor.isHurt() && !actor.isControlLocked() && !actor.isObjectControlled()
                // A placed solid can unload behind the camera without clearing
                // the rider bit. Bespoke rides may have only a latched owner.
                && (!actor.isOnObject() || actor.isLatchedSolidObjectReleased()
                        && level.getObjectManager().getRidingObject(actor) == null)
                && !actor.getPinballMode() && !actor.getSpringing()
                // Off-screen swimmers must finish their descent first. A grounded
                // partner can leave the chase. The water system still owns air.
                && (!actor.isInWater() || !actor.getAir())
                && actor.getGroundMode() == GroundMode.GROUND && (!actor.getAir() || actor.getYSpeed() >= 0)
                && !actor.getTailsCarryController().isCarryingMainCharacter();
    }

    private void begin(int slot, LevelManager level, Camera camera, AbstractPlayableSprite actor, Phase phase) {
        int sx = Math.clamp(actor.getCentreX() - camera.getX(), 10, camera.getWidth() - 10);
        int sy = Math.clamp(CoopCamera.relativeY(camera, actor.getCentreY(), camera.getY()), 12, camera.getHeight() - 12);
        var gate = players[slot].boss().track(level, actor.currentGameState());
        players[slot] = new Return(phase, 0, 0, sx, sy, gate, false);
        var objects = level.getObjectManager();
        if (objects != null) objects.clearRidingObject(actor);
        actor.getTailsCarryController().releaseAfterCarrierHurt();
        actor.setOnObject(false);
        actor.setHidden(true);
        actor.clearQueuedControlState();
        ObjectControlState.nativeBit7FullControl().applyTo(actor);
        if (phase == Phase.CATCH_UP) CoopStreak.prepare(actor, roster.camera().subject(), players[slot]);
    }

    private void advance(int slot, LevelManager level, Camera camera, AbstractPlayableSprite runner,
                         AbstractPlayableSprite actor, boolean stranded) {
        var old = players[slot];
        boolean needsHit = old.phase() == Phase.LOST && old.flightTick() + 1 >= FLIGHT_TICKS
                && !old.boss().canReturn(level, actor.currentGameState());
        var current = new Return(old.phase(), 0, old.age() + 1, old.originX(), old.originY(), old.boss(), needsHit);
        players[slot] = current;
        CoopStreak.prepare(actor, runner, current);
        if (current.flightTick() < FLIGHT_TICKS || needsHit || actor.isDrowningPreDeath()) return;
        var spot = landing.find(level, camera, runner, actor, stranded, current.flightTick());
        boolean share = spot == null;
        if (share) {
            if (stranded || current.flightTick() < SHARE_SPOT_TICK) return;
            spot = new CoopLandingProbe(level, camera, runner, actor).shareFooting();
            if (spot == null) return;
        }
        if (current.phase() == Phase.LOST) {
            actor.resetState();
            actor.setNativeSlotPresent(true);
            PlayableSpriteInternalAccess.initializeNativeSpeedWords(actor, level.getWorldSession());
        }
        ObjectControlState.none().applyTo(actor);
        actor.setHidden(false);
        actor.setControlLocked(false);
        actor.setAir(share);
        if (share) actor.setInvulnerableFrames(Math.max(actor.getInvulnerableFrames(), 120));
        actor.setSpindash(false);
        actor.setJumping(false);
        actor.setRolling(spot.rolling());
        actor.setCrouching(share && !spot.rolling() && runner.getCrouching());
        actor.setPushing(false);
        actor.setSpringing(0);
        actor.setGroundMode(share ? runner.getGroundMode() : GroundMode.GROUND);
        actor.setAngle(spot.angle());
        actor.setDirection(runner.getDirection());
        actor.setTopSolidBit(spot.support().top());
        actor.setLrbSolidBit(spot.support().side());
        actor.setLoopLowPlane(spot.support().low());
        actor.setHighPriority(spot.support().high());
        NativePositionOps.writeXPosResetSubpixel(actor, spot.support().x());
        NativePositionOps.writeYPosResetSubpixel(actor, spot.y());
        short speed = stranded ? 0 : spot.speed();
        actor.setXSpeed(speed);
        actor.setYSpeed((short) 0);
        actor.setGSpeed(speed);
        actor.resetPositionAndStatTableHistory();
        // Consume all banked damage only on a successful revival, never on a recall.
        players[slot] = Return.playing(0, current.phase() == Phase.LOST
                ? CoopBossProgress.sample(level, actor.currentGameState()) : current.boss());
    }
}
