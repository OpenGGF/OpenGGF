package com.openggf;

import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SecondaryAbility;

import static com.openggf.sprites.playable.AbstractPlayableSprite.*;

/**
 * Buttons for the escape from the laser room to the outside of the ship.
 * Derived from TestFbzAct2TraversalPreboss.PlaneApproachInputs at d982d0fba7.
 * The moving background can crush a runner who simply holds right.
 */
final class FlyingBatteryApproach {
    private enum Stage { EXIT, BRAKE, CHARGE, LOOP, BUMPER, SPRING, LEDGE, DECK }

    private Stage stage = Stage.EXIT;
    private int previous;
    private int hop;
    private boolean launched;
    private boolean glide;

    int next(AbstractPlayableSprite player) {
        previous = buttons(player, player.getCentreX(), player.getCentreY(), !player.getAir());
        return previous;
    }

    private int buttons(AbstractPlayableSprite p, int x, int y, boolean grounded) {
        boolean released = (previous & INPUT_JUMP) == 0;
        return switch (stage) {
            case EXIT -> {
                if (x >= 0x2E80) {
                    stage = Stage.BRAKE;
                    yield 0;
                }
                if (hop == 0 && grounded && (x >= 0x2BF0 && x < 0x2C40 && Math.abs(p.getGSpeed()) < 0x80
                        || x >= 0x2E30)) hop = 21;
                if (hop == 0) yield INPUT_RIGHT;
                hop--;
                yield INPUT_RIGHT | INPUT_JUMP;
            }
            case BRAKE -> {
                int speed = p.getXSpeed();
                int stopX = x + speed * Math.abs(speed) / (2 * Math.max(1, p.getRunDecel()) * 0x100);
                int mask = x < 0x31D0 ? INPUT_RIGHT : steer(stopX, 0x321B);
                if (x < 0x3000 && y > 0x570 && (grounded ? released : p.getYSpeed() < 0)) mask |= INPUT_JUMP;
                if (grounded && Math.abs(x - 0x321B) <= 4 && Math.abs(p.getGSpeed()) < 0x30) stage = Stage.CHARGE;
                yield mask;
            }
            case CHARGE -> {
                if (p.getDirection() != Direction.RIGHT) yield INPUT_RIGHT;
                if (!p.getCrouching() && !p.getSpindash()) yield INPUT_DOWN;
                if (p.getSpindash() && p.getSpindashCounter() >= 0x200) {
                    stage = Stage.LOOP;
                    yield 0;
                }
                yield INPUT_DOWN | (released ? INPUT_JUMP : 0);
            }
            case LOOP -> {
                if (grounded && y <= 0x470) stage = Stage.BUMPER;
                yield !grounded && y < 0x4B0 ? INPUT_RIGHT : 0;
            }
            case BUMPER -> {
                if (p.getXSpeed() < -0x800) stage = Stage.SPRING;
                yield INPUT_RIGHT;
            }
            case SPRING -> {
                if (y < 0x400) stage = Stage.LEDGE;
                yield 0;
            }
            case LEDGE -> {
                launched |= x >= 0x3058 && x <= 0x3088 && p.getSpringing() && p.getYSpeed() < 0;
                if (!launched && x <= 0x3090) {
                    if (grounded) yield INPUT_RIGHT | (released ? INPUT_JUMP : 0);
                    yield steer(x + (p.getXSpeed() >> 5), 0x3070) | (p.getYSpeed() < 0 ? INPUT_JUMP : 0);
                }
                if (grounded && x >= 0x3300 && y <= 0x2F0) stage = Stage.DECK;
                int mask = x < 0x32F0 ? INPUT_RIGHT : walk(p, 0x3330);
                if (x < 0x3300 && y > 0x2F0 && (grounded ? released : p.getYSpeed() < 0 && !released)) mask |= INPUT_JUMP;
                if (p.getSecondaryAbility() == SecondaryAbility.GLIDE && !grounded
                        && x >= 0x3180 && x < 0x31F0 && y <= 0x300) {
                    if (p.getDoubleJumpFlag() >= 3) yield INPUT_UP;
                    if (p.getDoubleJumpFlag() == 1 || glide) yield INPUT_RIGHT | INPUT_JUMP;
                    if (y <= 0x2E0 && p.getYSpeed() >= -0x180) {
                        glide = true;
                        yield INPUT_RIGHT;
                    }
                }
                yield mask;
            }
            case DECK -> {
                int target = y < 0x280 ? 0x33E0 : 0x3330;
                yield grounded ? walk(p, target) : steer(x, target);
            }
        };
    }

    private static int walk(AbstractPlayableSprite p, int target) {
        int mask = steer(p.getCentreX(), target);
        if (mask != 0) return Math.abs(p.getGSpeed()) < 0x180 ? mask : 0;
        if (Math.abs(p.getGSpeed()) <= 0x80) return 0;
        return p.getGSpeed() > 0 ? INPUT_LEFT : INPUT_RIGHT;
    }

    private static int steer(int x, int target) {
        if (x < target - 3) return INPUT_RIGHT;
        if (x > target + 3) return INPUT_LEFT;
        return 0;
    }
}
