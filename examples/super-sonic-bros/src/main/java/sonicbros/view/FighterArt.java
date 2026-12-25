package sonicbros.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import sonicbros.content.Roster;
import sonicbros.content.SelectPose;

/**
 * Draws a fighter's pose. The heroes and Mecha Sonic are single ROM frames; Robotnik is his
 * Egg Mobile with his head behind the dome (the Hydrocity boss arrangement: head at (0,-$10), Egg
 * Mobile at (0,$C)), and Egg Robo is his body over his animated legs with his gun arm beside
 * him (Obj_EggRobo's children: arm at (-$1C,-4), legs at (-$C,$1C)). Tails gets his separately
 * drawn tails object, animated the way {@code Tails_Tail}'s selection table picks it.
 */
public final class FighterArt {
    private final Art art;
    private final java.util.Map<String, SelectPose> selectPoses = new java.util.HashMap<>();
    /** Set while drawing a fighter in Super form: Sonic switches to his Super sprites. */
    public boolean superForm;
    /**
     * The drawn fighter's velocity (x right, y down), which points Tails' directional tails
     * when he is in his ball. Callers that draw moving fighters set it; zero otherwise.
     */
    public double motionX, motionY;

    public FighterArt(Art art) {
        this.art = art;
    }

    /** Whether the fighter's sprites face right before mirroring. */
    static boolean facesRight(String id, int frame) {
        return switch (id) {
            case "rhinobot" -> frame == 3; // Map_Rhinobot's opposite-facing turn pose.
            case "mecha", "eggrobo", "robotnik" -> false;
            default -> true;
        };
    }

    /** The sprite the menus and portraits use for a fighter. */
    static SceneSprite portraitSprite(Art art, String id, int costume) {
        return switch (id) {
            case "sonic" -> art.costumed("sonic", 0xBA, id, costume);
            case "tails" -> art.costumed("tails", 0xAD, id, costume);
            case "knuckles" -> art.costumed("knuckles", 0x56, id, costume);
            case "mecha" -> art.costumed("mecha", 0, id, costume);
            case "eggrobo" -> art.costumed("eggrobo", 1, id, costume);
            case "rhinobot" -> art.costumed("rhinobot", 0, id, costume);
            default -> robotnikInMobile(art, costume);
        };
    }

    /**
     * Robotnik as {@link #drawRobotnik} assembles him: his head (frame 0) $1C pixels above the
     * Egg Mobile (frame 5), behind its dome. Frame 0 alone is the head without the ship.
     */
    static SceneSprite robotnikInMobile(Art art, int costume) {
        SceneSprite head = art.costumed("ship", 0, "robotnik", costume);
        SceneSprite mobile = art.costumed("ship", 5, "robotnik", costume);
        int headDy = -0x1C;
        int left = Math.min(-head.originX(), -mobile.originX());
        int top = Math.min(headDy - head.originY(), -mobile.originY());
        int right = Math.max(head.width() - head.originX(), mobile.width() - mobile.originX());
        int bottom = Math.max(headDy + head.height() - head.originY(), mobile.height() - mobile.originY());
        int w = right - left;
        int h = bottom - top;
        int[] px = new int[w * h];
        stamp(px, w, head, -left - head.originX(), headDy - top - head.originY());
        stamp(px, w, mobile, -left - mobile.originX(), -top - mobile.originY());
        return new SceneSprite(new com.openggf.mods.scene.SceneImage(w, h, px), -left, -top);
    }

    private static void stamp(int[] px, int w, SceneSprite s, int dx, int dy) {
        com.openggf.mods.scene.SceneImage img = s.image();
        for (int y = 0; y < img.height(); y++) {
            for (int x = 0; x < img.width(); x++) {
                int p = img.pixel(x, y);
                if ((p >>> 24) != 0) px[(y + dy) * w + x + dx] = p;
            }
        }
    }

    /** Horizontal nudge for the portrait crop so faces sit in the middle. */
    static int portraitShift(String id) {
        return switch (id) {
            case "rhinobot" -> -6;
            case "sonic", "knuckles" -> 2;
            default -> 0;
        };
    }

