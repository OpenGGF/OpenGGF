package com.openggf.game.chaotix;

import com.openggf.game.chaotix.ChaotixSensors.Side;
import com.openggf.game.chaotix.ChaotixTether.Point;

import static com.openggf.game.chaotix.ChaotixPad.*;

/** Island stage player. Positions and velocities use 16.16, ground speed and pull use 8.8. */
final class ChaotixPlayer {
    static final int GROUND = 2, JUMPING = 4, ROLLING = 6, FALLING = 8;
    static final int CARRY = 10, CARRY_AIR = 12, CARRIED = 14, RECALLING = 26;
    static final int SPINDASH = 0x10, RAIL = 0x18;
    static final int BRACING = 0x16, GLIDE = 0x24, CLIMB = 0x26;
    final ChaotixCharacter type;
    final ChaotixPad pad = new ChaotixPad();
    private final ChaotixSensors terrain;
    private int minX, maxX, minY;
    int x, y, vx, vy, speed, pull, angle, direction;
    int status, routine = FALLING, motion = ChaotixCharacter.ROLL, frame, width, height;
    int flips, mapping, charge, scale = 256;
    int pose, poseFrame, idleArm, shoes;
    int layer;

    boolean carrying() { return routine == CARRY || routine == CARRY_AIR; }

    ChaotixPlayer(ChaotixCharacter type, ChaotixSensors terrain, ChaotixMap.View view) {
        this.type = type;
        this.terrain = terrain;
        minX = view.left() + 16;
        maxX = view.right() + 304;
        minY = view.top() + 16;
    }

    void lockTo(int x, int y) {
        minX = x + 16;
        maxX = x + 304;
        minY = y + 16;
    }

    int cx() { return x >> 16; }
    int cy() { return y >> 16; }
    boolean grounded() { return (status & 1) != 0; }
    boolean alternate() { return (status & 2) != 0; }
    void path(boolean alternate) { status = (status & ~2) | (alternate ? 2 : 0); }
    boolean left() { return (status & 8) != 0; }
    int travel() { return left() ? angle ^ 128 : angle; }

    ChaotixPair.Body body() {
        return new ChaotixPair.Body(new Point(cx(), cy()), status, routine, angle,
                motion, pad.current, pad.held);
    }

    // loc_8913C4..loc_89155C. A blocked or resisted tug gets stored in
    // pull instead. The movement step below decides whether to include it.
    void tug(int force) {
        if (force == 0 || pull != 0) return;
        if (!grounded()) {
            vx += type.cos(direction) * force >> 6;
            vy += type.sin(direction) * force >> 6;
            return;
        }
        int relative = (direction - angle) & 255;
        if (relative >= 160 && relative <= 224) {
            routine = FALLING;
            vx = (type.cos(travel()) * speed + type.cos(direction) * force) >> 6;
            vy = (type.sin(travel()) * speed + type.sin(direction) * force) >> 6;
        } else {
            int change = type.cos(relative) * force >> 14;
            speed = (short) (speed + (left() ? -change : change));
        }
    }

    void step(ChaotixCarry pair, boolean bracing, int marker) {
        if (routine == GROUND || routine == BRACING) {
            boolean alreadyBracing = routine == BRACING;
            routine = GROUND;
            ground(pair, bracing, marker);
            // ObjPlayer_Routine16 repeats the ordinary ground calculation
            // and only poses a partner who is still holding on afterwards.
            if (alreadyBracing && routine == BRACING) {
                motion = 0x34;
                frame = (frame & 1023) | (marker == 0xFFFF ? 1024 : 0);
            }
        } else if (routine == CARRY) ground(pair, false, marker);
        else if (routine == CARRIED) pair.follow();
        else if (routine == RECALLING) pair.approach();
        else if (routine == GLIDE) glide();
        else if (routine == CLIMB) climb();
        else if (routine == ROLLING) roll(pair, bracing);
        else if (routine == SPINDASH) spindash();
        else if (routine == RAIL) {
            motion = 0x16;
            status &= ~0x4000;
            vx = vy = 0;
            if (!bracing && (pad.pressed & JUMP) != 0) jump();
            else groundMovement(false);
        }
        else if (routine == FALLING || routine == JUMPING || routine == CARRY_AIR) air(pair);
        else throw new IllegalStateException("Unsupported player routine " + routine);
        status &= ~0x400;
        flips = (flips & 3) | ((status >>> 5) & 4);
        bounds();
        type.animate(this, scale);
        // loc_88E9B6 runs on the body after the player, before stage pickups.
        if (shoes > 0) shoes--;
    }

