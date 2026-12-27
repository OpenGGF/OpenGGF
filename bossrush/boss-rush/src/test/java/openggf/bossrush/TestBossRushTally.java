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

    @Test void longSaveWarningIsClearOfTheRetryButton() {
        var host = new ModSceneHost();
        var results = new Results();
        results.result = new BossRushRun.Result(true, List.of(), 600, 0, 0, 10, null, Map.of());
        results.messages = new com.openggf.mods.ModMessages() {
            public String languageTag() { return "de"; }
            public String text(String id, Map<String, ?> args) { return text(id); }
            public String text(String id) {
                return switch (id) {
                    case "results.save_failed" -> "Rekord konnte nicht gespeichert werden";
                    case "results.button.retry" -> "Erneut laufen";
                    case "results.button.back" -> "Zurück";
                    default -> "Test";
                };
            }
        };
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        var launcher = new SceneGameplay() {
            public List<String> availableGames() { return List.of("s2"); }
            public RunHandle launch(RunSpec spec, RunHost runHost) { throw new AssertionError(); }
        };
        try {
            host.open(ModContextTestAccess.ownedScene("boss-rush", () -> results, boundary),
                    new SceneServices(null, null, storage, null, () -> { }, () -> { }, null, launcher), 320, 224);
            var frame = results.record(host, null);
            var warning = frame.stream().filter(op -> op.tint() == MenuTheme.AMBER).toList();
            assertFalse(warning.isEmpty());
            assertTrue(warning.stream().allMatch(op -> op.y0() >= MenuTheme.FOOTER_Y && op.y1() <= 224));
        } finally {
            host.close();
        }
    }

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
            visit(game, 320, 224);
            visit(game, 426, 240);
            assertSame(running, GameServices.rom().getRom(), "the title visit must leave the gameplay ROM open");
        } finally {
            if (overridden) config.setSessionOverride(key, previous);
            else config.clearSessionOverride(key);
        }
    }

    private void visit(BossRushGames game, int width, int height) {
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
                    new SceneServices(null, null, storage, null, () -> { }, () -> { }, null, launcher), width, height);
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
                var total = checkFrame(host, results, clear, width, game);
                int pages = BossRushPresentation.resultPages(results.result);
                if (pages > 1) {
                    results.page = pages - 1;
                    assertEquals(total, checkFrame(host, results, clear, width, game), "paging must not move TOTAL");
                    results.page = 0;
                }
                assertTrue(host.recordedFrame().stream().anyMatch(op -> op.tint() == MenuTheme.GREEN),
                        "total beats the previous best");
                if (runner == BossRushSettings.Character.SONIC) {
                    checkWideTimes(host, results, clear, splits.getFirst().encounter());
                }
            }

            var loss = BossRushTally.load(results.art, game.code, BossRushSettings.Character.SONIC, false);
            assertNotNull(loss);
            assertTrue(headings.add(Arrays.hashCode(loss.heading().pixels())), "GAME OVER must replace the runner");
            results.result = new BossRushRun.Result(false, List.of(), 45_270, 1, 0, 0, null, Map.of());
            checkFrame(host, results, loss, width, game);
            assertFalse(host.recordedFrame().stream().anyMatch(op -> op.tint() == MenuTheme.GREEN));

            // Five digits of minutes cannot fit the native row. Keep the heading and the full text table.
            results.result = new BossRushRun.Result(false, List.of(), 36_000_000, 1, 0, 0, null, Map.of());
            var longRun = results.record(host, loss);
            assertTrue(longRun.stream().anyMatch(op -> op.image() == loss.heading()));
            assertFalse(longRun.stream().anyMatch(op -> op.image() == loss.digits() || op.image() == loss.total().image()));
            assertEquals(body(results.record(host, null)), body(longRun));
            assertSame(rom, results.art.rom(game.code));
        } finally {
            host.close();
        }
        assertThrows(IllegalStateException.class, () -> results.art.rom(game.code));
    }

    private static List<SceneDrawOp> body(List<SceneDrawOp> frame) {
        return frame.stream().filter(op -> op.y0() >= MenuTheme.HEADER_H + 9).toList();
    }

    private static SceneDrawOp checkFrame(ModSceneHost host, Results results, BossRushTally tally, int width,
                                          BossRushGames game) {
        var text = results.record(host, null);
        var frame = results.record(host, tally);
        var title = frame.stream().filter(op -> op.image() == tally.heading()).findFirst().orElseThrow();
        assertTrue(title.x0() >= 0 && title.x1() <= width && title.y0() >= 7 && title.y1() <= MenuTheme.HEADER_H - 5);
        var rule = frame.stream().filter(op -> op.tint() == MenuTheme.GOLD && op.x0() == 0 && op.x1() == width)
                .reduce((a, b) -> b).orElseThrow();
        assertTrue(rule.y0() > title.y1());
        assertTrue(frame.stream().anyMatch(op -> op.tint() == 0xFF664405 && op.y0() == rule.y1()
                && op.y1() == rule.y1() + 1 && op.x0() == 0 && op.x1() == width), "shadow below the new rule");
        // The shared page submits its original full-width rule before the
        // taller header paints over it. Measure only the new caption glyphs.
        var caption = frame.subList(frame.indexOf(title) + 1, frame.size()).stream()
                .filter(op -> op.tint() == MenuTheme.GOLD && op.y0() < MenuTheme.HEADER_H + 9).toList();
        assertFalse(caption.isEmpty());
        assertTrue(caption.stream().allMatch(op -> op.y0() >= title.y1() + 5),
                "caption stays below the native title");
        assertTrue(title.x1() - title.x0() >= (results.result.cleared() ? 200 : 128));
        for (var line : List.of(tally.heading(), tally.total().image())) {
            for (int x = 0; x + 24 <= line.width(); x += 8) {
                assertInk(line.crop(x, line.height() - 16, 24, 16));
            }
        }
        var numerals = new HashSet<Integer>();
        for (int i = 0; i < 10; i++) {
            var glyph = tally.digits().crop(8 * i, 0, 8, 16);
            assertInk(glyph);
            assertTrue(numerals.add(Arrays.hashCode(glyph.pixels())), "duplicate digit " + i);
        }
        var label = frame.stream().filter(op -> op.image() == tally.total().image()).findFirst().orElseThrow();
        var digits = frame.stream().filter(op -> op.image() == tally.digits()).toList();
        assertEquals(List.of(1, 2, 3, 4, 5, 0), digits.stream().map(op -> (int) op.u0() / 8).toList(), "12:34.50");
        assertEquals(width, digits.getFirst().x0() + digits.getLast().x1(), "centred elapsed time");
        assertEquals(digits.getFirst().y1(), label.y1(), "label and digits share a baseline");
        var marks = frame.stream().filter(op -> op.image() == tally.colon()).toList();
        assertEquals(2, marks.size());
        var colon = marks.getFirst();
        var point = marks.getLast();
        assertEquals(digits.getFirst().y0(), colon.y0());
        assertEquals(16, colon.y1() - colon.y0());
        assertInk(tally.colon().crop(0, 0, 3, 7));
        assertInk(tally.colon().crop(0, 7, 3, 2));
        assertEquals(7, point.v0());
        assertEquals(10, point.v1());
        assertEquals(digits.getLast().y0() + 12, point.y1(), "decimal shadow shares the numeral baseline");
        for (int i = 0; i < marks.size(); i++) {
            var mark = marks.get(i);
            assertTrue(mark.x0() > digits.get(i * 2 + 1).x1() && mark.x1() < digits.get(i * 2 + 2).x0());
        }
        if (game == BossRushGames.SONIC_3K) {
            assertNull(label.clip());
            assertEquals(52, label.x1() - label.x0());
            assertEquals(10, digits.getFirst().y0() - label.y0());
            assertInk(label.image().crop(40, 0, 12, 10)); // Ball above and right of the old crop.
            assertTrue(frame.stream().filter(op -> op.tint() == MenuTheme.TEXT && op.y0() < digits.getFirst().y0())
                    .allMatch(op -> op.y1() + 4 <= label.y0()), "ball clears the final split");
        }
        assertTrue(label.x1() <= digits.getFirst().x0() && label.y1() + NameFont.LINE_HEIGHT <= 187, "room for stats and controls");
        assertTrue(digits.getLast().x1() <= width / 2 + 34, "personal best column");
        // Every split in this fixture reads 0:10.00. Measure the pitch between
        // corresponding runs of ink in the time column, including on the last page.
        int rows = BossRushPresentation.resultSplits(results.result, results.page).size();
        if (rows > 1) {
            var times = frame.stream().filter(op -> op.tint() == MenuTheme.TEXT && op.y1() <= label.y0()
                    && op.x0() >= width / 2 - 12 && op.x1() <= width / 2 + 12).toList();
            assertFalse(times.isEmpty());
            assertEquals(0, times.size() % rows);
            int stride = times.size() / rows;
            for (int i = stride; i < times.size(); i += stride) {
                assertTrue(times.get(i).y0() - times.get(i - stride).y0() >= NameFont.LINE_HEIGHT,
                        "each encounter needs room for its descenders");
            }
        }
        assertEquals(body(text).stream().filter(op -> op.y0() < label.y0()).toList(),
                body(frame).stream().filter(op -> op.y0() < label.y0()).toList(), "unchanged splits");
        assertEquals(frame, results.record(host, tally), "repeat presentation uses the same images");
        return label;
    }

    private static void checkWideTimes(ModSceneHost host, Results results, BossRushTally tally, BossRushEncounter fight) {
        // 9999:59.98 is the widest native time. Both comparisons have six digits of minutes.
        int frames = 35_999_999;
        var split = new BossRushRun.Split(fight, frames, frames, null, null);
        results.result = new BossRushRun.Result(true, List.of(split), frames, 0, 0, 0, null, Map.of());
        var previous = results.previous;
        results.previous = new BossRushRecords.Bests(Integer.MAX_VALUE, Map.of(fight, Integer.MAX_VALUE));
        var frame = results.record(host, tally);
        results.previous = previous;
        var digits = frame.stream().filter(op -> op.image() == tally.digits()).toList();
        assertEquals(8, digits.size());
        double header = frame.stream().filter(op -> op.tint() == MenuTheme.CYAN)
                .mapToDouble(SceneDrawOp::y0).min().orElseThrow();
        double controls = frame.stream().filter(op -> op.tint() == MenuTheme.FOCUS_FILL)
                .mapToDouble(SceneDrawOp::y0).min().orElseThrow();
        double stats = frame.stream().filter(op -> op.tint() == MenuTheme.TEXT && op.y1() < controls)
                .mapToDouble(SceneDrawOp::y1).max().orElseThrow();
        double caption = frame.stream().filter(op -> op.tint() == MenuTheme.GOLD && op.y0() < header)
                .mapToDouble(SceneDrawOp::y1).max().orElseThrow();
        assertEquals(header - caption, controls - stats, 5.0, "short runs centre the full table");
        double comparisonLeft = frame.stream().filter(op -> op.tint() == MenuTheme.GREEN)
                .mapToDouble(SceneDrawOp::x0).min().orElseThrow();
        assertTrue(digits.getLast().x1() + 8 <= comparisonLeft, "space before a long personal-best delta");
    }

    private static void assertInk(SceneImage image) {
        assertTrue(Arrays.stream(image.pixels()).anyMatch(pixel -> (pixel >>> 24) != 0 && (pixel & 0xffffff) != 0),
                "empty or black ROM art");
    }

    private static final class Results implements ModScene {
        SceneArt art;
        BossRushRun.Result result;
        BossRushTally tally;
        BossRushRecords.Bests previous = new BossRushRecords.Bests(45_330, Map.of());
        int page;
        com.openggf.mods.ModMessages messages;

        @Override public void enter(SceneContext ctx) { art = ctx.art(); }
        @Override public void update(SceneContext ctx) { }
        @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
            BossRushPresentation.drawResults(canvas, result, previous, messages == null, 0, page, "ENTER", "ESC", tally, messages);
        }

        List<SceneDrawOp> record(ModSceneHost host, BossRushTally tally) {
            this.tally = tally;
            host.draw(null, null);
            return host.recordedFrame();
        }
    }
}