    /**
     * Draws one pose.
     *
     * @param x       screen x of the fighter's centre
     * @param feet    screen y of the fighter's feet
     * @param center  screen y of the body centre (used for airborne single-frame poses)
     * @param onFeet  anchor the sprite's bottom to the feet rather than its origin to the centre
     * @param facing  1 right, -1 left
     * @param flash   flash colour (alpha 0 for none)
     */
    public void draw(SceneCanvas c, String id, int pose, double x, double feet, double center, boolean onFeet,
            int facing, double scale, int costume, int flash, float alpha, long tick) {
        boolean flipPose = (pose & Roster.FLIP) != 0;
        int p = pose & 0xFFFF;
        boolean right = facing > 0;
        boolean mirror = facesRight(id, p) != right;
        if (flipPose) mirror = !mirror;
        SceneDraw style = SceneDraw.plain().withScale((float) scale).withFlipX(mirror).withFlash(flash).withAlpha(alpha);
        int dir = right ? 1 : -1;
        switch (id) {
            case "robotnik" -> drawRobotnik(c, p, x, feet, dir, scale, costume, style, tick);
            case "eggrobo" -> drawEggRobo(c, p, x, feet, scale, costume, style, tick);
            default -> {
                String key = id;
                if (id.equals("tails")) drawTails(c, p, x, feet, center, onFeet, scale, costume, style, right, tick);
                SceneSprite s = art.costumed(key, p, id, costume);
                if (superForm && id.equals("sonic")) {
                    SceneSprite gold = art.frame("super_sonic", p);
                    // Super Sonic's set has no ball or a few special frames; keep Sonic's there.
                    if (gold.width() > 1) {
                        s = gold;
                        style = style.withFlash(0);
                    }
                }
                double oy = onFeet ? feet - (s.height() - s.originY()) * scale : center;
                if (id.equals("rhinobot")) oy = feet - (s.height() - s.originY()) * scale;
                c.draw(s, (float) x, (float) oy, style);
            }
        }
    }

    /**
     * Draws a fighter on the character select screen, striking their {@link SelectPose}
     * {@code since} ticks after a player confirmed them (negative: not confirmed, the idle).
     * Pieces the pose adds outside the fighter (Egg Robo's laser) are clipped to
     * {@code clipX}..{@code clipX + clipW}.
     */
    public void drawSelect(SceneCanvas c, String id, int idlePose, long since, double x, double feet,
            double center, int facing, double scale, int costume, int clipX, int clipW, long tick) {
        SelectPose pose = since < 0 ? null : selectPoses.computeIfAbsent(id, SelectPose::of);
        if (pose == null) {
            draw(c, id, idlePose, x, feet, center, true, facing, scale, costume, 0, 1f, tick);
            return;
        }
        switch (id) {
            case "robotnik" -> {
                boolean mirror = facesRight(id, 0) != facing > 0;
                SceneDraw style = SceneDraw.plain().withScale((float) scale).withFlipX(mirror);
                drawRobotnik(c, Roster.EGG_IDLE, pose.frameAt(since), x, feet, facing > 0 ? 1 : -1, scale, costume,
                        style, tick);
            }
            case "eggrobo" -> drawEggRoboShot(c, idlePose, since, x, feet, center, facing, scale, costume, clipX,
                    clipW, tick);
            case "rhinobot" -> {
                // The body stands on frame 0; the dust is a child at ($10, 8), mirrored with the body
                // (Refresh_ChildPositionAdjusted, sonic3k.asm:177391-177418), drawn in front of it
                // (priority $200 to the body's $280).
                draw(c, id, 0, x, feet, center, true, facing, scale, costume, 0, 1f, tick);
                if (pose.finished(since)) return;
                boolean mirror = facesRight(id, 0) != facing > 0;
                SceneSprite body = art.costumed(id, 0, id, costume);
                double oy = feet - (body.height() - body.originY()) * scale;
                double dx = 0x10 * (mirror ? -1 : 1) * scale;
                c.draw(art.frame(id, pose.frameAt(since)), (float) (x + dx), (float) (oy + 8 * scale),
                        SceneDraw.plain().withScale((float) scale).withFlipX(mirror));
            }
            default -> {
                int frame = pose.frameAt(since);
                draw(c, id, frame < 0 ? idlePose : frame, x, feet, center, true, facing, scale, costume, 0, 1f, tick);
            }
        }
    }

