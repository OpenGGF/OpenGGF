package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.game.crackers.CrackersTerrain.Side;

import static com.openggf.game.crackers.CrackersPad.*;

/**
 * One member of the April prototype pair. Keep 16.16 position and free motion
 * separate from signed 8.8 speed along the surface. Points are sprite centres.
 */
final class CrackersPlayer {
    enum State {
        WALK(2), JUMP(4), RELEASE(6), FALL(8), CARRY(10), HELD(12), CHARGE(14), HURT(16), STUNNED(18);
        final int id;

        State(int id) {
            this.id = id;
        }
    }

    static final int HALF_WIDTH = 12;
    private static final int GRAVITY = 0x3800;
    private static final int BRAKE = 0x1A;
    private final CrackersMotion motion;
    private final CrackersTerrain terrain;
    private final RomByteReader rom;
    private final int animations;
    final boolean second;
    final int radiusY;

    int x, y, vx, vy;
    int angle, speed, linkAngle, pull;
    boolean left, grounded, secondBank, highPriority;
    boolean consumedAction;
    private int health = 16, recovery;
    State state = State.WALK;
    int animation, phase, frame, flips, tailPhase;
    private boolean outsideView;
    boolean armVisible = true, bodyVisible = true;

    // The arm is updated just before its owner, after the current tug.
    record Arm(int x, int y, int animation, int index, int flips, int pull, int angle) {}
    Arm arm;
    record TailOrigin(int x, int y, int vx, int vy) {}
    TailOrigin tail;

    CrackersPlayer(boolean second, int startX, int startY, CrackersMotion motion, CrackersTerrain terrain,
                   RomByteReader rom) {
        this.second = second;
        this.motion = motion;
        this.terrain = terrain;
        this.rom = rom;
        // loc_A26A / loc_AB30 and off_C84A.
        radiusY = second ? 13 : 16;
        animations = rom.readU32BE(0xC84A + (second ? 4 : 0));
        x = startX << 16;
        y = startY << 16;
        arm = armPose();
        if (second) tail = new TailOrigin(startX, startY, 0, 0);
    }

    CrackersPlayer(CrackersPlayer source) {
        this(source.second, 0, 0, source.motion, source.terrain, source.rom);
        x = source.x;
        y = source.y;
        vx = source.vx;
        vy = source.vy;
        angle = source.angle;
        speed = source.speed;
        linkAngle = source.linkAngle;
        pull = source.pull;
        left = source.left;
        grounded = source.grounded;
        secondBank = source.secondBank;
        highPriority = source.highPriority;
        consumedAction = source.consumedAction;
        health = source.health;
        recovery = source.recovery;
        state = source.state;
        animation = source.animation;
        phase = source.phase;
        frame = source.frame;
        flips = source.flips;
        tailPhase = source.tailPhase;
        outsideView = source.outsideView;
        armVisible = source.armVisible;
        bodyVisible = source.bodyVisible;
        arm = source.arm;
        tail = source.tail;
    }

    int centreX() { return x >> 16; }
    int centreY() { return y >> 16; }
    int travelAngle() { return left ? angle ^ 0x80 : angle; }

    private Arm armPose() {
        return new Arm(x, y, animation, phase >>> 8, flips, pull, linkAngle);
    }

