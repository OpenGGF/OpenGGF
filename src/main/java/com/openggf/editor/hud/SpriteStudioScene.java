package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioPictures.Strip;
import com.openggf.editor.sprite.SpriteStudioAnimations;
import com.openggf.editor.sprite.SpriteStudioBehaviours;
import com.openggf.editor.sprite.SpriteStudioBehaviours.Choice;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.SwoopVolley;
import com.openggf.level.objects.creation.CreationBehaviour.Option;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Hitbox;
import com.openggf.level.objects.creation.CreationDefinition.Role;

import static com.openggf.editor.hud.EditorHudTheme.*;

/**
 * A little stage that shows a sprite on level-like ground, and acts out what its behaviour does
 * with Pip, the studio's stand-in player. It explains; the level's own rules run in play.
 */
public final class SpriteStudioScene {
    private static final CreationDefinition PIP = SpriteStudioStarters.cast().find("cast-pip");
    private static final CreationDefinition GROUND = SpriteStudioStarters.cast().find("cast-ground");
    private static final CreationDefinition HILLS = SpriteStudioStarters.cast().find("cast-hills");
    private static final CreationDefinition BALL = SpriteStudioStarters.cast().find("cast-ball");
    private static final CreationDefinition GATE = SpriteStudioStarters.cast().find("cast-gate");
    private static final int STAND = 0, BLINK = 1, RUN = 2, JUMP = 4, HURT = 5, CHEER = 6;

    private final SpriteStudioPainter ui;
    private final Rect area;
    private final CreationDefinition creation;
    private final Strip strip;
    private final int floor;
    /** Scene pixels per picture pixel; a sprite too big for the stage shrinks by whole screen pixels. */
    private final float size;
    private Sent sent;

    private SpriteStudioScene(SpriteStudioPainter ui, Rect area, CreationDefinition creation, Strip strip, float headroom) {
        this.ui = ui;
        this.area = area;
        this.creation = creation;
        this.strip = strip;
        int ground = Math.round(Math.max(10, Math.min(20, area.h() * .2f)));
        float best = 1;
        while (best > 1f / ui.scale() && (creation.height() * best > area.h() - ground || creation.width() * best > area.w() - 4)) best -= 1f / ui.scale();
        size = best;
        // On a low stage the view rises, so heads stay in the picture and the ground gives way.
        float tall = headroom > 0 ? top() + PIP.height() + headroom : creation.height() * size + 1;
        floor = Math.round(Math.max(-top() / 2, Math.min(ground, area.h() - tall)));
    }

    /** The sprite playing one animation, standing where a player would meet it. */
    public static void show(SpriteStudioPainter ui, Rect area, CreationDefinition creation, Strip strip, int frame, boolean live) {
        if (!ui.drawing()) return;
        var scene = new SpriteStudioScene(ui, area, creation, strip, 0);
        ui.clip(area);
        scene.backdrop();
        Hitbox box = creation.hitbox();
        float feet = area.bottom() - scene.floor + (creation.height() - box.y() - box.height()) * scene.size;
        if (creation.behaviour() instanceof CreationBehaviour.Enemy enemy && enemy.movement() == CreationBehaviour.Movement.FLY)
            feet -= Math.max(0, (area.h() - scene.floor - creation.height() * scene.size) / 2);
        float x = area.x() + (area.w() - creation.width() * scene.size) / 2, y = feet - creation.height() * scene.size;
        // An edit in progress is not in the filmstrip yet, so the open frame comes from the canvas.
        if (live) ui.image(ui.pictures().live(), ui.snap(x), ui.snap(y), creation.width() * scene.size, creation.height() * scene.size,
                0, 0, creation.width() / 128f, creation.height() / 128f, 1);
        else scene.sprite(frame, x, y, false, 1);
        ui.unclip();
    }

    /** What the sprite throws or sends out. */
    public record Sent(CreationDefinition sprite, Strip strip) { }

