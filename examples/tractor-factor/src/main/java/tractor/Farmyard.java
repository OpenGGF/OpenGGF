package tractor;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.ui.MenuTheme;

import static tractor.Pixels.*;

/** A tiled sunset. Everything behind the verge is stationary during the safety inspection. */
final class Farmyard {
    private final SceneSprite skyline = skyline();
    private final SceneSprite barn = barn();
    private final SceneSprite sun = sun();
    private final SceneSprite lane = lane();
    private final SceneSprite cloud = cloud();
    private final SceneSprite[] wheels = new SceneSprite[8];

    Farmyard() {
        for (int i = 0; i < wheels.length; i++) {
            var p = new Pixels(32);
            Tractor.wheel(p, 0, 0, i < 4 ? 12 : 8, i * 2);
            wheels[i] = p.sprite();
        }
    }

    void draw(SceneCanvas c, int floor, int scroll, int tick) {
        int top = floor > 150 ? 0 : MenuTheme.HEADER_H, w = c.width();
        c.clip(0, top, w, floor - top + 10);
        c.fill(0, top, w, floor - top, 0xff7d79e5);
        if (top == 0) {
            c.fill(0, 0, w, 76, 0xff4061ce);
            c.fill(0, 0, w, 46, 0xff2444ad);
            c.fill(0, 0, w, 21, 0xff192e80);
            for (int i = 0; i < w / 24; i++) {
                c.fill((i * 137 + 13) % w, (i * i + 3 * i + 7) % 61, 2, 2, (i + tick / 12) % 5 == 0 ? WHITE : SILVER);
            }
        }
        int[] colours = {0xffaf8fde, 0xffe28ebf, 0xffffa09e, 0xffffbc82, 0xffffdf92};
        for (int i = 0; i < colours.length; i++) {
            int y = floor - 58 + i * 8;
            c.fill(0, y, w, floor - y, colours[i]);
        }
        c.draw(sun, w * 3 / 4, floor - 34, SceneDraw.plain());
        for (int i = 0; i < w / 105 + 2; i++) {
            int x = (i * 119 + 54) - Math.floorMod(tick / 5, 119);
            c.draw(cloud, x, floor - 53, SceneDraw.plain());
            c.draw(cloud, x + 44, floor - 42, SceneDraw.plain().withScale(.5f));
            if (top == 0) c.draw(cloud, x + 26, 81, SceneDraw.plain().withScale(2));
        }
        for (int x = -(scroll / 8 & 255); x < w; x += 256) {
            c.draw(skyline, x + 128, floor, SceneDraw.plain());
        }
        for (int x = 51 - Math.floorMod(scroll / 6, 372); x < w + 42; x += 372) {
            c.draw(barn, x, floor - 17, SceneDraw.plain());
        }
        for (int x = -(scroll & 127); x < w; x += 128) {
            c.draw(lane, x + 64, floor, SceneDraw.plain());
        }
        c.unclip();
    }

    void debris(SceneCanvas c, int x, int floor, int t) {
        for (int i = 0; i < 2; i++) {
            int u = t + i * 3;
            int phase = u % 29;
            int lift = Math.max(0, (phase * (29 - phase) * 3 / 10) >> Math.min(6, u / 29));
            int dx = (i == 0 ? -12 - t * 2 : 15 + t * 3);
            c.draw(wheels[i * 4 + (u & 3)], x + dx, floor - (i == 0 ? 12 : 8) - lift, SceneDraw.plain());
        }
        // Nuts, washers and one extremely expensive spring.
        for (int i = 0; i < 9 && t < 47; i++) {
            int dx = x + (i - 4) * t / 2;
            int dy = floor - 18 - (4 + i % 4) * t + t * t / 6;
            if (dy < floor) {
                c.fill(dx - 1, dy, 4, 4, INK);
                c.fill(dx, dy, 2, 3, i % 2 == 0 ? SILVER : GOLD);
            }
        }
    }

    private static SceneSprite sun() {
        var p = new Pixels(48);
        p.disc(0, 0, 22, 0xffffcc7a);
        p.disc(0, 0, 19, 0xffffec9c);
        p.disc(0, -1, 15, 0xfffff7c7);
        for (int y = 4; y < 16; y += 4) p.rect(-16, y, 32, y / 5 + 1, 0xffffcb75);
        return p.sprite();
    }

