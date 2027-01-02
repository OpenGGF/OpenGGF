package com.openggf.mods.ui;

import com.openggf.game.AchievementPictures;
import com.openggf.game.GameId;
import com.openggf.game.MenuStyle;
import com.openggf.game.achievements.Achievement;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import com.openggf.mods.scene.art.AnimationSampling;
import com.openggf.mods.scene.art.SpriteAnchors;
import com.openggf.mods.scene.host.SceneDrawOp;
import com.openggf.mods.scene.host.SceneSurface;

import java.util.ArrayList;
import java.util.List;

/** Slay the Robotnik's card approach. Stage the first pose over a backdrop, then paint the foreground. */
final class AchievementCard implements AchievementPictures.Picture {
    private static final int WHITE = 0xFFFFFEDC;
    private static final int INK = 0xFF111639;
    private static final int GOLD = 0xFFFFCC24;
    private static final int BRONZE = 0xFFAE4819;

    // A window into each game's detached stage art. The static planes need a crop. Angel Island
    // exposes its scrolling bands, so use the same windowed parallax preview as a scene card.
    record Setting(int zone, int left, int top, int rewardPose) {
        static Setting forGame(GameId game) {
            return switch (game) {
                case S1 -> new Setting(0, 96, 32, 16);   // Green Hill
                case S2 -> new Setting(1, 64, 112, 16);  // Chemical Plant
                case S3K -> new Setting(0, 0, 296, 16);  // Angel Island
                // The disc's spring opens on a transition frame. Use the leap in Palmtree Panic.
                case SCD -> new Setting(0, 288, 136, 18);
                case STANDALONE -> throw new IllegalArgumentException("No stock achievements for standalone games");
            };
        }

        void draw(SceneCanvas canvas, SceneBackdrop background, int scroll) {
            var image = background.image();
            if (background.bands().size() > 1) {
                canvas.drawBackdrop(background, top, scroll, 0);
            } else {
                int x = Math.clamp(left + scroll / 16, 0, image.width() - WIDTH);
                canvas.drawRegion(image, x, top, WIDTH, HEIGHT, 0, 0, WIDTH, HEIGHT, SceneDraw.plain());
            }
        }
    }

    // Mapping frames differ between games. These are the shared walk, run, wait, look up and spring
    // scripts in animation-families/{s1,s2,s3k,cd}.json, as in Slay's "hero ... anim=" layers.
    private record Recipe(int sky, int horizon, int animation, int x, int y, int scroll) {
        static Recipe forGoal(Setting setting, Achievement goal) {
            return switch (goal) {
                case SHIELD -> new Recipe(0x101258, 0x096D9F, 5, 48, 54, 0);
                case SHOES -> new Recipe(0x731642, 0xF75720, 1, 50, 55, 384);
                case HUNDRED -> new Recipe(0x372060, 0xBD562A, 7, 46, 65, 720);
                case FINISH -> new Recipe(0x083A8E, 0x36C8E0, 0, 42, 56, 1160);
                case BANK -> new Recipe(0x25205B, 0x862CA7, setting.rewardPose, 48, 47, 1440);
            };
        }
    }

    private record Strip(int x, int y, int width, int height, int argb) {}
    private final List<Strip> ink;

    static AchievementCard stage(SceneSurface surface, Setting setting, Achievement goal, SceneSpriteSet set,
                                 SceneBackdrop background) {
        var spec = Recipe.forGoal(setting, goal);
        SceneSprite pose = AnimationSampling.still(set, spec.animation);
        boolean hero = pose != null && pose.width() > 1;
        surface.record(WIDTH, HEIGHT, canvas -> {
            if (hero && background != null) setting.draw(canvas, background, spec.scroll);
            backdrop(canvas, spec, !hero || background == null);
            switch (goal) {
                case SHIELD -> bubble(canvas);
                case SHOES -> streaks(canvas);
                case HUNDRED -> {
                    for (int i = 0; i < 5; i++) ring(canvas, 12 + i * 18, 34 - (2 - Math.abs(2 - i)) * 9, 8);
                }
                case FINISH -> flag(canvas, hero ? 79 : 23);
                case BANK -> {
                    burst(canvas, 49, 48);
                    ring(canvas, 14, 20, 10);
                    ring(canvas, 82, 29, 9);
                }
            }
            if (!hero) {
                symbol(canvas, goal);
            } else {
                int zoom = pose.width() > 47 || pose.height() > 50 ? 1 : 2;
                SpriteAnchors.centre(canvas, pose, spec.x, spec.y, SceneDraw.plain().withScale(zoom));
            }
            switch (goal) {
                case SHIELD -> {
                    shine(canvas, 22, 22, 6);
                    shine(canvas, 82, 77, 4);
                    shine(canvas, 65, 11, 2);
                }
                case SHOES -> {
                    for (int i = 0; i < 4; i++) {
                        canvas.fill(1 + 5 * i, 84 + 5 * i, 13 + i * 2, 2, WHITE);
                        canvas.fill(83 - 2 * i, 9 + 4 * i, 19, 1, GOLD);
                    }
                }
                case HUNDRED -> { shine(canvas, 14, 24, 4); shine(canvas, 78, 18, 3); }
                case FINISH -> ribbon(canvas);
                case BANK -> {
                    ring(canvas, 15, 82, 13);
                    ring(canvas, 77, 89, 15);
                    shine(canvas, 69, 77, 5);
                    shine(canvas, 20, 16, 4);
                }
            }
        });
        return new AchievementCard(surface.recordedFrame());
    }