    /** What a sprite of the project throws or sends out: a ball unless it is given another sprite. A maker without one has nothing, which is null. */
    public static Sent sent(SpriteStudioPainter ui, SpriteStudioSession session, CreationDefinition creation) {
        var target = session.shown().find(creation.behaviour().actions().target());
        if (target != null) return new Sent(target, ui.drawing() ? ui.pictures().sprite(session, target) : null);
        return SpriteStudioBehaviours.of(creation.behaviour()) == Choice.MAKER ? null : ball(ui);
    }

    /** Acts out a behaviour with a ball for whatever it throws or sends out. */
    public static void act(SpriteStudioPainter ui, Rect area, CreationDefinition creation, Strip strip, Choice choice, long tick, boolean still) {
        act(ui, area, creation, strip, choice, tick, still, ball(ui));
    }

    /** Acts out a behaviour. A still picture shows the most telling moment. */
    public static void act(SpriteStudioPainter ui, Rect area, CreationDefinition creation, Strip strip, Choice choice, long tick, boolean still, Sent sent) {
        if (!ui.drawing()) return;
        var scene = new SpriteStudioScene(ui, area, creation, strip, switch (choice) { case SOLID, LIFT, CRUMBLE -> 4; case SPRING -> 16; default -> 0; });
        ui.clip(area);
        scene.backdrop();
        scene.sent = sent;
        scene.perform(choice, creation.behaviour(), still ? scene.telling(choice) : tick);
        ui.unclip();
    }

    private void backdrop() {
        float x = area.x(), y = area.y(), w = area.w(), h = area.h(), ground = area.bottom() - floor;
        int[] sky = {0x2A6FD6, 0x3E86E6, 0x5AA0F2, 0x7DB8FA};
        float band = (h - floor) / sky.length;
        for (int i = 0; i < sky.length; i++) ui.rect(x, y + i * band, w, band + 1, sky[i], 1);
        var hills = cast(HILLS);
        for (float at = x - 20; at < area.right(); at += HILLS.width()) ui.sprite(hills, 0, at, ground - HILLS.height() + 6, 1, false, 1);
        var tile = cast(GROUND);
        for (float at = x; ground < area.bottom() && at < area.right(); at += GROUND.width()) ui.sprite(tile, 0, at, ground, 1, false, 1);
    }

    private Strip cast(CreationDefinition figure) { return cast(ui, figure); }

    /** A figure the studio itself brings along. */
    static Strip cast(SpriteStudioPainter ui, CreationDefinition figure) {
        return !ui.drawing() ? null : ui.pictures().strip("cast:" + figure.id(), figure, SpriteStudioStarters.colors(SpriteStudioStarters.cast(), figure));
    }

    /** The plain ball that an enemy throws until another sprite is chosen. */
    public static Sent ball(SpriteStudioPainter ui) { return new Sent(BALL, cast(ui, BALL)); }

    private void sprite(int frame, float x, float y, boolean left, float alpha) { ui.sprite(strip, frame, x, y, size, left, alpha); }

    /** Draws the sprite by the middle of its feet, measured from the stage's centre and floor. */
    private void sprite(Role role, long tick, float x, float above, boolean left, float alpha) {
        Hitbox box = creation.hitbox();
        float below = (creation.height() - box.y() - box.height()) * size;
        sprite(SpriteStudioAnimations.frameAt(creation.animation(role), tick), area.x() + area.w() / 2 + x - creation.width() * size / 2,
                area.bottom() - floor - above - creation.height() * size + below, left, alpha);
    }

    private void pip(int frame, float x, float above, boolean left) {
        ui.sprite(cast(PIP), frame, area.x() + area.w() / 2 + x - PIP.width() / 2f, area.bottom() - floor - above - PIP.height(), 1, left, 1);
    }

    private static int run(long tick) { return RUN + (int) (tick / 6 % 2); }
    private static int stand(long tick) { return tick % 90 < 6 ? BLINK : STAND; }

    private float top() { return creation.hitbox().height() * size; }
    private float half() { return creation.hitbox().width() * size / 2; }

    private long telling(Choice choice) {
        return switch (choice) {
            case WALK -> 24;
            case HOP -> 18;
            case FLY -> 10;
            case CHASE -> Math.round((area.w() / 2 + 40) / (area.w() + 90) * 110);
            case HAZARD -> 62;
            case SPRING -> 52;
            case SOLID -> 80;
            case LIFT -> 40;
            case CRUMBLE -> 60;
            case PICKUP -> 40;
            case TALKER -> 80;
            case SWITCH -> 60;
            case MAKER -> 14;
            case SCENERY -> 60;
        };
    }

