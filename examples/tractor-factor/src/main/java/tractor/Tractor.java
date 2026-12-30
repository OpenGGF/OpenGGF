package tractor;

import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import com.openggf.mods.run.RunHandle;

import static tractor.Pixels.*;

/** One streaming sprite. Roll the tread by distance, run the thoroughly unnecessary machinery by time. */
final class Tractor {
    private final Pixels p = new Pixels(96);
    private final int[] rotated = new int[96 * 96];
    private final SceneSprite picture = new SceneSprite(SceneImage.streaming(96, 96), 48, 48);
    private final Rider driver, looking, startled;
    private final SceneSprite[] parts = new SceneSprite[12];
    final SceneSprite standing, thrown, landing;

    Tractor(SceneSpriteSet sonic, int[] colours) {
        standing = sonic.frame(sonic.animationFrames(5)[0]);
        thrown = sonic.frame(sonic.animationFrames(24)[0]);
        landing = sonic.frame(sonic.animationFrames(26)[0]);
        var line = Pixels.cabPalette(colours);
        driver = Pixels.driver(standing, line);
        looking = Pixels.driver(sonic.frame(sonic.animationFrames(7)[0]), line);
        startled = Pixels.driver(thrown, line);
        for (int i = 0; i < 2; i++) {
            boolean alt = i == 1;
            p.clear();
            cutter(alt, 3);
            parts[i] = p.crop(31, 9, 24, 22);
            p.clear();
            rocket(alt, 2);
            parts[2 + i] = p.crop(-30, -13, 28, 22);
            p.clear();
            mascot(alt, 2);
            parts[4 + i] = p.crop(9, -13, 20, 22);
            p.clear();
            cannon(alt, 6);
            parts[6 + i] = p.crop(-35, -4, 26, 22);
            p.clear();
            rotor(alt, 0);
            parts[8 + i] = p.crop(-8, -37, 40, 22);
            p.clear();
            satellite(alt, 0);
            parts[10 + i] = p.crop(29, -29, 26, 22);
        }
    }

    SceneSprite part(int slot, boolean cover) { return parts[slot * 2 + (cover ? 1 : 0)]; }

    SceneSprite picture() { return picture; }

    void preview(int installed, int guards, int tick, boolean parked, boolean wrecked) {
        chassis(installed, guards, tick, parked ? 0 : tick * 2, wrecked ? null : driver.normal(), !parked, false);
        p.turnInto(picture.image(), rotated, wrecked ? 6 : 0, false, false, wrecked ? 13 : 19);
    }

    // In IceCap the snowboard controller moves the player without changing
    // the floor angle. Face the camera when travelling mostly down the screen.
    enum Bend {
        NORMAL, FRONT, LEFT;

        static Bend downhill(int dx, int dy) {
            if (dy <= 0) return NORMAL;
            if (Math.abs(dx) * 3 <= dy) return FRONT;
            return dx < 0 ? LEFT : NORMAL;
        }
    }

    SceneSprite drive(Garage garage, RunHandle.PlayerMotion m, int tick, int distance, boolean hurt) {
        return drive(garage, m, tick, distance, Bend.NORMAL, hurt);
    }

    SceneSprite drive(Garage garage, RunHandle.PlayerMotion m, int tick, int distance, Bend bend, boolean hurt) {
        int angle = m.angle();
        if (m.airborne() && (angle < 24 || angle > 232)) {
            int pitch = Math.clamp(m.ySpeed() / 210, -9, 9);
            angle += m.facingLeft() ? -pitch : pitch;
        }
        boolean glance = garage.time() >= 16 && garage.time() < Garage.LEAVE;
        var rider = hurt ? startled : glance ? looking : driver;
        boolean dust = !m.airborne() && !m.objectDriven() && Math.abs(m.groundSpeed()) >= 0x300;
        boolean left = m.facingLeft();
        if (bend == Bend.FRONT) {
            // S3K's thrown pose looks straight at the camera, hands in the air.
            front(garage, startled.pose(m.powered()), tick, distance);
            angle = 0;
            left = false;
        } else {
            chassis(garage.installed(), garage.guards(), tick, distance, rider.pose(m.powered()), dust, m.inWater());
            if (garage.nitro.active() && !hurt) nitro(tick, garage.installed() > 0, m.inWater());
            if (bend == Bend.LEFT) {
                left = true;
                angle = -angle;
            }
        }
        p.turnInto(picture.image(), rotated, angle, left, m.reverseGravity(), m.yRadius());
        return picture;
    }