    void update(CrackersPad pad, CrackersPlayer partner, int distance) {
        // loc_B422 / loc_B81A read the previous body flag before
        // loc_C746 replaces it. loc_BC30 sees the new flag for the tail.
        armVisible = bodyVisible;
        bodyVisible = !outsideView;
        arm = armPose();
        consumedAction = false;
        switch (state) {
            case WALK -> walk(pad, distance);
            case JUMP, FALL -> air(pad, distance);
            case CARRY -> carry(pad, partner);
            case HELD -> {
                if (second) {
                    if (partner.state != State.CARRY) state = State.FALL;
                    else {
                        grounded = false;
                        animation = 0x12;
                        speed = vx = 0;
                        vy = -1;
                    }
                }
            }
            case CHARGE -> {
                // loc_A9B2 / loc_B292 launch on release of Down or an impulse.
                animation = 0x2E;
                phase = (phase + 0x100) & 0xFFFF;
                if (speed != 0 || pull != 0 || (pad.held() & DOWN) == 0) {
                    speed = 0x800;
                    state = State.RELEASE;
                } else {
                    move();
                }
            }
            case RELEASE -> state = State.WALK;
            case HURT -> recoil();
            case STUNNED -> {
                flips &= 8;
                speed = vx = vy = 0;
                animation = 0x32;
                if (recovery == 0) {
                    health = 16;
                    state = State.WALK;
                }
            }
        }
        if (recovery > 0) recovery--;
        flips = (flips & 0x7F) | (highPriority ? 0x80 : 0);
        // loc_C746 separates coincident centres between the two updates.
        if (!second && state != State.CARRY && distance < 16) {
            int separation = centreX() < partner.centreX() ? -0x10000 : 0x10000;
            x += separation;
            partner.x -= separation;
        }
        vx = Math.clamp(vx, -0x100000, 0x100000);
        // sub_C6D4 returns early only on upward overflow. Leaving a
        // vertical wall can preserve the last increment of ground speed.
        if (vy < -0x100000) {
            vy = -0x100000;
        } else {
            vy = Math.min(vy, 0x100000);
            speed = Math.clamp(speed, -0x1000, 0x1000);
        }
        advanceFrame();
        if (second) {
            // loc_BC30 runs after the body but before sub_D20A can push
            // it out of a spring and replace its velocity in the same step.
            tail = new TailOrigin(centreX(), centreY(), vx, vy);
            if (bodyVisible && (animation == 0 || animation >= 0x14 && animation <= 0x18 || animation == 0x1C)) {
                tailPhase = (tailPhase + 1) % 40;
            }
        }
    }

    // sub_19DA sets the margin flag which loc_C746 tests on the next update.
    // loc_BC30 skips the tail animation if the body was outside that margin.
    void markVisibleArea(int cameraX, int cameraY) {
        int dx = centreX() - cameraX, dy = centreY() - cameraY;
        outsideView = dx < -64 || dx >= 384 || dy < -64 || dy >= 288;
    }

    private void walk(CrackersPad pad, int distance) {
        grounded = true;
        vx = vy = 0;
        accelerate(pad, false);
        // loc_A506 / loc_ADB8. Down at rest selects the charge first.
        if (animation == 0 && phase == 0x200 && pad.actionPressed()) {
            state = State.CHARGE;
            return;
        }
        if (!pad.following() && pad.actionPressed()) {
            if (distance < 24) pickUp();
            else jump();
        }
        move();
        obstruct();
        followSurface(false);
    }

    // loc_A2CC / loc_AB92. Braking is a state, so letting go during a
    // skid still finishes the turn. There is no slope acceleration here
    // (the shipped nullsub_2 and nullsub_3 return immediately).
    private void accelerate(CrackersPad pad, boolean carrying) {
        if (animation == BRAKE) {
            flips = left ? 0 : 8;
            if (Math.abs(speed) < 0x80) {
                speed = phase = 0;
                animation = carrying ? 0x1C : 0;
                left = !left;
            } else {
                speed -= Integer.signum(speed) * 0x80;
                phase &= 0x3FF;
            }
            return;
        }
        int direction = pad.horizontal();
        if (pad.following() && pad.leaderAction() && !carrying) {
            direction = speed = 0;
        }
        int step = second ? 16 : 12;
        if (direction == 0) {
            if (Math.abs(speed) < step) {
                speed = 0;
                idle(pad, carrying);
                return;
            }
            speed -= Integer.signum(speed) * step;
        } else {
            if (!carrying && (pad.pressed() & (LEFT | RIGHT)) != 0) phase = 0;
            boolean reverse = (direction < 0) != left;
            if (carrying ? (reverse || speed < 0) : (reverse != (speed < 0))) {
                if (Math.abs(speed) >= 0x80) {
                    animation = BRAKE;
                    phase = 0;
                    return;
                }
                if (second && !carrying) {
                    left = !left;
                } else {
                    left = direction < 0;
                    if (!carrying) {
                        // loc_A412 applies the full direction word (-1 or 1).
                        // Unlike loc_ACC4, this also selects path and priority.
                        highPriority = secondBank = left;
                    }
                }
                speed = 0;
            } else {
                if (!second && !carrying) {
                    left = direction < 0;
                    speed = Math.abs(speed);
                }
                speed += step;
            }
        }
        // loc_A432 / loc_ACE4 choose a running pose and orient it by octant.
        int magnitude = Math.abs(speed);
        boolean running = magnitude >= 0x400;
        if (running) phase &= second ? 0x1FF : 0x3FF;
        else phase = (phase + Math.max(16, magnitude >> 4)) & 0xFFFF;
        int pose = ((left ? angle - 0x70 : 0x10 - angle) & 0xFF) >> 4;
        animation = (carrying ? 0x1C : 0) + (running ? 10 : 2) + (pose & 6);
        flips = ((pose & 8) != 0 ? 0x18 : 0) ^ (left ? 0x10 : 0);
    }

