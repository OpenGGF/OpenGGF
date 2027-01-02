package com.openggf.sprites.playable;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraMotionInternalAccess;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CharacterDefinition;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.game.coop.CoopRoster;
import com.openggf.level.LevelManager;

import java.util.Arrays;
import java.util.List;

/** The actor snapshot owns native carry physics. This world owns which human
 * is attached, which control grant it holds, and each ordered pair's delay. */
public final class CoopCarry {
    private static final int SEATS = 4;
    public record Link(int passenger, int grant) { }
    public record State(List<Link> links, List<Integer> delays) { }
    private static final Link FREE = new Link(-1, 0);

    private final CoopRoster roster;
    private final Link[] links = new Link[SEATS];
    private final int[] delays = new int[SEATS * SEATS];

    public CoopCarry(CoopRoster roster) {
        this.roster = roster;
        Arrays.fill(links, FREE);
    }

    static CoopCarry forActor(AbstractPlayableSprite actor) {
        var sprites = actor.currentSpriteManagerOrNull();
        var team = sprites == null ? null : SpriteManagerInternalAccess.coop(sprites);
        return team != null && team.slotOf(actor) >= 0 ? team.carries() : null;
    }

    public State capture() {
        return new State(List.of(links), Arrays.stream(delays).boxed().toList());
    }

    public void restore(State state) {
        state.links().toArray(links);
        Arrays.setAll(delays, i -> state.delays().get(i));
    }

    public void reset() {
        for (int i = 0; i < roster.members().size(); i++) drop(i);
        Arrays.fill(links, FREE);
        Arrays.fill(delays, 0);
    }

    public boolean isPassenger(int seat) {
        for (var link : links) if (link.passenger() == seat) return true;
        return false;
    }

    public void drop(int seat) {
        for (int i = 0; i < links.length; i++) {
            int passenger = links[i].passenger();
            if (passenger >= 0 && (i == seat || passenger == seat))
                roster.members().get(i).getTailsCarryController().clearAndReleaseMain();
        }
    }

    public AbstractPlayableSprite passenger(AbstractPlayableSprite carrier) {
        int slot = roster.slotOf(carrier);
        if (slot < 0) return null;
        int index = links[slot].passenger();
        return index < 0 ? null : roster.members().get(index);
    }

    void release(AbstractPlayableSprite carrier, int delay) {
        int slot = roster.slotOf(carrier);
        Link link = links[slot];
        if (link.passenger() < 0) return;
        var rider = roster.members().get(link.passenger());
        links[slot] = FREE;
        delays[slot * SEATS + link.passenger()] = delay;
        // A later object can replace the grant, including with the same control bits.
        boolean ownsControl = link.grant() == rider.getObjectControlGeneration();
        if (ownsControl) ObjectControlState.none().applyTo(rider);
        boolean carriedPose = rider.getForcedAnimationId() == rider.resolveAnimationId(CanonicalAnimation.TAILS_CARRIED);
        if (carriedPose) rider.setForcedAnimationId(-1);
        if (ownsControl || carriedPose) rider.setObjectMappingFrameControl(false);
    }

    /** One pass after all player and object slots, before camera and return decisions.
     * A passenger's jump is read from this tick even when the carrier moves first. */
    public void advance(LevelManager level, Camera camera) {
        for (int i = 0; i < delays.length; i++) if (delays[i] > 0) delays[i]--;
        if (roster.members().isEmpty()) return;
        var game = roster.leader().currentGameState();
        boolean open = !roster.wipe() && !level.isLevelInactiveForTransition()
                && !level.getLevelGamestate().isTimerPaused() && !CameraMotionInternalAccess.scriptedScroll(camera)
                && !game.isEndOfLevelActive() && !game.isActCompletionSignalActive()
                && !game.hostedBossArenaActive() && !game.isBossFightActive()
                && !game.isScreenLocked() && !game.isReverseGravityActive();
        for (int i = 0; i < roster.members().size(); i++) {
            var fox = roster.members().get(i);
            var carry = fox.getTailsCarryController();
            if (!open || !flying(fox) || !available(i, fox) || fox.isObjectControlled()
                    || fox.isObjectControlSuppressesMovement() || isPassenger(i)) {
                if (links[i].passenger() >= 0) {
                    if (fox.isHurt()) carry.releaseAfterCarrierHurt();
                    else carry.clearAndReleaseMain();
                }
                continue;
            }
            int slot = links[i].passenger();
            if (slot < 0) {
                if (!carry.isCarryingMainCharacter()) pickUp(i, carry);
                continue;
            }
            var rider = roster.members().get(slot);
            if (!available(slot, rider) || rider.getObjectControlGeneration() != links[i].grant()) {
                carry.clearAndReleaseMain();
                continue;
            }
            var input = roster.input(slot);
            int jump = AbstractPlayableSprite.INPUT_JUMP;
            carry.continueCarry(rider, (input.heldMask() & ~jump) | (input.pressedMask() & jump));
        }
    }

    private boolean available(int slot, AbstractPlayableSprite actor) {
        return !roster.vacant(slot) && !roster.returning(actor) && !actor.isHidden() && !actor.isDebugMode()
                && !actor.isHurt() && !actor.getDead() && !actor.isDrowningPreDeath() && !actor.isInWater()
                && !CutsceneControl.active(actor) && !actor.isControlLocked() && !actor.getSpindash();
    }

    private static boolean flying(AbstractPlayableSprite actor) {
        return actor.getSecondaryAbility() == SecondaryAbility.FLY && actor.getAir()
                && actor.getTailsFlightController() != null && actor.getTailsFlightController().isActive()
                && (actor.getGameRules().playerCapability().tailsFlightEnabled()
                    || PlayableArchetype.declares(actor, CharacterDefinition.MovementAbility.CROSS_GAME_FLIGHT));
    }

    private void pickUp(int carrier, TailsCarryController carry) {
        // Nearest seat number, then lower seat on a tie. Neither the camera
        // nor a pilot change can reorder the seats.
        int best = -1;
        for (int i = 0; i < roster.members().size(); i++) {
            var rider = roster.members().get(i);
            if (i == carrier || isPassenger(i) || delays[carrier * SEATS + i] != 0 || !carry.isInContactWindow(rider)
                    || !available(i, rider) || rider.isObjectControlled() || rider.isObjectControlSuppressesMovement()
                    || rider.getTailsCarryController().isCarryingMainCharacter()) continue;
            if (best < 0 || Math.abs(i - carrier) < Math.abs(best - carrier)) best = i;
        }
        if (best < 0) return;
        var rider = roster.members().get(best);
        if (rider.isOnObject()) {
            var objects = rider.currentLevelManagerIfAvailable().getObjectManager();
            if (objects != null) objects.clearRidingObject(rider);
            rider.setOnObject(false);
        }
        carry.attach(rider, TailsCarryController.CarryContext.MANUAL, true);
        links[carrier] = new Link(best, rider.getObjectControlGeneration());
    }
}
