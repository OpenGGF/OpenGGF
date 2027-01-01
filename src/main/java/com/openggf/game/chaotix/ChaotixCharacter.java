package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

/** Character parameters, animation scripts and the collision dimensions of the selected pose. */
final class ChaotixCharacter {
    static final int KNUCKLES = 2;
    static final int MIGHTY = 0;
    static final int ROLL = 0x12;

    private final RomByteReader rom;
    private final RomByteReader physics;
    private final int scripts;
    private final int poses;
    final int sheet;

    ChaotixCharacter(RomByteReader rom, int slot) {
        this.rom = rom;
        this.sheet = slot;
        // off_88BE58 (main.asm:19623-19631) moves by $3A on the European cartridge.
        int table = rom.readU8(0x1F0) == 'A' ? 0xBE92 : 0xBE58;
        physics = rom.window(rom.readU32BE(table + 4 * slot) - 0x880000, 74);
        scripts = rom.readU32BE(0x228F56 + 4 * slot) - 0x700000;
        poses = rom.readU32BE(0x228F76 + 4 * slot) - 0x2700000;
    }

    int acceleration() { return physics.readU16BE(6); }
    int deceleration() { return physics.readU16BE(8); }
    int limit() { return physics.readU16BE(4) << 8; }
    int armPosition(int turn) { return physics.readU16BE(0x3A + turn); }
    int throwPower() { return physics.readU16BE(0x10); }
    int pickup() { return physics.readU16BE(0x12); }
    int glideSpeed() { return physics.readS16BE(0x2A) << 8; }
    int glideAccel() { return physics.readS16BE(0x2C) << 8; }
    int descent() { return physics.readS16BE(0x2E) << 8; }
    int gravity() { return physics.readU32BE(10); }
    int wallJump() { return physics.readU16BE(0x20); }
    int friction() { return physics.readU16BE(0x36); }
    int dashStart() { return physics.readU16BE(0x18); }
    int dashMaximum() { return physics.readU16BE(0x1A); }
    int dashTap() { return physics.readU16BE(0x1C); }
    int jump() { return physics.readU16BE(0x16); }
    int release() { return physics.readU16BE(0x14) << 8; }

    int sin(int angle) {
        return rom.readS16BE(0x7575C + 2 * (angle & 255));
    }

    int cos(int angle) {
        return rom.readS16BE(0x7575C + 2 * ((angle & 255) + 64));
    }

    // ObjPlayer_Animate (main.asm:122934-122974). Movement runs with the
    // previous pose's size, even on the first controllable frame after a spin.
    void animate(ChaotixPlayer p, int scale) {
        int script = scripts + rom.readS16BE(scripts + p.motion);
        p.frame = (p.frame + rom.readU8(script)) & 0xFFFF;
        if ((p.frame >>> 8) > rom.readU8(script + 1)) p.frame = rom.readU8(script + 2) << 8;
        int number = rom.readU8(script + 3 + (p.frame >>> 8));
        int mapping = poses + rom.readS16BE(poses + number * 2);
        p.width = (rom.readU8(mapping) << 8) / scale;
        p.height = (rom.readU8(mapping + 1) << 8) / scale;
        p.mapping = 0x2700000 + mapping + 2;
        // ObjPlayer_Animate and the arm run before UpdateStageObjects.
        // A spring may change motion and frame without replacing this pose.
        p.pose = p.motion;
        p.poseFrame = p.frame >>> 8;
        if (p.pose == 0x14 && (p.poseFrame & 8) != 0) p.idleArm = (p.idleArm + 1) % 12;
    }
}