    // Obj3_0050 (main.asm:76624-76659) merges the two players' icons.
    boolean showShoes() {
        return shoes >= 0xF0 || shoes > 0 && (shoes & 1) == 0;
    }

    // ObjPlayer_Ground (main.asm:16276-16578). Speed is relative to the facing.
    private void ground(ChaotixCarry pair, boolean bracing, int marker) {
        boolean carry = carrying();
        if (carry && motion == 0x36) {
            if ((frame >>> 8) == 4) routine = GROUND;
            groundMovement(true);
            return;
        }
        if (carry) pair.attach();
        status &= carry ? ~0x4010 : ~0x4050;
        vx = vy = 0;
        int horizontal = pad.horizontal();
        if (motion == 0x1A) {
            flips = left() ? 0 : 1;
            if (Math.abs(speed) < type.deceleration()) {
                speed = motion = frame = pad.held = 0;
                status ^= 8;
            } else {
                speed -= Integer.signum(speed) * type.deceleration();
            }
        } else if (bracing) {
            speed = 0;
            if (marker != 0) {
                routine = BRACING;
                status = (status & ~8) | ((byte) (direction - 64) < 0 ? 0 : 8);
            }
            idle();
        } else if (horizontal == 0 || !carry && motion == 0 && (frame >>> 9) == 1) {
            if (speed == 0 || Math.abs(speed) < type.acceleration()) {
                speed = 0;
                if (carry) {
                    flips = left() ? 1 : 0;
                    motion = 0x1C;
                    frame = (pad.current & UP) != 0 ? 0x400 : 0;
                } else idle();
            } else {
                speed -= Integer.signum(speed) * type.acceleration();
                running();
            }
        } else {
            if (carry && (pad.pressed & 12) != 0) frame = 0;
            accelerate(horizontal);
        }
        if (!carry && routine != BRACING && motion == 0 && (frame >>> 9) == 1) {
            if ((pad.pressed & JUMP) != 0) {
                routine = SPINDASH;
                charge = type.dashStart();
            } else groundMovement(false);
            return;
        }
        if (!carry && (pad.pressed & DOWN) != 0 && Math.abs(speed) > type.acceleration()) routine = ROLLING;
        if (carry) {
            if (motion >= 2 && motion <= 16) motion += 0x1C;
            pair.release(terrain);
        } else if (type.sheet == ChaotixCharacter.KNUCKLES && pair.grab()) {
            return;
        }
        if (!bracing && (pad.pressed & JUMP) != 0) {
            jump();
            if (carry && motion != 0x36) routine = CARRY_AIR;
            return;
        }
        groundMovement(carry);
    }

    private void groundMovement(boolean carry) {
        slope();
        move();
        touchGround(carry);
    }

