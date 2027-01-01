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
    static final int OUTSIDE_TICKS = 15;
    static final int FLIGHT_TICKS = 28;
    static final int DEATH_DELAY = 48;

    enum Phase { PLAYING, CATCH_UP, LOST }
    record Return(Phase phase, int outside, int age, int originX, int originY) {
        static final Return PLAYING = new Return(Phase.PLAYING, 0, 0, 0, 0);
        boolean away() { return phase != Phase.PLAYING; }
        int flightTick() { return age - (phase == Phase.LOST ? DEATH_DELAY : 0); }
    }
    record State(List<Return> players, boolean wipe) { }

    private final CoopRoster roster;
    private final Return[] players;
    private boolean wipe;

    CoopReturns(CoopRoster roster) {
        this.roster = roster;
        players = new Return[roster.seats().size()];
        reset();
    }

    void reset() {
        Arrays.fill(players, Return.PLAYING);
        wipe = false;
    }

    State capture() { return new State(List.of(players), wipe); }
    void restore(State state) {
        state.players().toArray(players);
        wipe = state.wipe();
    }
    Return at(int slot) { return players[slot]; }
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
        if (wipe || roster.members().isEmpty() || level.isLevelInactiveForTransition()) return;
        boolean survivor = false;
        for (int i = 0; i < players.length; i++) {
            var actor = roster.members().get(i);
            if (actor.getDead() && players[i].phase() != Phase.LOST) {
                actor.currentLevelState().resetRingsForLoss();
                begin(i, level, camera, actor, Phase.LOST);
            }
            survivor |= !players[i].away();
        }
        if (!survivor) {
            wipe = true;
            var primary = roster.members().getFirst();
            if (!primary.getDead()) primary.applyPitDeath();
            primary.setHidden(false);
            ObjectControlState.none().applyTo(primary);
            camera.setFrozen(true);
            return;
        }

        roster.camera().advance(camera);
        var runner = roster.camera().subject();
        if (camera.getFrozen() || runner.getDead() || runner.isDrowningPreDeath()) return;
        for (int i = 0; i < players.length; i++) {
            var actor = roster.members().get(i);
            if (actor == runner) {
                players[i] = Return.PLAYING;
            } else if (players[i].away()) {
                advance(i, level, camera, runner, actor);
            } else if (!canRecall(actor) || !outside(actor, camera)) {
                players[i] = Return.PLAYING;
            } else if (players[i].outside() + 1 >= OUTSIDE_TICKS) {
                begin(i, level, camera, actor, Phase.CATCH_UP);
            } else {
                players[i] = new Return(Phase.PLAYING, players[i].outside() + 1, 0, 0, 0);
            }
        }
    }

    private boolean outside(AbstractPlayableSprite actor, Camera camera) {
        int x = actor.getCentreX() - camera.getX();
        int y = CoopCamera.relativeY(camera, actor.getCentreY(), camera.getY());
        return x + actor.getXRadius() < 0 || x - actor.getXRadius() >= camera.getWidth()
                || y + actor.getYRadius() < 0 || y - actor.getYRadius() >= camera.getHeight();
    }

    private static boolean canRecall(AbstractPlayableSprite actor) {
        // Never pluck someone from a ride, a grab, a protected traversal or a committed hit.
        return !actor.getDead() && !actor.isDrowningPreDeath() && !actor.isHidden()
                && !actor.isHurt() && !actor.isControlLocked() && !actor.isObjectControlled()
                && !actor.isOnObject() && !actor.getPinballMode() && !actor.isInWater()
                && !actor.getTailsCarryController().isCarryingMainCharacter();
    }

    private void begin(int slot, LevelManager level, Camera camera, AbstractPlayableSprite actor, Phase phase) {
        int sx = Math.clamp(actor.getCentreX() - camera.getX(), 10, camera.getWidth() - 10);
        int sy = Math.clamp(CoopCamera.relativeY(camera, actor.getCentreY(), camera.getY()), 12, camera.getHeight() - 12);
        players[slot] = new Return(phase, 0, 0, sx, sy);
        var objects = level.getObjectManager();
        if (objects != null) objects.clearRidingObject(actor);
        actor.getTailsCarryController().releaseAfterCarrierHurt();
        actor.setOnObject(false);
        actor.setHidden(true);
        actor.clearQueuedControlState();
        ObjectControlState.nativeBit7FullControl().applyTo(actor);
    }

    private void advance(int slot, LevelManager level, Camera camera, AbstractPlayableSprite runner,
                         AbstractPlayableSprite actor) {
        var old = players[slot];
        var current = new Return(old.phase(), 0, old.age() + 1, old.originX(), old.originY());
        players[slot] = current;
        if (current.flightTick() < FLIGHT_TICKS) return;
        var spot = CoopLanding.find(level, camera, runner, actor);
        if (spot == null) return;
        if (current.phase() == Phase.LOST) {
            actor.resetState();
            actor.setNativeSlotPresent(true);
            PlayableSpriteInternalAccess.initializeNativeSpeedWords(actor, level.getWorldSession());
        }
        ObjectControlState.none().applyTo(actor);
        actor.setHidden(false);
        actor.setControlLocked(false);
        actor.setAir(false);
        actor.setSpindash(false);
        actor.setJumping(false);
        actor.setRolling(false);
        actor.setPushing(false);
        actor.setSpringing(0);
        actor.setGroundMode(GroundMode.GROUND);
        actor.setAngle(spot.angle());
        actor.setDirection(runner.getDirection());
        actor.setTopSolidBit(runner.getTopSolidBit());
        actor.setLrbSolidBit(runner.getLrbSolidBit());
        actor.setLoopLowPlane(runner.isLoopLowPlane());
        actor.setHighPriority(runner.isHighPriority());
        NativePositionOps.writeXPosResetSubpixel(actor, spot.x());
        NativePositionOps.writeYPosResetSubpixel(actor, spot.y());
        actor.setXSpeed(runner.getXSpeed());
        actor.setYSpeed((short) 0);
        actor.setGSpeed(runner.getGSpeed());
        actor.resetPositionAndStatTableHistory();
        players[slot] = Return.PLAYING;
    }
}
