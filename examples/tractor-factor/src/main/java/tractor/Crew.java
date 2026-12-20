package tractor;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;

import java.util.List;

import static tractor.Pixels.*;

/** The flying pit crew. A pilot and inspector in farm overalls cover games without their own art. */
final class Crew {
    private final SceneRomArt donor;
    private final SceneSpriteSet tails;
    private final SceneSpriteSet knuckles;
    private final SceneSpriteSet laugh;
    private final SceneSprite[] pilot = {pilot(0), pilot(1), pilot(2)};
    private final SceneSprite[] foreman = {foreman(0), foreman(1), foreman(2), foreman(3)};
    private final SceneSprite[] salute = new SceneSprite[3];
    private final SceneSprite[] tools = {spanner(0), spanner(1), spanner(2)};
    private final SceneSprite star = star();
    private final boolean third;

    Crew(SceneArt art, List<String> available) {
        SceneRomArt locked = available.contains("s3k") ? art.rom("s3k") : null;
        third = locked != null;
        donor = third ? locked : available.contains("s2") ? art.rom("s2") : null;
        tails = donor == null ? null : donor.character("tails");
        knuckles = third ? locked.character("knuckles") : null;
        // ArtUnc_CutsceneKnux, Map_CutsceneKnux and DPLC_CutsceneKnux. Keep the
        // playable palette through the cut from the attack to his AIZ laugh.
        laugh = third ? locked.sprites(RomSpriteRequest.streamed(0x382DC6, 0x4EE0,
                0x364016, 0x36430E, RomSpriteRequest.DplcLayout.OBJECT, 0),
                locked.characterPalette("knuckles")) : null;
        for (int pose = 0; pose < salute.length; pose++) salute[pose] = salute(pose);
    }

    /** Fly in from the chosen side, tighten two bolts, salute the driver, peel away. */
    void visit(SceneCanvas c, int t, int axleX, int axleY, int side) {
        if (t < 0 || t >= Garage.GONE) return;
        int end = Math.clamp(axleX + side * 43, 29, c.width() - 29);
        int outer = side > 0 ? c.width() + 32 : -32;
        int travel = t < Garage.ARRIVE ? Garage.ARRIVE - t : Math.max(0, t - Garage.LEAVE);
        int length = t < Garage.ARRIVE ? Garage.ARRIVE : Garage.GONE - Garage.LEAVE;
        int x = end + (outer - end) * travel * travel / (length * length);
        int y = Math.clamp(axleY - 40, 55, c.height() - 32)
                - travel * travel / 9 + (int) Math.round(Math.sin(t * .33) * 2);
        boolean leaving = t >= Garage.LEAVE;
        boolean thumbs = t >= Garage.THUMBS - 4 && !leaving;
        boolean flip = leaving ? side < 0 : side > 0;
        var style = SceneDraw.plain().withFlipX(flip);
        if (thumbs) {
            int pose = Math.min(t - Garage.THUMBS, Garage.LEAVE - t - 5);
            int raised = pose < -2 ? 0 : pose < 1 ? 1 : 2;
            y -= raised * 2;
            c.draw(salute[raised], x, y, style);
            if (pose >= 3 && pose <= 7) c.draw(star, x - side * 15, y - (third ? 22 : 17), SceneDraw.plain());
        } else if (tails == null) {
            c.draw(pilot[(t / 2) & 1], x, y, style);
        } else {
            // S2 carries its propeller on frames 94/95. S3&K supplies a separate tail overlay.
            int frame = third ? 160 : 94 + (t / 2 & 1);
            var rotor = donor.characterAccessoryPose("tails", 32, frame, t, flip, 0, 0);
            if (rotor != null) c.draw(rotor.sprite(), x, y,
                    SceneDraw.plain().withFlipX(rotor.flipX()).withFlipY(rotor.flipY()));
            c.draw(tails.frame(frame), x, y, style);
        }
        if (!thumbs && t >= Garage.ARRIVE && t < Garage.THUMBS) {
            int tap = (t - Garage.ARRIVE) % 7;
            int angle = tap < 2 ? 0 : tap < 4 || tap == 6 ? 1 : 2;
            c.draw(tools[angle], x - side * 8, y + 6, style);
        }
        if (t >= Garage.FIT && t < Garage.FIT + 14) {
            sparks(c, axleX + side * 19, axleY - 14, t - Garage.FIT);
        }
    }

