package mansion;

import static mansion.Tug.Phase.*;

/** Air first gathers around the guest, then pours into the bell of the horn.
 * A shock travels the other way each time the line snaps tight. */
final class Draught {
    int strength, eye, blast, beat, breath;
    private int speed, previousX;

    void clear() {
        strength = blast = beat = speed = breath = 0;
        eye = previousX = 240;
    }

    void step(Tug t, int clock, boolean haunted) {
        // One faint draught every few seconds betrays an occupied room.
        // It moves a tassel and raises a couple of objects by at most 3 px.
        breath = haunted && t.phase == HIDDEN
                ? Math.max(0, 36 - Math.abs((clock + 37) % 212 - 105)) : 0;
        int target = switch (t.phase) {
            case PEEK -> Math.min(24, t.age / 2);
            case FLASH -> 24;
            case PULL -> t.tow.aboutToKick() ? 12 : t.braced() ? 41 : 30;
            case SHUSH -> 8;
            case STEAM -> 35;
            case CHORUS -> 44;
            case DODGE -> t.volley.launch ? 46 : t.volley.hurt > 0 ? 9 : 17;
            case SNAG -> t.canHeave() ? 28 : 44;
            case CROSS, SLIP -> 38;
            case HEAVE, SIP -> 48;
            default -> 0;
        };
        strength += Math.clamp(target - strength, -2, 3);
        if (strength == 0) {
            blast = 0;
            eye = previousX = t.home;
            return;
        }
        beat++;
        if (t.phase == PEEK || t.phase == DODGE && t.lesson) eye = t.x;
        else if (t.phase != POP) eye = t.nozzle();
        if (t.phase == FLASH && t.age == 1 || t.phase == HEAVE && t.age == 5 || t.phase == POP && t.age == 1)
            blast = 20;
        else if (t.phase == PULL && t.tow.kickStarted() || t.phase == DODGE && t.volley.launch) blast = 14;
        else blast = Math.max(0, blast - 1);
        speed = Math.clamp(eye - previousX, -5, 5);
        previousX = eye;
    }

    int windAt(int x) {
        int d = Math.clamp(eye - x, -80, 80);
        int flutter = RoomView.wave(beat + x / 4, 42, strength / 4);
        return Math.clamp((strength - 5 * blast) * d / 108 + flutter + speed, -40, 40);
    }
}