    private static SceneSprite cloud() {
        var p = new Pixels(64);
        for (int i = 0; i < 2; i++) {
            int c = i == 0 ? 0xfff4b6bd : 0xffffe4bc;
            p.rect(-24, 1 - i, 47, 3, c);
            p.disc(-10, -i, 5, c);
            p.disc(-2, -i, 8, c);
            p.disc(7, -i, 5, c);
            p.disc(13, -i, 3, c);
            p.rect(-26, 4 - i, 52, 6, 0);
        }
        p.rect(-30, 5, 22, 1, 0xffffddad);
        p.rect(18, 5, 11, 1, 0xffffddad);
        return p.sprite();
    }

    private static SceneSprite skyline() {
        var p = new Pixels(256);
        for (int x = -128; x < 128; x++) {
            double a = x * Math.PI / 128;
            int y = (int) (Math.sin(a * 3) * 4 + Math.sin(a * 5) * 3) - 27;
            p.rect(x, y, 1, -y, 0xff9a629a);
            y = (int) (Math.sin(a * 4) * 3) - 20;
            p.rect(x, y, 1, -y, 0xff584d88);
            int grass = (x * x * 17 & 7) / 2;
            p.rect(x, -17 - grass, 1, 20, 0xff347a62);
            p.rect(x, -16, 1, 16, 0xff7fb936);
            p.rect(x, -13, 1, 12, 0xffefae35);
            if ((x & 15) < 7) p.line(x, -13, x + 8, -3, 0xfffbdb4c);
        }
        for (int i = -116; i < 127; i += 47) {
            p.rect(i, -22, 2, 8, 0xff57446b);
            p.disc(i, -22, 5, 0xff386b57);
            p.disc(i - 1, -24, 4, 0xff51944b);
        }
        return p.sprite();
    }

    private static SceneSprite barn() {
        var p = new Pixels(96);
        p.disc(-19, -23, 7, 0xff54385f);
        p.rect(-26, -23, 15, 24, 0xff54385f);
        p.rect(-24, -23, 11, 23, SILVER);
        p.rect(-23, -23, 4, 23, WHITE);
        for (int y = -20; y < 0; y += 5) p.rect(-24, y, 11, 1, STEEL);
        p.rect(-14, -14, 38, 17, WINE);
        for (int i = -14; i < 8; i += 3) p.rect(i, -14, 2, 17, RED);
        p.rect(-14, -15, 24, 2, WHITE);
        p.rect(-13, -13, 2, 15, WHITE);
        p.rect(7, -13, 2, 15, WHITE);
        p.rect(-8, -9, 12, 12, WINE);
        p.line(-8, -9, 3, 2, WHITE);
        p.line(3, -9, -8, 2, WHITE);
        for (int i = 0; i < 13; i++) {
            p.rect(-3 - i, -27 + i, i * 2 + 18, 2, 0xff473556);
            p.rect(-3 - i, -26 + i, i * 2 + 2, 1, RED);
            p.pixel(-3 - i, -26 + i, WHITE);
            p.pixel(i - 2, -26 + i, WHITE);
        }
        p.rect(-5, -21, 6, 5, WHITE);
        p.rect(-4, -20, 4, 3, WINE);
        return p.sprite();
    }

    private static SceneSprite lane() {
        var p = new Pixels(128);
        for (int i = -64; i < 64; i += 16) {
            p.rect(i, -9, 16, 2, 0xff914738);
            p.rect(i, -10, 16, 1, 0xffffe7a3);
            p.rect(i, -11, 3, 11, 0xff79344b);
            p.rect(i, -12, 2, 11, 0xffffbd65);
            p.rect(i, -5, 16, 5, 0xff418530);
            p.rect(i + 7, -6, 3, 2, 0xffbce748);
            p.rect(i + 6, -4, 7, 1, 0xff85cd35);
            p.rect(i, -2, 16, 2, 0xff85cd35);
            p.rect(i, 0, 16, 10, 0xff874043);
            p.rect(i, 0, 16, 2, 0xfffee37b);
            p.rect(i, 2, 16, 2, 0xffea8039);
            p.rect(i + 2, 4, 5, 2, 0xffc6683b);
            p.rect(i + 9, 6, 5, 2, 0xffb2543c);
            p.rect(i, 9, 16, 1, 0xff3d2148);
        }
        return p.sprite();
    }
}