    private void perform(Choice choice, CreationBehaviour behaviour, long tick) {
        float w = area.w() / 2;
        if (behaviour instanceof CreationBehaviour.Enemy enemy && enemy.actions().has(Option.ATTACK)) { attack(choice, enemy, tick); return; }
        int path = behaviour.actions().get(Option.PATH);
        switch (choice) {
            case WALK -> {
                if (behaviour instanceof CreationBehaviour.Enemy enemy && enemy.movement() == CreationBehaviour.Movement.STILL)
                    sprite(Role.IDLE, tick, 0, 0, false, 1);
                else patrol(tick, 0);
            }
            case HOP -> patrol(tick, Math.min(26, Math.max(8, area.h() - floor - creation.height() * size - 2)));
            case FLY -> {
                float reach = Math.max(8, w - half() - 6), phase = tick * .025f;
                float room = Math.max(6, area.h() - floor - creation.height() * size);
                float rise = path == 1 ? room * .45f * (float) Math.cos(phase) : path == 2 ? room * .3f * (float) Math.sin(phase * 2) : Math.min(8, room * .3f) * (float) Math.sin(phase * 3);
                sprite(Role.MOVE, tick, reach * (float) Math.sin(phase), room * .5f + rise, Math.cos(phase) < 0, 1);
            }
            case CHASE -> {
                long t = tick % 220;
                boolean left = t >= 110;
                float along = (t % 110) / 110f * (area.w() + 90) - w - 20;
                float x = left ? -along : along, behind = left ? half() + 26 : -half() - 26;
                pip(run(tick), x, 0, left);
                sprite(Role.MOVE, tick, x + behind, 0, left, 1);
            }
            case HAZARD -> {
                long t = tick % 150;
                float stop = -half() - 9;
                sprite(Role.IDLE, tick, 0, 0, false, 1);
                if (t < 45) pip(run(tick), stop - (45 - t) * 1.6f, 0, false);
                else if (t < 81) { float u = (t - 45) / 36f; pip(HURT, stop - 34 * u, 70 * u * (1 - u), false); }
                else pip(t < 130 ? stand(t) : BLINK, stop - 34, 0, false);
            }
            case SPRING -> spring(behaviour, tick % 96);
            case SOLID -> {
                long t = tick % 230;
                float edge = -half() - 12;
                sprite(Role.IDLE, tick, 0, 0, false, 1);
                if (t < 40) pip(run(tick), edge - 14 - (40 - t) * 1.6f, 0, false);
                else if (t < 70) { float u = (t - 40) / 30f; pip(JUMP, edge - 14 + (14 - edge) * u, top() * u + 64 * u * (1 - u), false); }
                else if (t < 150) pip(t < 110 ? stand(t) : CHEER, 0, top(), false);
                else if (t < 180) { float u = (t - 150) / 30f; pip(JUMP, (half() + 24) * u, top() * (1 - u) + 64 * u * (1 - u), false); }
                else pip(run(tick), half() + 24 + (t - 180) * 2, 0, false);
            }
            case LIFT -> {
                boolean upright = path == 0 && behaviour instanceof CreationBehaviour.Platform platform && Math.abs(platform.travelY()) > Math.abs(platform.travelX());
                // One that waits stands still until Pip has landed on it, and then goes round once.
                boolean waits = behaviour.actions().has(Option.WAIT);
                long t = tick % 260, ride = waits ? Math.max(0, t - 70) : tick;
                double phase = waits ? ride * 2 * Math.PI / 190 - Math.PI / 2 : tick * .035;
                float swing = (float) Math.sin(phase);
                float room = Math.max(0, area.h() - floor - top() - PIP.height() - 2);
                float x = upright ? 0 : swing * Math.max(8, w - half() - 6);
                float above = upright ? room * (.5f + .5f * swing) : room * (.5f + (path == 0 ? 0 : .5f * (float) Math.cos(path == 1 ? phase : 2 * phase + Math.PI / 2)));
                sprite(ride > 0 ? Role.MOVE : Role.IDLE, tick, x, above, false, 1);
                float drop = waits ? Math.max(0, 40 - t) * 2 : 0;
                pip(drop > 0 ? JUMP : stand(tick), x, above + top() + drop, false);
            }
            case CRUMBLE -> {
                long t = tick % 170;
                float high = Math.max(0, Math.min(26, area.h() - floor - top() - PIP.height() - 2));
                float shake = t > 30 && t < 70 ? t / 2 % 2 == 0 ? 1 : -1 : 0, fall = t < 70 ? 0 : (t - 70) * (t - 70) * .06f;
                if (t < 140) sprite(t > 30 ? Role.ACTION : Role.IDLE, tick, shake, high - fall, false, 1);
                else if (t / 3 % 2 == 0) sprite(Role.IDLE, tick, 0, high, false, 1);
                float drop = Math.max(0, high + top() - fall);
                if (t < 140) pip(t < 70 ? t > 45 ? BLINK : STAND : drop > 0 ? JUMP : HURT, 0, drop, false);
                else pip(STAND, 0, high + top(), false);
            }
            case PICKUP -> {
                long t = tick % 150;
                float x = -w - 14 + t * (area.w() + 28) / 110f;
                long got = Math.round((w + 14 - 8) * 110f / (area.w() + 28));
                float hover = Math.max(4, 10 - top() / 4) + 1.5f * (float) Math.sin(tick * .1);
                if (t < got) sprite(Role.IDLE, tick, 0, hover, false, 1);
                else if (t < got + 24) sparkle((t - got) / 24f, 0, hover + top() / 2);
                else if (t > 130) sprite(Role.IDLE, tick, 0, hover, false, (t - 130) / 20f);
                if (t < 110) pip(run(tick), x, 0, false);
            }
            case TALKER -> {
                long t = tick % 260;
                float stop = Math.max(-w + 14, -half() - 16);
                boolean talking = t > 45 && t < 215;
                sprite(talking ? Role.ACTION : Role.IDLE, tick, Math.min(6, w / 6), 0, true, 1);
                pip(t < 40 ? run(tick) : t > 215 ? run(tick) : t > 170 ? CHEER : stand(t),
                        t < 40 ? stop - (40 - t) * 1.6f : t > 215 ? stop - (t - 215) * 1.6f : stop, 0, t > 215);
                if (talking) bubble(Math.min(6, w / 6), creation.height() * size + 3, t);
            }
            case SWITCH -> press(behaviour.actions(), tick % 260);
            case MAKER -> make(behaviour.actions(), tick % 110, tick);
            case SCENERY -> {
                boolean front = behaviour instanceof CreationBehaviour.Scenery scenery && scenery.inFront();
                long t = tick % 130;
                float x = -w - 14 + t * (area.w() + 28) / 130f;
                if (front) pip(run(tick), x, 0, false);
                sprite(Role.IDLE, tick, 0, 0, false, 1);
                if (!front) pip(run(tick), x, 0, false);
            }
        }
    }

