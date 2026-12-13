package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Shorten indirect fights by publishing a real child contact to the waiting owner. */
public final class LateIslandContacts {
    private LateIslandContacts() { }

    public static boolean chasing(DdzEndBossObjectInstance boss) {
        return boss.routine() == DdzEndBossObjectInstance.ROUTINE_CHASE;
    }

    public static boolean firing(DdzEndBossObjectInstance boss) {
        return boss.routine() == DdzEndBossObjectInstance.ROUTINE_FIGHT;
    }

    public static boolean missileHit(ObjectInstance object) {
        if (object instanceof DdzEndBossBodyObjectInstance body && !body.flashing() && !body.destroyedStatus()) {
            body.takeMissileHit();
            return true;
        }
        return false;
    }

    public static void open(SozEndBossInstance machine, AbstractPlayableSprite player) {
        if (!machine.shellOpen()) machine.openShell(player);
    }

    public static boolean available(ObjectInstance object, Camera camera) {
        return object instanceof DezFinalMouth.Button button && button.getCollisionFlags() != 0
                || object instanceof DezFinalHand.Finger finger && finger.getCollisionFlags() != 0
                || object instanceof DezFinalCore core && core.getCollisionFlags() != 0
                // Leave the final ship hit until the chase is beyond the
                // physical layout. The departing platform must wrap too.
                || object instanceof DezFinalEscapeShip ship && ship.getCollisionFlags() != 0 && ship.getY() < 0xD0
                        && (ship.getCollisionProperty() > 1 || camera.getX() >= 0xB00)
                || object instanceof SozMinibossChild head && head.getCollisionFlags() == 0xD7
                || object instanceof DezMinibossEye eye && eye.getCollisionFlags() == 0x17
                        && eye.publishesTouchResponseListEntryThisFrame()
                || object instanceof LrzEndBossObjectInstance sub && sub.getCollisionFlags() != 0
                        && sub.getY() < camera.getY() + 184
                || object instanceof DezEndBossInstance ball && ball.enemyCountForTest() > 0;
    }

    public static void drive(ObjectInstance object, AbstractPlayableSprite player) {
        if (object instanceof SozMinibossChild head) {
            player.setInvincibleFrames(2);
            head.onTouchResponse(player, null, 0);
        } else if (object instanceof DezFinalHand.Finger finger) {
            finger.onPlayerAttack(player, null);
        } else if (object instanceof DezFinalMouth.Button button) {
            button.onPlayerAttack(player, null);
        } else if (object instanceof DezFinalCore core) {
            core.onPlayerAttack(player, null);
        } else if (object instanceof DezFinalEscapeShip ship) {
            ship.onPlayerAttack(player, null);
        } else if (object instanceof LrzEndBossObjectInstance sub) {
            sub.publishMineHit();
        } else if (object instanceof DezMinibossEye eye) {
            eye.onPlayerAttack(player, null);
        } else if (object instanceof DezEndBossInstance ball) {
            // A released enemy moving up into the body, never a direct attack on it.
            ball.enemyContact(ball.getX(), ball.getY(), false, -0x400);
        }
    }
}
