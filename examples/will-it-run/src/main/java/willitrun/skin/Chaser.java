// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.HashMap;
import java.util.Map;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.Player;

/**
 * Sonic seen from behind, where the gun was. He only shows what the player is already doing: he runs as far as the
 * player moved, curls up for as long as a shot lasts, wears the shield that stands for the weapon in hand, and gets
 * dirtier as health runs out.
 */
final class Chaser {
    /** The special stage's running order (byte_91E8, sonic3k.asm) and spin. */
    private final int[] run = {2, 6, 7, 8, 7, 6, 2, 3, 4, 5, 4, 3}, spin = {9, 11, 10, 11};
    private static final int STANDS = 1, STRIDE = 8;
    private static final int STATUS_VIEW = 192;
    private static final double SIZE = 1.5;

    private final Props props;
    private final Colours colours;
    /** Colour numbers, 0 for a hole and one more than the number otherwise. */
    private final Map<Key, Drawing> drawings = new HashMap<>();
    private double travelled, lean;
    private int x, y, tic, diedAt = -1;
    /** Rings that a hit has scattered, thrown as the games throw them, and the hurt that scattered them. */
    private int thrownAt = -LOST, thrown, hurt;
    private static final int LOST = 50, MOST_THROWN = 16;

    private record Key(String choices, double size, int dirt) { }

    private record Drawing(int width, int height, int originX, int originY, short[] pixels) { }

    Chaser(Props props, Colours colours) {
        this.props = props;
        this.colours = colours;
    }

    /** The WAD's own weapon pictures, which he stands in for. */
    static boolean weapon(String lump) {
        return switch (lump.substring(0, Math.min(4, lump.length()))) {
            case "PUNG", "PISG", "PISF", "SHTG", "SHTF", "SHT2", "CHGG", "CHGF", "MISG", "MISF", "SAWG", "PLSG", "PLSF", "BFGG", "BFGF" -> true;
            default -> false;
        };
    }

    void draw(Screen to, int left, int top, int width, int height, Player player, byte[] colormap, int light, int now) {
        double size = SIZE * height / STATUS_VIEW;
        int middle = left + width / 2, floor = top + height - (int) (3 * size);
        int moved = now - tic;
        if (moved < 0 || moved > 35) {
            diedAt = -1;
            thrownAt = -LOST;
            hurt = Integer.MAX_VALUE;
        }
        if (moved != 0) {
            double dx = (player.mo.x - x) / 65536.0, dy = (player.mo.y - y) / 65536.0, far = Math.hypot(dx, dy);
            // A teleporter is not a step.
            if (moved > 0 && far < 64) travelled += far;
            int turn = Math.clamp(-player.cmd.angleturn / 64 + player.cmd.sidemove / 3, -16, 16);
            lean += (turn - lean) * 0.25;
        }
        x = player.mo.x;
        y = player.mo.y;
        tic = now;
        Rect view = new Rect(left, top, left + width, top + height);

        if (player.health <= 0) {
            if (diedAt < 0) diedAt = now;
            // Up at 7 pixels a frame, pulled back by 7/32: the games' own leap off the screen.
            double t = (now - diedAt) * 60 / 35.0;
            Drawing gone = drawing("s3k:sonic:169|s2:sonic:87|s1:sonic:62", 1.6 * size, Scuffs.WORST);
            paint(to, view, gone, middle, (int) (floor - 24 * size + (-7 * t + 0.109375 * t * t) * size), colormap, light);
            return;
        }
        diedAt = -1;
        int pose = player.mo.frame & 0x7fff;
        boolean attacks = pose == 4 || pose == 5, falls = player.mo.z > player.mo.floorz, swaps = player.psprites[0].sy > 40 << 16;
        boolean moves = Math.abs(player.mo.momx) + Math.abs(player.mo.momy) > 0x8000;
        int step = (int) (travelled / STRIDE);
        String figure;
        if (attacks || falls || swaps) {
            int i = now / 2 % 4;
            figure = "s3k:back:" + spin[i] + "|s2:sonic:" + (61 + i) + "|s1:sonic:" + (46 + i);
        } else if (moves) figure = "s3k:back:" + run[step % run.length] + "|s2:sonic:" + (61 + step % 4) + "|s1:sonic:" + (46 + step % 4);
        else figure = "s3k:back:" + STANDS + "|s2:sonic:1|s1:sonic:1";
        if (player.readyweapon == Defs.WP_BFG) figure = "*" + figure;
        // Fading out with the ring of invisibility: seen every other tic.
        int hidden = player.powers[Defs.PW_INVISIBILITY];
        if ((hidden > 4 * 32 || (hidden & 8) != 0) && (now & 1) == 0) return;

        if (player.damagecount > hurt && player.damagecount > 0) {
            thrownAt = now;
            thrown = Math.clamp(player.damagecount, 3, MOST_THROWN);
        }
        hurt = player.damagecount;
        middle += (int) (lean * size);
        int belly = floor - (int) (21 * size);
        String shield = shield(player.readyweapon, attacks, now);
        // The older games' shield is a full disc, so it has to stay behind him.
        boolean covers = attacks && props.get("s3k:back:1") != null;
        if (shield != null && !covers) paint(to, view, shield, size, middle, belly, colormap, 0);
        Drawing sonic = drawing(figure, size, Scuffs.level(player.health));
        paint(to, view, sonic, middle - sonic.width / 2 + sonic.originX, floor - sonic.height + sonic.originY, colormap, light);
        if (shield != null && covers) paint(to, view, shield, 1.25 * size, middle, belly, colormap, 0);
        rings(to, view, size, middle, belly, colormap, now);
    }

