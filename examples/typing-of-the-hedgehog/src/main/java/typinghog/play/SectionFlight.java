package typinghog.play;

import com.openggf.game.mode.CourseControl;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import typinghog.rails.SectionPlan;

/** Preserves an established native flight actor; it never constructs ground or a substitute plane. */
final class SectionFlight {
    private final int x, y, animation, mapping;
    private final boolean air, onObject, flipX, flipY, mappingOwned;
    private final Direction facing;
    private final byte angle;

    static boolean ready(CourseControl course, SectionPlan plan) {
        return course.isNativeFlightReady(plan.mode().name(), plan.game(), plan.zone(), plan.act());
    }

    SectionFlight(AbstractPlayableSprite player) {
        x = player.getCentreX(); y = player.getCentreY();
        animation = player.getAnimationId(); mapping = player.getMappingFrame();
        air = player.getAir(); onObject = player.isOnObject();
        facing = player.getDirection(); angle = player.getAngle();
        flipX = player.getRenderHFlip(); flipY = player.getRenderVFlip();
        mappingOwned = player.isObjectMappingFrameControl();
    }

    /** Restores the native flight pose after a homing volley, including its native contact/air state. */
    void present(AbstractPlayableSprite player) {
        player.setRolling(false);
        player.setAir(air); player.setOnObject(onObject);
        NativePositionOps.writeXPosResetSubpixel(player, x);
        NativePositionOps.writeYPosResetSubpixel(player, y);
        player.setAngle(angle); player.setDirection(facing);
        player.setAnimationId(animation); player.setMappingFrame(mapping);
        player.setRenderFlips(flipX, flipY);
        player.setObjectMappingFrameControl(mappingOwned);
    }
}
