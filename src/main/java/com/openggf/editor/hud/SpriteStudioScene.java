package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioPictures.Strip;
import com.openggf.editor.sprite.SpriteStudioAnimations;
import com.openggf.editor.sprite.SpriteStudioBehaviours.Choice;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.level.objects.creation.CreationBehaviour;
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
    private static final int STAND = 0, BLINK = 1, RUN = 2, JUMP = 4, HURT = 5, CHEER = 6;

    private final SpriteStudioPainter ui;
    private final Rect area;
    private final CreationDefinition creation;
    private final Strip strip;
    private final int floor;
    /** Scene pixels per picture pixel; a sprite too big for the stage shrinks by whole screen pixels. */
    private final float size;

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

    /** Acts out a behaviour. A still picture shows the most telling moment. */
    public static void act(SpriteStudioPainter ui, Rect area, CreationDefinition creation, Strip strip, Choice choice, long tick, boolean still) {
        if (!ui.drawing()) return;
        var scene = new SpriteStudioScene(ui, area, creation, strip, switch (choice) { case SOLID, LIFT, CRUMBLE -> 4; case SPRING -> 16; default -> 0; });
        ui.clip(area);
        scene.backdrop();
        scene.perform(choice, creation.behaviour(), still ? scene.telling(choice) : tick);
        ui.unclip();
    }

    private void backdrop() {
        float x = area.x(), y = area.y(), w = area.w(), h = area.h(), ground = area.bottom() - floor;
        int[] sky = {0x2A6FD6, 0x3E86E6, 0x5AA0F2, 0x7DB8FA};
        float band = (h - floor) / sky.length;
        for (int i = 0; i < sky.length; i++) ui.rect(x, y + i * band, w, band + 1, sky[i], 1);
        var hills = cast("hills", HILLS);
        for (float at = x - 20; at < area.right(); at += HILLS.width()) ui.sprite(hills, 0, at, ground - HILLS.height() + 6, 1, false, 1);
        var tile = cast("ground", GROUND);
        for (float at = x; ground < area.bottom() && at < area.right(); at += GROUND.width()) ui.sprite(tile, 0, at, ground, 1, false, 1);
    }

    private Strip cast(String key, CreationDefinition figure) {
        return ui.pictures().strip("cast:" + key, figure, SpriteStudioStarters.colors(SpriteStudioStarters.cast(), figure));
    }

    private void sprite(int frame, float x, float y, boolean left, float alpha) { ui.sprite(strip, frame, x, y, size, left, alpha); }

    /** Draws the sprite by the middle of its feet, measured from the stage's centre and floor. */
    private void sprite(Role role, long tick, float x, float above, boolean left, float alpha) {
        Hitbox box = creation.hitbox();
        float below = (creation.height() - box.y() - box.height()) * size;
        sprite(SpriteStudioAnimations.frameAt(creation.animation(role), tick), area.x() + area.w() / 2 + x - creation.width() * size / 2,
                area.bottom() - floor - above - creation.height() * size + below, left, alpha);
    }

    private void pip(int frame, float x, float above, boolean left) {
        ui.sprite(cast("pip", PIP), frame, area.x() + area.w() / 2 + x - PIP.width() / 2f, area.bottom() - floor - above - PIP.height(), 1, left, 1);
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
            case SWITCH, MAKER, SCENERY -> 60;
        };
    }

    private void perform(Choice choice, CreationBehaviour behaviour, long tick) {
        float w = area.w() / 2;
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
                sprite(Role.MOVE, tick, reach * (float) Math.sin(phase), room * .5f + Math.min(8, room * .3f) * (float) Math.sin(phase * 3), Math.cos(phase) < 0, 1);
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
                boolean upright = behaviour instanceof CreationBehaviour.Platform platform && Math.abs(platform.travelY()) > Math.abs(platform.travelX());
                float swing = (float) Math.sin(tick * .035);
                float room = Math.max(0, area.h() - floor - top() - PIP.height() - 2);
                float x = upright ? 0 : swing * Math.max(8, w - half() - 6), above = upright ? room * (.5f + .5f * swing) : room * .5f;
                sprite(Role.MOVE, tick, x, above, false, 1);
                pip(stand(tick), x, above + top(), false);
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
                else if (t < got + 24) sparkle((t - got) / 24f, hover + top() / 2);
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
            case SWITCH, MAKER, SCENERY -> {
                boolean front = behaviour instanceof CreationBehaviour.Scenery scenery && scenery.inFront();
                long t = tick % 130;
                float x = -w - 14 + t * (area.w() + 28) / 130f;
                if (front) pip(run(tick), x, 0, false);
                sprite(Role.IDLE, tick, 0, 0, false, 1);
                if (!front) pip(run(tick), x, 0, false);
            }
        }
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

    private void sparkle(float u, float above) {
        float x = area.x() + area.w() / 2, y = area.bottom() - floor - above, reach = 4 + 12 * u;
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