    private void touchGround(boolean carry) {
        Side side = Side.forAngle(angle);
        wall(side);
        var hit = terrain.support(cx(), cy(), width, height, alternate(), side);
        if (hit.correction() == side.miss) {
            // loc_88EFF0 retains the ground routine for the first miss.
            boolean supported = grounded();
            status &= ~1;
            if (supported && routine == RAIL) routine = GROUND;
            if (!supported) {
                detach();
                if (carry) routine = CARRY_AIR;
            }
            return;
        }
        if (side.dy != 0) y -= hit.correction() << 16;
        else x -= hit.correction() << 16;
        status |= 1;
        angle = hit.angle();
        // ObjPlayer_GroundMovement and ObjPlayer_Balance
        // (main.asm:16639-16658, 17620-17662).
        if (hit.surface() == 5 && routine != RAIL) {
            routine = RAIL;
            speed = 0x800;
            status = (status & ~8) | ((angle & 128) >>> 4);
            flips = left() ? 0 : 1;
        } else if (hit.surface() != 5 && routine == RAIL) {
            routine = GROUND;
        }
    }

    private void accelerate(int horizontal) {
        boolean turn = left() != (horizontal < 0);
        // loc_88A006. Only forward ground acceleration gets doubled.
        int delta = type.acceleration() * (shoes > 0 ? 2 : 1);
        if (speed < 0 && ((angle + 16) & 255) > 32) {
            delta = horizontal;
        } else if (turn == (speed < 0)) {
            if (turn) status ^= 8;
            speed = Math.abs(speed);
        } else if (Math.abs(speed) < type.deceleration()) {
            if (turn) status ^= 8;
            delta = Math.abs(speed);
        } else {
            if (speed < 0) {
                speed = -speed;
                status ^= 8;
            }
            motion = 0x1A;
            frame = 0;
            return;
        }
        speed = (short) (speed + delta);
        running();
    }

    private void running() {
        int base = 10;
        if (Math.abs(speed) < 1024) {
            frame = (frame + Math.max(16, Math.abs(speed) >>> 4)) & 0xFFFF;
            base = 2;
        }
        int orientation = ((left() ? angle - 112 : 16 - angle) & 255) >>> 4;
        motion = base + (orientation & 6);
        flips = ((orientation & 8) == 0 ? 0 : 3) ^ (left() ? 2 : 0);
    }

    private void idle() {
        flips = left() ? 1 : 0;
        if ((status & 0x400) == 0 && ((angle + 16) & 255) < 32
                && terrain.sense(cx(), cy() + height, alternate(), Side.FLOOR, true).correction() == Side.FLOOR.miss) {
            // loc_889E86 checks the leading foot while the centre hangs over a ledge.
            flips ^= 1;
            int leading = cx() + (left() ? -width : width);
            motion = terrain.sense(leading, cy() + height, alternate(), Side.FLOOR, true).correction()
                    == Side.FLOOR.miss ? 0x18 : 0x16;
            return;
        }
        if ((pad.current & UP) != 0) {
            motion = 0;
            frame = 0x400;
        } else if ((pad.current & DOWN) != 0) {
            motion = 0;
            if ((pad.pressed & DOWN) != 0) frame = 0x200;
            frame = 0x200 | ((Math.min(frame, 0x300) + 32) & 0x1E0);
        } else {
            if ((pad.previous & 3) != 0) frame = 0;
            if (motion == 0x14) return;
            if (motion != 0) frame = 0;
            motion = 0;
            if ((frame & 128) != 0) {
                motion = 0x14;
                frame = 0;
            } else frame &= 0x1FF;
        }
    }

    // ObjPlayer_SlopeResist (main.asm:29447-29504).
    private void slope() {
        if ((status & 0x100) != 0) return;
        if (Math.abs(speed) < 8) {
            if (angle <= 32 || angle >= 224) return;
            if (angle > 64 && angle < 192) {
                detach();
                return;
            }
        }
        int change = type.sin(angle) >> 9;
        speed = (short) (speed + (left() ? -change : change));
    }

    private void detach() {
        status &= ~1;
        routine = FALLING;
        vx = type.cos(travel()) * speed >> 6;
        vy = type.sin(travel()) * speed >> 6;
    }

