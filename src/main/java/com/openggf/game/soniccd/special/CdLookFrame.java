package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookImage;

import java.util.List;

/** Facts for both kinds of display. No live objects or gameplay services cross this boundary. */
final class CdLookFrame extends LookFrame {
    enum Kind {
        STILL, TEXT, BAR, HUD, SONIC, SONIC_SHADOW, UFO, SHADOW, ITEM, EXPLOSION, RING, SPLASH, DUST, STONE, SPARKLE
    }

    record Size(int width, int height) {
        static final Size UNIT = new Size(1, 1);
    }

    /** A whole mapping. The foot of a UFO, the middle of a shadow and the origin of Sonic's drawing are the anchors. */
    record Actor(Kind kind, int id, int animation, int picture, LookImage image,
                 double x, double y, Size size, double scaleX, double scaleY, int age) {
        Actor(Kind kind, int id, int animation, int picture, LookImage image, double x, double y, Size size) {
            this(kind, id, animation, picture, image, x, y, size, 1, 1, 0);
        }

        Actor at(double x, double y, double scaleX, double scaleY) {
            return new Actor(kind, id, animation, picture, image, x, y, size, scaleX, scaleY, age);
        }
    }

    /** A slot keeps its number at a hit and as the wreck falls away. */
    record Flight(int slot, boolean time, int item, int routine, int timer, int leg, double x, double y) {}

    record Eye(double x, double y, double z, double yaw, double previousZ) {
        CdSpecialStageCamera camera() { return CdSpecialStageCamera.at(x, y, z, yaw); }
    }

    /** The end of one stage update. Scroll pairs are in 256-column units, front first. */
    record Tick(int update, Eye eye, int routine, int rings, int timer, int left, CdLookMap.Cells cells,
                List<Flight> flights, List<Actor> actors, float[] scroll, CdMachineHit hits) {
        Tick(int update, Eye eye, int routine, int rings, int timer, int left, CdLookMap.Cells cells,
             List<Flight> flights, List<Actor> actors, float[] scroll) {
            this(update, eye, routine, rings, timer, left, cells, flights, actors, scroll, null);
        }

        /** So many updates before the first one. Everything stands still until then but the title, which is on its way. */
        Tick earlier(int updates) {
            if (updates == 0) return this;
            return new Tick(update - updates, eye, routine, rings, timer, left, cells, flights, actors.stream().map(a ->
                    a.kind() == Kind.TEXT ? a.at(a.x() + updates * CdSpecialStageTitleCard.TEXT_STEP, a.y(), 1, 1) : a).toList(), scroll, hits);
        }
    }

    final Tick tick;
    final Eye eye;
    final double fraction, dx, dy, turn;
    final List<Actor> cast;
    /** The 3D sizes can hold the exact dots of a first paused picture. Modern always uses the full cast. */
    List<Actor> actors;
    final List<Flight> flights;
    final float[] scroll;
    final List<Actor> counters;

    CdLookFrame(Tick tick, Eye next, double fraction, Eye eye, List<Actor> actors, List<Flight> flights,
                float[] scroll, List<Actor> counters) {
        this.tick = tick;
        time = (tick.update() + fraction) / 20;
        this.eye = eye;
        this.fraction = fraction;
        dx = next.x() - tick.eye().x();
        dy = next.y() - tick.eye().y();
        turn = Math.IEEEremainder(next.yaw() - tick.eye().yaw(), 512) * (2 * Math.PI / 512);
        this.cast = this.actors = actors;
        this.flights = flights;
        this.scroll = scroll;
        this.counters = counters;
    }
}
