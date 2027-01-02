package com.openggf.tools;

import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageLagModel;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeMotion;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTick;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite.Role;
import com.openggf.game.specialstage.look.LookSprite;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The 3D special stage by itself, on the made-up stage of {@link HalfpipeLookCheck}. */
class TestHalfpipeLook {
    @Test
    void itDrawsAWholeStageCleanly() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(800, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            new HalfpipeLookCheck().run(null);
        }
    }

    /** At live play's own uneven pace: no later than the original, and still even. */
    @ParameterizedTest
    @ValueSource(ints = {60, 90, 120, 144})
    void whatTheStageKnowsShowsAtOnce(int refresh) {
        HalfpipeLookCheck stage = new HalfpipeLookCheck();
        HalfpipeMotion motion = new HalfpipeMotion();
        double even = 5299 - 1971, last = 0, ahead = 0, off = 0;
        even *= 60.0 / 5299 / refresh;
        int update = 0, seen = 0;
        for (int picture = 0, tick = 0; update < 740; picture++) {
            double now = (double) picture / refresh;
            for (; tick / 60.0 <= now; tick++) {
                if (!Sonic2SpecialStageLagModel.shouldSkipLiveUpdate(tick, -1, -1)) motion.add(stage.tick(update++), now);
            }
            if (update == 0) continue;
            HalfpipeFrame frame = motion.show(now);
            HalfpipeTick newest = motion.newest();
            String at = "picture " + picture + " at " + refresh + " a second, update " + newest.update();
            HalfpipeFrame.Player sonic = frame.players.getLast();
            assertEquals(newest.players().getLast().jumping(), sonic.jumping, at);
            assertEquals(newest.sonicRings(), frame.sonicRings, at);
            for (HalfpipeTick.Item item : newest.items()) {
                for (HalfpipeFrame.Item drawn : frame.items) if (drawn.id == item.id()) assertEquals(item.touched(), drawn.touched, at);
            }
            double shown = frame.s * 5;
            if (picture > refresh) {
                assertEquals(1, (shown - last) / even, 0.1, at);
                ahead += shown - newest.update();
                seen++;
                // The made-up runner swings round the pipe along this line.
                double swing = Math.toDegrees(Math.sin(shown * 0.03) * 1.3);
                off = Math.max(off, Math.abs(swing - sonic.degrees));
                if (newest.update() > 645) assertEquals(2.5, frame.items.stream().filter(i -> i.id == 9).findFirst().orElseThrow().ahead, 0.01, at);
            }
            last = shown;
        }
        assertTrue(ahead / seen > 0 && ahead / seen < 0.5, "ahead of the original by " + ahead / seen + " updates");
        assertTrue(off < 1, "the runner strays by " + off + " degrees");
    }

    @Test
    void aPauseHoldsThePictureAndAStepShowsItsOwnUpdate() {
        HalfpipeLookCheck stage = new HalfpipeLookCheck();
        HalfpipeMotion motion = new HalfpipeMotion();
        for (int update = 0; update < 40; update++) {
            motion.add(stage.tick(update), update / 38.0);
            motion.show(update / 38.0);
        }
        double held = motion.show(39.6 / 38).s;
        motion.paused(true);
        assertEquals(held, motion.show(39.9 / 38).s);
        assertEquals(held, motion.show(3).s);
        motion.add(stage.tick(40), 4);
        assertEquals(8, motion.show(4.1).s, 1e-9);
        motion.paused(false);
        motion.add(stage.tick(41), 5);
        assertEquals(41, motion.show(5).s * 5, 0.5);
    }

    /** The first 3D display in the middle of a stage has nothing to go by yet, and still moves on with every picture. */
    @Test
    void aFirstSwitchCarriesOnAtTheStagesPace() {
        HalfpipeLookCheck stage = new HalfpipeLookCheck();
        HalfpipeMotion motion = new HalfpipeMotion();
        double even = 38 / 60.0, last = 0;
        int update = 0;
        for (int frame = 0; frame < 120; frame++) {
            // The stage's own bursts: five updates in every eight video frames.
            for (; update < (frame + 1) * 5 / 8; update++) motion.add(stage.tick(update), frame / 60.0);
            if (update == 0) continue;
            double shown = motion.show(frame / 60.0).s * 5;
            // Two updates have to arrive before there is any direction to move in.
            if (update > 2) {
                double step = shown - last;
                assertTrue(step > even * 0.5 && step < even * 2, "picture " + frame + " moves on by " + step + " updates, not " + even);
            }
            last = shown;
        }
    }

    /** A screen shows its pictures evenly, however late the game starts on each one, and a window may move to another screen. */
    @Test
    void theSceneKeepsTheBeatOfTheScreen() {
        HalfpipeLookCheck stage = new HalfpipeLookCheck();
        HalfpipeMotion motion = new HalfpipeMotion();
        double[] late = {0, 0.0031, 0.0004, 0.0018, 0.0034};
        double clock = 0, last = 0, lastStep = 0;
        int update = 0;
        for (int refresh : new int[] {144, 60, 120}) {
            for (int picture = 0; picture < 3 * refresh; picture++) {
                // Now and then a picture misses its turn.
                int turns = picture % 50 == 49 ? 2 : 1;
                clock += (double) turns / refresh;
                double now = clock + late[picture % late.length];
                for (; update / 38.0 <= now; update++) motion.add(stage.tick(update), update / 38.0);
                double shown = motion.show(now).s, step = (shown - last) / turns;
                if (picture > refresh) {
                    assertEquals(1, step / lastStep, 0.1, "step " + picture + " at " + refresh + " pictures a second");
                }
                last = shown;
                lastStep = step;
            }
        }
    }

    @Test
    void aDisplayThatComesBackShowsTheStageAsItIsNow() {
        HalfpipeLookCheck stage = new HalfpipeLookCheck();
        HalfpipeMotion motion = new HalfpipeMotion();
        double shown = 0;
        for (int frame = 0, update = 0; frame < 240; frame++) {
            double now = frame / 60.0;
            for (; update / 39.0 <= now; update++) motion.add(stage.tick(update), now);
            // Two seconds of the original in the middle.
            if (frame < 60 || frame >= 180) shown = motion.show(now).s;
            if (frame == 180) {
                double behind = (motion.newest().s() - shown) / (motion.newest().s() - motion.previous().s());
                assertTrue(behind < 1, "it comes back " + behind + " updates behind the stage");
            }
        }
    }

    /** A letter and a knocked-out ring end at the ROM's own edge, inside a wide picture. The checkpoint's hand ends where it is. */
    @Test
    void onlyWhatTheRomDropsAtItsEdgeFliesOn() {
        HalfpipeLookCheck stage = new HalfpipeLookCheck();
        HalfpipeMotion motion = new HalfpipeMotion();
        LookImage picture = new LookImage(1, 8, 8, 4, 4, new byte[64]);
        int last = 20;
        for (int update = 0; update <= last + 10; update++) {
            HalfpipeTick t = stage.tick(update);
            boolean here = update <= last;
            motion.add(new HalfpipeTick(update, t.time(), t.stage(), t.track(), t.s(), t.players(), t.items(),
                    here ? List.of(new LookSprite(1, Role.RING, picture, 254 + (update - last) * 3, 100, 0, '\0', 1)) : List.of(),
                    here ? List.of(new LookSprite(2, Role.LETTER, picture, 250 + (update - last) * 8, 80, 0, 'G', 2),
                            new LookSprite(3, Role.HAND, picture, 128, 72 - update % 4, 0, '\0', 3),
                            new LookSprite(4, Role.NUMBER, picture, 128, 4 + (last - update) * 8, 0, '4', 4)) : List.of(),
                    List.of(), -1, t.sonicRings(), t.tailsRings(), t.rings(), t.ringsToGo(), t.ringsToGoShown(),
                    t.skyScrollX(), t.skyScrollY()), update / 39.0);
        }
        HalfpipeFrame frame = motion.show((last + 10) / 39.0);
        assertEquals(List.of(Role.LETTER), frame.overlay.stream().map(sprite -> sprite.role).toList());
        double updates = (frame.overlay.getFirst().x - 250) / 8;
        assertTrue(updates > 5 && updates < 10, "the letter has flown on for " + updates + " updates");
        LookSprite ring = frame.spilledRings.getFirst();
        // What is written follows an update behind.
        updates++;
        assertEquals(254 + updates * 3, ring.x, 0.01, "the ring keeps its pace");
        assertTrue(ring.y > 100 + updates * updates / 4, "the ring falls faster and faster, now at " + ring.y);
    }
}