    /**
     * Egg Robo standing, with the laser its arm spawns 0xB pixels ahead and 4 above the arm
     * ({@code ChildObjDat_919DE}, sonic3k.asm:198991-198994). The laser shows on ticks whose
     * {@code V_int_run_count} bit 0 is set while it charges ({@code loc_9176C}), then fires ahead
     * at {@link SelectPose#LASER_SPEED} pixels per tick until it has left the clip.
     */
    private void drawEggRoboShot(SceneCanvas c, int idlePose, long since, double x, double feet, double center,
            int facing, double scale, int costume, int clipX, int clipW, long tick) {
        draw(c, "eggrobo", idlePose, x, feet, center, true, facing, scale, costume, 0, 1f, tick);
        boolean mirror = facesRight("eggrobo", idlePose) != facing > 0;
        double m = mirror ? -1 : 1;
        SceneSprite legs = art.costumed("eggrobo", 4, "eggrobo", costume);
        double bodyY = feet - (legs.height() - legs.originY()) * scale - 0x1C * scale;
        double laserX = x + (-0x1C + 0xB) * m * scale;
        double laserY = bodyY - 4 * scale - 4 * scale;
        boolean visible;
        if (since < SelectPose.LASER_BLINK) {
            visible = (tick & 1) != 0;
        } else {
            visible = true;
            laserX += -SelectPose.LASER_SPEED * m * scale * (since - SelectPose.LASER_BLINK);
        }
        SceneSprite laser = art.costumed("eggrobo", 7, "eggrobo", costume);
        double left = laserX - (mirror ? laser.width() - laser.originX() : laser.originX()) * scale;
        double right = left + laser.width() * scale;
        if (!visible || right <= clipX || left >= clipX + clipW) return;
        c.clip(clipX, 0, clipW, c.height());
        c.draw(laser, (float) laserX, (float) laserY, SceneDraw.plain().withScale((float) scale).withFlipX(mirror));
        c.unclip();
    }

    /**
     * Tails' tails, a separate object behind his body. {@code Obj_Tails_Tail_AniSelection}
     * (sonic3k.asm:30116-30155) picks them from the animation the body frame belongs to: the
     * wait, look-up and duck frames ($AD, $B0-$B3, $99) swish ($22-$26), the roll frames
     * ($96-$98) take the directional tails, skidding ($8E, $8F) and flight have their own sets.
     * Balance ($9A, $9B, and $A4 of the dummy animation beside it) and HaulAss ($C3, $C4, whose
     * propeller is part of the body frame) select the blank tails, so nothing is drawn for them.
     */
    private void drawTails(SceneCanvas c, int p, double x, double feet, double center, boolean onFeet, double scale,
            int costume, SceneDraw style, boolean right, long tick) {
        int frame = -1;
        SceneDraw tailStyle = style;
        if (p == 0xAD || p == 0x99 || (p >= 0xB0 && p <= 0xB3)) {
            frame = 0x22 + (int) ((tick / 8) % 5);
        } else if (p >= 0x96 && p <= 0x98) {
            // Directional tails (loc_15A3C, sonic3k.asm:29603-29646): the angle of Tails' velocity
            // (GetArcTan; $40 when still), inverted facing right or turned half a circle facing
            // left, plus $10, picks one of four 4-frame sets of AniTails_Tail03 ($05-$08) by
            // (angle >> 3) & $C; an angle of $80 or more mirrors the tails both ways.
            int angle = motionX == 0 && motionY == 0 ? 0x40
                    : (int) Math.round(Math.atan2(motionY, motionX) * 128 / Math.PI) & 0xFF;
            int d0 = ((right ? ~angle : angle + 0x80) + 0x10) & 0xFF;
            boolean turned = d0 >= 0x80;
            frame = 5 + (int) ((tick / 4) % 4) + ((d0 >> 3) & 0xC);
            tailStyle = style.withFlipX(turned != !right).withFlipY(turned);
        } else if (p >= 0xBD && p <= 0xC2 || p == 0xCD || p == 0xCE) {
            frame = 0x27 + (int) ((tick / 2) % 2);
        } else if (p == 0x8E || p == 0x8F) {
            frame = 0x1A + (int) ((tick / 3) % 4);
        }
        if (frame < 0) return;
        SceneSprite body = art.costumed("tails", p, "tails", costume);
        double oy = onFeet ? feet - (body.height() - body.originY()) * scale : center;
        SceneSprite tail = art.costumed("tails_tails", frame, "tails", costume);
        c.draw(tail, (float) x, (float) oy, tailStyle);
    }

