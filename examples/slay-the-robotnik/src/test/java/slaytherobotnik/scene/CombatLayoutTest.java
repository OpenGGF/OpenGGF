package slaytherobotnik.scene;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.*;
import java.lang.reflect.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import slaytherobotnik.art.Art;
import slaytherobotnik.content.Content;
import slaytherobotnik.core.*;
import slaytherobotnik.run.*;
import slaytherobotnik.ui.*;

class CombatLayoutTest {
    @Test
    void targetingAndDamageAreIndependentOfDrawCadence() throws Exception {
        for (boolean potion : List.of(false,true)) {
            Outcome expected = play(1, 1, potion);
            assertEquals(expected, play(0, 0, potion), "no draws");
            assertEquals(expected, play(5, 1, potion), "sparse draws");
            assertEquals(expected, play(1, 2, potion), "two draws per update");
        }
    }

    private record Outcome(List<Integer> hp, int energy, String phase, boolean pendingChoice,
                           List<String> hand, Properties save) { }

    @Test
    void knucklesCanLandOnEveryBossAndAdvanceThroughTheRoomFades() throws Exception {
        var scene = fixture();
        Shell shell = scene.shell();
        Run run = Run.start(shell.catalog, "knuckles", 7);
        shell.attach(run);
        shell.goNow(new RunScreen());
        run.state().setBoss("aiz:flame_craft");
        for (int act = 1; act <= shell.catalog.actCount(); act++) {
            assertEquals(act, run.state().act());
            assertInstanceOf(StartRoom.class, run.room()).proceed();
            scene.tick(30);

            // Stage only the approach. Leave the last room and select the boss through the map.
            var last = run.map().usedNodes().stream().filter(n -> n.connectsToBoss()).findFirst().orElseThrow();
            run.state().moveTo(last.x(), last.y());
            run.enterRoom(last.room());
            scene.tick(60);
            if (run.room() instanceof RestRoom) {
                scene.accept();
                scene.tick(40);
                scene.accept();
            } else {
                scene.winFight();
                assertInstanceOf(RewardRoom.class, run.room()).proceed();
            }
            scene.tick(30);
            assertTrue(run.bossReachable());
            scene.accept();
            scene.tick(200);
            assertEquals(Run.BOSS_FLOOR, run.state().actFloor());
            assertEquals(run.state().boss(), assertInstanceOf(CombatRoom.class, run.room()).encounterId());
            scene.winFight();
            if (act < shell.catalog.actCount()) {
                assertInstanceOf(RewardRoom.class, run.room()).proceed();
                scene.tick(40);
            }
        }
        assertInstanceOf(VictoryRoom.class, run.room());
    }

    @Test
    void defeatCanFadeFromTheSummaryToTheTitle() throws Exception {
        var scene = fixture();
        Run run = Run.start(scene.shell.catalog, "knuckles", 7);
        scene.shell.attach(run);
        run.enterFight("aiz:flame_craft");
        Combat combat = assertInstanceOf(CombatRoom.class, run.room()).combat();
        scene.shell.goNow(new RunScreen());
        scene.tick(180);
        combat.loseHp(combat.player(), combat.player().hp());
        scene.tick(300);
        assertInstanceOf(GameOverRoom.class, run.room());
        scene.dismissSummary();
    }

    @Test
    void victoryCanFadeFromTheSummaryToTheTitle() throws Exception {
        var scene = fixture();
        Run run = Run.start(scene.shell.catalog, "knuckles", 7);
        scene.shell.attach(run);
        run.enterFight("ssz:mecha_sonic");
        scene.shell.goNow(new RunScreen());
        scene.tick(180);
        scene.winFight();
        assertInstanceOf(VictoryRoom.class, run.room());
        scene.dismissSummary();
        assertEquals(1, scene.shell.profile.get("wins.knuckles"));
    }