    private void front(Garage garage, SceneSprite rider, int tick, int distance) {
        p.clear();
        int installed = garage.installed(), guards = garage.guards();
        if (installed >= 2) {
            p.line(-20, -10, -13, -3, INK);
            p.line(-20, -9, -13, -2, STEEL);
            rocket((guards & 2) != 0, tick);
        }
        p.ride(rider, 0, -10);
        for (int side = -1; side <= 1; side += 2) {
            int x = 13 * side;
            p.rect(x - 5, -4, 10, 22, INK);
            p.rect(x - 4, -2, 8, 17, TYRE);
            for (int y = (distance & 3); y < 15; y += 4) p.line(x - 3, y, x + 3, y + side, STEEL);
            p.rect(x - 5, -6, 10, 4, INK);
            p.rect(x - 4, -5, 8, 2, RED);
            p.rect(x - 2, -5, 5, 1, GOLD);
        }
        p.rect(11, -19, 4, 15, INK);
        p.rect(12, -18, 2, 14, STEEL);
        p.rect(10, -20, 6, 3, INK);
        p.rect(-11, -5, 22, 20, INK);
        p.rect(-10, -4, 20, 17, RED);
        p.rect(-9, -4, 18, 2, GOLD);
        p.rect(-6, 1, 12, 11, INK);
        for (int j = -5; j < 6; j += 3) p.rect(j, 2, 1, 9, SILVER);
        for (int x = -9; x <= 9; x += 18) {
            p.disc(x, 2, 4, INK);
            p.disc(x, 2, 3, GOLD);
            p.disc(x - 1, 1, 1, WHITE);
            p.rect(x - 3, 10, 7, 10, INK);
            p.rect(x - 1, 11, 3, 7, TYRE);
        }
        if (installed >= 1) {
            p.rect(-2, 9, 4, 9, INK);
            p.rect(-1, 9, 2, 8, STEEL);
            blade((guards & 1) != 0, tick, 0, 16);
        }
        if (installed >= 3) mascot((guards & 4) != 0, tick);
        if (installed >= 4) cannon((guards & 8) != 0, tick);
        if (installed >= 5) rotor((guards & 16) != 0, tick);
        if (installed >= 6) satellite((guards & 32) != 0, tick);
    }

    private void chassis(int installed, int guards, int tick, int distance, SceneSprite rider,
                         boolean speeding, boolean water) {
        p.clear();
        boolean wrecked = rider == null;
        boolean bounce = (distance & 8) != 0 || (tick % 60) >= 55;
        exhaust(tick, speeding, water, wrecked);
        if (!wrecked) {
            if (installed >= 2) rocket((guards & 2) != 0, tick);
            if (installed >= 4) cannon((guards & 8) != 0, tick);
        }
        // Seat, stack, hinged rain cap and the exposed cylinder block.
        p.stamp(-20, -7, "####", "#bb#", "#br#", "#br#", "#br##########", ".#brrrrrrrrr#", "..###########");
        p.rect(14, -17, 5, 15, INK);
        p.rect(15, -16, 3, 12, STEEL);
        p.rect(15, -16, 1, 11, SILVER);
        p.rect(13, -19, 7, 3, INK);
        p.rect(14, -18, 5, 1, SILVER);
        if (bounce) p.line(14, -21, 19, -19, INK);
        p.rect(-16, 0, 36, 12, INK);
        p.rect(-12, 2, 30, 7, WINE);
        p.rect(-8, 4, 23, 5, TYRE);
        for (int i = 2; i <= 9; i += 3) p.rect(i, 5, 1, 3, SILVER);
        if (!wrecked) {
            p.ride(rider, -7, bounce ? -10 : -9);
            p.line(-3, -3, 2, -6, INK);
            p.line(-3, -4, 2, -7, PEACH);
        }
        p.line(4, -8, 8, 1, INK);
        p.line(5, -8, 9, 1, STEEL);
        p.line(2, -6, 6, -10, INK);
        if (!wrecked) {
            p.disc(2, -6, 3, INK);
            p.disc(2, -6, 2, SILVER);
            p.rect(1, -8, 3, 3, WHITE);
        }
        // Long red bonnet, brass trim, chrome grille and one overconfident headlight.
        p.stamp(5, -6,
                "..################..",
                ".#wyyyyyyyyyyyoorr#.",
                "#orrrrrrrrrrrrrrbr#.",
                "#rrrrrrrrrrrrrrrb###",
                "#rrryyyrrrrrrrrb#wy#",
                "#rryyyyyrrrrrrrb#yy#",
                "#rrryyyrrrrrrrrb###.",
                "#oooooooooooooob#sl#",
                "#bbbbbbbbbbbbbbb#dd#",
                ".################sl#",
                "...........#rrrb#dd#",
                "...........#rrrb#sl#",
                "...........#bbb####.",
                "...........########.");
        // Big mudguard and tiny rear light.
        p.stamp(-24, -6,
                "....#################...",
                "..##wyyyyyyyyyyyyyyyr##.",
                ".#orrrrrrrrrrrrrrrrrrrr#",
                "#rrrbbbbbbbbbbbbbbbbbbbr#",
                "#ryb###################b#",
                "###....................#.");
        if (!wrecked) {
            wheel(p, -12, 7, 12, distance);
            wheel(p, 15, 11, 8, distance);
            if (installed >= 1) cutter((guards & 1) != 0, tick);
            if (installed >= 3) mascot((guards & 4) != 0, tick);
            if (installed >= 5) rotor((guards & 16) != 0, tick);
            if (installed >= 6) satellite((guards & 32) != 0, tick);
        } else {
            p.line(-14, -4, -6, 6, INK);
            p.line(-6, 6, -3, -3, INK);
            p.rect(7, -4, 9, 4, TYRE);
            p.line(-14, 10, -21, 14, INK);
        }
    }

