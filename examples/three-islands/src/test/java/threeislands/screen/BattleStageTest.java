package threeislands.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.art.SpriteComposition;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import threeislands.art.Art;
import threeislands.art.EnemyArt;
import threeislands.art.Heroes;
import threeislands.core.EnemyKind;
import threeislands.core.Kinds;
import threeislands.field.BattleArena;
import threeislands.view.Lettering;

/**
 * The battle stage's top line against the player's ROM art: every foe stays inside the
 * 400x224 field between the HUD plates and the party's command plate, and the RINGS label
 * is one word in the counter's two colours.
 */
class BattleStageTest {
    private static final int WIDTH = 400;
    /** Top row of a full party's command plate (BattleScreen.nativePanel). */
    private static final int PANEL_TOP = 224 - (4 * Lettering.MENU_PITCH + 10) - 4;
    /** Where side-on foes stand (BattleScreen.stagePosition): boss battles, then ordinary ones. */
    private static final int[] BOSS_STAGE = {292, 236, 352, 214};
    private static final int[] FOE_STAGE = {232, 280, 328, 366, 204};

    @Test
    void everyFoeFitsBetweenTheHudAndThePartyPanel() {
        try (RomScenes roms = new RomScenes()) {
            Art art = new Art(roms.sceneArt());
            EnemyArt enemies = new EnemyArt(art, new Heroes(art));
            int checked = 0;
            java.util.List<String> outside = new java.util.ArrayList<>();
            for (EnemyKind kind : EnemyKind.values()) {
                if (kind.art.equals("s3k:knuckles")) continue; // drawn as the hero sprite, 40 tall
                String game = kind.art.startsWith("boss:") ? "s3k" : kind.art.substring(0, kind.art.indexOf(':'));
                if (art.rom(game) == null) continue; // that game's ROM was not supplied
                assertTrue(enemies.available(kind), kind + " art decodes");
                int reach = enemies.reach(kind);
                assertTrue(reach > 0, kind + " has a height");
                // Side-on: on the stage's mean floor, the way BattleScreen.place seats it.
                int hover = kind.motion == Kinds.FLY && !kind.boss ? 30 : 0;
                int feet = BattleScreen.foeFeet(BattleArena.FLOOR_ROW - hover, reach);
                if (feet + 6 > PANEL_TOP) outside.add(kind + " health bar at " + (feet + 3) + " meets the party panel");
                float top = Float.MAX_VALUE, left = Float.MAX_VALUE, right = -Float.MAX_VALUE;
                for (int x : kind.boss ? new int[] {BOSS_STAGE[0]} : FOE_STAGE) {
                    for (int t = 0; t < EnemyArt.CYCLE; t++) {
                        SpriteComposition.Bounds b = enemies.bounds(kind, x, feet, t);
                        assertNotNull(b, kind + " places");
                        top = Math.min(top, b.top());
                        left = Math.min(left, b.left());
                        right = Math.max(right, b.right());
                    }
                }
                if (top < BattleScreen.CEILING) outside.add(kind + " top " + top + " (reach " + reach + ")");
                if (left < 0 || right > WIDTH) outside.add(kind + " spans " + left + ".." + right);
                checked++;
            }
            assertTrue(outside.isEmpty(), String.join("; ", outside));
            assertTrue(checked >= 10, "checked " + checked + " foes");
        }
    }

