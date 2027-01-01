package com.openggf.game.chaotix;

import static com.openggf.game.chaotix.ChaotixPad.HOLD;
import static com.openggf.game.chaotix.ChaotixPlayer.*;

/** The partner actions that move both players in one update. */
final class ChaotixCarry {
    private final ChaotixPlayer first;
    private final ChaotixPlayer second;
    private int hand;
    private int recallX, recallY, recallPhase;

    ChaotixCarry(ChaotixPlayer first, ChaotixPlayer second) {
        this.first = first;
        this.second = second;
        first.layer = 52;
        second.layer = 68;
    }

    // sub_88B768 checks separation on each axis independently.
    boolean grab() {
        int distance = first.type.pickup();
        if ((first.pad.pressed & HOLD) == 0 || second.routine == RECALLING
                || Math.abs(first.cx() - second.cx()) >= distance
                || Math.abs(first.cy() - second.cy()) >= distance) return false;
        first.routine = CARRY;
        first.status &= ~16;
        return true;
    }

    // sub_88B7EE uses the carrier's angle before this step's movement.
    void attach() {
        int angle = first.left() ? first.angle + 80 : 16 - first.angle;
        hand = first.type.armPosition((angle & 0xE0) >>> 4);
        if (first.left()) hand = Short.toUnsignedInt(Short.reverseBytes((short) hand));
        second.routine = CARRIED;
        second.status |= 64;
        first.layer = 52;
        second.layer = 68;
    }

    // ObjPlayer_RoutineE. Preserve the independent fractions. Even a
    // character in the other player's hands can lift the pair with a tug.
    void follow() {
        second.status = (second.status & ~1) | 16;
        if (first.carrying()) {
            second.x = at(first.cx() + (byte) (hand >> 8), second.x);
            second.y = at(first.cy() + (byte) hand, second.y);
            second.status = (second.status & ~8) | (first.status & 8);
        } else {
            second.routine = FALLING;
        }
        second.motion = ChaotixCharacter.ROLL;
        if (second.vx != 0 && first.routine == CARRY) {
            first.vx += second.vx >> 1;
            first.vy += second.vy >> 1;
            first.routine = CARRY_AIR;
        }
        second.speed = second.vx = 0;
        second.vy = -1;
    }

    // sub_88BC98 (main.asm:19462-19551). A blocked throw follows the
    // tangent. The original reuses the low X byte for that tangent.
    void release(ChaotixSensors terrain) {
        if ((first.pad.current & HOLD) != 0) return;
        int direction = first.pad.direction();
        if ((first.pad.current & 15) == 0) {
            direction = first.angle - (first.left() ? 96 : 32);
        } else {
            int dx = first.type.cos(direction) >> 10, dy = first.type.sin(direction) >> 10;
            if (terrain.blocksThrow(first.cx() + dx, first.cy() + dy, first.alternate())
                    || terrain.blocksThrow(first.cx() + dx * 2, first.cy() + dy * 2, first.alternate())) {
                direction = first.travel();
            }
        }
        int power = first.type.throwPower();
        int vx = first.vx + first.type.cos(direction) * power;
        int vy = first.vy + first.type.sin(direction) * power;
        second.vx = ((vx & ~255) | first.travel()) + (first.type.cos(first.travel()) * first.speed >> 6);
        second.vy = vy + (first.type.sin(first.travel()) * first.speed >> 6);
        second.x = at(first.cx(), second.x);
        second.y = at(first.cy(), second.y);
        second.routine = FALLING;
        first.motion = 0x36;
        first.frame = 0x500;
    }

    // sub_88FF5A and ObjPlayer_Routine1A. Each offset keeps the integer
    // part in the velocity low word and the fraction in the position.
    void recall() {
        second.vx = (first.cx() - second.cx()) & 0xFFFF;
        second.vy = (first.cy() - second.cy()) & 0xFFFF;
        recallX = second.vx << 16 >> 7;
        recallY = second.vy << 16 >> 7;
        recallPhase = 0;
        second.routine = RECALLING;
        first.layer = 68;
        second.layer = 52;
    }

    void approach() {
        second.motion = ChaotixCharacter.ROLL;
        int x = at(second.vx, second.x) - recallX;
        int y = at(second.vy, second.y) - recallY;
        second.vx = x >>> 16;
        second.vy = y >>> 16;
        second.x = at(first.cx() - second.vx, x);
        second.y = at(first.cy() - second.vy, y);
        recallPhase += 4;
        if (recallPhase < 256) {
            second.scale = Math.max(28, second.scale - 4);
        } else if (second.scale < 256) {
            second.scale += 4;
        } else {
            second.x = at(first.cx(), second.x);
            second.y = at(first.cy(), second.y);
            second.routine = GROUND;
        }
    }

    private static int at(int whole, int original) {
        return (whole << 16) | (original & 0xFFFF);
    }
}
