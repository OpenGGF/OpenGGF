package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.SpecialStageViewport;
import com.openggf.level.Pattern;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/** Measure the same camera in both directions against the player's own tables and pictures. */
class TestSonic3kSpecialStageWidescreen {
    @Test
    void providerPublishesViewportToItsManagerBeforeRendering() {
        Sonic3kSpecialStageManager manager = new Sonic3kSpecialStageManager();
        Sonic3kSpecialStageProvider provider = new Sonic3kSpecialStageProvider(manager);
        SpecialStageViewport viewport = SpecialStageViewport.fromLogicalWidth(528);
        provider.setSpecialStageViewport(viewport);
        assertSame(viewport, provider.getSpecialStageViewport());
        assertSame(viewport, manager.getSpecialStageViewport());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void projectsEveryPopulatedCellOfAll23PerspectiveTables() throws Exception {
        var data = new Sonic3kSpecialStageDataLoader(TestEnvironment.currentRom());
        var tables = ByteBuffer.wrap(data.getPerspectiveMaps());
        int count = 0, drawable = 0, rounded = 0;
        double sum = 0, worst = 0;
        int inTurn = 0, nearby = 0;
        double turnError = 0, turnWorst = 0, nearError = 0, nearWorst = 0;
        for (int frame = 0; frame < 23; frame++) {
            var camera = S3kSpecialStageBall.perspective(frame);
            tables.position(tables.getInt(4 * frame) - 0xFF0000);
            for (int row = -6; row < 10; row++) for (int col = -8; col < 7; col++) {
                int word = tables.getShort() & 0xFFFF;
                int x = tables.getShort() - 128, y = tables.getShort() - 128;
                if (word == 0) continue;
                var p = camera.project(col, row);
                assertEquals(word, p.word(), "depth at frame " + frame + ", column " + col + ", row " + row);
                assertEquals(y, (int) Math.floor(p.y()));
                if (x != (int) Math.floor(p.x())) {
                    // On the exact centre line the tables use both adjacent columns.
                    assertEquals(159, x);
                    assertEquals(160, p.x(), 1e-9);
                    rounded++;
                }
                double error = Math.hypot(p.x() - (x + .5), p.y() - (y + .5));
                sum += error;
                worst = Math.max(worst, error);
                count++;
                if (word < 24 || word >= 88) continue;
                drawable++;
                if (frame < 16 || x < 0 || x >= 320 || y < 0 || y >= 224) continue;
                // Match the same heading as the table. Between pictures 3D also
                // draws the half step the game omits, in either direction.
                var smooth = S3kSpecialStageBall.at(8 * (frame - 15)).cell(col, row);
                double distance = Math.hypot(smooth.x() - (x + .5), smooth.y() - (y + .5));
                turnError += distance;
                turnWorst = Math.max(turnWorst, distance);
                inTurn++;
                if (row * row + col * col <= 9) {
                    assertEquals(word >> 2, smooth.word() >> 2, "size within three cells of the runner");
                    nearError += distance;
                    nearWorst = Math.max(nearWorst, distance);
                    nearby++;
                }
            }
        }
        assertEquals(306, inTurn);
        assertEquals(92, nearby);
        assertTrue(nearWorst < 3 && turnWorst < 24);
        System.out.printf(Locale.ROOT, "Blue Spheres 3D turns: %d visible centres, mean %.3f, max %.3f dots, "
                + "within three cells %d centres, mean %.3f, max %.3f%n",
                inTurn, turnError / inTurn, turnWorst, nearby, nearError / nearby, nearWorst);
        assertEquals(1588, count);
        assertEquals(972, drawable);
        assertTrue(worst <= Math.sqrt(.5));
        System.out.printf(Locale.ROOT, "Blue Spheres: %d cells (%d drawable), mean %.4f, max %.4f dots to pixel centre, "
                + "%d centre-line ties, all depth words exact%n", count, drawable, sum / count, worst, rounded);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void matchesAllNineFloorMapsAndMeetsBothEdgesAtEveryPaletteStep() throws Exception {
        var data = new Sonic3kSpecialStageDataLoader(TestEnvironment.currentRom());
        var tiles = data.getLayoutArt();
        var maps = ByteBuffer.wrap(data.getLayoutEnigmaMap());
        var palette = ByteBuffer.wrap(data.getStagePalette(0, false));
        int total = 0, worstJoin = 0;
        for (int picture = 0; picture < 9; picture++) {
            var ball = S3kSpecialStageBall.floor(picture);
            int different = 0;
            for (int y = 0; y < 224; y++) for (int x = 0; x < 320; x++) {
                if (pixel(maps, tiles, picture, x, y) != ball.index(x, y)) different++;
            }
            total += different;
            assertTrue(different < 320 * 224 / 100, "map " + picture + " differs at " + different + " pixels");
            for (int side : new int[]{-1, 1}) for (int step = 0; step < 8; step++) {
                int x = side < 0 ? 0 : 319;
                int join = 0;
                for (int y = 0; y < 224; y++) {
                    int inside = pixel(maps, tiles, picture, x, y);
                    int outside = ball.index(x + side, y);
                    if (colour(palette, step, inside) != colour(palette, step, outside)) join++;
                }
                worstJoin = Math.max(worstJoin, join);
                // A sloping checker edge really does change colour from one column to the next.
                assertTrue(join <= 7, "map " + picture + ", step " + step + ", x " + x + " changes at " + join + " lines");
            }
        }
        System.out.printf(Locale.ROOT, "Blue Spheres: %d of %d floor indices differ, up to %d colour changes "
                + "between neighbouring columns at a join%n", total, 320 * 224 * 9, worstJoin);
    }

    private static int pixel(ByteBuffer maps, Pattern[] tiles, int picture, int x, int y) {
        int word = maps.getShort(2 * ((picture * 28 + y / 8) * 40 + x / 8));
        int u = (x & 7) ^ ((word & 0x800) == 0 ? 0 : 7);
        int v = (y & 7) ^ ((word & 0x1000) == 0 ? 0 : 7);
        return tiles[word & 0x7FF].getPixel(u, v);
    }

    private static int colour(ByteBuffer palette, int step, int index) {
        return index == 0 ? -1 : palette.getShort(2 * (index - step));
    }
}