    // ObjPlayer_CheckJump keeps the original sine term when facing left.
    private void jump() {
        routine = JUMPING;
        frame = 0;
        status &= ~1;
        int cos = type.cos(angle), sin = type.sin(angle);
        vx = ((left() ? -cos : cos) * speed + type.jump() * sin) >> 6;
        vy = (sin * speed - type.jump() * cos) >> 6;
    }

    // ObjPlayer_Airborne and ObjPlayer_Jump.
    private void air(ChaotixCarry pair) {
        boolean carry = carrying();
        if (carry && motion == 0x36) {
            if ((frame >>> 8) == 4) routine = FALLING;
            move();
            airWall();
            land();
            if (routine == GROUND) routine = CARRY;
            return;
        }
        if (carry) pair.attach();
        boolean jumping = routine == JUMPING;
        if (jumping && vy >= 0) routine = FALLING;
        vy += type.gravity();
        if (!jumping && vy < 0 && type.sheet == ChaotixCharacter.KNUCKLES) status &= ~0x4000;
        status = (status & ~0x41) | 16;
        motion = carry ? 0x26 : ChaotixCharacter.ROLL;
        speed = angle = 0;
        flips &= 5;
        int horizontal = pad.horizontal();
        if (horizontal != 0) {
            status = (status & ~8) | (horizontal < 0 ? 8 : 0);
            vx += horizontal << 12;
        } else if (Math.abs(vx) < 2048) vx = 0;
        else vx -= Integer.signum(vx) << 12;
        if (jumping && (pad.current & JUMP) == 0) vy = Math.max(vy, -type.release());
        if (carry) {
            if (horizontal != 0 || vx != 0) flips = left() ? 1 : 0;
            pair.release(terrain);
            move();
            airWall();
            land();
            if (routine == GROUND) routine = CARRY;
            return;
        }
        move();
        if (type.sheet == ChaotixCharacter.KNUCKLES && pair.grab()) {
            routine = CARRY_AIR;
            return;
        }
        if ((pad.pressed & JUMP) != 0 && type.sheet == ChaotixCharacter.KNUCKLES && (status & 0x4000) == 0) {
            routine = GLIDE;
            status |= 0x4000;
            motion = 0x40;
            frame = 0x200;
            vy = 0;
            return;
        }
        airWall();
        land();
    }

    // ObjPlayer_Spindash. The second tap adds the charge increment to
    // SFX_SPINDASH, which replaced the old value before PlaySound
    // (main.asm:17429-17447). The next step enforces the minimum again.
    private void spindash() {
        motion = 0x2E;
        status &= ~16;
        frame = (frame & 0xFF) | ((frame + 0x100) & 0xFF00);
        flips = left() ? 1 : 0;
        charge = Math.max(charge - (charge >>> 7), type.dashStart());
        if ((pad.pressed & JUMP) != 0) charge = Math.min(type.dashMaximum(), 0x6C + type.dashTap());
        if ((speed | pull) != 0 || (pad.current & DOWN) == 0) {
            speed = charge;
            routine = ROLLING;
            return;
        }
        vy += type.gravity();
        move();
        touchGround(false);
        if (grounded()) vy = 0;
    }

    // ObjPlayer_Roll (main.asm:16688-16834). Rolling along the input
    // direction keeps speed. Pressing against it triples the braking step.
    private void roll(ChaotixCarry pair, boolean bracing) {
        motion = ChaotixCharacter.ROLL;
        status = (status & ~0x4040) | 16;
        vx = vy = 0;
        if (bracing) speed = 0;
        int direction = pad.horizontal();
        int brake = direction == 0 ? type.friction() : type.acceleration() * 3;
        if (Math.abs(speed) < brake) {
            if ((status & 256) != 0) speed = 256;
            else {
                speed = 0;
                routine = GROUND;
                flips = left() ? 1 : 0;
            }
        } else if (direction == 0 || left() != (direction < 0) != (speed < 0)) {
            speed -= Integer.signum(speed) * brake;
            flips &= 4;
        }
        if (type.sheet == ChaotixCharacter.KNUCKLES && pair.grab()) return;
        if (!bracing && (pad.pressed & JUMP) != 0) jump();
        else groundMovement(false);
    }