    /** Pip works the switch, a dashed block turns solid, and Pip can stand on it. */
    private void press(CreationBehaviour.Actions actions, long t) {
        float w = area.w() / 2, x = -Math.min(w * .5f, Math.max(0, w - half() - 5)), gate = Math.max(w * .5f, x + half() + 12), step = 12;
        int trigger = actions.get(Option.TRIGGER), color = actions.get(Option.COLOR);
        float hung = trigger == 2 ? PIP.height() + 9 : 0;
        // When Pip works it, and when Pip leaves for the block.
        int worked = trigger == 0 ? 50 : trigger == 1 ? 34 : 42, leave = trigger == 0 ? 90 : 74;
        boolean on = t >= worked && t < 235;
        sprite(on && t < Math.max(leave, worked + 15) ? Role.ACTION : Role.IDLE, t, x, hung, false, 1);
        symbol(color, x, hung + top() + 5, on);
        ui.sprite(cast(GATE), on ? 0 : 1, area.x() + w + gate - GATE.width() / 2f, area.bottom() - floor - step - GATE.height(), 1, false, 1);
        symbol(color, gate, step + GATE.height() + 5, on);
        if (t >= worked && t < worked + 20) sparkle((t - worked) / 20f, gate, step + GATE.height() / 2f);
        float land = step + GATE.height(), from = trigger == 0 ? top() : 0;
        if (t < 30) pip(run(t), x - (30 - t) * 1.6f - (trigger == 0 ? 14 : 0), 0, false);
        else if (t < 50 && trigger == 0) { float u = (t - 30) / 20f; pip(JUMP, x - 14 * (1 - u), top() * u + 48 * u * (1 - u), false); }
        else if (t < 54 && trigger == 2) { float u = (t - 30) / 24f; pip(JUMP, x, 36 * u * (1 - u), false); }
        else if (t < leave) pip(stand(t), x, from, false);
        else if (t < leave + 25) { float u = (t - leave) / 25f; pip(JUMP, x + (gate - x) * u, from + (land - from) * u + 56 * u * (1 - u), false); }
        else if (t < 205) pip(t < 150 ? stand(t) : CHEER, gate, land, false);
        else if (t < 235) { float u = (t - 205) / 30f; pip(JUMP, gate + (w + 14 - gate) * u, land * (1 - u) + 40 * u * (1 - u), false); }
    }

