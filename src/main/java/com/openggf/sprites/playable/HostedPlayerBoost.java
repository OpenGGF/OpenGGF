package com.openggf.sprites.playable;

import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.BreakableSpikes;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.physics.Direction;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.managers.PlayableSpriteMovement;

import java.util.ArrayDeque;

/** A hosted run's one-step rolling impulse. Only real object contacts may break spikes. */
public final class HostedPlayerBoost {
    public record Impact(int x, int y) { }

    private final ArrayDeque<Impact> impacts = new ArrayDeque<>();
    private AbstractPlayableSprite requested;
    private AbstractPlayableSprite rolling;
    private boolean firing;

    public void discardRequest() {
        requested = null;
        impacts.clear();
    }

    public boolean request(AbstractPlayableSprite player) {
        if (!free(player) || player.getSpindash() || player.getPinballMode()
                || player.getAir() && !player.getRolling()) return false;
        // Both timed charges own the speed. Entering a roll here would turn a peel-out into a spin dash.
        if (player.getMovementManager() instanceof PlayableSpriteMovement movement
                && movement.timedChargeTimer() != 0) return false;
        requested = player;
        return true;
    }

    private static boolean free(AbstractPlayableSprite player) {
        return !player.getDead() && !player.isHurt() && !player.isHidden() && !player.isDebugMode()
                && !player.isObjectControlled() && !player.isObjectControlSuppressesMovement()
                && !player.isControlLocked();
    }

    /** Only a committed step spends the request. Menus and skipped frames cannot store an impulse. */
    public void beginStep(int buttons) {
        var player = requested;
        requested = null;
        if (player == null || !free(player)) {
            // Coasting can still outrun a lowering stage boundary. Follow the same roll,
            // but let go of the attack as soon as the host stops requesting thrust.
            if (rolling != null && fastRoll(rolling)) rolling.hostedBoost = this;
            else rolling = null;
            return;
        }
        int velocity = player.getAir() ? player.getXSpeed() : player.getGSpeed();
        int direction = direction(player, velocity, buttons);
        int minimum = player.isInWater() ? 0x700 : 0xC00;
        short speed = (short) (direction * Math.max(minimum, Math.abs(velocity)));
        player.setDirection(direction < 0 ? Direction.LEFT : Direction.RIGHT);
        if (player.getAir()) {
            // Carry a jump through a badnik without cancelling its vertical arc.
            if (!againstWall(player, direction)) player.setXSpeed(speed);
        } else {
            if (!player.getRolling()) enterRoll(player);
            player.setGSpeed(speed);
        }
        rolling = player;
        firing = true;
        player.hostedBoost = this;
    }

    // A sideways air collision can return on a wall hit before testing the floor or ceiling.
    // Leave the wall's speed correction alone while in contact. The attack is still live,
    // and thrust resumes as soon as the player clears the wall or turns away.
    private static boolean againstWall(AbstractPlayableSprite player, int direction) {
        if (player.currentLevelManagerIfAvailable() == null) return false;
        var wall = player.getPushSensors()[direction < 0 ? 0 : 1].scan();
        return wall != null && wall.distance() <= 0;
    }

    private static int direction(AbstractPlayableSprite player, int velocity, int buttons) {
        // Ground speed is along the surface, including on the far side of a loop.
        if (Math.abs(velocity) >= 0x200) return Integer.signum(velocity);
        int horizontal = buttons & (AbstractPlayableSprite.INPUT_LEFT | AbstractPlayableSprite.INPUT_RIGHT);
        if (horizontal == AbstractPlayableSprite.INPUT_LEFT) return -1;
        if (horizontal == AbstractPlayableSprite.INPUT_RIGHT) return 1;
        return player.getDirection() == Direction.LEFT ? -1 : 1;
    }

    private static void enterRoll(AbstractPlayableSprite player) {
        int x = player.getCentreX(), y = player.getCentreY(), radius = player.getYRadius();
        player.setRolling(true);
        player.setPushing(false);
        // Shrink about the contact point, keeping the original subpixels on both axes.
        int delta = radius - player.getYRadius();
        int angle = player.getAngle() & 255;
        int dx = Math.round(TrigLookupTable.sinHex(angle) * delta / 256f);
        int dy = Math.round(TrigLookupTable.cosHex(angle) * delta / 256f);
        var state = player.currentGameStateOrNull();
        if (state != null && state.isReverseGravityActive()) dy = -dy;
        player.setCentreXPreserveSubpixel((short) (x - dx));
        player.setCentreYPreserveSubpixel((short) (y + dy));
        player.updateSensors(player.getX(), player.getY());
    }

    private static boolean fastRoll(AbstractPlayableSprite player) {
        return player.getRolling() && Math.abs(player.getGSpeed()) > player.getMax() && free(player);
    }

    public static boolean fastCameraDescent(AbstractPlayableSprite player) {
        return player.hostedBoost != null && fastRoll(player);
    }

    public static boolean attacking(PlayableEntity player) {
        return player instanceof AbstractPlayableSprite sprite && sprite.hostedBoost != null
                && sprite.hostedBoost.firing && free(sprite);
    }

    /** Called inside the normal overlap gates, before any push, crush, bounce or damage writes. */
    public static boolean breakSpikes(PlayableEntity player, ObjectInstance object) {
        if (!(object instanceof BreakableSpikes spikes) || !attacking(player)) return false;
        if (!(spikes.spikeBody() instanceof AbstractObjectInstance body)) return false;
        if (!body.isDestroyed()) {
            var boost = ((AbstractPlayableSprite) player).hostedBoost;
            boost.impacts.add(new Impact(body.getX(), body.getY()));
            body.setDestroyed(true);
        }
        if (object != body && object instanceof AbstractObjectInstance tip) tip.setDestroyed(true);
        return true;
    }

    /** Close the contact window even for an aborted frame. Reporting waits for the host boundary. */
    public void endStep() {
        firing = false;
        if (rolling != null) {
            rolling.hostedBoost = null;
            if (!fastRoll(rolling)) rolling = null;
        }
    }

    public Impact pollImpact() {
        return impacts.pollFirst();
    }

    public void clear() {
        endStep();
        rolling = null;
        discardRequest();
    }
}
