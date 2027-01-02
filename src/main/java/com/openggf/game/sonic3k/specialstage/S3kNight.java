package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Floats;
import com.openggf.game.specialstage.look.modern.Sparks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageRenderer.TILE_SIZE;

/** Find the points, crosses and two little planets on the ROM's star map. */
final class S3kNight {
    private record Star(double x, double y, double radius, boolean planet, double seed) { }

    private final List<Star> stars = new ArrayList<>();
    private final int width, height;

    S3kNight(LookImage sky) {
        width = sky.width;
        height = sky.height;
        // The larger planet spans four tiles. Follow adjoining dots of either
        // light colour, including diagonals, until the dark sky at entry 40.
        byte[] dots = sky.pixels.clone();
        var todo = new ArrayDeque<Integer>();
        for (int i = 0; i < dots.length; i++) {
            if (dots[i] <= 40) continue;
            todo.add(i);
            dots[i] = 0;
            int left = width, top = height, right = 0, bottom = 0;
            while (!todo.isEmpty()) {
                int at = todo.remove(), x = at % width, y = at / width;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
                for (int row = Math.max(0, y - 1); row <= Math.min(height - 1, y + 1); row++) {
                    for (int col = Math.max(0, x - 1); col <= Math.min(width - 1, x + 1); col++) {
                        int other = row * width + col;
                        if (dots[other] <= 40) continue;
                        dots[other] = 0;
                        todo.add(other);
                    }
                }
            }
            // The crosses are 3, 5 and 7 dots across. Only the planets fill a tile.
            int size = 1 + Math.max(right - left, bottom - top);
            stars.add(new Star((left + right + 1) / 2.0, (top + bottom + 1) / 2.0,
                    size / 2.0, size >= TILE_SIZE, Sparks.random(left, top)));
        }
    }

    /** Invert the same scroll as stars.frag, repeating the plane in both directions. */
    void place(Floats list, S3kLookMotion.View view, LookTarget target) {
        double edge = target.logicalWidth / 2 + 8;
        for (Star star : stars) {
            double y = Math.IEEEremainder(star.y - view.skyY() - 112, height);
            if (Math.abs(y) > 120) continue;
            double x = star.x - 160 + 4 * view.angle();
            double size = star.planet ? star.radius : star.radius + 2;
            for (double at = x - Math.floor((x + edge) / width) * width; at < edge; at += width) {
                list.add(at, y, size, size, star.planet ? 1 : 0, 0.28 + 0.16 * star.radius, 0, star.seed);
            }
        }
    }
}