    /** The jet bolts to the back axle. Flame, sparks and blade all bank with the tyres. */
    private void nitro(int tick, boolean cutter, boolean water) {
        int phase = tick / 2 & 3;
        int length = 20 - (phase == 1 ? 4 : phase == 3 ? 2 : 0);
        for (int i = 0; i < length; i++) {
            int x = -27 - i;
            // Two tongues of flame flicker around the white-hot core.
            int width = Math.min(5, (length + 1 - i) / 3);
            int y = 7 + (i > 11 ? (phase & 1) * 2 - 1 : 0);
            p.rect(x, y - width - 1, 1, width * 2 + 3, INK);
            p.rect(x, y - width, 1, width * 2 + 1, CYAN);
            if (width > 1) p.rect(x, y - width + 1, 1, width * 2 - 1, water ? SILVER : ORANGE);
            if (width > 2) p.rect(x, y - width + 2, 1, width * 2 - 3, water ? CYAN : GOLD);
            if (i < length - 6) p.rect(x, 6, 1, 3, WHITE);
        }
        for (int i = 0; i < 2; i++) {
            int x = -46 + ((tick * 2 + 5 * i) & 7);
            int y = i == 0 ? 14 : 0;
            p.rect(x, y, 6, 1, CYAN);
            p.rect(x + 5, y, 3, 1, WHITE);
            p.rect(x + 2, i == 0 ? 11 : 3, 7, 1, WHITE);
        }
        p.stamp(-28, 0,
                ".#####...", "#wwlll#..", "#lsddl##.", "#csddls#.", "#csddds#.",
                "#wsddds#.", "#wsddds#.", "#wsddds#.", "#wsddds#.", "#csddds#.",
                "#csddls#.", "#lsddl##.", "#lllll#..", ".#####...");

        // A spring-loaded snowplough slides out past whatever Tails has fitted.
        int blade = cutter ? 35 : 22;
        p.rect(18, 12, blade - 16, 4, INK);
        p.rect(20, 13, blade - 18, 2, STEEL);
        p.rect(21, 13, blade - 19, 1, SILVER);
        p.stamp(blade, -1,
                "....#####..", "...#wwlll#.", "..#lllccs#.", "..#yy#sc#..", ".#yy#dsl#..",
                ".#y#ddsc#..", ".#ddyywc#..", "#ddyy#ws#..", "#dyy#dwc#..", "#yy#ddlc#..",
                "#y#ddyss#..", "#dddyysl#..", ".#dyy#sl#..", ".#yy#dscl#.", "..##dsscl#.",
                "...#slccww#", "...#wwllcc#", "....#sssss#", ".....#####.");
        p.rect(blade + 6, 3 + (tick / 2 & 7), 2, 1, WHITE);
    }

