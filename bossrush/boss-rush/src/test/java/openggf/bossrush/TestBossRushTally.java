package openggf.bossrush;

import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneDrawOp;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.NameFont;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Title-entry services have no running cartridge art. Record the real results draw without GL. */
class TestBossRushTally {
    @TempDir Path storage;

    @Test @RequiresRom(SonicGame.SONIC_1)
    void sonic1() throws IOException {
        exercise(BossRushGames.SONIC_1, RomTestUtils.ensureSonic1RomAvailable());
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void sonic2() throws IOException {
        exercise(BossRushGames.SONIC_2, RomTestUtils.ensureSonic2RomAvailable());
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void sonic3k() throws IOException {
        exercise(BossRushGames.SONIC_3K, RomTestUtils.ensureSonic3kRomAvailable());
    }

    private void exercise(BossRushGames game, File cartridge) throws IOException {
        var running = GameServices.rom().getRom();
        var config = GameServices.configuration();
        var key = GameId.fromCode(game.code).romGame().configurationKey();
        boolean overridden = config.hasSessionOverride(key);
        Object previous = config.getConfigValue(key);
        config.setSessionOverride(key, cartridge.getAbsolutePath());
        try {
            for (int width : List.of(320, 426)) visit(game, width);
            assertSame(running, GameServices.rom().getRom(), "the title visit must leave the gameplay ROM open");
        } finally {
            if (overridden) config.setSessionOverride(key, previous);
            else config.clearSessionOverride(key);
        }
    }

    private void visit(BossRushGames game, int width) {
        var host = new ModSceneHost();
        var results = new Results();
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        var launcher = new SceneGameplay() {
            @Override public List<String> availableGames() { return List.of(game.code); }
            @Override public RunHandle launch(RunSpec spec, RunHost runHost) { throw new AssertionError(); }
        };
        try {
            host.open(ModContextTestAccess.ownedScene("boss-rush", () -> results, boundary),
                    new SceneServices(null, null, storage, null, () -> { }, () -> { }, null, launcher), width, 224);
            assertNull(results.art.rom());
            assertNull(results.art.rom(game == BossRushGames.SONIC_1 ? "s2" : "s1"));
            var rom = results.art.rom(game.code);
            assertNotNull(rom);
            var headings = new HashSet<Integer>();
            for (var runner : game.characters()) {
                var splits = game.route(runner).stream()
                        .map(fight -> new BossRushRun.Split(fight, 600, 600, null, null)).toList();
                var clear = BossRushTally.load(results.art, game.code, runner, true);
                assertNotNull(clear);
                assertTrue(headings.add(Arrays.hashCode(clear.heading().pixels())), runner.name());
                results.result = new BossRushRun.Result(true, splits, 45_270, 0, 0, 10, null, Map.of());
                checkFrame(host, results, clear, width);
                assertTrue(host.recordedFrame().stream().anyMatch(op -> op.tint() == MenuTheme.GREEN),
                        "total beats the previous best");
            }

            var loss = BossRushTally.load(results.art, game.code, BossRushSettings.Character.SONIC, false);
            assertNotNull(loss);
            assertTrue(headings.add(Arrays.hashCode(loss.heading().pixels())), "GAME OVER must replace the runner");
            results.result = new BossRushRun.Result(false, List.of(), 45_270, 1, 0, 0, null, Map.of());
            checkFrame(host, results, loss, width);
            assertFalse(host.recordedFrame().stream().anyMatch(op -> op.tint() == MenuTheme.GREEN));

            // Five digits of minutes cannot fit the native row. Keep the heading and the full text table.
            results.result = new BossRushRun.Result(false, List.of(), 36_000_000, 1, 0, 0, null, Map.of());
            var longRun = results.record(host, loss);
            assertTrue(longRun.stream().anyMatch(op -> op.image() == loss.heading()));
            assertFalse(longRun.stream().anyMatch(op -> op.image() == loss.digits() || op.image() == loss.total()));
            assertEquals(body(results.record(host, null)), body(longRun));
            assertSame(rom, results.art.rom(game.code));
        } finally {
            host.close();
        }
        assertThrows(IllegalStateException.class, () -> results.art.rom(game.code));
    }

    private static List<SceneDrawOp> body(List<SceneDrawOp> frame) {
        return frame.stream().filter(op -> op.y0() >= MenuTheme.BODY_TOP).toList();
    }

    private static void checkFrame(ModSceneHost host, Results results, BossRushTally tally, int width) {
        var text = results.record(host, null);
        var frame = results.record(host, tally);
        var title = frame.stream().filter(op -> op.image() == tally.heading()).findFirst().orElseThrow();
        assertTrue(title.x0() >= 0 && title.x1() <= width && title.y0() >= 0 && title.y1() <= MenuTheme.HEADER_H);
        assertTrue(title.x1() - title.x0() >= (results.result.cleared() ? 200 : 128));
        for (var line : List.of(tally.heading(), tally.total())) {
            for (int x = 0; x + 24 <= line.width(); x += 8) {
                assertInk(line.crop(x, 0, 24, 16));
            }
        }
        var numerals = new HashSet<Integer>();
        for (int i = 0; i < 10; i++) {
            var glyph = tally.digits().crop(8 * i, 0, 8, 16);
            assertInk(glyph);
            assertTrue(numerals.add(Arrays.hashCode(glyph.pixels())), "duplicate digit " + i);
        }
        var label = frame.stream().filter(op -> op.image() == tally.total()).findFirst().orElseThrow();
        var digits = frame.stream().filter(op -> op.image() == tally.digits()).toList();
        assertEquals(List.of(1, 2, 3, 4, 5, 0), digits.stream().map(op -> (int) op.u0() / 8).toList(), "12:34.50");
        assertTrue(label.x1() <= digits.getFirst().x0() && label.y1() + NameFont.LINE_HEIGHT <= 187, "room for stats and controls");
        assertTrue(digits.getLast().x1() <= width / 2 + 34, "personal best column");
        assertEquals(body(text).stream().filter(op -> op.y0() < label.y0()).toList(),
                body(frame).stream().filter(op -> op.y0() < label.y0()).toList(), "unchanged splits");
        assertEquals(frame, results.record(host, tally), "repeat presentation uses the same images");
    }

    private static void assertInk(SceneImage image) {
        assertTrue(Arrays.stream(image.pixels()).anyMatch(pixel -> (pixel >>> 24) != 0 && (pixel & 0xffffff) != 0),
                "empty or black ROM art");
    }

    private static final class Results implements ModScene {
        SceneArt art;
        BossRushRun.Result result;
        BossRushTally tally;

        @Override public void enter(SceneContext ctx) { art = ctx.art(); }
        @Override public void update(SceneContext ctx) { }
        @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
            BossRushPresentation.drawResults(canvas, result, new BossRushRecords.Bests(45_330, Map.of()),
                    true, 0, 0, "ENTER", "ESC", tally);
        }

        List<SceneDrawOp> record(ModSceneHost host, BossRushTally tally) {
            this.tally = tally;
            host.draw(null, null);
            return host.recordedFrame();
        }
    }
}
