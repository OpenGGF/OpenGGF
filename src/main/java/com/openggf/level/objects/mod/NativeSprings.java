package com.openggf.level.objects.mod;

import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.sonic2.objects.SpringObjectInstance;
import com.openggf.level.objects.ObjectFactory;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;

/**
 * Supported factory for donor-backed native springs with named behavioral recipes.
 * Keeps native solid-contact, art, animation, sound, and rewind recreation inside the engine.
 */
@com.openggf.game.ModApi
public final class NativeSprings {
    private NativeSprings() {
    }

    public static ObjectFactory factory(NativeSpringRecipe recipe) {
        Objects.requireNonNull(recipe, "recipe");
        return (spawn, registry) -> {
            String name = registry.getPrimaryName(spawn.objectId());
            return switch (recipe.sideEntry()) {
                case NATIVE_ONLY -> new SpringObjectInstance(spawn, name);
                case ROLLING_APPROACH_PRESERVE_MOMENTUM -> new RollingSideEntryUpSpring(spawn, name);
            };
        };
    }

    private static final class RollingSideEntryUpSpring extends SpringObjectInstance {
        private boolean sideEntryActive;

        RollingSideEntryUpSpring(ObjectSpawn spawn, String name) {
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
        public RollingSideEntryUpSpring recreateForRewind(RewindRecreateContext context) {
            return new RollingSideEntryUpSpring(context.spawn(), getName());
        }
    }
}