    /** Pairs to the left and right, each pair at another angle; gravity takes them below the view. */
    private void rings(Screen to, Rect view, double size, int x, int y, byte[] colormap, int now) {
        double t = (now - thrownAt) * 60 / 35.0;
        if (now - thrownAt >= LOST || t < 0) return;
        for (int i = 0; i < thrown; i++) {
            double angle = Math.toRadians(101.25 + i / 2 * 22.5), speed = i < 8 ? 4 : 2;
            double dx = Math.cos(angle) * speed * (i % 2 == 0 ? 1 : -1), dy = -Math.abs(Math.sin(angle)) * speed;
            paint(to, view, "s3k:ring:" + (now / 2 + i) % 4 + "|s1:ring:" + (now / 2 + i) % 4 + "|s2:monitor:5", size,
                    (int) (x + dx * t * size), (int) (y + (dy * t + 0.046875 * t * t) * size), colormap, 0);
        }
    }

    private static String shield(int weapon, boolean attacks, int now) {
        int turn = now % 9;
        return switch (weapon) {
            case Defs.WP_SHOTGUN, Defs.WP_SUPERSHOTGUN -> "s3k:fire:" + (attacks ? 4 : turn) + "|s2:shield:" + turn % 5 + "|s1:shield:" + (1 + turn % 3);
            case Defs.WP_CHAINGUN -> "s3k:lightning:" + (attacks ? 9 + now % 2 : turn) + "|s2:shield:" + turn % 5 + "|s1:shield:" + (1 + turn % 3);
            case Defs.WP_PLASMA -> "s3k:bubble:" + (attacks ? 9 + now % 2 : 9) + "|s2:shield:" + turn % 5 + "|s1:shield:" + (1 + turn % 3);
            case Defs.WP_BFG -> "s3k:ring:" + (4 + now / 2 % 4) + "|s2:shield:" + turn % 5 + "|s1:shield:" + (1 + turn % 3);
            default -> null;
        };
    }

    private record Rect(int left, int top, int right, int bottom) { }

    private Drawing drawing(String choices, double size, int dirt) {
        return drawings.computeIfAbsent(new Key(choices, size, dirt), k -> {
            boolean gold = choices.startsWith("*");
            Pic pic = props.first((gold ? choices.substring(1) : choices).split("\\|"));
            pic = Scuffs.on(gold ? Faces.gold(pic) : pic, dirt).scaled(size);
            short[] pixels = new short[pic.argb().length];
            for (int i = 0; i < pixels.length; i++) if (Pic.opaque(pic.argb()[i])) pixels[i] = (short) ((colours.index(pic.argb()[i]) & 255) + 1);
            return new Drawing(pic.width(), pic.height(), pic.originX(), pic.originY(), pixels);
        });
    }

    private void paint(Screen to, Rect view, String choices, double size, int x, int y, byte[] colormap, int light) {
        paint(to, view, drawing(choices, size, 0), x, y, colormap, light);
    }

    /** Its origin goes to (x, y). */
    private static void paint(Screen to, Rect view, Drawing d, int x, int y, byte[] colormap, int light) {
        int left = x - d.originX, top = y - d.originY;
        int from = Math.max(left, view.left), until = Math.min(left + d.width, view.right);
        for (int row = Math.max(top, view.top); row < Math.min(top + d.height, view.bottom); row++)
            for (int column = from, i = (row - top) * d.width + from - left; column < until; column++, i++)
                if (d.pixels[i] != 0) to.pixels[row * to.width + column] = colormap[light + d.pixels[i] - 1];
    }
}