    // ObjPlayer_Routine22 (main.asm:17818-17902) also handles Knuckles'
    // second jump. The wind-up runs before steering and button release.
    private void glide() {
        speed = 0;
        if (motion != 0x40 || frame >= 0x300) {
            motion = 0x42;
            if (frame >= 0x300 && pad.horizontal() != 0 && left() != (pad.horizontal() < 0)) {
                status ^= 8;
                frame = 0;
            }
            vx = left() ? Math.max(vx - type.glideAccel(), -type.glideSpeed())
                    : Math.min(vx + type.glideAccel(), type.glideSpeed());
            flips &= 5;
            if (frame >= 0x300) flips = (flips & ~1) | (left() ? 1 : 0);
            if ((pad.current & JUMP) == 0) {
                routine = FALLING;
                return;
            }
        }
        vy = type.descent();
        x += vx;
        y += vy;
        if ((pad.current & JUMP) != 0 && vx != 0) {
            Side side = (pad.current & RIGHT) != 0 ? Side.RIGHT
                    : (pad.current & LEFT) != 0 || vx < 0 ? Side.LEFT : Side.RIGHT;
            var hit = terrain.sense(cx() + side.dx * (width + 1), cy(), alternate(), side, false);
            if (hit.correction() * side.dx > 0) {
                x -= hit.correction() << 16;
                vx = 0;
                routine = CLIMB;
            } else if (hit.correction() != side.miss) {
                flips = side == Side.LEFT ? 1 : 0;
                status = (status & ~8) | (flips << 3);
                motion = 0x44;
                frame = 0;
            }
        }
        land();
        speed = 0;
    }

    // ObjPlayer_Routine26 (main.asm:17907-18069). Only a vertical
    // face can support a climbing player. Two probes find the lip.
    private void climb() {
        status &= ~16;
        vx = vy = speed = 0;
        flips = left() ? 1 : 0;
        if (motion != 0x48) {
            if ((pad.current & 3) == 0) {
                motion = 0x44;
                frame = 0x1C0;
            } else {
                boolean up = (pad.current & UP) != 0;
                motion = up ? 0x44 : 0x46;
                vy = up ? -65536 : 131072;
            }
            Side side = left() ? Side.LEFT : Side.RIGHT;
            int sx = cx() + side.dx * width;
            var hit = terrain.sense(sx, cy(), alternate(), side, false);
            if (hit.correction() != side.miss) {
                if (((hit.angle() + 8) & 48) != 0) {
                    routine = FALLING;
                    return;
                }
                x -= hit.correction() << 16;
                if ((pad.pressed & JUMP) != 0) {
                    status ^= 8;
                    flips ^= 1;
                    int turn = left() ? -96 : -32;
                    vx = type.cos(turn) * type.wallJump();
                    vy = type.sin(turn) * type.wallJump();
                    routine = FALLING;
                } else {
                    move();
                    land();
                }
                return;
            }
            if (vy >= 0 || terrain.sense(sx, cy() - 16, alternate(), side, false).correction() != side.miss
                    || terrain.sense(sx, cy() + 16, alternate(), side, false).correction() == side.miss) {
                routine = FALLING;
                return;
            }
            vy = 0;
            y = (y & 0xFFF0FFFF) + (32 << 16);
            motion = 0x48;
            frame = 0;
        }
        if (frame >= 0x500) routine = GROUND;
        else if ((frame & 255) == 0) {
            // dword_88AF3E
            int dy = switch (frame >>> 8) {
                case 0 -> -6;
                case 1 -> -24;
                case 2 -> -12;
                case 4 -> 4;
                default -> 0;
            };
            if (frame == 0x200 || frame == 0x300) x += (left() ? -16 : 16) << 16;
            y += dy << 16;
        }
    }

