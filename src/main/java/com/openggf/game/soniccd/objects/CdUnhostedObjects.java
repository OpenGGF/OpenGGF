package com.openggf.game.soniccd.objects;

import com.openggf.game.soniccd.CdStagePayload;

/**
 * Names for the IDs a stage's ObjectIndex starts without a factory of their own here: parts and effects
 * that another object makes. The words are the disassembly's labels (e.g. BossBodyObject,
 * Palmtree Panic/Object Index (Act 3).asm:50; the r?/object_index_?.asm files of the other zones).
 */
final class CdUnhostedObjects {
    private CdUnhostedObjects() { }

    static String name(CdStagePayload payload, int objectId) {
        String name = switch (objectId) {
            case 0x01, 0x02 -> "Player";
            case 0x03 -> "Powerup";
            case 0x0B, 0x0C -> "H door splash";
            case 0x11 -> "Lost ring";
            default -> payload.stage().actNumber() == 3 ? bossPart(payload, objectId) : part(payload, objectId);
        };
        return name == null ? "Unused $%02X".formatted(objectId) : name;
    }

    private static String part(CdStagePayload payload, int objectId) {
        return switch (payload.stage().zone()) {
            case COLLISION_CHAOS -> objectId == 0x25 ? "Kama sickle"
                    : objectId == 0x34 && payload == CdStagePayload.R31A ? "Metal Sonic exhaust" : null;
            case TIDAL_TEMPEST -> objectId == 0x21 ? "Player bubbles" : prize(payload, objectId);
            default -> null;
        };
    }

    /** RingPrizeObject and PointsPrizeObject, in R41C and R41D (r4/object_index_1c_1d.asm); BreakBlockObject in R41A and most of act 2. */
    private static String prize(CdStagePayload payload, int objectId) {
        return switch (payload) {
            case R41C, R41D -> objectId == 0x40 ? "Ring prize" : objectId == 0x41 ? "Points prize" : null;
            case R41A, R42A, R42C, R42D -> objectId == 0x50 ? "Break block" : null;
            default -> null;
        };
    }

    private static String bossPart(CdStagePayload payload, int objectId) {
        return switch (payload.stage().zone()) {
            case PALMTREE_PANIC -> switch (objectId) {
                case 0x2B -> "Boss body";
                case 0x2C -> "Boss thigh";
                case 0x2D -> "Boss calf";
                case 0x2E -> "Boss foot";
                case 0x2F -> "Boss shoulder";
                case 0x30 -> "Boss arm";
                case 0x31 -> "Boss forearm";
                case 0x32 -> "Boss bumper";
                default -> null;
            };
            case COLLISION_CHAOS -> switch (objectId) {
                case 0x25 -> "Kama sickle";
                case 0x32 -> "Gear";
                case 0x33 -> "Eggman";
                case 0x3D -> "Bomb launcher";
                case 0x3E -> "Bomb";
                case 0x3F -> "Exit barrier";
                default -> null;
            };
            case TIDAL_TEMPEST -> switch (objectId) {
                case 0x21 -> "Player bubbles";
                case 0x4B -> "Eggman chase";
                case 0x4D -> "Egg Mobile";
                case 0x4E -> "Boss missile";
                case 0x4F -> "Boss bubble";
                default -> null;
            };
            case QUARTZ_QUADRANT -> switch (objectId) {
                case 0x20 -> "Boss sparks";
                case 0x22 -> "Boss belt";
                case 0x23 -> "Boss explosion";
                case 0x32 -> "Eggman";
                case 0x34 -> "Boss booth";
                case 0x35 -> "Boss booth back";
                case 0x36 -> "Boss pipes";
                case 0x37 -> "Bomb dropper";
                case 0x38 -> "Large bomb";
                case 0x39 -> "Small bomb";
                default -> null;
            };
            case WACKY_WORKBENCH -> switch (objectId) {
                case 0x35 -> "Boss machine";
                case 0x36 -> "Boss spikes";
                case 0x37 -> "Boss exhaust";
                case 0x38 -> "Fall spike";
                case 0x39 -> "Floor debris";
                case 0x3D -> "Floor piece";
                case 0x3F -> "Boss smoke";
                case 0x40 -> "Electricity";
                default -> null;
            };
            case STARDUST_SPEEDWAY -> switch (objectId) {
                case 0x2D -> "Boss exhaust";
                case 0x2E -> "Boss laser";
                case 0x2F -> "Metal Sonic";
                case 0x30 -> "Electric shield";
                case 0x31 -> "Metal Sonic debris";
                case 0x34 -> "Heart";
                case 0x37 -> "Debris";
                default -> null;
            };
            case METALLIC_MADNESS -> switch (objectId) {
                case 0x3F -> "Eggman";
                case 0x40 -> "Boss panel";
                case 0x41 -> "Egg Mobile";
                case 0x42 -> "Sparks";
                case 0x43 -> "Amy Rose";
                default -> null;
            };
        };
    }
}