    /** The sprite sends out another one, the way it is set to. */
    private void make(CreationBehaviour.Actions actions, long t, long tick) {
        // A figure that only stands in for the choice sends to the right.
        int aim = actions.get(Option.DEVICE) == 2 ? actions.get(Option.AIM) : 4;
        int dx = aim == 1 || aim == 3 ? -1 : aim == 2 || aim == 4 ? 1 : 0, dy = aim < 3 ? 1 : aim == 5 ? -1 : 0;
        float w = area.w() / 2, x = -dx * Math.max(0, w - half() - 3), above = dy < 0 ? Math.max(0, area.h() - floor - top() - 2) : 0;
        if (sent != null) thrown(x + dx * 2 * t, above + top() / 2 + dy * 2 * t);
        sprite(t < 18 && sent != null ? Role.ACTION : Role.IDLE, tick, x, above, false, 1);
        if (dx != 0 && dy == 0) {
            float stand = -x * .7f, met = Math.abs(stand - x) / 2, u = sent == null ? 0 : Math.clamp((t - met + 17) / 34f, 0f, 1f);
            pip(u > 0 && u < 1 ? JUMP : stand(tick), stand, Math.min(56, 2 * (area.h() - floor - PIP.height())) * 2 * u * (1 - u), dx > 0);
        } else if (w > half() + PIP.width()) pip(stand(tick), dx == 0 ? 14 - w : dx * (w - 14), 0, dx > 0);
    }

    /** An enemy that throws keeps to one side and Pip hops out of the way. */
    private void attack(Choice choice, CreationBehaviour.Enemy enemy, long tick) {
        if (SwoopVolley.enabled(enemy)) {
            swoop(enemy, tick);
            return;
        }
        var actions = enemy.actions();
        int kind = actions.get(Option.ATTACK), throwAt = 24;
        float w = area.w() / 2, home = Math.max(0, w - half() - 8), stand = 14 - w;
        long t = tick % 100, launch = tick - t + throwAt;
        float shownX = guardX(home, tick), shown = guardAbove(choice, tick);
        float fromX = guardX(home, launch), from = guardAbove(choice, launch) + top() / 2;
        if (sent != null && t >= throwAt) {
            float age = t - throwAt, reach = stand - fromX, u = age / 40;
            switch (kind) {
                case 1 -> thrown(fromX + reach * u, from);
                case 2 -> thrown(fromX + reach * u, from + (PIP.height() / 2f - from) * u);
                case 3 -> thrown(fromX + reach * u, from + (4 - from) * u + 4 * Math.min(30, area.h() / 3) * u * (1 - u));
                default -> {
                    int count = actions.get(Option.LIMIT);
                    for (int i = 0; i < count; i++) {
                        double angle = Math.PI - 2 * Math.PI * i / count;
                        thrown(fromX + 1.6f * age * (float) Math.cos(angle), from + 1.6f * age * (float) Math.sin(angle));
                    }
                }
            }
        }
        sprite(t >= throwAt && t < throwAt + 18 ? Role.ACTION : enemy.movement() == CreationBehaviour.Movement.STILL ? Role.IDLE : Role.MOVE, tick, shownX, shown, true, 1);
        float u = Math.clamp((t - throwAt - 24) / 32f, 0f, 1f);
        pip(u > 0 && u < 1 ? JUMP : stand(tick), stand, 4 * Math.min(32, Math.max(8, area.h() - floor - PIP.height() - 2)) * u * (1 - u), false);
    }