    // ObjPlayer_UpdateGroundPos (main.asm:18847-18921).
    private void move() {
        if ((status & 0x200) != 0 && (speed & 0xFFFF) < 0x500) speed = 0x500;
        int dx = vx, dy = vy;
        if (speed != 0) {
            dx += type.cos(travel()) * speed >> 6;
            dy += type.sin(travel()) * speed >> 6;
            if ((dx | dy) != 0) {
                dx += type.cos(direction) * pull >> 6;
                dy += type.sin(direction) * pull >> 6;
            }
        }
        int limit = type.limit();
        x += Math.clamp(dx, -limit, limit);
        y += Math.clamp(dy, -limit, limit);
    }

    // ObjPlayer_CheckWall checks the two sensors across the travelling axis.
    private void wall(Side side) {
        if (side.dy != 0) {
            int delta = terrain.sense(cx() - width - 1, cy(), alternate(), Side.LEFT, false).correction();
            if (delta >= 0) {
                delta = terrain.sense(cx() + width + 1, cy(), alternate(), Side.RIGHT, false).correction();
                if (delta <= 0) return;
            }
            x -= delta << 16;
            vx = speed = 0;
        } else {
            int delta = terrain.sense(cx(), cy() - height - 1, alternate(), Side.CEILING, false).correction();
            if (delta >= 0) {
                delta = terrain.sense(cx(), cy() + height + 1, alternate(), Side.FLOOR, false).correction();
                if (delta <= 0) return;
            }
            y -= delta << 16;
            vy = speed = 0;
        }
    }

    private void airWall() {
        int l = terrain.sense(cx() - width - 1, cy(), alternate(), Side.LEFT, false).correction();
        int r = terrain.sense(cx() + width + 1, cy(), alternate(), Side.RIGHT, false).correction();
        if ((l < 0) == (r > 0)) return;
        x -= (l < 0 ? l : r) << 16;
        speed = vx = 0;
    }

    // sub_88F334. Falling tests the right foot first and only tries
    // the left if the first probe missed. Landing keeps both fractions.
    private void land() {
        if (vy < 0) {
            int delta = terrain.sense(cx() - width, cy() - height, alternate(), Side.CEILING, false).correction();
            if (delta >= 0) {
                delta = terrain.sense(cx() + width, cy() - height, alternate(), Side.CEILING, false).correction();
            }
            if (delta < 0) {
                y -= delta << 16;
                vy = 0;
                return;
            }
            if (vy < -65536) return;
        }
        var hit = terrain.sense(cx() + width, cy() + height, alternate(), Side.FLOOR, true);
        if (hit.correction() < 0) hit = terrain.sense(cx() - width, cy() + height, alternate(), Side.FLOOR, true);
        if (hit.correction() < 0) return;
        y -= hit.correction() << 16;
        landOn(hit.angle());
    }

    void landOn(int slope) {
        angle = slope;
        speed = (short) (((type.cos(angle) * (vx >> 16)) >> 6) + ((type.sin(angle) * (vy >> 16)) >> 6));
        if (left()) speed = -speed;
        routine = (status & 0x100) == 0 ? GROUND : ROLLING;
        motion = frame = 0;
    }

    // ObjPlayer_LevelBounds and ObjPlayer_SpeedCaps.
    private void bounds() {
        if (cx() < minX || cx() > maxX) {
            x = (Math.clamp(cx(), minX, maxX) << 16) | (x & 0xFFFF);
            speed = vx = 0;
        }
        if (cy() < minY) {
            y = (minY << 16) | (y & 0xFFFF);
            speed = vy = 0;
        }
        vx = Math.clamp(vx, -0x100000, 0x100000);
        if (vy < -0x100000) {
            vy = -0x100000;
            return;
        }
        vy = Math.min(0x100000, vy);
        speed = Math.clamp(speed, -0x1000, 0x1000);
    }
}