    private void idle(CrackersPad pad, boolean carrying) {
        flips = left ? 8 : 0;
        if (carrying) {
            animation = 0x1C;
            phase = (pad.held() & UP) != 0 ? 0x100 : 0;
        } else if (((angle + 0x10) & 255) < 0x20 && !floorAt(centreX())) {
            flips ^= 8;
            animation = floorAt(centreX() + (left ? -HALF_WIDTH : HALF_WIDTH)) ? 0x16 : 0x18;
            phase &= 0x3FF;
        } else if ((pad.held() & (UP | DOWN)) != 0) {
            animation = 0;
            phase = (pad.held() & UP) != 0 ? 0x100 : 0x200;
        } else if (animation != 0x14) {
            if (animation != 0) phase = 0;
            phase &= 255;
            animation = phase >= 0x80 ? 0x14 : 0;
        }
    }

    private boolean floorAt(int sensorX) {
        return terrain.sense(sensorX, centreY() + radiusY, secondBank, Side.FLOOR, true).correction()
                != Side.FLOOR.miss;
    }

    // sub_AAA4 / sub_B388 rotate the launch impulse with the floor.
    private void jump() {
        state = State.JUMP;
        phase = 0;
        grounded = false;
        int lift = second ? 0x700 : 0x680;
        int cos = motion.cos(angle), sin = motion.sin(angle);
        vx = ((left ? -cos : cos) * speed + sin * lift) >> 6;
        vy = (sin * speed - cos * lift) >> 6;
    }

    private void air(CrackersPad pad, int distance) {
        boolean jumping = state == State.JUMP;
        if (jumping && grounded) {
            land();
            return;
        }
        vy += GRAVITY;
        grounded = false;
        animation = 0x12;
        speed = angle = 0;
        int direction = pad.horizontal();
        if (direction != 0) {
            left = direction < 0;
            vx += direction << 12;
        } else if (Math.abs(vx) < 0x800) {
            vx = 0;
        } else {
            vx -= Integer.signum(vx) << 12;
        }
        if (jumping && !pad.action()) vy = Math.max(vy, second ? -0x40000 : -0x38000);
        move();
        if (pad.actionPressed() && distance < 24) pickUp();
        obstruct();
        if (verticalContact(jumping)) land();
    }

    private boolean verticalContact(boolean jumping) {
        // sub_C636 tests the leading corner first, then the other corner.
        boolean up = vy < 0;
        Side side = up ? Side.CEILING : Side.FLOOR;
        int offset = up ? -HALF_WIDTH : HALF_WIDTH;
        int sensorY = centreY() + side.dy * radiusY;
        var hit = terrain.sense(centreX() + offset, sensorY, secondBank, side, !up);
        if (!hit.touching(side)) hit = terrain.sense(centreX() - offset, sensorY, secondBank, side, !up);
        if (hit.touching(side)) {
            y -= hit.correction() << 16;
            if (up && jumping) vy = 0;
            else return true;
        }
        return false;
    }

    // loc_CB90 applies the same fixed recoil to either player.
    void hurt() {
        health--;
        state = State.HURT;
        grounded = false;
        vx = 0x10000;
        vy = -0x50000;
    }

    // loc_AA08 / loc_B2EC only stun on a negative health word.
    private void recoil() {
        recovery = 0x100;
        if (!grounded) {
            vy += GRAVITY;
            animation = 0x30;
            angle = speed = 0;
            move();
            obstruct();
            if (!verticalContact(false)) return;
        }
        if (health < 0) state = State.STUNNED;
        else land();
    }