    void sparks(SceneCanvas c, int x, int y, int t) {
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            int d = 6 + t * 2 + (i % 2) * 4;
            c.draw(star, x + (int) Math.round(d * Math.cos(a)), y + (int) Math.round(d * Math.sin(a)),
                    SceneDraw.plain().withAlpha(Math.max(0, 1f - t / 15f)));
        }
    }

    void inspect(SceneCanvas c, int x, int y, int sinceHit) {
        if (laugh != null && sinceHit >= 22) {
            int beat = (sinceHit - 22) / 8;
            c.draw(laugh.frame(beat < 2 ? 0x1C + beat : 0x1E + (beat & 1)), x, y, SceneDraw.plain());
        } else if (knuckles != null) {
            int frame = sinceHit < -16 ? 174 : sinceHit < -6 ? 86 : sinceHit < 8 ? 204 : 156;
            c.draw(knuckles.frame(frame), x, y, SceneDraw.plain().withFlipX(frame != 174));
        } else {
            int pose = sinceHit < -16 ? 0 : sinceHit < -6 ? 1 : sinceHit < 8 ? 2 : 3;
            c.draw(foreman[pose], x, y + 1, SceneDraw.plain().withFlipX(true));
        }
    }

    void eject(SceneCanvas c, Tractor tractor, int axle, int floor, int t) {
        int flight = Math.min(36, t);
        int x = axle - 7 - 2 * flight;
        int y = floor - 20 - flight * (36 - flight) / 5;
        c.draw(t < 36 ? tractor.thrown : t < 50 ? tractor.landing : tractor.standing, x, y, SceneDraw.plain());
        if (t > 38 && t < 106) {
            for (int i = 0; i < 3; i++) {
                double a = t * .19 + i * 2 * Math.PI / 3;
                c.draw(star, x + (int) (13 * Math.cos(a)), y - 24 + (int) (4 * Math.sin(a)), SceneDraw.plain());
            }
        }
    }

    /** Replace the leading forearm on the victory pose before mirroring. S2's hop has a
     * lower shoulder and its head sits six pixels left of the mapping origin. */
    private SceneSprite salute(int raised) {
        var p = new Pixels(58);
        boolean uniform = tails == null;
        var body = uniform ? pilot[2] : tails.frame(third ? 166 : 105);
        int shoulder = uniform ? 5 : third ? -2 : 3;
        for (int j = 0; j < body.height(); j++) {
            int y = j - body.originY();
            for (int i = 0; i < body.width(); i++) {
                int x = i - body.originX();
                if (!uniform && !third) x += 6;
                if (third && x >= 6 && y >= -12 && y <= -2) continue;
                if (!third && x >= 6 && y >= 2 && y <= 8) continue;
                p.pixel(x, y, body.image().pixel(i, j));
            }
        }
        int y = shoulder + 1 - 2 * raised;
        for (int i = 0; i <= 5; i++) {
            int ay = shoulder + Math.round((y - shoulder) * i / 5f);
            p.rect(4 + i, ay - 1, 1, 4, WINE);
            p.pixel(4 + i, ay, GOLD);
            p.pixel(4 + i, ay + 1, ORANGE);
        }
        // Three fingertips fold back towards the cuff. Keep the outside of the fist
        // rounded, with the thumb rising from the wrist side of the palm.
        p.stamp(9, y - 5,
                ".....#######.", "....#llwwwww#", "...#wlwwwwww#", ".##wllsslwww#",
                "#ww#llwwwwwl#", "#wl#llsslwwl#", "#wl#lslwwwl#.", ".ss#llsslls#.",
                "....#sssss#..", ".....#####...");
        if (raised == 1) p.stamp(12, y - 7, ".###.", "#www#", "#lww#", "lwwsl");
        if (raised == 2) p.stamp(12, y - 10, ".##..", "#ww#.", "#wwl#", "#wwl#", ".#wl#",
                ".#wl#", "#wwls", "#wwsl");
        var picture = p.sprite();
        if (uniform) return picture;
        // Use the matching game's glove shadows and fur shades on the new pixels.
        int[] palette = donor.characterPalette("tails");
        int[] pixels = picture.image().pixels();
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = switch (pixels[i]) {
                case INK -> palette[third ? 15 : 1];
                case STEEL -> palette[third ? 14 : 9];
                case SILVER -> palette[third ? 13 : 7];
                case WHITE -> palette[third ? 1 : 6];
                case GOLD -> palette[third ? 8 : 14];
                case ORANGE -> palette[third ? 9 : 15];
                case WINE -> palette[11];
                default -> pixels[i];
            };
        }
        return new SceneSprite(new SceneImage(picture.width(), picture.height(), pixels),
                picture.originX(), picture.originY());
    }

    private static SceneSprite star() {
        var p = new Pixels(12);
        p.stamp(-4, -4, "....y....", "....y....", "...ywy...", "..ywwwy..", "yywwwwwyy",
                "..ywwwy..", "...ywy...", "....y....", "....y....");
        return p.sprite();
    }

    private static SceneSprite spanner(int angle) {
        var p = new Pixels(44);
        int x = 16 - angle * 2, y = 4 + 5 * angle;
        for (int i = -2; i <= 1; i++) {
            p.line(1 + i, 0, x + i, y, i == -2 || i == 1 ? INK : i == -1 ? SILVER : STEEL);
        }
        p.stamp(x - 4, y - 3, "..####..", ".#wlls#.", "#wlllls#", "#wlss###",
                "#lls#...", ".#ls#...", "..###...");
        p.stamp(-3, -3, "..####.", ".#wwww#", "#wwwwl#", "#wllls#", ".#wwll#", "..#ss#.", "...##..");
        return p.sprite();
    }

    /** Orange flight overalls for a shed without a character sheet. The two rotors
     * fan out behind the pilot for the victory pose. */
    private static SceneSprite pilot(int pose) {
        var p = new Pixels(56);
        if (pose < 2) {
            int tilt = pose == 0 ? -1 : 1;
            for (int d : new int[]{-1, 1}) {
                for (int i = 0; i <= 21; i++) {
                    int y = -20 + d * tilt * (i / 8);
                    p.rect(d * i, y, 1, 5, INK);
                    if (i != 21) {
                        p.rect(d * i, y + 1, 1, 3, i > 14 ? WHITE : ORANGE);
                        p.pixel(d * i, y + 3, i > 14 ? SILVER : WINE);
                        if (i < 15) p.pixel(d * i, y + 1, GOLD);
                    }
                }
            }
            p.rect(-3, -19, 6, 6, INK);
            p.rect(-2, -18, 4, 5, ORANGE);
        } else {
            p.stamp(-21, 4,
                    ".......###########", ".....##wwoyyyyyyoo#", "...##wwwwoyyooooo#", ".##wwwwwwwooo####.",
                    "#wwwwwwlll###.....", ".#########........");
            p.stamp(-17, 8,
                    "..........######", "........##yyyyoo#", "......##yyyyyoo#", "....##wwyyooo##.",
                    "...#wwwwwwo##...", ".##wwwwwll#.....", "#wwwwlll##......", ".#######........");
        }
        // Offset the boots so both are visible in flight.
        for (int leg = 0; leg < 2; leg++) {
            int x = leg == 0 ? -10 : 0;
            int y = leg == 0 ? pose == 2 ? 10 : 7 + pose : 11;
            p.stamp(x, y, ".###.....", "#llw#....", "#wwww###.", "#rrwwrrr#",
                    "#brwwrrr#", ".#llllll#", "..######.");
        }
        p.stamp(-9, 0,
                "...###########...", "..#oo#wwwww#oo#..", ".#oyy#wwwww#yo#..", "#ooo#u#www#u#oo#.",
                "#ww#auu###uu#ww#.", "#wl#ayuuuuuy#wl#.", ".##nauuuaauu#s#..", "...#nnuaauun##...",
                "....#yoooooy#....", "...#aauuyauu#....", "...#uun##nuu#....", "....##....##.....");
        p.stamp(-13, -17,
                "..##................##...", "..#o##..........####o#...", "..#ypo##..######oyypy#...", "..#ypyy###yyyyyoyyyoy#...",
                "...#oyyyyyyyyyyyyyyo#....", "...#oy##############.....", "...#y#wwccc#d#wwcccl#....", "...#o#caaau#d#caaaul#....",
                "...#o#uuuun###uuuund#....", "..#oo#########d######....", ".#oyyyyyy#wwwyy#wwyyo#...", "...#oyyyy#wwwyyy#wwyo#...",
                "..#oyyyyy#ww#yyw#w#yo#...", ".#ooyyyyy#ww#yw#w##yw##..", "#ooyyywwwwwwwwwwwwww####.", "...#oowwwwwwwwwwwwww###..",
                "..#oowwwwwwww##wwwwww#...", ".#oowwlwwwwwwww###ww#....", "...###slllwwwwwwww##.....", "......####llllllll#......",
                "..........########.......");
        return p.sprite();
    }

    /** Hard hat, work boots, and absolutely no formal inspection training. */
    private static SceneSprite foreman(int pose) {
        var p = new Pixels(60);
        boolean hit = pose == 2;
        int lean = hit ? 4 : pose == 1 ? -2 : 0;
        int y = pose == 1 ? 4 : 0;
        // Boots. The rear foot trails on the way in.
        for (int leg = 0; leg < 2; leg++) {
            int bx = leg == 0 ? -12 : 1;
            int by = leg == 0 && pose == 0 ? 5 : 10;
            p.stamp(bx, by,
                    "...####.....", "..#gggg#....", ".#gggggg#...", ".#yyyyy##...", "#rrwwrrrr##.",
                    "#rrllrrrrrr#", "#bbssbbbbbb#", "#llllllllll#", ".##########.");
        }
        p.stamp(-9, y - 1,
                "...############..", "..#rroyyyyyyorr#.", ".#rroyrrwwrryor#.", "#bboyrrrwwrryobr#",
                "#broyrwwwwwwyorb#", ".#royrbbbbbbbor#.", "..#oyyyyyyyyyyo#.", "...#ooooo#ooooo#.",
                "...#bbbbbybbbb#..", "...#rrrbb#brrr#..", "...#rrrb###brr#..", "....###....###...");
        // Quills, eye ridges and muzzle under the brim.
        p.stamp(lean - 15, y - 14,
                "........############.....", "......##rrrrrrrrrrrr##...", ".....#rrrrrrrroorrrrrr#..", "....#rrrbbbbbbbbbbbbbb#..",
                "...#rrrbbrrrrrrrrrrrrr#..", "...#rrbrrrrbrrrbbrrbr#...", "..#rrbrrrrww#rrr#ww#r#...", "..#rrbrrrwwww#rr#wwwr#...",
                ".#rrbrrrwwwwww##wwwwr#...", ".#rrbrrrwwwww#wwww#wr#...", ".#rbbrrwwwwww#wwww#w###..", "#rrbrrrwwwpppppppppp####.",
                "#rbrrrrpppppppppppppp##..", "#rbrrrbpppppp#####ppp#...", "#bbrrbrrbppppppppppp#....", "#brbbrrrbbpppppppp##.....",
                "#rbbrrrbbb########.......", "#bbrrrbbrb#..............", "#brrrbbrrb#..............", "#brrbbrrb#...............",
                ".###brrb#................", "....####.................");
        p.stamp(lean - 12, y - 20,
                ".......########..........", ".....##yyyooyyy##........", "....#ywyyyooyyyyy#.......", "...#ywwyyyooyyyyyy#......",
                "..#ywwyyyyooyyyyyyo#.....", "..#yyyyyyyooyyyyyyo#.....", ".#oyyyyyyyooyyyyyyoo#....", ".#ooyyyyyyooyyyyyyoo###..",
                "#byooooooooooooooooooyo#.", "#yyyyyyyyyyyyyyyyyyyyyyo#", ".#######################.");
        for (int side : new int[]{-1, 1}) {
            int x = side < 0 ? -14 : hit ? 15 : pose == 1 ? 1 : 6;
            int top = y + (hit && side > 0 ? -3 : pose == 3 && side > 0 ? -2 : 1);
            p.rect(Math.min(x + 4, 1), top + 4, Math.abs(x + 4 - 1) + 1, 4, WINE);
            p.stamp(x, top,
                    "...#...#...", "..#w#.#w#..", ".#wwl#wwl#.", "#wwwwwwwww#",
                    "#wwwwwwwww#", "#wwwwwwwww#", "#lwwwwwwll#", "#llwwlllll#", ".#lssllls#.", "..#######..");
        }
        return p.sprite();
    }
}