    @Test
    void enemiesKeepStableOriginBaselineAcrossAnimationFrames() {
        try (RomScenes roms = new RomScenes()) {
            Art art = new Art(roms.sceneArt());
            EnemyArt enemies = new EnemyArt(art, new Heroes(art));
            // Flybot767's frame bottoms differ by 8px, Monkey Dude by 8px, Beam Rocket by 16px:
            // pinning originY to the cycle's deepest bottom keeps the body steady instead of
            // pulling the whole sprite down whenever a jet/limb/orb retracts.
            for (EnemyKind kind : new EnemyKind[] {EnemyKind.MONKEY_DUDE, EnemyKind.FLYBOT, EnemyKind.BEAM_ROCKET}) {
                float maxBot = Float.NEGATIVE_INFINITY;
                for (int t = 0; t < EnemyArt.CYCLE; t++) {
                    SpriteComposition.Bounds b = enemies.bounds(kind, 240, 150, t);
                    assertNotNull(b, kind + " bounds");
                    maxBot = Math.max(maxBot, b.bottom());
                }
                assertTrue(maxBot <= 150.01f, kind + " never dips below its floor: " + maxBot);
            }
            // Specifically verify Flybot767's top (body roof) only moves with its smooth +-3px hover
            // sine, not the 8px frame-height jump that per-tick bottom pinning caused.
            float minTop = Float.MAX_VALUE, maxTop = -Float.MAX_VALUE;
            for (int t = 0; t < EnemyArt.CYCLE; t++) {
                SpriteComposition.Bounds b = enemies.bounds(EnemyKind.FLYBOT, 240, 150, t);
                minTop = Math.min(minTop, b.top());
                maxTop = Math.max(maxTop, b.top());
            }
            assertTrue(maxTop - minTop <= 6.5f, "Flybot767 top should only bob +-3px, not jump 8px: " + (maxTop - minTop));
        }
    }

    @Test
    void everyMonitorItemMapsToADistinctNonEggmanNonStaticFrame() {
        for (threeislands.core.Item item : threeislands.core.Item.values()) {
            if (item == threeislands.core.Item.BLUE_SPHERE) {
                assertEquals(-1, item.icon, "Blue Sphere renders as the special-stage sphere");
            } else {
                assertTrue(item.icon >= 4 && item.icon <= 10,
                        item + " icon " + item.icon + " must avoid static (0-2) and Eggman (3)");
            }
        }
    }

    @Test
    void convergenceEngineKeepsItsDomeInTheField() {
        try (RomScenes roms = new RomScenes()) {
            Art art = new Art(roms.sceneArt());
            EnemyArt enemies = new EnemyArt(art, new Heroes(art));
            EnemyKind boss = EnemyKind.CONVERGENCE_ENGINE;
            int feet = BattleScreen.foeFeet(BattleArena.FLOOR_ROW, enemies.reach(boss));
            float top = Float.MAX_VALUE;
            for (int t = 0; t < EnemyArt.CYCLE; t++) top = Math.min(top, enemies.bounds(boss, BOSS_STAGE[0], feet, t).top());
            assertTrue(top >= BattleScreen.CEILING, "the dome's top row " + top + " is below the HUD plates");
            assertEquals(100, boss.scale, "drawn at the ROM's own size");
        }
    }

    @Test
    void ringsLabelIsOneWordInTheCountersTwoColours() {
        try (RomScenes roms = new RomScenes()) {
            Lettering lettering = new Lettering(roms.s3k, roms.s2);
            assertTrue(lettering.labelsReady());
            Map<Long, Integer> pixels = new HashMap<>();
            int[] overdraw = {0};
            SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(SceneCanvas.class.getClassLoader(),
                    new Class<?>[] {SceneCanvas.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "width": return WIDTH;
                            case "height": return 224;
                            case "fill": {
                                int x = (int) args[0], y = (int) args[1], w = (int) args[2], h = (int) args[3];
                                for (int py = y; py < y + h; py++) for (int px = x; px < x + w; px++) {
                                    if (pixels.put(((long) px << 32) | py, (int) args[4]) != null) overdraw[0]++;
                                }
                                return null;
                            }
                            default:
                                if (method.getReturnType() == boolean.class) return false;
                                if (method.getReturnType() == int.class) return 0;
                                return null;
                        }
                    });
            lettering.label(canvas, "RINGS", 0, 0);
            assertFalse(pixels.isEmpty(), "RINGS has ink");
            assertEquals(0, overdraw[0], "every pixel of the word is drawn once");
            int[] colours = lettering.labelColours();
            int face = colours[5], edge = colours[14];
            assertTrue(face != 0 && edge != 0 && face != edge);
            for (int c : pixels.values()) assertTrue(c == face || c == edge, String.format("colour %08X", c));
            assertTrue(pixels.containsValue(face) && pixels.containsValue(edge), "face and edge both show");
            assertTrue(pixels.keySet().stream().allMatch(k -> (int) (k >>> 32) < lettering.labelsWidth("RINGS")),
                    "one word wide");
        }
    }
}