    @Test
    void aStarpostWithoutAnEnabledActionCanBeLeftAfterContinue() throws Exception {
        var scene = fixture();
        Run run = Run.start(scene.shell.catalog, "knuckles", 7);
        run.state().obtainRelic("relic:overclocked_engine");
        run.state().obtainRelic("relic:piko_hammer");
        run.skipToMap(4);
        run.travelTo(run.reachableNodes().getFirst());
        Run resumed = SaveCodec.decode(scene.shell.catalog, SaveCodec.encode(run));
        assertNotNull(resumed);
        RestRoom rest = assertInstanceOf(RestRoom.class, resumed.room());
        assertTrue(rest.options().stream().noneMatch(RestOption::enabled));
        scene.shell.attach(resumed);
        scene.shell.goNow(new RunScreen());
        scene.tick(1);
        scene.accept();
        scene.tick(30);
        assertInstanceOf(MapRoom.class, resumed.room());
        assertNull(rest.chosen());
    }

    private record Fixture(Shell shell, SceneCanvas canvas, Set<Integer> keys) {
        void tick(int count) {
            for (int i = 0; i < count; i++) {
                shell.update();
                shell.draw(canvas);
            }
        }

        void accept() {
            keys.add(SceneKeys.ENTER);
            tick(1);
            keys.clear();
        }

        void dismissSummary() {
            tick(120);
            accept();
            assertTrue(shell.transitioning());
            tick(30);
            assertInstanceOf(TitleScreen.class, shell.screen());
            assertNull(shell.run);
        }

        void winFight() {
            Combat combat = assertInstanceOf(CombatRoom.class, shell.run.room()).combat();
            // Shorten combat while keeping phase changes, the victory animation and the exit.
            for (int turn = 0; turn < 5 && !combat.isOver(); turn++) {
                for (Enemy enemy : combat.activeEnemies()) combat.loseHp(enemy, enemy.hp());
                if (!combat.isOver()) combat.endTurn();
                tick(120);
            }
            assertTrue(combat.won());
            tick(180);
        }
    }

    private static Fixture fixture() throws Exception {
        Set<Integer> keys = new HashSet<>();
        SceneArt art = proxy(SceneArt.class, (p, m, a) -> null);
        SceneAudio audio = proxy(SceneAudio.class, (p, m, a) -> null);
        SceneStorage storage = proxy(SceneStorage.class, (p, m, a) -> switch (m.getName()) {
            case "read", "readBytes" -> Optional.empty();
            case "write", "writeBytes", "delete" -> true;
            case "list" -> List.of();
            default -> throw new AssertionError(m.getName());
        });
        ModMessages messages = proxy(ModMessages.class, (p, m, a) -> switch (m.getName()) {
            case "languageTag" -> "en";
            case "has" -> false;
            default -> a != null && a.length > 0 ? String.valueOf(a[0]) : "";
        });
        SceneContext ctx = proxy(SceneContext.class, (p, m, a) -> switch (m.getName()) {
            case "art" -> art;
            case "audio" -> audio;
            case "storage" -> storage;
            case "messages" -> messages;
            case "input" -> LogicalInputSnapshot.neutral();
            case "keyPressed" -> keys.contains(a[0]);
            case "buttonRepeated", "buttonPressed" -> false;
            case "mouse" -> SceneMouse.none();
            case "width" -> 400;
            case "height" -> 224;
            case "ticks" -> 0L;
            case "ownerModId" -> "slay-the-robotnik";
            default -> throw new AssertionError(m.getName());
        });
        SceneCanvas canvas = proxy(SceneCanvas.class, (p, m, a) -> switch (m.getName()) {
            case "width" -> 400;
            case "height" -> 224;
            case "textWidth" -> a != null && a.length > 0 && a[0] != null ? a[0].toString().length() * 6 : 0;
            case "textHeight" -> 10;
            default -> null;
        });
        SmallFont font = new SmallFont(CombatLayoutTest.class.getResourceAsStream("/art/font.txt").readAllBytes());
        Shell shell = new Shell(ctx, font, new Art(ctx, new byte[0], new byte[0], new byte[0]), Content.build());
        return new Fixture(shell, canvas, keys);
    }

