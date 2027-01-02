package com.openggf.game.soniccd.special;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.openggf.game.soniccd.special.CdLookFrame.*;
import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;

/**
 * Three poses suffice: the two sides of a sprite copy and the update in progress.
 * A first switch on pause needs them even if Original alone has been running.
 * Record numbers in place. Only a smooth display unpacks drawings or reads tiles.
 */
final class CdLookPose implements Cloneable {
    static final class History {
        private final CdLookPose[] poses;
        private CdMachineHit hits;
        boolean holding;

        History() { poses = new CdLookPose[]{new CdLookPose(), new CdLookPose(), new CdLookPose()}; }

        History(History past) {
            poses = new CdLookPose[past.poses.length];
            for (int i = 0; i < poses.length; i++) poses[i] = past.poses[i].copy();
            hits = past.hits;
            holding = past.holding;
        }

        void before(CdSpecialStageSession game) {
            if (game.phase() == 0 && !game.fadingIn()) at(game.stage().updates() + 1).begin(game);
        }

        void after(CdSpecialStageSession game) {
            holding = false;
            if (game.phase() == 1) {
                updated(game);
            } else if (game.phase() == 2) {
                // CopySprites (scddisasm/src/Special Stage/Main.asm:1013-1016) runs on wait two.
                at(game.stage().updates()).copied(game.screen());
            }
        }

        void updated(CdSpecialStageSession game) {
            var stage = game.stage();
            hits = CdMachineHit.observe(stage, hits);
            at(stage.updates()).finish(game, hits);
        }

        private CdLookPose at(int update) { return poses[update % poses.length]; }

        Tick sample(CdSpecialStageSession game, CdLookPictures pictures, CdLookMap map, boolean previous) {
            int update = game.stage().updates() - (game.phase() == 1 ? 1 : 0) - (previous ? 1 : 0);
            if (update < 1 || at(update).update != update) return null;
            // The visible pose's tiles are on the screen. On wait one the
            // following pose has already left the stage for the copy buffer.
            return at(update).sample(pictures, map, previous ? null : game.pendingSonicArt());
        }
    }

    private static final Kind[] KINDS = Kind.values();
    private static final int DRAW = 9, FLIGHT = 7;
    private int[] drawings = new int[0x50 * DRAW], flights = new int[7 * FLIGHT];
    private float[] scroll = new float[256];
    private CdSpecialSprites.Sprite[] delayed = new CdSpecialSprites.Sprite[14];
    private int used, hidden, count;
    private boolean title;
    private CdSpecialStage stage;
    private int x, y, z, yaw, previousZ, routine, rings, timer, left, hazard, fan;
    private CdMachineHit hits;
    private int update = -1;

    private void begin(CdSpecialStageSession game) {
        stage = game.stage();
        yaw = stage.view().yaw();
        previousZ = stage.view().cameraZ();
        game.screen().sceneryScroll(null, scroll);
        used = count = hidden = 0;
        title = false;
        stage.sprites().observe(this);
    }

    /** The disc hides a new target for two updates. At the start they may fly from the first picture on, which has the track as well. */
    void delay(CdSpecialSprites.Sprite body) { if (stage.updates() > 1) delayed[hidden++] = body; }

    void drawn(CdSpecialSprites.Sprite s, int pointer, boolean visible) {
        for (int i = 0; i < hidden; i++) if (delayed[i] == s) return;
        int slot = 0;
        Kind kind;
        if (s.scripts == stage.shadowScripts() && s != stage.sonicShadow()
                || s.scripts == stage.ufoRingScripts() || s.scripts == stage.ufoShoeScripts()) {
            // Follow the target through the old screen edges. The previous
            // shadow's visibility bit is about a different point in time.
            kind = s.scripts == stage.shadowScripts() ? SHADOW : UFO;
            slot = stage.ufos().slotOf(s);
        } else if (!visible) return;
        else if (s == stage.sonicSprite()) kind = SONIC;
        else if (s == stage.sonicShadow()) kind = SONIC_SHADOW;
        else if (s == stage.titleCard().textSprite) kind = TEXT;
        else if (s == stage.titleCard().barSprite) kind = BAR;
        else if (s == stage.timeStone().sprite) kind = STONE;
        else if (s == stage.timeStone().sparkle1 || s == stage.timeStone().sparkle2) {
            kind = SPARKLE;
            slot = s == stage.timeStone().sparkle1 ? 1 : 2;
        } else if (s == stage.splash().sprite) kind = SPLASH;
        else if (s == stage.effects().item.sprite) kind = ITEM;
        else if ((slot = find(stage.effects().rings, s)) >= 0) kind = RING;
        else if ((slot = find(stage.effects().dust, s)) >= 0) kind = DUST;
        else if ((slot = find(stage.effects().explosions, s)) >= 0) kind = EXPLOSION;
        else return;
        // DrawObject follows the first decrement. A slot can be freed and
        // given to another effect before this picture is collected.
        int age = switch (kind) {
            case EXPLOSION -> 11 - stage.effects().explosions[slot].timer;
            case DUST -> 5 - stage.effects().dust[slot].timer;
            case RING -> 44 - stage.effects().rings[slot].timer;
            case ITEM -> 15 - stage.effects().item.timer;
            case SPLASH -> 13 - stage.splash().timer;
            // .TimeStone (scddisasm/src/Special Stage/Objects/Time Stone/Data/Mappings.asm:5-10).
            case STONE -> 3 - s.anim.time;
            default -> 0;
        };
        if (kind == TEXT) title = true;
        add(s, pointer, kind, slot, s.x - 128, s.y - 128, age);
    }