    /** Compress arena distances to the card, keeping the same poses, cadence and paths as in play. */
    private void swoop(CreationBehaviour.Enemy enemy, long tick) {
        var a = enemy.actions();
        var phase = SwoopVolley.at(enemy, tick);
        var idle = creation.animation(Role.IDLE);
        int side = phase.left() ? -1 : 1;
        float room = Math.max(0, area.w() / 2 - half() - 4);
        float centre = area.x() + area.w() / 2, ground = area.bottom() - floor;
        float lift = Math.min(area.h() - floor - top() / 2, Math.max(top() / 2, (area.h() - floor) * .59f));
        float x = centre + side * room * (float)(phase.progress() * 2 - 1);
        lift -= (float)phase.descent(a, tick >= 0 && tick < phase.cycle() / 2) * lift / 72;
        float y = ground - lift;
        int step = phase.step(idle);
        boolean reversed = SwoopVolley.reverse(creation, step);
        sprite(idle.steps().get(step).frame(), x - creation.width() * size / 2,
                y - creation.height() * size / 2, (phase.facing() < 0) != reversed, 1);
        int pattern = phase.pattern(a);
        if (pattern == SwoopVolley.REST) return;
        for (int i = 0; i < a.get(Option.LIMIT); i++) {
            int age = phase.shotAge(i);
            if (age < 0) continue;
            int drop = SwoopVolley.drop(pattern, i, age, 72);
            if (SwoopVolley.finished(pattern, age, drop, 72)) continue;
            float across = age * SwoopVolley.shotSpeed(pattern) / 256f;
            float shotX = side * (room - across * room / Math.max(48, enemy.range()));
            float offset = drop * lift / 72;
            if (a.target().isEmpty()) {
                float scale = Math.min(size, 13f / Math.max(creation.width(), creation.height()));
                ui.sprite(strip, SwoopVolley.pose(creation, phase.left()),
                        centre + shotX - creation.width() * scale / 2, ground - lift + offset - creation.height() * scale / 2,
                        scale, (side > 0) != reversed, 1);
            } else if (sent != null) thrown(shotX, lift - offset, age, side > 0);
        }
    }

    private static float guardX(float home, long tick) { return home - 5 + 5 * (float) Math.sin(tick * .05); }
    private float guardAbove(Choice choice, long tick) {
        float room = Math.max(0, area.h() - floor - creation.height() * size - 2);
        return switch (choice) {
            case FLY -> room * .45f + Math.min(6, room * .3f) * (float) Math.sin(tick * .08);
            case HOP -> { float u = tick % 36 / 36f; yield Math.min(18, room) * 4 * u * (1 - u); }
            default -> 0;
        };
    }

    /** Draws what is sent out by its middle, no larger than fits the little stage. */
    private void thrown(float x, float above) { thrown(x, above, 0, false); }

    private void thrown(float x, float above, int age, boolean flip) {
        var sprite = sent.sprite();
        float scaled = Math.min(1, 22f / Math.max(sprite.width(), sprite.height()));
        ui.sprite(sent.strip(), SpriteStudioAnimations.frameAt(sprite.animation(Role.IDLE), age), area.x() + area.w() / 2 + x - sprite.width() * scaled / 2,
                area.bottom() - floor - above - sprite.height() * scaled / 2, scaled, flip, 1);
    }

    /** The marks the game puts over a switch and all that it works: a plus, a cross, a diamond and a square. */
    private static final String[][] MARKS = {
            {"..#..", "..#..", "#####", "..#..", "..#.."}, {"#...#", ".#.#.", "..#..", ".#.#.", "#...#"},
            {"..#..", ".#.#.", "#...#", ".#.#.", "..#.."}, {"#####", "#...#", "#...#", "#...#", "#####"}};
    private static final int[] MARK_COLORS = {0xFF5A4C, 0x5AB0FF, 0x5CE07A, 0xFFD23C};