    private void drawRobotnik(SceneCanvas c, int p, double x, double feet, int dir, double scale, int costume,
            SceneDraw style, long tick) {
        int head = switch (p) {
            case Roster.EGG_LAUGH -> (tick / 6) % 2 == 0 ? 3 : 0;
            case Roster.EGG_HURT, Roster.EGG_DIZZY -> 2;
            default -> (tick % 120) < 6 ? 1 : 0;
        };
        drawRobotnik(c, p, head, x, feet, dir, scale, costume, style, tick);
    }

    private void drawRobotnik(SceneCanvas c, int p, int head, double x, double feet, int dir, double scale,
            int costume, SceneDraw style, long tick) {
        SceneSprite mobile = art.costumed("ship", 5, "robotnik", costume);
        double bob = Math.sin(tick * 0.09) * 1.5;
        double mobileY = feet - (mobile.height() - mobile.originY()) * scale - 3 * scale + bob * scale;
        SceneSprite headSprite = art.costumed("ship", head, "robotnik", costume);
        c.draw(headSprite, (float) x, (float) (mobileY - 0x1C * scale), style);
        if (p == Roster.EGG_THRUST) {
            SceneSprite flame = art.prop("bigflame" + (tick / 2) % 2);
            c.draw(flame, (float) x, (float) (mobileY + 14 * scale), SceneDraw.plain().withScale((float) scale)
                    .withAlpha(style.tint() >>> 24 == 255 ? 1f : 0.6f));
        }
        c.draw(mobile, (float) x, (float) mobileY, style);
    }

    private void drawEggRobo(SceneCanvas c, int p, double x, double feet, double scale, int costume,
            SceneDraw style, long tick) {
        int legs = 4;
        if (p == Roster.ROBO_WALK) legs = 4 + (int) ((tick / 5) % 3);
        SceneSprite legSprite = art.costumed("eggrobo", legs, "eggrobo", costume);
        double legY = feet - (legSprite.height() - legSprite.originY()) * scale;
        double bodyY = legY - 0x1C * scale;
        // Mirror the whole assembly around its origin, including pose/spin overrides.
        // Obj_EggRobo's children inherit parent render_flags, not logical fighter facing.
        if (p == Roster.ROBO_SPIN && (tick / 3) % 2 == 0) {
            style = style.withFlipX(!style.flipX());
        }
        double m = style.flipX() ? -1 : 1;
        double legX = x + (-0xC) * m * scale;
        double gunDx = -0x1C;
        double bodyDx = 0;
        double legDx = 0;
        switch (p) {
            case Roster.ROBO_AIM -> gunDx = -0x26;
            case Roster.ROBO_PUNCH -> { gunDx = -0x2C; bodyDx = -3; }
            case Roster.ROBO_KICK -> legDx = -10;
            case Roster.ROBO_HURT -> bodyDx = 3;
            default -> { }
        }
        int bodyFrame = p == Roster.ROBO_THRUST ? 3 : 1;
        if (p == Roster.ROBO_THRUST && tick % 2 == 0) bodyFrame = 1;
        SceneSprite gun = art.costumed("eggrobo", 2, "eggrobo", costume);
        SceneSprite body = art.costumed("eggrobo", bodyFrame, "eggrobo", costume);
        c.draw(legSprite, (float) (legX + legDx * m * scale), (float) legY, style);
        c.draw(body, (float) (x + bodyDx * m * scale), (float) bodyY, style);
        c.draw(gun, (float) (x + gunDx * m * scale), (float) (bodyY - 4 * scale), style);
    }
}
