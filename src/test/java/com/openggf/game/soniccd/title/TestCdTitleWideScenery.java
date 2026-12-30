package com.openggf.game.soniccd.title;

import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.program.CdProgramData;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The title's scenery beside its 256-pixel picture: from the disc, GL-free, through a recording {@link GraphicsManager}. */
@Isolated
class TestCdTitleWideScenery {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int BASE = PatternAtlasRange.RESULTS_SCREENS.base();

    private final RecordingGraphics graphics = new RecordingGraphics();
    private EngineContext previous;
    private CdTitleAssets assets;

    @BeforeEach
    void open() throws Exception {
        assets = new CdTitleAssets(new CdProgramData(DISC.borrow()));
        previous = EngineServices.current();
        EngineContext engine = mock(EngineContext.class);
        when(engine.graphics()).thenReturn(graphics);
        when(engine.configuration()).thenReturn(previous.configuration());
        EngineServices.configure(engine);
    }

    @AfterEach
    void restore() { if (previous != null) EngineServices.configure(previous); }

    @Test
    void holdingAAfterTheCloudSequenceKeepsCloudControlActive() {
        var program = new CdTitleProgram(assets, 0);
        for (int i = 0; !program.acceptsMenuInput(); i++) {
            assertTrue(i < 3000, "reach PRESS START");
            program.frame(0, 0);
        }
        program.drainSounds();
        int a = 0x40;
        for (int direction : new int[]{1, 2, 2, 2, 2, 1}) {
            program.frame(a, 0);
            program.frame(a | direction, 0);
        }
        program.frame(a, 0);
        program.frame(a, 1);
        assertEquals(0x1E0, program.timer(), "player two controls the clouds and resets the timer");
        assertEquals(List.of(CdTitleProgram.SoundRequest.RING), program.drainSounds());
    }

    /** The side sampler is the native render: the same columns give the same bytes, under every cloud control. */
    @Test
    void sampledCloudsContinueTheNativeImage() {
        var clouds = new CdTitleClouds(assets);
        int[] held = {0, 0x40, 0x20, 0x01, 0x02, 0x04, 0x08, 0x10};
        byte[] centre = new byte[CdTitleClouds.IMAGE_BYTES];
        int columnBytes = CdTitleClouds.IMAGE_HEIGHT * 4;
        byte[] wide = new byte[100 * columnBytes];
        for (int i = 0; i < 160; i++) {
            byte[] image = clouds.render(held[i / 20]);
            byte[] trace = clouds.trace();
            clouds.sample(trace, 0, centre);
            assertArrayEquals(image, centre, "render " + i);
            clouds.sample(trace, -34, wide);
            assertArrayEquals(image, Arrays.copyOfRange(wide, 34 * columnBytes, 66 * columnBytes), "wide render " + i);
        }
    }

    /** Extending the water must not add any tile uploads. Only one side of the clouds changes each frame. */
    @ParameterizedTest
    @CsvSource({"320,0", "352,6", "400,9", "528,17", "800,34"})
    void uploadsOneCloudSideAndDrawsBothCoastsInTwoBatches(int width, int columns) {
        graphics.width = width;
        var program = new CdTitleProgram(assets, 0);
        var renderer = new CdProgramScreenRenderer();
        var scenery = new CdTitleWideScenery();
        for (int i = 0; i < 600 && program.halves() < 8; i++) {
            program.frame(0, 0);
            scenery.render(renderer, program);
        }
        assertEquals(8, program.halves());
        for (int frame = 0; frame < 40; frame++) {
            program.frame(0, 0);
            graphics.clear();
            scenery.render(renderer, program);
            long sides = graphics.uploads.stream().filter(id -> id >= BASE + 0x1000).count();
            assertEquals(columns * 12, sides);
            assertTrue(graphics.uploads.stream().allMatch(id -> id >= BASE
                    && id < PatternAtlasRange.RESULTS_SCREENS.endExclusive()));
            int flushes = graphics.flushes;
            graphics.clear();
            renderer.draw(program.screen());
            assertEquals(columns == 0 ? 0 : 2, flushes - graphics.flushes, "one coast and one sky batch");
        }
    }

    private static final class RecordingGraphics extends GraphicsManager {
        int width = 320, flushes;
        final List<Integer> uploads = new ArrayList<>();
        void clear() { flushes = 0; uploads.clear(); }
        @Override public boolean isHeadlessMode() { return false; }
        @Override public int getProjectionWidth() { return width; }
        @Override public int getViewportX() { return 0; }
        @Override public int getViewportY() { return 0; }
        @Override public int getViewportWidth() { return width; }
        @Override public int getViewportHeight() { return 224; }
        @Override public void beginPatternAtlasBatch() { }
        @Override public void endPatternAtlasBatch() { }
        @Override public void cachePatternTexture(Pattern pattern, int id) { uploads.add(id); }
        @Override public void updatePatternTexture(Pattern pattern, int id) { uploads.add(id); }
        @Override public void cachePaletteTexture(Palette palette, int line) { }
        @Override public void enableScissor(int x, int y, int w, int h) { }
        @Override public void disableScissor() { }
        @Override public void beginPatternBatch() { }
        @Override public void renderPatternWithId(int id, PatternDesc desc, int x, int y) { }
        @Override public void flushPatternBatch() { flushes++; }
        @Override public void flushScreenSpace() { }
    }
}