    private void exhaust(int tick, boolean speeding, boolean water, boolean wrecked) {
        int period = wrecked ? 6 : speeding ? 10 : 22;
        for (int age = tick % period; age < 22; age += period) {
            int x = 16 - (speeding ? age : age / 4) + (age / 3 & 1);
            int y = -21 - age;
            int size = 1 + Math.min(age / 3, (22 - age) / 4);
            p.disc(x, y, size, water ? CYAN : wrecked ? TYRE : STEEL);
            p.disc(x, y, size - 1, water ? 0 : wrecked ? STEEL : SILVER);
            p.pixel(x, y - size, WHITE);
            if (size > 2) p.rect(x - 2, y - 2, 2, 1, water ? WHITE : SILVER);
        }
        if (speeding) {
            for (int age = tick % 5; age < 14; age += 5) {
                int x = -22 - 3 * age / 2;
                int y = 17 - age + age * age / 16;
                p.disc(x, y, age < 9 ? 2 : 1, water ? CYAN : PEACH);
                p.pixel(x, y - 1, WHITE);
            }
        }
    }

    static void wheel(Pixels p, int x, int y, int radius, int distance) {
        p.disc(x, y, radius, INK);
        p.disc(x, y, radius - 1, TYRE);
        p.disc(x, y, radius - 3, INK);
        for (int i = 0; i < (radius == 12 ? 12 : 8); i++) {
            double a = (distance / (double) radius) + i * Math.PI * 2 / (radius == 12 ? 12 : 8);
            int tx = x + (int) Math.round((radius - 1) * Math.cos(a));
            int ty = y + (int) Math.round((radius - 1) * Math.sin(a));
            p.rect(tx - 1, ty - 1, 2, 2, INK);
            if (ty < y) p.pixel(tx, ty, STEEL);
        }
        int hub = radius / 2;
        p.disc(x, y, hub, ORANGE);
        p.disc(x, y - 1, hub - 1, GOLD);
        p.disc(x, y, hub - 2, WINE);
        p.disc(x, y, hub - 3, RED);
        for (int i = 0; i < 4; i++) {
            double a = distance / (double) radius + i * Math.PI / 2;
            p.pixel(x + (int) Math.round((hub - 1) * Math.cos(a)),
                    y + (int) Math.round((hub - 1) * Math.sin(a)), WINE);
        }
        p.disc(x, y, 2, INK);
        p.disc(x, y, 1, SILVER);
        p.pixel(x, y - 1, WHITE);
    }

    private void cutter(boolean blender, int tick) {
        p.rect(21, 6, 11, 4, INK);
        p.rect(22, 7, 10, 2, ORANGE);
        blade(blender, tick, 31, 9);
    }

