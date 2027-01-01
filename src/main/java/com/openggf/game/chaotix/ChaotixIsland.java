package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

import java.io.IOException;
import java.util.Arrays;

/** A cold entry into Training, Isolated Island 1. Scenario Quest starts in attraction 6. */
final class ChaotixIsland {
    static final ChaotixMap.Stage STAGE = new ChaotixMap.Stage(5, 1, 0);

    final ChaotixPlayer first, second;
    final ChaotixMap.View view;
    final ChaotixMap map;
    final ChaotixObjects objects;
    final ChaotixDust dust;
    int clock;
    private final ChaotixPair pair;
    private final ChaotixCarry actions;
    private boolean armed = true;
    private final ChaotixLink link;
    private final int[] delay = new int[16];
    private final ChaotixSensors terrain;
    private int anchored, cooldown;
    private int slot;
    private int spin;
    private boolean launched;
    boolean showHold;
    int cameraX, cameraY, ringCameraY, finishTicks, elapsed, timer;
    ChaotixTether.Point linkA, linkB;
    private int finishX, finishY;
    ChaotixPair.Update band;

    ChaotixIsland(RomByteReader rom, ChaotixLink link) throws IOException {
        map = ChaotixMap.read(rom, STAGE);
        terrain = new ChaotixSensors(rom, map, STAGE);
        view = map.view();
        this.link = link;
        objects = new ChaotixObjects(rom, STAGE);
        pair = new ChaotixPair(map, rom, link);
        first = new ChaotixPlayer(new ChaotixCharacter(rom, ChaotixCharacter.KNUCKLES), terrain, view);
        second = new ChaotixPlayer(new ChaotixCharacter(rom, ChaotixCharacter.MIGHTY), terrain, view);
        actions = new ChaotixCarry(first, second);
        dust = new ChaotixDust(rom, first.type);
        cameraX = view.x();
        cameraY = view.y();
    }

    // loc_88F6A6 and loc_88F706. The last spin before control passes
    // to UpdatePlayers sets the hit boxes for the first pair of sensors.
    void spin() {
        spin = (spin + 3) & 255;
        int dx = first.type.cos(spin) * 384 >> 16;
        int dy = first.type.sin(spin) * 64 >> 16;
        position(first, 160 + dx, 112 + dy);
        position(second, 160 - dx, 112 - dy);
        first.layer = spin < 128 ? 48 : 80;
        second.layer = spin < 128 ? 80 : 48;
        first.scale = 256 - 8 * dy;
        second.scale = 256 + 8 * dy;
        first.type.animate(first, first.scale);
        second.type.animate(second, second.scale);
        clock = (clock + 1) & 65535;
    }

    private void position(ChaotixPlayer player, int x, int y) {
        player.x = (cameraX + x) << 16;
        player.y = (cameraY + y) << 16;
    }

    void start(int buttons) {
        if (launched || first.width == 0) throw new IllegalStateException("Expected the launch spin");
        // loc_88F6BC and sub_88F6E6. The new positions lie on the
        // next repetition when the stage wraps.
        first.layer = 52;
        second.layer = 68;
        first.scale = second.scale = 256;
        cameraY += view.wrapHeight();
        position(first, 184, 112);
        position(second, 136, 112);
        first.pad.current = second.pad.current = buttons;
        Arrays.fill(delay, buttons);
        launched = true;
    }

