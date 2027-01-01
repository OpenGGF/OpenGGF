package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixTether.Player;
import com.openggf.game.chaotix.ChaotixTether.Point;
import com.openggf.game.chaotix.ChaotixTether.Route;
import com.openggf.game.chaotix.ChaotixTether.State;
import com.openggf.game.common.TetherAngle;

/** The linked part of sub_8910BA. Runs after reading controls and before UpdatePlayers. */
final class ChaotixPair {
    record Body(Point centre, int status, int routine, int angle, int movement, int buttons, int held) {
        Player player(int dx, int dy) {
            return new Player(centre.translated(dx, dy), (status & 2) != 0);
        }

        boolean grounded() {
            return (status & 1) != 0;
        }

        boolean looking() {
            return movement == 0 && (buttons & 3) != 0;
        }

        int lookOffset() {
            int pan = Math.clamp(held - 128, 0, 47) * 2;
            return (buttons & 1) != 0 ? -pan : pan;
        }
    }

    record Controls(int flags, boolean active, int layout, boolean cpu) {}
    record Angles(int first, int second) {}
    record Update(Point focus, State tether, ChaotixLink.Result link, Angles angles,
                  int firstPull, int secondPull, int shiftX, int shiftY) {}

    private final ChaotixMap.View view;
    private final ChaotixTether tether;
    private final ChaotixLink link;
    private final RomByteReader tangents;
    private Point focus;
    private State state = State.INITIAL;
    private Angles angles = new Angles(0, 0);

    ChaotixPair(ChaotixMap map, RomByteReader rom, ChaotixLink link) {
        this.view = map.view();
        this.tether = ChaotixTether.forStage(map, rom);
        this.link = link;
        this.tangents = rom.window(0x75A52, 128);
        focus = new Point(wrap(view.x(), view.wrapWidth()), wrap(view.y(), view.wrapHeight()));
    }

    // sub_890402 gives the island's post temporary ownership of a contact.
    // Lengths and directions are recalculated in the following movement step.
    void anchor(Point point) {
        var first = point == null ? null : new ChaotixTether.Corner(point, 0x454E);
        state = new State(new Route(first, state.route().second()), state.lengths());
    }

    void clearContacts() {
        state = new State(Route.STRAIGHT, state.lengths());
    }

    Update step(Body a, Body b, Controls controls) {
        Point target = follow(a, b, controls);
        focus = new Point(wrap(target.x(), view.wrapWidth()), wrap(target.y(), view.wrapHeight()));
        int dx = focus.x() - target.x(), dy = focus.y() - target.y();
        if (dx != 0 || dy != 0) state = state.translated(dx, dy);
        Player first = a.player(dx, dy), second = b.player(dx, dy);
        boolean armed = (controls.flags & 4) != 0;
        state = tether.step(state, first, second, b.routine, armed, controls.active);
        var lengths = state.lengths();
        var result = link.resolve(lengths.first(), lengths.middle(), lengths.last());
        if (!armed || b.routine == 0x1A || !controls.active) {
            return new Update(focus, state, result, angles, 0, 0, dx, dy);
        }
        angles = directions(state.route(), first.centre(), second.centre());

        // loc_8913C4..loc_89155C (main.asm:32629-32797). A zero here means
        // no deferred pull in the movement routine. The band can still change
        // velocity or lift a character immediately in sub_8910BA.
        int force = link.tension(result);
        boolean activeB = controls.cpu ? (a.buttons & 16) != 0 : (b.buttons & 15) != 0;
        boolean activeA = (a.buttons & 15) != 0 ||
                (controls.layout != 16 && a.routine != 0x32 && (a.buttons & 32) != 0);
        // Both lift gates test bit 1 of player ONE's high status byte.
        boolean blocked = (a.status & 0x200) != 0;
        boolean deferA = activeA || (a.grounded() && (!activeB || blocked && lifting(angles.first, a)));
        boolean deferB = activeB || (b.grounded() && blocked && lifting(angles.second, b));
        return new Update(focus, state, result, angles, deferA ? force : 0, deferB ? force : 0, dx, dy);
    }

    private static boolean lifting(int direction, Body player) {
        int relative = (direction - player.angle) & 255;
        return relative >= 0xA0 && relative <= 0xE0;
    }

    // loc_8912C4..loc_891350. A straight band uses the opposite angle.
    // Around a corner each player's pull points at the nearest contact.
    private Angles directions(Route route, Point a, Point b) {
        if (route.first() == null) {
            int direction = angle(a, b);
            return new Angles(direction, direction ^ 128);
        }
        var last = route.second() == null ? route.first() : route.second();
        return new Angles(angle(a, route.first().point()), angle(b, last.point()));
    }

    private int angle(Point a, Point b) {
        return TetherAngle.between(tangents, (short) (b.x() - a.x()), (short) (b.y() - a.y()));
    }

    // loc_891162 and sub_928BAE. This is the pair's focus before the stage
    // clamps its camera or applies a scripted override. Keep the eight-pixel dead zone.
    private Point follow(Body a, Body b, Controls controls) {
        if ((controls.flags & 16) != 0) return focus;
        int look = a.looking() ? a.lookOffset() : !controls.cpu && b.looking() ? b.lookOffset() : 0;
        int x = a.centre.x() + ((short) (b.centre.x() - a.centre.x()) >> 1) - 160;
        int y = a.centre.y() + ((short) (b.centre.y() - a.centre.y()) >> 1) - 112 + look;
        return new Point(Math.clamp(focus.x(), x - 8, x + 8), Math.clamp(focus.y(), y - 8, y + 8));
    }

    // loc_8911F2..loc_89128C (main.asm:32484-32545). Rebase both players
    // and both live contacts into the same repetition before measuring the band.
    private static int wrap(int coordinate, int period) {
        return period == 0 ? coordinate : period + (coordinate & (period - 1));
    }
}