    private static void backdrop(SceneCanvas c, Recipe r, boolean plain) {
        for (int y = 0; y < HEIGHT; y += 4) {
            int color = plain ? 0xFF000000 : 0xA6000000;
            for (int shift = 0; shift <= 16; shift += 8) {
                int a = (r.sky >> shift) & 255, b = (r.horizon >> shift) & 255;
                color |= (a + (b - a) * y / HEIGHT) << shift;
            }
            c.fill(0, y, WIDTH, 4, color);
        }
        for (int i = 0; i < 24; i++) c.fill(5 + i * 37 % 88, 3 + i * 23 % 89, 1, 1, 0x96FFFFFF);
        if (!plain) return;
        for (int i = 0; i < 12; i++) {
            c.fill(i * 8, 91 + (i % 2) * 8, 8, 8, 0x520D1349);
            c.fill(i * 8, 99 - (i % 2) * 8, 8, 8, 0x290D1349);
        }
    }

    private static void streaks(SceneCanvas c) {
        for (int i = 0; i < 14; i++) {
            int y = 8 + (i * 17 % 92);
            c.fill(0, y, 10 + i * 19 % 50, 1 + i % 3, 0xAAFFAE30);
            c.fill(75 - i, y - 5, 33, 1, 0x88FFFFD2);
        }
        for (int i = 0; i < 25; i++) c.fill(i * 4, 96 - i / 3, 5, 3, 0xB84D102E);
    }

    private static void burst(SceneCanvas c, int x, int y) {
        for (int i = 0; i < 14; i++) {
            double a = Math.PI * i / 7;
            for (int r = 16; r < 62; r += 5) {
                c.fill(x + (int) (Math.cos(a) * r), y + (int) (Math.sin(a) * r), 2, 2, 0x92FFCB67);
            }
        }
    }

    private static void shine(SceneCanvas c, int x, int y, int size) {
        c.fill(x - size, y, size * 2 + 1, 1, WHITE);
        c.fill(x, y - size, 1, size * 2 + 1, WHITE);
        if (size > 3) c.fill(x - 1, y - 1, 3, 3, WHITE);
    }

    private static void bubble(SceneCanvas c) {
        for (int y = -44; y <= 44; y++) {
            int r = (int) Math.sqrt(44 * 44 - y * y);
            c.fill(48 - r, 53 + y, 2 * r + 1, 1, y < -33 || y > 38 ? 0xD7238DFF : 0x99174CBB);
            int w = Math.min(r + 1, 1 + 55 / (r + 3));
            c.fill(48 - r, 53 + y, w, 1, y < -8 ? WHITE : 0xFF5DEFFB);
            c.fill(48 + r + 1 - w, 53 + y, w, 1, y > 6 ? WHITE : 0xFF69EAF9);
            if (y < -20 && y > -39) c.fill(54 - r, 56 + y, 4, 1, 0xFF81EEFF);
        }
    }

    private static void ring(SceneCanvas c, int cx, int cy, int r) {
        int inside = r * 5 / 9;
        for (int y = -r; y <= r; y++) {
            int out = (int) Math.sqrt(r * r - y * y);
            int in = Math.abs(y) > inside ? 0 : (int) Math.sqrt(inside * inside - y * y) + 1;
            int w = out - in + 1;
            for (int x : new int[]{cx - out, cx + in}) {
                c.fill(x, cy + y + 1, w, 1, INK);
                c.fill(x, cy + y, w, 1, y < -r / 2 ? WHITE : y > r / 2 ? BRONZE : GOLD);
                if (w > 2) c.fill(x + w - 2, cy + y, 2, 1, y < r / 3 ? 0xFFFFF47D : 0xFFFF9220);
            }
        }
    }