    /** While its switch is on, the mark is dark on a bright badge, as in the game. */
    private void symbol(int color, float x, float above, boolean on) {
        float left = ui.snap(area.x() + area.w() / 2 + x) - 2.5f, y = ui.snap(area.bottom() - floor - above) - 2.5f;
        ui.pill(new Rect(left - 1, y - 1, 7, 7), on ? MARK_COLORS[color] : 0x1C2440, 1);
        for (int row = 0; row < 5; row++) for (int column = 0; column < 5; column++)
            if (MARKS[color][row].charAt(column) == '#') ui.rect(left + column, y + row, 1, 1, on ? 0x1C2440 : MARK_COLORS[color], 1);
    }

    private void patrol(long tick, float hop) {
        int reach = (int) Math.max(6, area.w() / 2 - half() - 8);
        long t = tick % (reach * 4L);
        boolean left = t >= reach * 2L;
        float x = left ? reach - (t - reach * 2L) : t - reach;
        float u = tick % 36 / 36f;
        sprite(Role.MOVE, tick, x, hop * 4 * u * (1 - u), left, 1);
    }

    private void spring(CreationBehaviour behaviour, long t) {
        int dx = 0, dy = 1;
        if (behaviour instanceof CreationBehaviour.Spring spring) {
            dx = switch (spring.direction()) { case LEFT, UP_LEFT -> -1; case RIGHT, UP_RIGHT -> 1; default -> 0; };
            dy = switch (spring.direction()) { case LEFT, RIGHT -> 0; case DOWN -> -1; default -> 1; };
        }
        float u = t / 96f, room = Math.max(10, area.h() - floor - top());
        boolean launched = t < 40;
        if (dy < 0) {
            sprite(launched ? Role.ACTION : Role.IDLE, t, 0, room - 2, false, 1);
            float gap = Math.max(0, room - 2 - PIP.height());
            pip(JUMP, 0, launched ? gap * (1 - t / 40f) : t < 76 ? 0 : gap * (t - 76) / 20f, false);
            return;
        }
        sprite(launched ? Role.ACTION : Role.IDLE, t, 0, 0, dx < 0, 1);
        if (dy == 0) {
            float reach = area.w() / 2 + 20, x = launched ? half() + 10 + (reach - half()) * t / 40f : reach - (reach - half() - 10) * Math.max(0, t - 48) / 48f;
            pip(launched ? JUMP : run(t), dx * x, 0, launched ? dx < 0 : dx > 0);
        } else pip(JUMP, dx * 30 * 4 * u * (1 - u), top() + 4 * u * (1 - u) * Math.max(12, room - PIP.height() - 2), dx < 0);
    }

    private void sparkle(float u, float at, float above) {
        float x = area.x() + area.w() / 2 + at, y = area.bottom() - floor - above, reach = 4 + 12 * u;
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * i / 4;
            float dot = u < .6f ? 2 : 1;
            ui.rect(ui.snap(x + reach * (float) Math.cos(angle)), ui.snap(y + reach * (float) Math.sin(angle)), dot, dot, i % 2 == 0 ? GOLD : TEXT, 1 - u);
        }
    }

    private void bubble(float x, float above, long t) {
        float w = 26, h = 13, left = Math.min(area.right() - w - 2, area.x() + area.w() / 2 + x - w / 2);
        float y = Math.max(area.y() + 2, area.bottom() - floor - above - h);
        ui.pill(new Rect(left - 1, y - 1, w + 2, h + 2), 0x1C2440, 1);
        ui.pill(new Rect(left, y, w, h), 0xFFFFFF, 1);
        ui.rect(left + w / 2 - 2, y + h, 4, 2, 0xFFFFFF, 1);
        for (int i = 0; i < 3; i++) ui.rect(left + 6 + i * 5, y + 5 - (t / 8 % 4 == i ? 1 : 0), 3, 3, 0x1C2440, 1);
    }
}
