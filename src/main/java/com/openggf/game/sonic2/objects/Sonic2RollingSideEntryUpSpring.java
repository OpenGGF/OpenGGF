package com.openggf.game.sonic2.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ContactKind;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Sonic 2 upward spring variant that fires when approached from the side while rolling,
 * preserving horizontal momentum without top-landing offset.
 */
public final class Sonic2RollingSideEntryUpSpring extends SpringObjectInstance {
    private boolean sideEntryActive;

    public Sonic2RollingSideEntryUpSpring(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity entity) {
        short incomingGroundSpeed = entity instanceof AbstractPlayableSprite player ? player.getGSpeed() : 0;
        super.update(vIntRunCount, entity);
        var contact = services().solidExecution().lastCheckpoint().perPlayer().get(entity);
        if (contact == null || contact.kind() != ContactKind.SIDE) {
            sideEntryActive = false;
            return;
        }
        if (!(entity instanceof AbstractPlayableSprite player) || player.getDead() || player.isHurt()
                || !contact.preContact().rolling()) {
            return;
        }
        short incomingXSpeed = contact.preContact().xSpeed();
        if ((player.getCentreX() < spawn.x() ? incomingXSpeed : -incomingXSpeed) <= 0) {
            return;
        }
        if (sideEntryActive && player.getYSpeed() >= 0) {
            return;
        }

        player.setXSpeed(incomingXSpeed);
        player.setGSpeed(incomingGroundSpeed);
        if (!services().detachCurrentSolidContact(entity)) {
            return;
        }
        if (!sideEntryActive) {
            sideEntryActive = true;
            // loc_189CA's +8px is a top-landing correction; side entry has no top landing.
            NativePositionOps.addYPosPreserveSubpixel(player, -8);
            applyUpSpring(player);
        }
        player.updateSensors(player.getX(), player.getY());
    }

    @Override
    public Sonic2RollingSideEntryUpSpring recreateForRewind(RewindRecreateContext context) {
        return new Sonic2RollingSideEntryUpSpring(context.spawn(), getName());
    }
}