    private static Outcome play(int drawEvery, int draws, boolean potion) throws Exception {
        var scene = fixture();
        Shell shell = scene.shell();
        SceneCanvas canvas = scene.canvas();
        shell.attach(Run.start(shell.catalog, "sonic", 7));
        EncounterDef encounter = shell.catalog.encounters(1, EncounterDef.STRONG).stream()
                .filter(e -> e.spawner().spawn(new Rng(1)).size() > 1).findFirst().orElseThrow();
        shell.run.enterFight(encounter.id());
        CombatRoom room = (CombatRoom) shell.run.room();
        CombatView view = new CombatView(shell, room);
        RunScreen screen = new RunScreen();
        screen.enter(shell);
        for (int tick = 0; tick < 300; tick++) {
            shell.ticks++;
            view.update(shell, screen);
            if (drawEvery > 0 && tick % drawEvery == 0) {
                for (int i = 0; i < draws; i++) view.draw(shell, screen, canvas);
            }
        }
        Combat combat = room.combat();
        Card attack = combat.player().hand().stream().filter(c -> CardTarget.needsChoice(c.target())
                && combat.whyUnplayable(c) == null).findFirst().orElseThrow();
        if (potion) {
            assertTrue(shell.run.state().addPotion(shell.catalog.potion("potion:robotnik_monitor")));
            field("targetingPotion").set(view, 0);
        } else field("selected").set(view, attack);
        shell.in.accept = true;
        view.update(shell, screen);
        if (potion) assertNull(shell.run.state().potionAt(0), "target selection uses the monitor");
        else assertFalse(combat.player().hand().contains(attack), "target selection plays the attack");
        shell.in.accept = false;
        Properties save = new Properties();
        save.load(new java.io.StringReader(SaveCodec.encode(shell.run)));
        return new Outcome(combat.enemies().stream().map(Enemy::hp).toList(), combat.player().energy(),
                combat.phase(), combat.hasPendingChoice(), combat.player().hand().stream().map(Card::id).toList(), save);
    }

    private static Field field(String name) throws Exception {
        Field field = CombatView.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }

    @Test
    void victoryAcceptsTheFirstVisibleDismissPrompt() throws Exception {
        var scene = fixture();
        scene.shell.attach(Run.start(scene.shell.catalog, "knuckles", 7));
        var end = new EndView(scene.shell, null, null, 0, true);
        RunScreen screen = new RunScreen();
        for (int i = 0; i < 60; i++) {
            end.update(scene.shell, screen);
            end.draw(scene.shell, screen, scene.canvas);
        }
        scene.shell.in.accept = true;
        end.update(scene.shell, screen);
        assertTrue(scene.shell.transitioning());
    }

    @Test
    @SuppressWarnings("unchecked")
    void attackingStartsAtRestAndReachesFullExtensionHalfwayThrough() throws Exception {
        var scene = fixture();
        Shell shell = scene.shell;
        shell.attach(Run.start(shell.catalog, "sonic", 7));
        shell.run.enterFight("aiz:flame_craft");
        CombatRoom room = (CombatRoom) shell.run.room();
        CombatView view = new CombatView(shell, room);
        RunScreen screen = new RunScreen();
        screen.enter(shell);
        for (int tick = 0; tick < 180; tick++) view.update(shell, screen);
        var lunges = (Map<Creature, Integer>) field("lunge").get(view);
        var shadows = new java.util.ArrayList<Integer>();
        SceneCanvas canvas = proxy(SceneCanvas.class, (p, method, args) -> {
            if (method.getName().equals("fill") && args[2].equals(28) && args[3].equals(3)
                    && args[4].equals(0x50000000)) shadows.add((int) args[0]);
            return method.invoke(scene.canvas, args);
        });
        for (int ticks : new int[]{0, 10, 5}) {
            lunges.put(room.combat().player(), ticks);
            view.draw(shell, screen, canvas);
        }
        assertEquals(3, shadows.size());
        assertEquals(shadows.getFirst(), shadows.get(1));
        assertEquals(shadows.getFirst() + 36, shadows.getLast());
    }

    @Test
    void invalidDebugEncounterLeavesTheCurrentRunAttached() throws Exception {
        var scene = fixture();
        var original = Run.start(scene.shell.catalog, "sonic", 7);
        scene.shell.attach(original);
        var host = new SlayScene(null, null, null, null);
        var field = SlayScene.class.getDeclaredField("shell");
        field.setAccessible(true);
        field.set(host, scene.shell);
        assertFalse(host.debugJump("sonic:7:fight:nope"));
        assertSame(original, host.shell().run);
    }
}