    private void land() {
        speed = (left ? -vx : vx) >> 8;
        state = State.WALK;
        phase = animation = 0;
    }

    // sub_AA76 / sub_B35A clear both the held and newly pressed
    // action bits after a pickup, before the jump routine sees them.
    private void pickUp() {
        state = State.CARRY;
        consumedAction = true;
    }

    // loc_A738 / loc_AFEA tether the held centre to the carrier. The two
    // animations have distinct attachment points. Release uses byte_8B0C.
    private void carry(CrackersPad pad, CrackersPlayer partner) {
        int offset = second ? 0 : (flips & 8) == 0 ? 10 : -10;
        partner.x = ((centreX() + offset) << 16) | (partner.x & 0xFFFF);
        partner.y = ((centreY() - (second ? 32 : 10)) << 16) | (partner.y & 0xFFFF);
        partner.state = State.HELD;
        if (second) {
            partner.vy = 0;
            partner.animation = 0x12;
        }
        if (grounded) vx = vy = 0;
        accelerate(pad, true);
        if (!pad.action()) {
            int direction = pad.held() & 15;
            int aim = direction == 0 ? (left ? 0xA0 : 0xE0) : rom.readU8(0x8B0C + direction);
            int dx = motion.cos(aim) << 5, dy = motion.sin(aim) << 5;
            partner.x += dx;
            partner.y += dy;
            partner.vx = vx + dx;
            partner.vy = vy + dy;
            partner.state = State.FALL;
            state = State.WALK;
        }
        move();
        obstruct();
        followSurface(true);
    }

    private void move() {
        var displacement = motion.displacement(vx, vy, speed, angle, left ? 8 : 0, linkAngle, pull);
        x += displacement.x();
        y += displacement.y();
    }

    // sub_C49A uses bit 6 of the rounded angle, even on the ceiling.
    private void obstruct() {
        boolean horizontal = ((angle + 32) & 64) == 0;
        int sensorX = centreX() + (horizontal ? 0 : 8 - HALF_WIDTH);
        int sensorY = centreY() + (horizontal ? radiusY - 8 : 0);
        Side first = horizontal ? Side.LEFT : Side.CEILING;
        Side next = horizontal ? Side.RIGHT : Side.FLOOR;
        int radius = (horizontal ? HALF_WIDTH : radiusY) + 1;
        var hit = terrain.sense(sensorX + first.dx * radius, sensorY + first.dy * radius, secondBank, first, false);
        if (!hit.touching(first)) {
            hit = terrain.sense(sensorX + next.dx * radius, sensorY + next.dy * radius, secondBank, next, false);
            if (!hit.touching(next)) return;
        }
        if (horizontal) {
            x -= hit.correction() << 16;
            vx = 0;
        } else {
            y -= hit.correction() << 16;
            vy = 0;
        }
        speed = 0;
    }

    private void followSurface(boolean carrying) {
        Side side = Side.forAngle(angle);
        var support = terrain.support(centreX(), centreY(), HALF_WIDTH, radiusY, secondBank, side);
        if (support.correction() != side.miss) {
            if (side.dx == 0) y -= support.correction() << 16;
            else x -= support.correction() << 16;
            angle = support.angle();
            if (carrying) grounded = true;
        } else if (carrying && !grounded) {
            vy += GRAVITY;
        } else {
            grounded = false;
            state = State.FALL;
            vx = CrackersMotion.component(speed, motion.cos(travelAngle()));
            vy = CrackersMotion.component(speed, motion.sin(travelAngle()));
        }
    }

    // loc_C7E0: each animation has an 8.8 increment, last index, loop
    // index and a byte stream of frames. Running also advances in accelerate.
    private void advanceFrame() {
        int script = animations + rom.readU16BE(animations + animation);
        int last = rom.readU8(script + 1), loop = rom.readU8(script + 2);
        if ((phase >>> 8) > last) {
            phase = loop << 8;
            frame = rom.readU8(script + 3 + loop);
        } else {
            frame = rom.readU8(script + 3 + (phase >>> 8));
            phase += rom.readU8(script);
            if ((phase >>> 8) > last) phase = loop << 8;
        }
    }
}
