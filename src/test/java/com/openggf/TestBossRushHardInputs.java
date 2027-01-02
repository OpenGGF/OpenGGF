package com.openggf;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.GameServices;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Replay the Hard Boss Rush controller proofs from #1608 through the real hosted scene.
 * The input files in /inputs/bossrush contain D-pad and jump holds starting at launch.
 * Use -Dopenggf.test.allBossRushInputs=true for every runner, fight and width,
 * plus one complete 320-pixel run per cartridge.
 */
class TestBossRushHardInputs extends BossRushSceneFixture {
    private record Run(String runner, String unit, int width) { }
    private record Hold(String buttons, int ticks) { }
    private record Recording(Run run, List<Hold> holds) {
        @Override public String toString() { return run.runner + " " + run.unit + " " + run.width; }
    }

    private static int button(int letter) {
        return switch (letter) {
            case 'U' -> GLFW_GAMEPAD_BUTTON_DPAD_UP;
            case 'D' -> GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
            case 'L' -> GLFW_GAMEPAD_BUTTON_DPAD_LEFT;
            case 'R' -> GLFW_GAMEPAD_BUTTON_DPAD_RIGHT;
            case 'J' -> GLFW_GAMEPAD_BUTTON_X;
            default -> throw new IllegalArgumentException("Unknown controller button " + (char) letter);
        };
    }

    private static List<Recording> recordings(String game) throws IOException {
        String text;
        try (var file = TestBossRushHardInputs.class.getResourceAsStream("/inputs/bossrush/hard-" + game + ".txt")) {
            assertNotNull(file, game);
            text = new String(file.readAllBytes(), StandardCharsets.UTF_8);
        }
        var recordings = new ArrayList<Recording>();
        for (String line : text.replaceAll("\\R[ \\t]+", " ").lines().toList()) {
            if (line.isBlank() || line.startsWith("#")) continue;
            var fields = line.split(" ", 4);
            var holds = new ArrayList<Hold>();
            for (String pair : fields[3].split(" ")) {
                var hold = pair.split(":");
                String buttons = hold[0].equals("-") ? "" : hold[0];
                assertTrue(buttons.matches("[UD]?[LR]?J?"), pair);
                int ticks = Integer.parseInt(hold[1]);
                assertTrue(ticks > 0, pair);
                holds.add(new Hold(buttons, ticks));
            }
            for (String width : fields[2].split(",")) {
                recordings.add(new Recording(new Run(fields[0], fields[1], Integer.parseInt(width)), holds));
            }
        }
        return recordings;
    }

    @Test
    void everyCustomUnitHasOneRecordingPerRunnerAndWidth() throws IOException {
        for (String game : List.of("s1", "s2", "s3k")) {
            var missing = new HashSet<Run>();
            for (String runner : List.of("sonic", "tails", "knuckles")) {
                for (String unit : BossRushTestDriver.customUnits(game, runner)) {
                    for (int width : List.of(320, 496, 800)) missing.add(new Run(runner, unit, width));
                }
            }
            for (var recording : recordings(game)) {
                assertTrue(missing.remove(recording.run), () -> "Duplicate or invalid " + recording);
            }
            assertTrue(missing.isEmpty(), () -> "Missing " + missing);
            // Check the full route against the current catalogue even on ROM-free CI.
            circuit(game);
        }
    }

    private static Stream<Recording> select(String game, Run... regular) throws IOException {
        var selected = Set.of(regular);
        return recordings(game).stream().filter(recording -> Boolean.getBoolean("openggf.test.allBossRushInputs")
                || selected.contains(recording.run));
    }

    private static Recording circuit(String game) throws IOException {
        var circuit = recordings(game + "-full");
        var all = String.join("+", BossRushTestDriver.customUnits(game, "sonic"));
        assertEquals(List.of(new Run("sonic", all, 320)), circuit.stream().map(Recording::run).toList());
        return circuit.getFirst();
    }

    private static Stream<Recording> withCircuit(String game, Run... regular) throws IOException {
        var units = select(game, regular);
        if (!Boolean.getBoolean("openggf.test.allBossRushInputs")) return units;
        return Stream.concat(units, Stream.of(circuit(game)));
    }