    private static void flag(SceneCanvas c, int pole) {
        c.fill(pole, 9, 4, 93, INK);
        c.fill(pole, 9, 2, 93, WHITE);
        int left = pole < WIDTH / 2 ? pole + 4 : pole - 42;
        for (int i = 0; i < 6; i++) {
            int y = 9 + (i + 1) % 4;
            for (int j = 0; j < 4; j++) {
                c.fill(left + 7 * i, y + 6 * j, 7, 6, (i + j) % 2 == 0 ? WHITE : INK);
            }
        }
        c.fill(0, 95, WIDTH, 4, 0xFF66E960);
    }

    private static void ribbon(SceneCanvas c) {
        for (int i = 0; i < 12; i++) {
            int y = 60 + i * 2;
            c.fill(i * 8, y, 8, 6, 0xFF971337);
            c.fill(i * 8, y, 8, 4, 0xFFFF4051);
            c.fill(i * 8, y, 8, 1, 0xFFFFC28D);
        }
    }

    /** An achievement can outlive a media path. The same illustration keeps a symbolic centre. */
    private static void symbol(SceneCanvas c, Achievement goal) {
        switch (goal) {
            case SHIELD -> {
                for (int i = 0; i <= 54; i++) {
                    int w = i < 8 ? 4 + 2 * i : i < 31 ? 20 : 20 - (i - 30) * 5 / 6;
                    c.fill(48 - w, 26 + i, 2 * w + 1, 1, INK);
                    if (w >= 3) c.fill(50 - w, 26 + i, 2 * w - 3, 1, 0xFF65ECFF);
                    if (w >= 7 && i > 5) {
                        c.fill(54 - w, 26 + i, w - 6, 1, 0xFF208FDD);
                        c.fill(48, 26 + i, w - 5, 1, 0xFF2935A1);
                    }
                }
                shine(c, 48, 49, 10);
            }
            case SHOES -> {
                c.fill(32, 43, 26, 20, WHITE);
                c.fill(29, 49, 32, 19, 0xFFE42F3E);
                c.fill(48, 55, 22, 13, 0xFFEC3D44);
                c.fill(68, 60, 6, 8, 0xFFFC5D46);
                c.fill(44, 49, 8, 15, WHITE);
                c.fill(41, 52, 14, 8, GOLD);
                c.fill(28, 65, 47, 5, WHITE);
                c.fill(28, 70, 47, 3, INK);
            }
            case HUNDRED -> { ring(c, 48, 65, 25); shine(c, 31, 45, 5); }
            case FINISH -> shine(c, 50, 46, 8);
            case BANK -> {
                ring(c, 46, 46, 26);
                shine(c, 26, 26, 6);
            }
        }
    }

    /** Emit the ordered scene through the menu's existing batch. The scene uses integer-scale
     * poses, background regions and solid effects. Clip once and combine adjacent sprite pixels once. */
    private AchievementCard(List<SceneDrawOp> frame) {
        var spans = new ArrayList<Strip>();
        for (var op : frame) {
            int x = Math.round(op.x0()), y = Math.round(op.y0());
            var image = op.image();
            if (image == null) {
                add(spans, x, y, Math.round(op.x1() - op.x0()), Math.round(op.y1() - op.y0()), op.tint());
                continue;
            }
            int u = Math.round(op.u0()), v = Math.round(op.v0()), end = Math.round(op.u1());
            int scale = Math.round((op.x1() - op.x0()) / (end - u));
            for (int row = v; row < op.v1(); row++) {
                for (int from = u; from < end;) {
                    int color = image.pixel(from, row);
                    int to = from + 1;
                    while (to < end && image.pixel(to, row) == color) to++;
                    if ((color >>> 24) != 0) {
                        add(spans, x + scale * (from - u), y + scale * (row - v), (to - from) * scale, scale, color);
                    }
                    from = to;
                }
            }
        }
        ink = List.copyOf(spans);
    }

    private static void add(List<Strip> spans, int x, int y, int w, int h, int color) {
        int left = Math.max(0, x), top = Math.max(0, y);
        int right = Math.min(WIDTH, x + w), bottom = Math.min(HEIGHT, y + h);
        if (right > left && bottom > top) spans.add(new Strip(left, top, right - left, bottom - top, color));
    }

    @Override public void draw(PixelFont font, int left, int top) {
        for (var s : ink) {
            int c = s.argb;
            MenuStyle.fill(font, left + s.x, top + s.y, s.width, s.height,
                    (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
        }
    }
}