    void step(int buttons) {
        if (!launched) throw new IllegalStateException("Start the stage before moving");
        if ((first.status & 0x2000) != 0) buttons = 0;
        first.pad.read(buttons);
        int delayed = partner(buttons);
        second.pad.read((second.status & 0x2000) == 0 ? delayed : 0);
        first.status &= ~0x2000;
        second.status &= ~0x2000;
        boolean recall = (first.pad.pressed & ChaotixPad.RECALL) != 0 && (buttons & 48) == 0
                && second.routine != ChaotixPlayer.RECALLING;
        if (recall) {
            actions.recall();
            objects.balance -= 10;
            // sub_891B72 rejects the next call below -99.
            if (objects.balance < -99) objects.balance = -999;
        }
        // loc_891244 (main.asm:32515-32544) translates the last camera as
        // well as its new target when the pair cross the vertical seam.
        ringCameraY = cameraY;
        boolean ignorePull = !armed || second.routine == ChaotixPlayer.RECALLING;
        if (!recall || band == null) {
            band = pair.step(first.body(), second.body(), new ChaotixPair.Controls(armed ? 5 : 1, true, 0, true));
            applyBand(ignorePull);
        }
        linkA = first.body().centre();
        linkB = second.body().centre();
        showHold = (buttons & ChaotixPad.HOLD) != 0 && (second.status & 64) == 0
                && second.routine != ChaotixPlayer.RECALLING && (clock & 3) != 0;
        armed = second.routine != ChaotixPlayer.RECALLING;
        dust.skid(first, clock);
        first.step(actions, false, band.link().marker());
        if (first.carrying() && second.routine != ChaotixPlayer.CARRIED) pair.clearContacts();
        dust.skid(second, clock);
        second.step(actions, (buttons & ChaotixPad.HOLD) != 0, band.link().marker());
        // sub_888D00, sub_8A7DE6 and Obj3_0058. The sign triggers the
        // camera event on the next step. The view takes one last step
        // before returning to the target saved at contact.
        if (objects.cleared()) {
            if (finishTicks++ == 0) {
                finishX = cameraX;
                finishY = cameraY;
                first.lockTo(finishX, finishY);
                second.lockTo(finishX, finishY);
            }
            first.status |= 0x2000;
            second.status |= 0x2000;
        }
        objects.step(first, second, cameraX, ringCameraY);
        dust.step();
        clock = (clock + 1) & 65535;
        int seconds = elapsed / 60;
        timer = (seconds / 60 << 12) | (seconds % 60 << 6) | (elapsed % 60);
        elapsed++;
        posts();
        cameraX = finishTicks > 1 ? finishX : Math.clamp(band.focus().x(), view.left(), view.right());
        cameraY = finishTicks > 1 ? finishY : Math.clamp(band.focus().y(), view.top(), view.bottom());
    }

    // loc_8ABC4E and sub_8ABCB4 (main.asm:77915-77980). Behind the
    // two posts the same solidity that marks a rail stops supporting
    // the players. A spin disables both controllers for 64 updates.
    private void posts() {
        if (cooldown > 0) {
            cooldown--;
        } else if (anchored > 0) {
            first.status |= 0x2000;
            second.status |= 0x2000;
            if (--anchored == 0) {
                pair.anchor(null);
                cooldown = 128;
            }
        } else {
            int x = band.focus().x();
            boolean rail = x < 0x2C80 || x >= 0x2F80;
            terrain.rails(rail);
            if (!rail) {
                post(first);
                post(second);
            }
        }
    }

    private void post(ChaotixPlayer player) {
        int x = player.cx();
        if ((x >= 0x2DB0 && x < 0x2DD0) || (x >= 0x2F30 && x < 0x2F50)) {
            pair.anchor(new ChaotixTether.Point((x + 16) & ~63, player.cy()));
            anchored = 64;
        }
    }

    private void applyBand(boolean ignorePull) {
        ringCameraY += band.shiftY();
        first.x += band.shiftX() << 16;
        second.x += band.shiftX() << 16;
        first.y += band.shiftY() << 16;
        second.y += band.shiftY() << 16;
        first.direction = band.angles().first();
        second.direction = band.angles().second();
        first.pull = band.firstPull();
        second.pull = band.secondPull();
        if (ignorePull) return;
        if (band.link().marker() == 0xFFFF) limitBand();
        int strength = link.tension(band.link());
        first.tug(strength);
        second.tug(strength);
    }

    // sub_890438 keeps the last sixteen samples. A close grounded
    // partner stops horizontal movement and drops jump.
    private int partner(int buttons) {
        int delayed = delay[slot] & 0x3F;
        delay[slot] = buttons;
        slot = (slot + 1) & 15;
        if (Math.abs(first.cx() - second.cx()) < 64 && second.grounded()) delayed &= 0xD3;
        return delayed;
    }

    // sub_891BDA (main.asm:33628-33749) moves the first character unless
    // only that character is grounded. Around a corner the correction
    // affects the integer part only. A straight link uses all 16.16 bits.
    private void limitBand() {
        boolean moveSecond = first.grounded() && !second.grounded();
        ChaotixPlayer moving = moveSecond ? second : first;
        ChaotixPlayer fixed = moveSecond ? first : second;
        var route = band.tether().route();
        int distance = link.cap();
        if (route.first() == null) {
            int sign = moveSecond ? -1 : 1;
            moving.x = fixed.x + sign * (second.type.cos(second.direction) * distance << 2);
            moving.y = fixed.y + sign * (second.type.sin(second.direction) * distance << 2);
        } else {
            var lengths = band.tether().lengths();
            distance -= lengths.middle() + (moveSecond ? lengths.first() : lengths.last());
            var contact = moveSecond && route.second() != null ? route.second() : route.first();
            int dx = moving.type.cos(moving.direction ^ 128) * distance >> 14;
            int dy = moving.type.sin(moving.direction ^ 128) * distance >> 14;
            moving.x = ((contact.point().x() + dx) << 16) | (moving.x & 65535);
            moving.y = ((contact.point().y() + dy) << 16) | (moving.y & 65535);
        }
    }
}
