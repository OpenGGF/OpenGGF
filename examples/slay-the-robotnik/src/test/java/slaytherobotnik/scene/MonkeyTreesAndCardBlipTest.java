package slaytherobotnik.scene;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.mods.scene.*;
import java.lang.reflect.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import slaytherobotnik.art.Art;
import slaytherobotnik.content.Content;
import slaytherobotnik.core.*;
import slaytherobotnik.run.*;
import slaytherobotnik.ui.*;

/** Monkey Dudes cling to Angel Island's palm trunk; moving along the hand plays the title menu's blip. */
class MonkeyTreesAndCardBlipTest {
    @Test
    void flameCraftUsesBossExplosion() {
        List<Integer> sfx = new ArrayList<>();
        Shell shell = shell(null, sfx);
        shell.attach(Run.start(shell.catalog, "knuckles", 7));
        shell.run.enterFight("aiz:flame_craft");
        CombatRoom room = (CombatRoom) shell.run.room();
        CombatView view = new CombatView(shell, room);
        RunScreen screen = new RunScreen();
        screen.enter(shell);
        Enemy boss = room.combat().activeEnemies().getFirst();
        room.combat().loseHp(boss, boss.hp());
        for (int i = 0; i < 300 && !sfx.contains(Sounds.SFX_PERFECT); i++) {
            shell.ticks++;
            view.update(shell, screen);
        }
        assertTrue(sfx.contains(Sounds.SFX_EXPLODE));
        assertFalse(sfx.contains(Sounds.SFX_BREAK));
    }

    @Test
    void eachMonkeyDudeHangsBesideItsOwnTrunkFromTheAct1Foreground() {
        assertNull(EnemyVisuals.trunk("aiz:rhinobot", 100, 150, 1f), "only Monkey Dudes cling to a trunk");
        for (float scale : new float[] {1f, 0.8f}) {
            EnemyVisuals.Trunk trunk = EnemyVisuals.trunk("aiz:monkey_dude", 100, 150, scale);
            assertEquals(100 + 16 * scale, trunk.centreX(), 1e-4, "an unflipped Monkey Dude is 16 px left of the trunk");

            List<int[]> regions = new ArrayList<>();
            List<float[]> draws = new ArrayList<>();
            SceneImage segment = new SceneImage(16, 8, new int[16 * 8]);
            SceneRomArt rom = proxy(SceneRomArt.class, (p, m, a) -> {
                if (!m.getName().equals("levelForeground")) throw new AssertionError(m.getName());
                regions.add(new int[] {(int) a[0], (int) a[1], (int) a[2], (int) a[3], (int) a[4], (int) a[5]});
                return segment;
            });
            SceneCanvas canvas = proxy(SceneCanvas.class, (p, m, a) -> {
                if (m.getName().equals("draw") && a.length == 4) {
                    assertSame(segment, a[0]);
                    draws.add(new float[] {(float) a[1], (float) a[2], ((SceneDraw) a[3]).scaleX()});
                } else if (!m.getName().equals("width") && !m.getName().equals("height")) {
                    throw new AssertionError(m.getName());
                }
                return m.getReturnType() == int.class ? 224 : null;
            });
            EnemyVisuals.drawTrunk(shell(rom, new ArrayList<>()), canvas, trunk, 1f);

            int[] expected = {0, 0, 0x1840, 0x410, 16, 8};
            assertFalse(regions.isEmpty());
            for (int[] region : regions) assertArrayEquals(expected, region, "AIZ1 trunk at x $1840, y $410");
            assertTrue(draws.size() > 10);
            float step = 8 * scale;
            for (int i = 0; i < draws.size(); i++) {
                float[] d = draws.get(i);
                assertEquals(trunk.centreX() - 8 * scale, d[0], 1e-4, "centred on the trunk");
                assertEquals(150 - step * (i + 1), d[1], 1e-3, "stacked up from the ground without gaps");
                assertEquals(scale, d[2], 1e-4, "scaled with its Monkey Dude");
            }
            assertTrue(draws.getLast()[1] <= 0, "reaches the top of the screen");
        }
    }

    @Test
    void movingAlongTheHandPlaysTheTitleMenuBlipNotTheSlotReels() {
        List<Integer> sfx = new ArrayList<>();
        Shell shell = shell(null, sfx);
        shell.attach(Run.start(shell.catalog, "sonic", 7));
        EncounterDef encounter = shell.catalog.encounters(1, EncounterDef.WEAK).getFirst();
        shell.run.enterFight(encounter.id());
        CombatView view = new CombatView(shell, (CombatRoom) shell.run.room());
        RunScreen screen = new RunScreen();
        screen.enter(shell);
        for (int tick = 0; tick < 300; tick++) {
            shell.ticks++;
            view.update(shell, screen);
        }
        sfx.clear();
        shell.in.right = true;
        view.update(shell, screen);
        assertEquals(List.of(0x5B), sfx, "sfx_Switch, the title menu's cursor tick");
        assertEquals(0x5B, Sounds.SFX_CARD_BLIP);
    }

    private static Shell shell(SceneRomArt rom, List<Integer> sfx) {
        SceneArt art = proxy(SceneArt.class, (p, m, a) -> m.getName().equals("rom") ? rom : null);
        SceneAudio audio = proxy(SceneAudio.class, (p, m, a) -> {
            if (m.getName().equals("playSfx")) sfx.add((Integer) a[0]);
            return m.getReturnType() == boolean.class ? false : null;
        });
        SceneStorage storage = proxy(SceneStorage.class, (p, m, a) -> switch (m.getName()) {
            case "read", "readBytes" -> Optional.empty();
            case "write", "writeBytes", "delete" -> true;
            case "list" -> List.of();
            default -> throw new AssertionError(m.getName());
        });
        SceneContext ctx = proxy(SceneContext.class, (p, m, a) -> switch (m.getName()) {
            case "art" -> art;
            case "audio" -> audio;
            case "storage" -> storage;
            case "input" -> LogicalInputSnapshot.neutral();
            case "width" -> 400;
            case "height" -> 224;
            case "ticks" -> 0L;
            case "ownerModId" -> "slay-the-robotnik";
            default -> throw new AssertionError(m.getName());
        });
        try {
            SmallFont font = new SmallFont(MonkeyTreesAndCardBlipTest.class.getResourceAsStream("/art/font.txt").readAllBytes());
            return new Shell(ctx, font, new Art(ctx, new byte[0], new byte[0], new byte[0]), Content.build());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
