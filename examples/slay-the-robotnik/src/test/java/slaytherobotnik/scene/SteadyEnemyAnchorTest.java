package slaytherobotnik.scene;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.mods.scene.*;
import com.openggf.mods.scene.art.StockSceneArt;
import java.lang.reflect.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import slaytherobotnik.art.Art;
import slaytherobotnik.content.Content;
import slaytherobotnik.core.*;
import slaytherobotnik.run.*;
import slaytherobotnik.ui.*;

/**
 * Enemies whose children blink or orbit (the Big Shaker's rocket flames, the Egg Robo's backpack
 * flame) stay put: only the children move, never the whole composition.
 */
class SteadyEnemyAnchorTest {
    @Test
    void blinkingChildrenDoNotShakeTheBody() {
        Shell shell = shell();
        for (String id : List.of("hcz:big_shaker", "ssz:egg_robo")) {
            Enemy enemy = enemy(id);
            Set<Float> xs = new HashSet<>();
            Set<Float> ys = new HashSet<>();
            Set<Integer> bodyWidths = new HashSet<>();
            for (long tick = 0; tick < 64; tick++) {
                EnemyVisuals.Pose pose = EnemyVisuals.prepare(shell, enemy, 200, 180, tick, 0, 1);
                assertNull(pose.placeholder(), id + " composes from art");
                xs.add(pose.originX());
                bodyWidths.add(pose.box().w());
                if (id.equals("hcz:big_shaker")) ys.add(pose.originY());
            }
            assertEquals(1, xs.size(), id + " origin x across ticks " + xs);
            assertEquals(1, bodyWidths.size(), id + " target box across ticks " + bodyWidths);
            if (id.equals("hcz:big_shaker")) assertEquals(1, ys.size(), "Big Shaker does not bob: " + ys);
        }
    }

    @Test
    void aMonkeyDudeStaysOnItsTrunkAndThrowsItsCoconut() {
        Shell shell = shell();
        Enemy monkey = enemy("aiz:monkey_dude");
        assertTrue(EnemyVisuals.rooted("aiz:monkey_dude"));
        assertFalse(EnemyVisuals.rooted("aiz:rhinobot"));

        EnemyVisuals.Pose rest = EnemyVisuals.prepare(shell, monkey, 200, 180, 0, 0, 1);
        EnemyVisuals.Pose climbing = EnemyVisuals.prepare(shell, monkey, 200, 180, 0, 0, 1, 60, -1);
        assertEquals(rest.originX(), climbing.originX(), "climbing keeps to the trunk");
        assertEquals(rest.originY() - 60, climbing.originY(), 1e-4, "it climbs down from above");
        assertEquals(rest.trunk(), climbing.trunk(), "the trunk stays planted on the ground");

        for (int tick = 0; tick < EnemyVisuals.MONKEY_THROW; tick++) {
            EnemyVisuals.Pose throwing = EnemyVisuals.prepare(shell, monkey, 200, 180, 0, 0, 1, 0, tick);
            assertEquals(rest.originX(), throwing.originX(), "throwing never moves the body, tick " + tick);
            assertEquals(rest.originY(), throwing.originY(), 1e-4, "tick " + tick);
        }
        float[] hanging = EnemyVisuals.monkeyArm(0, -1)[3];
        float[] released = EnemyVisuals.monkeyArm(0, EnemyVisuals.MONKEY_RELEASE)[3];
        float[] back = EnemyVisuals.monkeyArm(0, EnemyVisuals.MONKEY_THROW - 1)[3];
        assertTrue(released[1] < hanging[1] - 8, "the arm whips up to let go: " + released[1] + " vs " + hanging[1]);
        assertEquals(hanging[1], back[1], 1.5, "and falls back to hang");
    }

    private static Enemy enemy(String id) {
        return new Enemy(id, id, 100) {
            @Override
            protected void chooseMove(Combat combat, Rng ai) {
            }

            @Override
            protected void perform(Combat combat, Move move) {
            }
        };
    }

    /** Every ROM frame index draws as a different-sized box, so a blink changes this frame's bounds. */
    private static SceneSpriteSet frames(List<Integer> requested) {
        return proxy(SceneSpriteSet.class, (p, m, a) -> switch (m.getName()) {
            case "frameCount" -> 64;
            case "frame" -> {
                int i = (Integer) a[0];
                if (requested != null) requested.add(i);
                yield new SceneSprite(new SceneImage(8 + i * 3, 8 + i * 2, new int[(8 + i * 3) * (8 + i * 2)]),
                        -(4 + i), -(4 + i));
            }
            case "animationFrames" -> new int[0];
            default -> null;
        });
    }

    @Test
    void pilotsAndCockpitsUseTheSameRomAsTheMachineOnCompatibleLockOns() {
        // The [f2] image differs in three bytes before any of the boss art.
        List<Integer> ship = new ArrayList<>();
        Shell shell = shell("0393b2da57ef0a44730b15c54a51f718e0afa721", ship);
        for (String id : List.of("aiz:flame_craft", "hcz:screw_mobile", "lbz:big_arm",
                "lbz:beam_rocket", "lbz:beam_rocket_core")) {
            ship.clear();
            var pose = EnemyVisuals.prepare(shell, enemy(id), 200, 180, 0, 0, 1);
            assertNull(pose.placeholder(), id);
            int cockpit = switch (id) {
                case "hcz:screw_mobile" -> 5;
                case "lbz:beam_rocket", "lbz:beam_rocket_core" -> 0xC;
                default -> 8;
            };
            assertTrue(ship.containsAll(List.of(0, cockpit)), () -> id + " " + shell.art.failures());
        }
    }

    private static Shell shell() {
        return shell(StockSceneArt.S3K_EGG_ROBO.romSha1(), null);
    }

    private static Shell shell(String sha1, List<Integer> ship) {
        SceneSpriteSet set = frames(null);
        SceneRomArt rom = proxy(SceneRomArt.class, (p, m, a) -> {
            if (m.getName().equals("sprites") && a[0] instanceof RomSpriteRequest request
                    && request.artAddress() == 0x0D771E && request.mappingAddress() == 0x06820C) {
                return frames(ship);
            }
            if (m.getReturnType() == SceneSpriteSet.class) return set;
            if (m.getName().equals("palette")) return new int[(Integer) a[1]];
            if (m.getName().equals("gameId")) return StockSceneArt.S3K_EGG_ROBO.gameId();
            if (m.getName().equals("romSha1")) return sha1;
            if (m.getReturnType() == int.class) return 0;
            if (m.getReturnType() == boolean.class) return false;
            return null;
        });
        SceneArt art = proxy(SceneArt.class, (p, m, a) -> m.getName().equals("rom") ? rom : null);
        SceneStorage storage = proxy(SceneStorage.class, (p, m, a) -> switch (m.getName()) {
            case "read", "readBytes" -> Optional.empty();
            case "write", "writeBytes", "delete" -> true;
            case "list" -> List.of();
            default -> throw new AssertionError(m.getName());
        });
        SceneContext ctx = proxy(SceneContext.class, (p, m, a) -> switch (m.getName()) {
            case "art" -> art;
            case "storage" -> storage;
            case "input" -> LogicalInputSnapshot.neutral();
            case "width" -> 400;
            case "height" -> 224;
            case "ticks" -> 0L;
            case "ownerModId" -> "slay-the-robotnik";
            default -> null;
        });
        try {
            SmallFont font = new SmallFont(SteadyEnemyAnchorTest.class.getResourceAsStream("/art/font.txt").readAllBytes());
            return new Shell(ctx, font, new Art(ctx, new byte[0], new byte[0], new byte[0]), Content.build());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
