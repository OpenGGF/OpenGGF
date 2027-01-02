package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookMotion;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.soniccd.special.CdLookFrame.*;
import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;
import static com.openggf.game.soniccd.special.CdSpecialStageSession.FRAMES_PER_UPDATE;

/**
 * Follow the session's video frames, including the two on which the stage doesn't update.
 * At CopySprites the two latest completed updates are exactly the picture on
 * the screen and the picture to move towards. No extra delay is needed.
 */
final class CdLookMotion extends LookMotion<CdLookMotion.Row> {
    record Row(int number, Tick from, Tick to, int part) {}

    CdLookMotion() { super(60, 2); }

    void start(int videoRate) {
        reset(videoRate);
    }

    /** A new pair starts on the second wait, four frames after the update on the left. */
    void accept(int number, Tick from, Tick to, int part, double now) {
        if (newest() != null && newest().number + 1 != number) reset();
        remember(new Row(number, from, to, part), now);
    }

    CdLookFrame show(double now, List<Actor> counters) {
        advance(now);
        // The nanosecond clock can be just below a whole wait.
        long index = Math.min(newest, (long) (shown + 1e-6));
        Row row = tick(index);
        double fraction = shown - index;
        double t = (row.part + (fraction < 1e-6 ? 0 : fraction)) / FRAMES_PER_UPDATE;
        return between(row.from, row.to, t, counters);
    }

    CdLookFrame between(Tick a, Tick b, double t, List<Actor> counters) {
        var p = a.eye();
        var q = b.eye();
        Eye eye = new Eye(mix(p.x(), q.x(), t), mix(p.y(), q.y(), t), mix(p.z(), q.z(), t),
                p.yaw() + Math.IEEEremainder(q.yaw() - p.yaw(), 512) * t, mix(p.previousZ(), q.previousZ(), t));
        float[] scroll = new float[a.scroll().length];
        for (int i = 0; i < scroll.length; i++) {
            float start = a.scroll()[i];
            double move = Math.IEEEremainder(b.scroll()[i] - start, 512);
            // SS5's red ribs look the same after sixteen steps. ApplyBGScroll_SS5
            // (scddisasm/src/Special Stage/Main.asm:1413-1458) then goes back by fifteen,
            // 57 dots or more, where no backdrop moves by more than 24. Take the sixteenth.
            if (Math.abs(move) > 40) move /= -15;
            scroll[i] = (float) (start + move * t);
        }

        List<Flight> flights = new ArrayList<>(a.flights().size());
        for (var u : a.flights()) {
            var v = u.slot() < b.flights().size() ? b.flights().get(u.slot()) : u;
            if (v.routine() == 0 || u.routine() != 1) v = u;
            flights.add(new Flight(u.slot(), u.time(), u.item(), u.routine(), u.timer(), u.leg(),
                    mix(u.x(), v.x(), t), mix(u.y(), v.y(), t)));
        }
        List<Actor> actors = new ArrayList<>(a.actors().size());
        var camera = eye.camera();
        for (Actor s : a.actors()) {
            Actor next = match(s, b.actors());
            // At a hit the item and explosions take over in screen space.
            // A target that has stopped flying must not move away from them.
            if (s.kind() != UFO && s.kind() != SHADOW || flights.get(s.id()).routine() != 1) {
                actors.add(s.at(mix(s.x(), next.x(), t), mix(s.y(), next.y(), t), 1, 1));
                continue;
            }
            var u = flights.get(s.id());
            var at = camera.project(u.x(), u.y(), rise(s, eye));
            if (at.depth() <= 0) continue;
            // Interpolate in the world. Keep the disc's rounding at the ends,
            // in particular on a close pass where a dot of depth matters.
            var here = correction(a, s);
            var there = next == s ? here : correction(b, next);
            double x = at.x() + mix(here.x(), there.x(), t) / at.depth();
            double y = at.y() + mix(here.y(), there.y(), t) / at.depth();
            if (Math.abs(x) > 1024 || y < -128 || y > 352) continue;
            // The distance drawings have different proportions. A 48x40
            // UFO grows to 60x47, for example, with its foot held in place.
            double wide = (double) next.size().width() / s.size().width();
            double high = (double) next.size().height() / s.size().height();
            actors.add(s.at(x, y, mix(1, wide, Math.min(1, t)), mix(1, high, Math.min(1, t))));
        }
        // The disc waits three frames per update even in Europe. The HUD countdown
        // still reloads 20 on every disc and is independent of the scenery clock.
        double seconds = (a.update() + t) / (nominalRate() / FRAMES_PER_UPDATE);
        return new CdLookFrame(a, q, t, eye, actors, flights, scroll, counters, seconds);
    }

    private static Actor match(Actor s, List<Actor> actors) {
        for (var p : actors) {
            if (p.kind() != s.kind() || p.id() != s.id()) continue;
            // A stone's clock repeats with each facet. A younger effect is another object in this slot.
            if (s.kind() == STONE || p.age() >= s.age()) return p;
        }
        return s;
    }

    // ObjUFO (scddisasm/src/Special Stage/Objects/UFO/Main.asm:148-163) changes
    // Z after projecting the body. Its shadow reads the current height.
    private static double rise(Actor s, Eye eye) {
        return s.kind() == SHADOW ? 0 : (eye.z() - eye.previousZ() + 0x140) / 8;
    }

    private static CdSpecialStageCamera.Point correction(Tick tick, Actor s) {
        // The first update places the targets as seen by a camera that looks another way. On the disc they are still hidden.
        if (tick.update() <= 1) return new CdSpecialStageCamera.Point(0, 0);
        var u = tick.flights().get(s.id());
        var at = tick.eye().camera().project(u.x(), u.y(), rise(s, tick.eye()));
        if (at.depth() < 2 || Math.abs(at.x()) > 1024 || Math.abs(at.y()) > 1024) {
            return new CdSpecialStageCamera.Point(0, 0);
        }
        return new CdSpecialStageCamera.Point((s.x() - at.x()) * at.depth(), (s.y() - at.y()) * at.depth());
    }

    private static double mix(double a, double b, double t) { return a + t * (b - a); }
}
