package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.playback.PlaybackBrowser;
import com.openggf.game.playback.PlaybackEntry;
import com.openggf.game.playback.PlaybackFacts;
import com.openggf.game.playback.PlaybackLauncher;
import com.openggf.game.playback.PlaybackLibrary;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CanonicalCdStageTrace;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.graphics.GraphicsManager;
import com.openggf.debug.DebugColor;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.graphics.PixelFontVariant;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.testmode.TraceLaunchStatus;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.live.LiveTraceComparator;
import com.openggf.version.AppVersion;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;

@Isolated
class TestSonicCdTraceBrowser {
    @TempDir Path workspace;

    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R11A", "R51A"})
    void launchesFromBrowserAndComparesEveryPhysicalRow(CdStagePayload payload) throws Exception {
        Path fixture = CanonicalCdStageTrace.require(payload);
        CdTestMedia.usaCue();
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41);
             var live = new LiveBrowser()) {
            var clean = live.play(fixture, payload);
            int expectedRows = payload == CdStagePayload.R11A ? 822 : 4756;
            assertEquals(expectedRows, clean.cursor());
            System.out.printf("%s live: %d rows, %d errors, %d warnings%n",
                    payload, clean.cursor(), clean.errorCount(), clean.warningCount());
            assertEquals(0, clean.errorCount(), () -> clean.recentMismatches().toString());
            assertEquals(0, clean.warningCount(), () -> clean.recentMismatches().toString());
            if (payload == CdStagePayload.R11A) {
                var cleanEnd = live.state();
                live.finish();
                Path changed = changeExpectedX(fixture);
                var report = new ByteArrayOutputStream();
                var stderr = System.err;
                LiveTraceComparator mismatch;
                try (var captured = new PrintStream(report, true, StandardCharsets.UTF_8)) {
                    System.setErr(captured);
                    mismatch = live.play(changed, payload);
                } finally {
                    System.setErr(stderr);
                }
                assertTrue(report.toString(StandardCharsets.UTF_8).contains("FIRST ERROR at trace frame 0"));
                assertTrue(report.toString(StandardCharsets.UTF_8).contains("field=x"));
                assertEquals(expectedRows, mismatch.cursor());
                assertEquals(1, mismatch.errorCount());
                var first = mismatch.recentMismatches().getFirst();
                assertEquals(0, first.frame());
                assertEquals("x", first.field());
                live.checkMismatchDetails();
                assertArrayEquals(cleanEnd, live.state(), "Changing a comparison value cannot steer gameplay");
                live.cancel();
            } else {
                live.finish();
            }
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    private Path changeExpectedX(Path fixture) throws Exception {
        Path changed = Files.createDirectories(workspace.resolve("changed/scd/R11A"));
        try (var files = Files.list(fixture)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(file -> !file.getFileName().toString().startsWith("physics.")).toList()) {
                Files.copy(file, changed.resolve(file.getFileName()));
            }
        }
        Path physics = TraceFiles.resolve(fixture, "physics.csv");
        try (var reader = TraceFiles.openReader(physics)) {
            var rows = reader.lines().collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
            var fields = rows.get(1).split(",", -1);
            int completedSample = 1;
            while (completedSample + 1 < rows.size() && fields[5].equals(
                    rows.get(completedSample + 1).split(",", -1)[5])) {
                completedSample++;
            }
            fields = rows.get(completedSample).split(",", -1);
            fields[9] = "%04X".formatted((Integer.parseInt(fields[9], 16) + 64) & 0xffff);
            rows.set(completedSample, String.join(",", fields));
            Files.write(changed.resolve("physics.csv"), rows);
        }
        return changed;
    }

    private static final class HudText extends PixelFontTextRenderer {
        private final List<String> lines = new ArrayList<>();

        HudText() { super(MenuPixelFont.compact(), PixelFontVariant.PIXEL_FONT_NO_SHADOW); }
        @Override public void beginBatch() { }
        @Override public void endBatch() { }
        @Override public void drawShadowedText(String text, int x, int y, DebugColor color, float scale) {
            lines.add(text);
        }
    }

    private final class LiveBrowser implements AutoCloseable {
        private final EngineContext previous = EngineServices.current();
        private final GraphicsManager graphics = new GraphicsManager();
        private final MenuPixelFont font = new MenuPixelFont();
        private final TexturedQuadRenderer renderer = new TexturedQuadRenderer();
        private final InputHandler input = new InputHandler();
        private final Engine engine;

        LiveBrowser() throws java.io.IOException {
            TestEnvironment.resetAll();
            ModSubsystem.clearProcess();
            var shared = EngineServices.current();
            var config = SonicConfigurationService.createStandalone(workspace);
            config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, true);
            config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
            config.setConfigValue(SonicConfiguration.LOAD_TIME_SIMULATION, "NONE");
            var services = new EngineContext(config, graphics, AudioManager.createSilent(),
                    shared.roms(), shared.profiler(), shared.debugOverlay(), shared.playbackDebug(),
                    shared.romDetection(), shared.crossGameFeatures());
            EngineServices.configure(services);
            graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
            graphics.setViewport(0, 0, 320, 224);
            renderer.init();
            font.init("pixel-font.png", renderer);
            engine = new Engine(services);
            engine.initializeConfiguredHeadlessSession(input, new NullAudioBackend());
            until(() -> engine.getGameLoop().canLaunchGameNow(), 120);
        }

        LiveTraceComparator play(Path fixture, CdStagePayload payload) throws Exception {
            Path absoluteFixture = fixture.toAbsolutePath().normalize();
            var library = PlaybackLibrary.scan(workspace, absoluteFixture.getParent().getParent(),
                    null, AppVersion.identity());
            var selected = library.entries().stream().filter(entry -> entry.path().equals(absoluteFixture))
                    .findFirst().orElseThrow(() -> new AssertionError(
                            "Fixture missing from the playback library: " + absoluteFixture + " " + library.issues()));
            var entry = assertInstanceOf(PlaybackEntry.Trace.class, selected);
            assertTrue(entry.availability().ready(), () -> entry.availability().reason());
            assertTrue(PlaybackFacts.traceStart(entry.trace()).contains(payload.name()));
            assertTrue(PlaybackFacts.traceStart(entry.trace()).contains("Present"));
            var launcher = new PlaybackLauncher((recording, options) -> fail("Expected trace"),
                    TraceSessionLauncher::launch, () -> false, () -> false);
            var browser = new PlaybackBrowser(library, "scd", PlaybackBrowser.Filter.TRACES, false, font, launcher);
            browser.selectEntry(entry);
            input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
            browser.update(input);
            input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
            input.update();
            browser.render();
            browser.update(input);
            assertEquals(PlaybackBrowser.Result.LAUNCHED, browser.consumeResult(),
                    () -> TraceLaunchStatus.current().toString());
            until(() -> TraceSessionLauncher.active() != null, 120);
            assertEquals(GameMode.LEVEL, engine.getGameLoop().getCurrentGameMode());
            assertEquals(payload, assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel()).payload());

            var comparatorField = TraceSessionLauncher.class.getDeclaredField("comparator");
            comparatorField.setAccessible(true);
            var comparator = (LiveTraceComparator) comparatorField.get(TraceSessionLauncher.active());
            until(() -> comparator.cursor() > 0, 120);
            assertEquals(1, comparator.cursor(), "Launch compares the already-loaded row zero");
            for (int row = 1; row < entry.trace().frameCount(); row++) {
                int previousVblank = GameServices.level().getObjectManager().getVblaCounter();
                int previousMovie = GameServices.playbackDebug().getCursorFrame();
                int expectedCursor = row + 1;
                until(() -> comparator.cursor() >= expectedCursor, 120);
                assertEquals(expectedCursor, comparator.cursor(), "Physical row " + row);
                if (payload == CdStagePayload.R51A && (row == 1369 || row == 3417)) {
                    assertEquals(previousVblank, GameServices.level().getObjectManager().getVblaCounter(),
                            "A lost V-INT must consume input without VBlank service at row " + row);
                    assertEquals(previousMovie + 1, GameServices.playbackDebug().getCursorFrame());
                }
            }
            assertTrue(comparator.isComplete());
            return comparator;
        }

        int[] state() {
            var sprite = engine.getGameLoop().getMainPlayableSprite();
            return new int[] {sprite.getCentreX(), sprite.getCentreY(), sprite.getXSpeed(),
                    sprite.getYSpeed(), GameServices.level().getObjectManager().getVblaCounter(),
                    GameServices.playbackDebug().getCursorFrame()};
        }

        void checkMismatchDetails() {
            var session = TraceSessionLauncher.active();
            input.handleKeyEvent(GLFW_KEY_TAB, GLFW_PRESS);
            session.handleDetailsInput(input);
            input.handleKeyEvent(GLFW_KEY_TAB, GLFW_RELEASE);
            input.update();
            var text = new HudText();
            session.render(text);
            assertTrue(text.lines.contains("Mismatch 1/1  F:0"), text.lines::toString);
            assertTrue(text.lines.contains("Field: x"), text.lines::toString);
        }

        void cancel() {
            input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
            engine.advanceFrame();
            input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_RELEASE);
            checkRetired();
        }

        void finish() {
            var atEnd = state();
            engine.advanceFrame();
            assertArrayEquals(atEnd, state(), "The completion hold must consume no gameplay or BK2 rows");
            until(() -> TraceSessionLauncher.active() == null, 180);
            checkRetired();
        }

        private void checkRetired() {
            assertNull(TraceSessionLauncher.active());
            assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getGameLoop().getCurrentGameMode());
            assertNull(SessionManager.getCurrentWorldSession());
            assertFalse(GameServices.playbackDebug().hasLoadedMovie());
            until(() -> engine.getGameLoop().canLaunchGameNow(), 120);
        }

        private void until(java.util.function.BooleanSupplier done, int frames) {
            for (int i = 0; i < frames && !done.getAsBoolean(); i++) engine.advanceFrame();
            assertTrue(done.getAsBoolean(), () -> "Frame budget exhausted: " + TraceLaunchStatus.current());
        }

        @Override
        public void close() {
            try {
                if (TraceSessionLauncher.active() != null) TraceSessionLauncher.active().requestEarlyExit();
                if (engine.getMasterTitleScreen() != null) engine.getMasterTitleScreen().cleanup();
                engine.closeConfiguredHeadlessSession();
            } finally {
                font.cleanup();
                renderer.cleanup();
                graphics.cleanup();
                TraceLaunchStatus.clear();
                Engine.clearGlobalInstance();
                EngineServices.configure(previous);
                ModSubsystem.clearProcess();
                TestEnvironment.resetAll();
            }
        }
    }
}