    private void blade(boolean blender, int tick, int cx, int cy) {
        if (blender) {
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + tick * .19;
                int x = cx + (int) Math.round(7 * Math.cos(a)), y = cy + (int) Math.round(7 * Math.sin(a));
                p.disc(x, y, 2, INK);
                p.line(cx, cy, x, y, SILVER);
                p.rect(x - 1, y - 1, 3, 2, GOLD);
            }
            p.disc(cx, cy, 4, INK);
            p.disc(cx, cy, 3, RED);
            p.disc(cx, cy, 1, WHITE);
        } else {
            p.stamp(cx - 8, cy - 5,
                    "..###########...", ".#gyyyyyyyyyy##.", "#gggyyoyyoyyywy#",
                    "#gggggyyyyyyyyyy#", ".#gggoyyoyyoyyo#", "..#gggooooooo##.", "...##########...");
            for (int i = 0; i < 3; i++) p.rect(cx - 2 + i * 3, cy - 4 + ((tick / 3 + i) & 3), 2, 1, WHITE);
        }
    }

    private void rocket(boolean bee, int tick) {
        int len = 4 + tick % 4;
        p.rect(-30, -10, 12, 4, INK);
        p.stamp(-34, -15, "..########.", ".#ssllllls#", "#d######ss#", "#dd####ds#.",
                "#dd####ds#.", ".#sslllls#.", "..#######..");
        if (bee) {
            p.disc(-29, -12, 5, INK);
            p.disc(-29, -12, 4, GOLD);
            p.rect(-31, -15, 2, 7, INK);
            p.rect(-28, -15, 2, 7, INK);
            p.disc(-29, -18 - (tick & 2), 3, CYAN);
            p.rect(-30, -20 - (tick & 2), 2, 2, WHITE);
        } else {
            p.stamp(-34, -19, "....##.....", "..######...", ".#llllls###", "#wwllllls.#",
                    "#lrrrrrrl##", "#lrrrrrrl#.", ".#bbbbbb#..", "..######...");
        }
        p.line(-33, -14, -34 - len, -12, ORANGE);
        p.line(-33, -10, -34 - len, -12, ORANGE);
        p.rect(-34 - len, -13, len + 1, 3, bee ? CYAN : GOLD);
        p.rect(-36, -12, 3, 1, WHITE);
    }

    private void mascot(boolean duck, int tick) {
        p.rect(6, -11, 7, 5, INK);
        if (duck) {
            p.stamp(3, -18, ".....####..", "....#wyyy#.", "....#yy#y##", ".#..#yyy#oo#",
                    "#y###yyyy##", "#yyyyyyyy#.", ".#yoooyy#..", "..######...");
        } else {
            p.disc(9, -14, 5, INK);
            p.disc(9, -14, 4, (tick & 4) == 0 ? CYAN : RED);
            for (int i = -2; i <= 2; i += 2) p.rect(6 + ((tick / 3 + i + 7) % 5), -14 + i, 2, 1, WHITE);
        }
    }

    private void cannon(boolean muck, int tick) {
        int recoil = (tick % 28 < 4) ? 2 : 0;
        p.stamp(-37 + recoil, -6, "####........", "#ll####.....", "#sd#sss###..", "#sd#sssssl##",
                "#sd#ddddddl#", "#sd#####ddl#", "####....####");
        int t = tick % 28;
        if (t <= 10) {
            int y = -4 - t + t * t / 9;
            p.disc(-36 - t, y, 2, muck ? WINE : RED);
            p.pixel(-37 - t, y - 1, muck ? ORANGE : PEACH);
        }
    }

    private void rotor(boolean hen, int tick) {
        p.rect(-19, -33, 3, 29, INK);
        p.rect(-18, -32, 1, 28, SILVER);
        p.rect(-20, -33, 26, 3, INK);
        p.rect(-19, -32, 24, 1, RED);
        if (hen) {
            p.stamp(-15, -42, "........r.r.", ".......#rrr#", "...#..#wwww#.", ".#ww###ww#w##",
                    ".#swwwwwwwyy#", "..#lwwwwww##.", "...#sslllr#..", "....######...");
            int flap = (tick & 4) == 0 ? 3 : -2;
            p.line(-13, -37, -22, -38 + flap, WHITE);
            p.line(-12, -36, -21, -37 + flap, SILVER);
            p.line(-6, -37, 4, -38 + flap, WHITE);
            p.line(-5, -36, 5, -37 + flap, SILVER);
        } else {
            int span = 2 + Math.abs((tick * 3) % 32 - 16);
            p.rect(-9, -39, 3, 7, INK);
            p.rect(-8 - span, -40, span * 2 + 1, 3, INK);
            p.rect(-8 - span, -39, span * 2 + 1, 1, CYAN);
            p.disc(-8, -39, 2, GOLD);
        }
    }

    private void satellite(boolean pig, int tick) {
        double angle = tick * .095;
        int x = (int) Math.round(29 * Math.cos(angle));
        int y = -29 + (int) Math.round(6 * Math.sin(angle));
        p.stamp(x - 7, y - 5, pig
                ? new String[]{"...##.....##..", "..#rp#####pr#.", ".#pppppppppp#.", "#pp#ppppp#ppp#",
                    "#pppprrrrpppp#", ".#ppr#rr#rpp#.", "..#pprrrrpp#..", "...########..."}
                : new String[]{"..y.......y...", ".#y#######y#..", "#wwddwwwwwww#.", "#ww#wwwww#dd#.",
                    "#wwwpppppwww#.", ".#wp#ppp#pw#..", "..#wpppppw#...", "...#######...."});
        int flap = (tick & 4) == 0 ? -3 : 1;
        for (int d : new int[]{-1, 1}) {
            p.line(x + d * 6, y, x + d * 10, y + flap, WHITE);
            p.line(x + d * 6, y + 1, x + d * 9, y + flap + 1, SILVER);
        }
    }
}
