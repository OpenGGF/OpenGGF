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
    void rivalKnucklesShowsHurtFrameAndKnockbackOnHit() throws Exception {
        try (RomScenes roms = new RomScenes()) {
            assertTrue(EnemyArt.isPlayableSprite(EnemyKind.KNUCKLES_RIVAL));
            assertFalse(EnemyArt.isPlayableSprite(EnemyKind.MOTOBUG));
            assertFalse(EnemyArt.isPlayableSprite(EnemyKind.CONVERGENCE_ENGINE));

            int[] pressedButtons = {0};
            threeislands.Game game = testGame(roms, pressedButtons, null);
            game.progress.join(threeislands.core.HeroId.TAILS);
            for (threeislands.core.Hero hero : game.progress.party()) hero.setLevel(15);

            threeislands.core.Zone zone = threeislands.core.Zone.ANGEL_ISLAND;
            com.openggf.mods.scene.SceneLevelKit kit = game.art.kit(zone);
            assertNotNull(kit, "AIZ kit loads");
            threeislands.field.Stage stage = new threeislands.field.Stage(zone, kit,
                    threeislands.field.Stage.route(zone, kit), game.art.rom(zone.game));
            threeislands.field.Field field = new threeislands.field.Field(zone, null);
            FieldScreen fieldScreen = new FieldScreen(game, stage, field);
            BattleScreen battleScreen = new BattleScreen(game, fieldScreen, field.boss(),
                    java.util.List.of(EnemyKind.KNUCKLES_RIVAL));
            game.swap(battleScreen);

            for (int t = 0; t < 200 && !battleScreen.name().equals("BATTLE_COMMAND"); t++) game.update();
            assertEquals("BATTLE_COMMAND", battleScreen.name());

            com.openggf.mods.scene.SceneSpriteSet knuxSet = game.art.hero("s3k", threeislands.core.HeroId.KNUCKLES);
            assertNotNull(knuxSet);
            com.openggf.mods.scene.SceneSprite idleSprite = knuxSet.frame(knuxSet.animationFrames(5)[0]);
            com.openggf.mods.scene.SceneSprite hurtSprite = knuxSet.frame(knuxSet.animationFrames(0x1A)[0]);
            assertNotNull(idleSprite);
            assertNotNull(hurtSprite);
            assertFalse(idleSprite == hurtSprite, "Knuckles hurt frame must differ from idle frame");

            // Record Knuckles' idle draw position before the attack.
            java.util.List<Object[]> draws = new java.util.ArrayList<>();
            SceneCanvas spy = drawSpy(draws, null, null);
            battleScreen.draw(game, spy);
            float idleX = draws.stream().filter(d -> d[0] == idleSprite).map(d -> (Float) d[1]).findFirst().orElseThrow();
            float idleY = draws.stream().filter(d -> d[0] == idleSprite).map(d -> (Float) d[2]).findFirst().orElseThrow();

            // Sonic attacks Knuckles: Accept (ATTACK) -> Accept (target Knuckles).
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.A;
            game.update();
            assertEquals("BATTLE_TARGET_FOE", battleScreen.name());
            game.update();
            pressedButtons[0] = 0;
            assertEquals("BATTLE_ANIMATE", battleScreen.name());

            // Advance through LUNGE (14 ticks) into HIT (22 ticks) and verify Knuckles shows his
            // ROM hurt sprite with knockback right and upward.
            boolean sawHurtFrame = false;
            boolean sawKnockback = false;
            for (int frame = 0; frame < 36; frame++) {
                draws.clear();
                battleScreen.draw(game, spy);
                for (Object[] d : draws) {
                    if (d[0] == hurtSprite) {
                        sawHurtFrame = true;
                        float hx = (Float) d[1];
                        float hy = (Float) d[2];
                        if (hx > idleX + 3f && hy <= idleY) sawKnockback = true;
                    }
                }
                game.update();
            }
            assertTrue(sawHurtFrame, "rival Knuckles must draw his ROM hurt frame (anim 0x1A) on HIT");
            assertTrue(sawKnockback, "rival Knuckles must show knockback on HIT");
        }
    }

    @Test
    void convergenceEngineStaysVisibleThroughFinishingHitAndPaysRingsAtTally() throws Exception {
        try (RomScenes roms = new RomScenes()) {
            int[] pressedButtons = {0};
            java.util.List<Integer> sfxIds = new java.util.ArrayList<>();
            threeislands.Game game = testGame(roms, pressedButtons, sfxIds);
            game.progress.join(threeislands.core.HeroId.TAILS);
            game.progress.join(threeislands.core.HeroId.KNUCKLES);
            for (threeislands.core.Hero hero : game.progress.party()) hero.setLevel(30);
            for (int i = 0; i < 7; i++) game.progress.addEmerald(i);
            game.progress.addRings(450 - game.progress.rings());
            int ringsBefore = game.progress.rings();
            assertEquals(450, ringsBefore);

            BattleScreen battleScreen = startConvergenceBattle(game);
            for (int t = 0; t < 200 && !battleScreen.name().equals("BATTLE_COMMAND"); t++) game.update();
            assertEquals("BATTLE_COMMAND", battleScreen.name());
            threeislands.core.Combatant boss = battleScreen.battle.foes.get(0);
            boss.hp = 50; // Guaranteed kill from Trinity Rush.

            fireTrinityRush(game, battleScreen, pressedButtons);

            assertEquals("BATTLE_ANIMATE", battleScreen.name());
            assertEquals(threeislands.core.Battle.Phase.VICTORY, battleScreen.battle.phase());
            assertFalse(boss.alive(), "killing blow already resolved in Battle model");
            assertTrue(battleScreen.battle.ringReward() > 0);
            assertEquals(ringsBefore, game.progress.rings(), "rings must not jump when killing blow is submitted");

            java.util.List<Object[]> drawnSprites = new java.util.ArrayList<>();
            java.util.List<int[]> drawnGoldFills = new java.util.ArrayList<>();
            java.util.List<int[]> drawnWhiteFills = new java.util.ArrayList<>();
            SceneCanvas spy = drawSpy(drawnSprites, drawnGoldFills, drawnWhiteFills);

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
                        s -> Math.abs((Float) s[1] - bossX) <= 64 && (Float) s[2] >= bossTop
                                && (Float) s[2] <= bossFeet && ((com.openggf.mods.scene.SceneSprite) s[0]).width() >= 24);
                assertTrue(bossDrawn, "Convergence Engine vanished on finishing-blow frame " + frame);
                if (frame >= 15) {
                    boolean popupOnBoss = drawnGoldFills.stream().anyMatch(
                            f -> Math.abs(f[0] - bossX) <= 24 && f[1] >= bossTop && f[1] <= bossFeet);
                    if (popupOnBoss) sawDamagePopupOnBoss = true;
                }
                assertEquals(ringsBefore, game.progress.rings(), "rings jumped early on finishing-blow frame " + frame);
                game.update();
            }
            assertTrue(sawDamagePopupOnBoss, "damage popup must appear on top of the drawn boss during HIT");

            // Step through the grand finale until Mode.RESULTS opens, verifying phases run in order,
            // explosion tempo rises, peak white flash fires, and Eggman/parts render during breakup.
            java.util.List<BattleScreen.FinalePhase> seenPhases = new java.util.ArrayList<>();
            int slowSfx = 0, fastSfx = 0;
            boolean sawPeakWhiteFlash = false;
            boolean sawBossBursts = false;
            boolean sawBreakupDraw = false;
            sfxIds.clear();
            for (int t = 0; t < 280 && !battleScreen.name().equals("BATTLE_RESULTS"); t++) {
                BattleScreen.FinalePhase phase = battleScreen.finalePhase();
                if (seenPhases.isEmpty() || seenPhases.get(seenPhases.size() - 1) != phase) seenPhases.add(phase);
                if (battleScreen.activeBossBurstCount() > 0) sawBossBursts = true;
                drawnSprites.clear();
                drawnWhiteFills.clear();
                battleScreen.draw(game, spy);
                if (phase == BattleScreen.FinalePhase.PEAK_FLASH && !drawnWhiteFills.isEmpty()) sawPeakWhiteFlash = true;
                if (phase == BattleScreen.FinalePhase.BREAKUP_AND_EJECT && !drawnSprites.isEmpty()) sawBreakupDraw = true;
                assertEquals(ringsBefore, game.progress.rings(), "rings jumped before results tally at tick " + t);
                int beforeSfx = sfxIds.size();
                game.update();
                int addedExplosions = (int) sfxIds.subList(beforeSfx, sfxIds.size()).stream()
                        .filter(id -> id == threeislands.audio.Audio.SFX_EXPLODE
                                || id == threeislands.audio.Audio.SFX_MISSILE_EXPLODE)
                        .count();
                if (phase == BattleScreen.FinalePhase.CHAIN_SLOW) slowSfx += addedExplosions;
                if (phase == BattleScreen.FinalePhase.CHAIN_FAST) fastSfx += addedExplosions;
            }
            assertEquals(java.util.List.of(
                    BattleScreen.FinalePhase.CHAIN_SLOW,
                    BattleScreen.FinalePhase.CHAIN_FAST,
                    BattleScreen.FinalePhase.PEAK_FLASH,
                    BattleScreen.FinalePhase.BREAKUP_AND_EJECT,
                    BattleScreen.FinalePhase.DONE), seenPhases, "finale phases must run in order");
            assertTrue(sawBossBursts, "finale spawns S3K boss explosion bursts");
            assertTrue(fastSfx > slowSfx && slowSfx >= 4,
                    "explosion tempo must rise from CHAIN_SLOW (" + slowSfx + ") to CHAIN_FAST (" + fastSfx + ")");
            assertTrue(sawPeakWhiteFlash, "peak white flash must draw during PEAK_FLASH");
            assertTrue(sawBreakupDraw, "machine parts and escaping Egg Mobile draw during BREAKUP_AND_EJECT");
            assertTrue(sfxIds.contains(threeislands.audio.Audio.SFX_BLAST), "peak blast SFX plays");
            assertTrue(sfxIds.contains(threeislands.audio.Audio.SFX_COLLAPSE), "breakup collapse SFX plays");
            assertTrue(sfxIds.contains(threeislands.audio.Audio.SFX_BOSS_ZOOM), "Eggman escape zoom SFX plays");

            assertEquals("BATTLE_RESULTS", battleScreen.name());
            assertEquals(ringsBefore, game.progress.rings(), "rings wait for the tally to land");

            // Once on RESULTS, the boss must no longer draw.
            drawnSprites.clear();
            battleScreen.draw(game, spy);
            boolean bossStillDrawn = drawnSprites.stream().anyMatch(
                    s -> Math.abs((Float) s[1] - bossX) <= 32 && (Float) s[2] >= bossTop
                            && (Float) s[2] <= bossFeet && ((com.openggf.mods.scene.SceneSprite) s[0]).width() >= 32);
            assertFalse(bossStillDrawn, "boss must be gone once DEFEATED tally opens");

            // Advance until the tally completes and verify rings land with the tally.
            for (int t = 0; t < 160 && !battleScreen.probe().contains("ready"); t++) game.update();
            assertTrue(battleScreen.probe().contains("ready"), "results tally finishes");
            assertTrue(battleScreen.battle.rewardsClaimed());
            assertEquals(ringsBefore + battleScreen.battle.ringReward(), game.progress.rings(),
                    "ring reward lands when the results tally finishes");
        }
    }

    @Test
    void convergenceEngineFinaleIsSkippableWithStartAndStillPaysAtTally() throws Exception {
        try (RomScenes roms = new RomScenes()) {
            int[] pressedButtons = {0};
            threeislands.Game game = testGame(roms, pressedButtons, null);
            game.progress.join(threeislands.core.HeroId.TAILS);
            game.progress.join(threeislands.core.HeroId.KNUCKLES);
            for (threeislands.core.Hero hero : game.progress.party()) hero.setLevel(30);
            for (int i = 0; i < 7; i++) game.progress.addEmerald(i);
            game.progress.addRings(450 - game.progress.rings());
            int ringsBefore = game.progress.rings();

            BattleScreen battleScreen = startConvergenceBattle(game);
            for (int t = 0; t < 200 && !battleScreen.name().equals("BATTLE_COMMAND"); t++) game.update();
            battleScreen.battle.foes.get(0).hp = 50;
            fireTrinityRush(game, battleScreen, pressedButtons);

            // Advance past LUNGE + HIT (36 ticks) into CHAIN_SLOW, then press Start to skip.
            for (int t = 0; t < 48; t++) game.update();
            assertEquals(BattleScreen.FinalePhase.CHAIN_SLOW, battleScreen.finalePhase());
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.START;
            game.update();
            pressedButtons[0] = 0;

            for (int t = 0; t < 20 && !battleScreen.name().equals("BATTLE_RESULTS"); t++) game.update();
            assertEquals("BATTLE_RESULTS", battleScreen.name(), "Start skips straight to DEFEATED tally");
            assertEquals(ringsBefore, game.progress.rings(), "rings still wait for tally after skip");

            for (int t = 0; t < 160 && !battleScreen.probe().contains("ready"); t++) game.update();
            assertTrue(battleScreen.probe().contains("ready"));
            assertEquals(ringsBefore + battleScreen.battle.ringReward(), game.progress.rings());
        }
    }

    @Test
    void convergenceEngineAftershockRunsThroughTallyWithoutFlashesAndStopsAtHandoff() throws Exception {
        try (RomScenes roms = new RomScenes()) {
            int[] pressedButtons = {0};
            java.util.List<Integer> sfxIds = new java.util.ArrayList<>();
            threeislands.Game game = testGame(roms, pressedButtons, sfxIds);
            game.progress.join(threeislands.core.HeroId.TAILS);
            game.progress.join(threeislands.core.HeroId.KNUCKLES);
            for (threeislands.core.Hero hero : game.progress.party()) hero.setLevel(30);
            for (int i = 0; i < 7; i++) game.progress.addEmerald(i);
            game.progress.addRings(450 - game.progress.rings());

            BattleScreen battleScreen = startConvergenceBattle(game);
            for (int t = 0; t < 200 && !battleScreen.name().equals("BATTLE_COMMAND"); t++) game.update();
            battleScreen.battle.foes.get(0).hp = 50;
            fireTrinityRush(game, battleScreen, pressedButtons);

            // Step through LUNGE + HIT + entire finale until VICTORY/RESULTS begins.
            for (int t = 0; t < 300 && !battleScreen.name().equals("BATTLE_RESULTS"); t++) game.update();
            assertEquals("BATTLE_RESULTS", battleScreen.name());
            assertTrue(battleScreen.aftershockActive(), "Death Egg aftershock must stay active into DEFEATED tally");

            // Observe the full tally: continuous 1-2 px world shake, sporadic edge/background boss
            // explosions, periodic rumble/collapse SFX, and ZERO white flashes.
            java.util.List<Object[]> drawnSprites = new java.util.ArrayList<>();
            java.util.List<int[]> whiteFills = new java.util.ArrayList<>();
            SceneCanvas spy = drawSpy(drawnSprites, null, whiteFills);
            sfxIds.clear();
            int ticksWithShake = 0;
            boolean sawAftershockBurst = false;
            for (int t = 0; t < 160 && !battleScreen.probe().contains("ready"); t++) {
                assertTrue(battleScreen.aftershockActive(), "aftershock continues through tally tick " + t);
                int sx = Math.abs(battleScreen.worldShakeX());
                assertTrue(sx >= 1 && sx <= 2, "world shake stays 1-2 px during tally, got " + sx);
                ticksWithShake++;
                if (battleScreen.activeBossBurstCount() > 0) sawAftershockBurst = true;
                whiteFills.clear();
                battleScreen.draw(game, spy);
                assertTrue(whiteFills.isEmpty(), "no white flashes after peak bloom during tally");
                game.update();
            }
            // Hold a few extra frames on the completed tally to guarantee periodic rumble/collapse fires.
            for (int t = 0; t < 40; t++) {
                assertTrue(battleScreen.aftershockActive());
                int sx = Math.abs(battleScreen.worldShakeX());
                assertTrue(sx >= 1 && sx <= 2);
                if (battleScreen.activeBossBurstCount() > 0) sawAftershockBurst = true;
                whiteFills.clear();
                battleScreen.draw(game, spy);
                assertTrue(whiteFills.isEmpty(), "no white flashes while waiting on tally");
                game.update();
            }
            assertTrue(ticksWithShake >= 20);
            assertTrue(sawAftershockBurst, "sporadic boss explosions must run in edges/background during tally");
            boolean sawRumbleOrCollapse = sfxIds.contains(threeislands.audio.Audio.SFX_RUMBLE)
                    || sfxIds.contains(threeislands.audio.Audio.SFX_COLLAPSE);
            assertTrue(sawRumbleOrCollapse, "periodic rumble or collapse SFX must play during tally: " + sfxIds);

            // Press Accept on the completed tally to hand off to the escape cutscene.
            pressedButtons[0] = com.openggf.mods.scene.SceneButtons.A;
            game.update();
            pressedButtons[0] = 0;

            assertEquals("BATTLE_DONE", battleScreen.name(), "battle hands off to escape cutscene");
            assertFalse(battleScreen.aftershockActive(), "aftershock must stop at cutscene handoff");
            assertEquals(0, battleScreen.worldShakeX(), "world shake must stop at cutscene handoff");
            assertEquals(0, battleScreen.activeBossBurstCount(), "aftershock bursts must clear at handoff");

            // Confirm an ordinary boss (e.g. Knuckles rival) never triggers the Death Egg aftershock.
            threeislands.core.Zone aiz = threeislands.core.Zone.ANGEL_ISLAND;
            com.openggf.mods.scene.SceneLevelKit aizKit = game.art.kit(aiz);
            threeislands.field.Stage aizStage = new threeislands.field.Stage(aiz, aizKit,
                    threeislands.field.Stage.route(aiz, aizKit), game.art.rom(aiz.game));
            threeislands.field.Field aizField = new threeislands.field.Field(aiz, null);
            BattleScreen knuxBattle = new BattleScreen(game, new FieldScreen(game, aizStage, aizField),
                    aizField.boss(), java.util.List.of(EnemyKind.KNUCKLES_RIVAL));
            game.swap(knuxBattle);
            knuxBattle.forceVictory(game);
            for (int t = 0; t < 120 && !knuxBattle.name().equals("BATTLE_RESULTS"); t++) game.update();
            assertEquals("BATTLE_RESULTS", knuxBattle.name());
            assertFalse(knuxBattle.aftershockActive(), "non-Convergence Engine battles must not trigger aftershock");
            assertEquals(0, knuxBattle.worldShakeX());
        }
    }

    private static threeislands.Game testGame(RomScenes roms, int[] pressedButtons,
            java.util.List<Integer> sfxLog) throws Exception {
        com.openggf.mods.scene.SceneAudio audio = (com.openggf.mods.scene.SceneAudio) Proxy.newProxyInstance(
                com.openggf.mods.scene.SceneAudio.class.getClassLoader(),
                new Class<?>[] {com.openggf.mods.scene.SceneAudio.class}, (p, m, a) -> {
                    if (sfxLog != null && m.getName().equals("playSfx") && a != null && a.length == 1) {
                        sfxLog.add((Integer) a[0]);
                    }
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
        return new threeislands.Game(ctx,
                BattleStageTest.class.getResourceAsStream("/text/font.txt").readAllBytes(), new byte[0]);
    }

    private static BattleScreen startConvergenceBattle(threeislands.Game game) {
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
        return battleScreen;
    }

    private static void fireTrinityRush(threeislands.Game game, BattleScreen battleScreen, int[] pressedButtons) {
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
    }

    private static SceneCanvas drawSpy(java.util.List<Object[]> spriteDraws,
            java.util.List<int[]> goldFills, java.util.List<int[]> whiteFills) {
        return (SceneCanvas) Proxy.newProxyInstance(SceneCanvas.class.getClassLoader(),
                new Class<?>[] {SceneCanvas.class}, (p, m, a) -> {
                    switch (m.getName()) {
                        case "width": return WIDTH;
                        case "height": return 224;
                        case "draw":
                            if (spriteDraws != null && a.length >= 3
                                    && a[0] instanceof com.openggf.mods.scene.SceneSprite sprite) {
                                spriteDraws.add(new Object[] {sprite,
                                        ((Number) a[1]).floatValue(), ((Number) a[2]).floatValue()});
                            }
                            return null;
                        case "fill":
                            int color = (int) a[4];
                            if (goldFills != null && color == threeislands.view.Ui.GOLD) {
                                goldFills.add(new int[] {(int) a[0], (int) a[1], (int) a[2], (int) a[3]});
                            }
                            if (whiteFills != null && (int) a[2] == WIDTH && (int) a[3] == 224
                                    && (color & 0xFFFFFF) == 0xFFFFFF && (color >>> 24) >= 0x80) {
                                whiteFills.add(new int[] {(int) a[0], (int) a[1], (int) a[2], (int) a[3], color});
                            }
                            return null;
                        default:
                            if (m.getReturnType() == boolean.class) return false;
                            if (m.getReturnType() == int.class) return 0;
                            return null;
                    }
                });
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
