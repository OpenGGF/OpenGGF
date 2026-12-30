package com.openggf.game.sonic1.credits;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenDataLoader;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;

import java.util.List;
import java.util.logging.Logger;

/**
 * Renders credit text at screen center using the Nemesis credit font.
 * <p>
 * Reuses the same credit text patterns loaded by
 * {@link Sonic1TitleScreenDataLoader}, with Map_Cred frames from the active ROM.
 */
public class Sonic1CreditsTextRenderer {

    private static final Logger LOGGER = Logger.getLogger(Sonic1CreditsTextRenderer.class.getName());

    /** Screen center position: 320/2 = 160, 224/2 = 112. */
    private static final int SCREEN_CENTER_X = 160;
    private static final int SCREEN_CENTER_Y = 112;

    private PatternSpriteRenderer renderer;
    private List<SpriteMappingFrame> mappingFrames;
    private Sonic1TitleScreenDataLoader dataLoaderRef;
    private boolean initialized;
    private boolean gpuDirty; // Set when zone loading may have overwritten GPU patterns/palette
    private int viewportWidth = 320;

    /**
     * Initializes the renderer. Loads credit text patterns and creates
     * the sprite sheet for the nine credits pages and TRY AGAIN.
     *
     * @param dataLoader the title screen data loader (must have loaded credit text patterns)
     */
    public void initialize(Sonic1TitleScreenDataLoader dataLoader) {
        try {
            var reader = com.openggf.data.RomByteReader.fromRom(GameServices.rom().getRom());
            mappingFrames = com.openggf.game.sonic1.S1SpriteDataLoader.loadMappingFrames(reader,
                    com.openggf.game.sonic1.Sonic1RomProfile.resolve(reader, Sonic1CreditsScreenLoad.MAP_CREDITS),
                    Sonic1CreditsMappings.FRAME_TRY_AGAIN + 1);
        } catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }

        if (dataLoader == null || dataLoader.getCreditTextPatterns() == null
                || dataLoader.getCreditTextPatterns().length == 0) {
            LOGGER.warning("Credit text patterns not available from title screen data loader");
            return;
        }

        ObjectSpriteSheet sheet = new ObjectSpriteSheet(
                dataLoader.getCreditTextPatterns(),
                mappingFrames,
                0, // palette line 0
                1
        );
        renderer = new PatternSpriteRenderer(sheet);
        dataLoaderRef = dataLoader;

        // CPU preparation is real initialization work. GPU publication is
        // deferred until the scene draws after its load and reveal boundary.
        gpuDirty = true;
        initialized = true;
        LOGGER.info("Credits text renderer initialized with " + mappingFrames.size() + " frames");
    }

    /**
     * Draws the credit text for the given credit number at screen center.
     *
     * @param creditsNum credit index (0-8) or TRY AGAIN (9)
     */
    public void draw(int creditsNum) {
        if (!initialized || renderer == null) {
            return;
        }
        if (creditsNum < 0 || creditsNum >= mappingFrames.size()) {
            return;
        }

        // Re-upload patterns and palette if a zone load has dirtied the GPU cache
        if (gpuDirty && dataLoaderRef != null) {
            GraphicsManager gm = GameServices.graphics();
            dataLoaderRef.resetCache();
            dataLoaderRef.cacheCreditTextToGpu(gm);
            // TryAgainEnd (sonic.asm:3997-4003) has already installed palid_Ending
            // for the lettering, Eggman and emeralds. Only credits pages use the title palette.
            if (creditsNum != Sonic1CreditsMappings.FRAME_TRY_AGAIN) {
                dataLoaderRef.cachePalettesToGpu(gm);
            }
            renderer.ensurePatternsCached(gm, Sonic1TitleScreenDataLoader.CREDIT_TEXT_PATTERN_BASE);
            gpuDirty = false;
        }

        GraphicsManager gm = GameServices.graphics();
        gm.beginPatternBatch();
        renderer.drawFrameIndex(creditsNum, centerXForWidth(viewportWidth), SCREEN_CENTER_Y);
        gm.flushPatternBatch();
    }

    public void setViewportWidth(int width) {
        viewportWidth = Math.max(320, width);
    }

    static int centerXForWidth(int width) {
        return SCREEN_CENTER_X + Math.max(0, (width - 320) / 2);
    }

    /**
     * Marks the GPU pattern/palette cache as dirty. Call this when a zone load
     * has overwritten the GPU state (e.g., between CREDITS_DEMO and CREDITS_TEXT phases).
     */
    public void markGpuDirty() {
        gpuDirty = true;
    }

    public boolean isReady() {
        return initialized && renderer != null && renderer.isReady();
    }
}