    private void add(CdSpecialSprites.Sprite s, int pointer, Kind kind, int slot, int x, int y, int age) {
        drawings[used++] = kind.ordinal();
        drawings[used++] = slot;
        drawings[used++] = s.tile;
        drawings[used++] = pointer;
        drawings[used++] = s.anim.anim;
        drawings[used++] = s.anim.frame;
        drawings[used++] = x;
        drawings[used++] = y;
        drawings[used++] = age;
    }

    private static int find(CdSpecialEffects.Slot[] slots, CdSpecialSprites.Sprite s) {
        for (int i = 0; i < slots.length; i++) if (slots[i].sprite == s) return i;
        return -1;
    }

    private void finish(CdSpecialStageSession game, CdMachineHit contacts) {
        stage.sprites().observe(null);
        Arrays.fill(delayed, 0, hidden, null);
        if (!title && !stage.titleCard().textAlive && game.titleX() < CdSpecialStageSession.TEXT_EXIT) {
            var s = stage.titleCard().textSprite;
            add(s, s.anim.currentMapping(), TEXT, 0, game.titleX(), 112, 0);
        }
        update = stage.updates();
        if (update == 1) {
            // This one began with the camera at nought, and has just put it behind Sonic.
            yaw = stage.view().yaw();
            previousZ = stage.view().cameraZ();
        }
        var player = stage.sonic();
        x = player.x;
        y = player.y;
        z = player.z >> 16;
        routine = player.routine;
        rings = stage.rings();
        timer = stage.timer();
        left = stage.ufoCount();
        hazard = stage.floor().hazardAnimFrame() >> 1;
        fan = stage.floor().fanAnimFrame() >> 1;
        var ufos = stage.ufos();
        var regular = ufos.ufos();
        for (int i = 0; i < regular.size(); i++) flight(regular.get(i));
        if (ufos.timeUfo() != null) flight(ufos.timeUfo());
        hits = contacts;
        stage = null;
    }

    private void flight(CdSpecialStageUfos.Ufo u) {
        flights[count++] = u.timeUfo ? 1 : 0;
        flights[count++] = u.item;
        flights[count++] = u.routine;
        flights[count++] = u.timer;
        flights[count++] = u.pathIndex / 5;
        flights[count++] = u.x;
        flights[count++] = u.y;
    }

    private void copied(CdSpecialStageScreen screen) { screen.sceneryScroll(scroll, scroll); }

    private Tick sample(CdLookPictures pictures, CdLookMap map, byte[] sonic) {
        List<Flight> airborne = new ArrayList<>(count / FLIGHT);
        for (int i = 0; i < count; i += FLIGHT) {
            airborne.add(new Flight(i / FLIGHT, flights[i] != 0, flights[i + 1], flights[i + 2], flights[i + 3],
                    flights[i + 4], flights[i + 5] / 65536.0, flights[i + 6] / 65536.0));
        }
        List<Actor> actors = new ArrayList<>(used / DRAW);
        for (int i = 0; i < used; i += DRAW) {
            Kind kind = KINDS[drawings[i]];
            Actor a = pictures.actor(kind, drawings[i + 1], drawings[i + 2], drawings[i + 3], drawings[i + 4],
                    drawings[i + 5], drawings[i + 6], drawings[i + 7], drawings[i + 8], sonic);
            if (a != null) actors.add(a);
        }
        Eye eye = new Eye(x / 65536.0, y / 65536.0, z, yaw, previousZ);
        return new Tick(update, eye, routine, rings, timer, left, map.at(hazard, fan),
                List.copyOf(airborne), List.copyOf(actors), scroll.clone(), hits);
    }

    /** Keyframes are taken between waits, never in the middle of a drawing. */
    private CdLookPose copy() {
        try {
            CdLookPose r = (CdLookPose) super.clone();
            r.delayed = delayed.clone();
            r.drawings = drawings.clone();
            r.flights = flights.clone();
            r.scroll = scroll.clone();
            return r;
        } catch (CloneNotSupportedException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
