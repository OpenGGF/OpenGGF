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
    void convergenceEngineStaysVisibleThroughFinishingHitAndPaysRingsAtTally() throws Exception {
        try (RomScenes roms = new RomScenes()) {
            int[] pressedButtons = {0};
            com.openggf.mods.scene.SceneAudio audio = (com.openggf.mods.scene.SceneAudio) Proxy.newProxyInstance(
                    com.openggf.mods.scene.SceneAudio.class.getClassLoader(),
                    new Class<?>[] {com.openggf.mods.scene.SceneAudio.class}, (p, m, a) -> {
                        if (m.getReturnType() == boolean.class) return false;
                        return null;
                    });
            com.openggf.mods.scene.SceneStorage storage = new com.openggf.mods.scene.SceneStorage() {
                @Override public java.util.Optional<String> read(String name) { return java.util.Optional.empty(); }
                @Override public boolean write(String name, String text) { return true; }
                @Override public boolean delete(String name) { return false; }
                @Override public java.util.List<String> list() { return java.util.List.of(); }
                @Override public java.util.Optional<byte[]> readBytes(String name) { return java.util.Optional.empty(); }
                @Override public boolean writeBytes(String name, byte[] bytes) { return true; }
            };
            com.openggf.mods.ModMessages messages = new com.openggf.mods.ModMessages() {
                @Override public String text(String id) { return id; }
                @Override public String text(String id, Map<String, ?> args) { return id; }
                @Override public String languageTag() { return "en"; }
            };
            com.openggf.mods.scene.SceneContext ctx = (com.openggf.mods.scene.SceneContext) Proxy.newProxyInstance(
                    com.openggf.mods.scene.SceneContext.class.getClassLoader(),
                    new Class<?>[] {com.openggf.mods.scene.SceneContext.class}, (p, m, a) -> switch (m.getName()) {
                        case "art" -> roms.sceneArt();
                        case "audio" -> audio;
                        case "storage" -> storage;
                        case "messages" -> messages;
                        case "mouse" -> com.openggf.mods.scene.SceneMouse.none();
                        case "input" -> com.openggf.control.LogicalInputSnapshot.neutral();
                        case "width" -> WIDTH;
                        case "height" -> 224;
                        case "ownerModId" -> "three-islands";
                        case "buttonPressed", "buttonRepeated" -> (pressedButtons[0] & (int) a[0]) != 0;
                        case "keyPressed", "keyDown", "buttonDown" -> false;
                        default -> null;
                    });
            threeislands.Game game = new threeislands.Game(ctx,
                    BattleStageTest.class.getResourceAsStream("/text/font.txt").readAllBytes(), new byte[0]);
            game.progress.join(threeislands.core.HeroId.TAILS);
            game.progress.join(threeislands.core.HeroId.KNUCKLES);
            for (threeislands.core.Hero hero : game.progress.party()) hero.setLevel(30);
            for (int i = 0; i < 7; i++) game.progress.addEmerald(i);
            game.progress.addRings(450 - game.progress.rings());
            int ringsBefore = game.progress.rings();
            assertEquals(450, ringsBefore);

            threeislands.core.Zone zone = threeislands.core.Zone.DEATH_EGG;
            com.openggf.mods.scene.SceneLevelKit kit = game.art.kit(zone);
            assertNotNull(kit, "DEZ kit loads");
            threeislands.field.Stage stage = new threeislands.field.Stage(zone, kit,
                    threeislands.field.Stage.route(zone, kit), game.art.rom(zone.game));
            threeislands.field.Field field = new threeislands.field.Field(zone, null);
            FieldScreen fieldScreen = new FieldScreen(game, stage, field);
            BattleScreen battleScreen = new BattleScreen(game, fieldScreen, field.boss(),
                    java.util.List.of(EnemyKind.CONVERGENCE_ENGINE));
            game.swap(battleScreen);

            // Advance through opening messages to Sonic's first command turn.
            for (int t = 0; t < 200 && !battleScreen.name().equals("BATTLE_COMMAND"); t++) {
                game.update();
            }
            assertEquals("BATTLE_COMMAND", battleScreen.name());
            threeislands.core.Combatant boss = battleScreen.battle.foes.get(0);
            boss.hp = 50; // Guaranteed kill from Trinity Rush.

            // Select SKILLS -> wrap Up to TRINITY_RUSH -> Accept to fire the killing blow.
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.RIGHT;
            game.update();
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.A;
            game.update();
            assertEquals("BATTLE_SKILL", battleScreen.name());
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.UP;
            game.update();
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.A;
            game.update();
            pressedButtons[0] = 0;

            assertEquals("BATTLE_ANIMATE", battleScreen.name());
            assertEquals(threeislands.core.Battle.Phase.VICTORY, battleScreen.battle.phase());
            assertFalse(boss.alive(), "killing blow already resolved in Battle model");
            assertTrue(battleScreen.battle.ringReward() > 0);
            assertEquals(ringsBefore, game.progress.rings(), "rings must not jump when killing blow is submitted");

            // Track sprites and gold popup fills drawn during LUNGE (14 ticks), HIT (22 ticks), KO (60 ticks) and Victory!
            java.util.List<float[]> drawnSprites = new java.util.ArrayList<>();
            java.util.List<int[]> drawnGoldFills = new java.util.ArrayList<>();
            SceneCanvas spy = (SceneCanvas) Proxy.newProxyInstance(SceneCanvas.class.getClassLoader(),
                    new Class<?>[] {SceneCanvas.class}, (p, m, a) -> {
                        switch (m.getName()) {
                            case "width": return WIDTH;
                            case "height": return 224;
                            case "draw":
                                if (a.length >= 3 && a[0] instanceof com.openggf.mods.scene.SceneSprite sprite) {
                                    float x = ((Number) a[1]).floatValue();
                                    float y = ((Number) a[2]).floatValue();
                                    drawnSprites.add(new float[] {x, y, sprite.width(), sprite.height()});
                                }
                                return null;
                            case "fill":
                                if ((int) a[4] == threeislands.view.Ui.GOLD) {
                                    drawnGoldFills.add(new int[] {(int) a[0], (int) a[1], (int) a[2], (int) a[3]});
                                }
                                return null;
                            default:
                                if (m.getReturnType() == boolean.class) return false;
                                if (m.getReturnType() == int.class) return 0;
                                return null;
                        }
                    });

            int bossX = BOSS_STAGE[0]; // 292
            int bossFeet = BattleScreen.foeFeet(BattleArena.FLOOR_ROW, game.enemies.reach(EnemyKind.CONVERGENCE_ENGINE));
            int bossTop = bossFeet - game.enemies.reach(EnemyKind.CONVERGENCE_ENGINE);

            // During LUNGE (ticks 0..13) and HIT (ticks 14..35), Convergence Engine must stay drawn
            // on every single frame, and RINGS must remain unchanged.
            boolean sawDamagePopupOnBoss = false;
            for (int frame = 0; frame < 36; frame++) {
                drawnSprites.clear();
                drawnGoldFills.clear();
                battleScreen.draw(game, spy);
                boolean bossDrawn = drawnSprites.stream().anyMatch(
                        s -> Math.abs(s[0] - bossX) <= 64 && s[1] >= bossTop && s[1] <= bossFeet && s[2] >= 24);
                assertTrue(bossDrawn, "Convergence Engine vanished on finishing-blow frame " + frame);
                if (frame >= 15) {
                    // Gold Trinity Rush damage digits draw via Lettering.digits() fills near (bossX, bossFeet - 50).
                    boolean popupOnBoss = drawnGoldFills.stream().anyMatch(
                            f -> Math.abs(f[0] - bossX) <= 24 && f[1] >= bossTop && f[1] <= bossFeet);
                    if (popupOnBoss) sawDamagePopupOnBoss = true;
                }
                assertEquals(ringsBefore, game.progress.rings(), "rings jumped early on finishing-blow frame " + frame);
                game.update();
            }
            assertTrue(sawDamagePopupOnBoss, "damage popup must appear on top of the drawn boss during HIT");

            // Continue through KO and "Victory!" until Mode.RESULTS opens.
            for (int t = 0; t < 160 && !battleScreen.name().equals("BATTLE_RESULTS"); t++) {
                assertEquals(ringsBefore, game.progress.rings(), "rings jumped before results tally at tick " + t);
                game.update();
            }
            assertEquals("BATTLE_RESULTS", battleScreen.name());
            assertEquals(ringsBefore, game.progress.rings(), "rings wait for the tally to land");

            // Once the boss's 70-frame KO fade finishes, it must no longer draw on the results screen.
            for (int t = 0; t < 10; t++) game.update();
            drawnSprites.clear();
            battleScreen.draw(game, spy);
            boolean bossStillDrawn = drawnSprites.stream().anyMatch(
                    s -> Math.abs(s[0] - bossX) <= 32 && s[1] >= bossTop && s[1] <= bossFeet && s[2] >= 32);
            assertFalse(bossStillDrawn, "boss must finish fading out after its KO animation");

            // Advance until the tally completes and verifies rings land with the tally.
            for (int t = 0; t < 160 && !battleScreen.probe().contains("ready"); t++) {
                game.update();
            }
            assertTrue(battleScreen.probe().contains("ready"), "results tally finishes");
            assertTrue(battleScreen.battle.rewardsClaimed());
            assertEquals(ringsBefore + battleScreen.battle.ringReward(), game.progress.rings(),
                    "ring reward lands when the results tally finishes");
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