    static Stream<Recording> firstGame() throws IOException {
        return withCircuit("s1", new Run("sonic", "GHZ", 800), new Run("sonic", "SBZ", 800),
                new Run("sonic", "FZ", 800));
    }

    static Stream<Recording> transfers() throws IOException {
        return select("s1-crossing", new Run("sonic", "LZ+SBZ+FZ", 800));
    }

    static Stream<Recording> secondGame() throws IOException {
        return withCircuit("s2", new Run("sonic", "CPZ", 320), new Run("tails", "DEZ1+DEZ2", 496));
    }

    static Stream<Recording> thirdGame() throws IOException {
        return withCircuit("s3k", new Run("knuckles", "AIZ1K", 320), new Run("tails", "AIZ2", 800),
                new Run("sonic", "FBZ2+HANG", 800), new Run("sonic", "GIANT+CHASE", 800),
                new Run("tails", "GIANT+CHASE", 496), new Run("sonic", "DDZ", 800));
    }

    @ParameterizedTest @MethodSource("firstGame") @RequiresRom(SonicGame.SONIC_1)
    void sonic1(Recording recording) throws Exception { play(recording); }

    @ParameterizedTest @MethodSource("transfers") @RequiresRom(SonicGame.SONIC_1)
    void twoRunningTransfersWithoutResettingTheController(Recording recording) throws Exception { play(recording); }

    @ParameterizedTest @MethodSource("secondGame") @RequiresRom(SonicGame.SONIC_2)
    void sonic2(Recording recording) throws Exception { play(recording); }

    @ParameterizedTest @MethodSource("thirdGame") @RequiresRom(SonicGame.SONIC_3K)
    void sonic3k(Recording recording) throws Exception { play(recording); }

    private void play(Recording recording) throws Exception {
        Run run = recording.run;
        screenWidth = run.width;
        String[] ids = run.unit.split("\\+");
        var scene = BossRushTestDriver.hard(run.runner, ids);
        boot(false, List.of(scene.encounterGame(0)));
        open(scene);
        assertTrue(driver.ready.spec().policy().hardBosses());
        assertEquals(run.runner, driver.ready.spec().character());
        assertEquals(run.width, CameraPresentationAccess.width(GameServices.camera()));
        assertEquals(List.of(ids), driver.encounterIds());

        int frame = 0, submitted = -1;
        for (Hold hold : recording.holds) {
            pads = connectedPad(hold.buttons.chars().map(TestBossRushHardInputs::button).toArray());
            for (int i = 0; i < hold.ticks && driver.result() == null; i++) {
                // The last tick may retire the scene. Keep its actor so a clear cannot hide a death.
                var actor = player();
                boolean preparing = driver.startsRunway();
                tick();
                frame++;
                if (preparing) submitted = frame;
                if (submitted > 0) {
                    // Give the already submitted level preparation the same opportunity as
                    // TestBossRushIsland, also on long approaches. No extra game or input tick.
                    int elapsed = frame - submitted;
                    if (elapsed == 4 || elapsed > 0 && elapsed % 512 == 0) {
                        PreparedLevelWorkerTestSync.awaitSubmittedWork();
                    }
                    if (driver.activeArena() != null) submitted = -1;
                }
                if (driver.step != null && driver.step.debugAssisted()) fail("Debug assistance at " + frame);
                if (driver.loads != 1 || actor != null && actor.getDead()
                        || driver.step != null && driver.step.playerDead()
                        || driver.result() == null && player().getDead()) {
                    fail(recording + " died or reloaded at tick " + frame + " in " + driver.currentEncounterId());
                }
            }
        }
        var result = driver.result();
        assertNotNull(result, () -> recording + " did not finish, splits " + driver.splitIds());
        assertTrue(result.cleared());
        assertEquals(0, result.deaths());
        assertEquals(0, result.retries());
        assertEquals(1, driver.loads);
        assertEquals(List.of(ids), driver.splitIds());
    }
}
