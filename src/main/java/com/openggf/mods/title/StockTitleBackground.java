package com.openggf.mods.title;

import com.openggf.game.GameServices;
import com.openggf.game.ModApi;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.sonic1.Sonic1;
import com.openggf.game.sonic1.scroll.Sonic1ScrollHandlerProvider;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.titlescreen.SegaPaletteFade;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;
import com.openggf.level.scroll.ZoneScrollHandler;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.logging.Logger;

/**
 * Supported helper that replaces a stock Sonic 1 title screen's Plane B with a selected zone's
 * act 1 background art, palette, and native parallax scrolling without exposing game-specific
 * title-screen, scroll-provider, or palette-fade internals.
 */
@ModApi
public final class StockTitleBackground {
    private static final int FADE_FRAMES = 12;
    // Tit_MainLoop: addq.w #2,obX(a0) on the background scroll object.
    private static final int SCROLL_STEP = 2;
    private static final int VISIBLE_LINES = 224;
    private static final int SCREEN_ROWS = 29;

    private final IntSupplier selectedZone;
    private final ZoneRegistry zoneRegistry;
    private final int maxZones;
    private final Sonic1ScrollHandlerProvider scroll = new Sonic1ScrollHandlerProvider();
    private final int[] lines = new int[VISIBLE_LINES];
    private final PatternDesc desc = new PatternDesc();
    private final Map<Integer, Optional<Level>> cachedLevels = new HashMap<>();
    private final OverrideAdapter adapter = new OverrideAdapter();
    private Sonic1 titleGame;
    private boolean active;
    private boolean loaded;
    private int shown = -1;
    private int uploaded = -1;
    private int fade;
    private int cameraX;

    private StockTitleBackground(TitleScreenProvider baseTitle, ZoneRegistry zoneRegistry, int maxZones,
            IntSupplier selectedZone) {
        this.zoneRegistry = Objects.requireNonNull(zoneRegistry, "zoneRegistry");
        this.maxZones = Math.max(0, maxZones);
        this.selectedZone = Objects.requireNonNull(selectedZone, "selectedZone");
        if (baseTitle instanceof Sonic1TitleScreenManager stock) {
            stock.setBackgroundOverride(adapter);
        }
    }

    /**
     * Attaches a zone-preview Plane B background override to a stock Sonic 1 title screen.
     * Zone 0 (Green Hill) keeps the stock title background; zones {@code 1 .. maxZones - 1}
     * lazily read act 1 from the active Sonic 1 ROM and scroll with native parallax.
     */
    public static StockTitleBackground attachSonic1ZonePreview(TitleScreenProvider baseTitle,
            ZoneRegistry zoneRegistry, int maxZones,
            IntSupplier selectedZone) {
        return new StockTitleBackground(baseTitle, zoneRegistry, maxZones, selectedZone);
    }

    private int actOneCameraY(int zone) {
        var act = zoneRegistry.getLevelDataForZone(zone).get(0);
        return Math.max(0, act.startY() - 112);
    }

    /** Enables or disables the override around delegating update/draw/clear-color calls. */
    public void setActive(boolean active) {
        this.active = active;
    }

    /** Resets scroll, fade, and active zone tracking for a fresh title visit. */
    public void reset() {
        shown = -1;
        fade = 0;
        cameraX = 0;
    }

    /** The zone whose background is currently showing, or {@code -1} for the stock background. */
    public int showingZone() {
        return shown > 0 && active ? shown : -1;
    }

    /** Advances background scroll and fade by one frame for the currently selected zone. */
    public void update(int frameCounter) {
        adapter.update(frameCounter);
    }

    /** Returns a copy of this frame's packed H-scroll lines (224 scanlines). */
    public int[] scrollLines() {
        return lines.clone();
    }

    /** Returns the shown zone's current background V-scroll factor. */
    public int backgroundVScroll() {
        return shown > 0 ? handler(shown).getVscrollFactorBG() & 0xFFFF : 0;
    }

    /** Lazily loads and returns a zone's act 1 level for preview, or {@code null} if unavailable. */
    public Level previewLevel(int zone) {
        if (zone < 0 || zone >= maxZones) return null;
        return cachedLevels.computeIfAbsent(zone, z -> {
            try {
                if (titleGame == null) {
                    titleGame = new Sonic1(GameServices.rom().getRom());
                }
                return Optional.of(titleGame.loadLevel(zoneRegistry.getLevelDataForZone(z).get(0).levelIndex()));
            } catch (IOException | RuntimeException e) {
                Logger.getLogger(StockTitleBackground.class.getName())
                        .log(java.util.logging.Level.WARNING, "No title background for zone " + z, e);
                return Optional.empty();
            }
        }).orElse(null);
    }

    /** Returns the background layer's pattern word at a pixel, through block and chunk flips; 0 if empty. */
    public static int backgroundTileWord(Level level, int worldX, int worldY) {
        int blockSize = level.getBlockPixelSize();
        int x = Math.floorMod(worldX, level.getLayerWidthBlocks(1) * blockSize);
        int y = Math.floorMod(worldY, level.getLayerHeightBlocks(1) * blockSize);
        int id = Byte.toUnsignedInt(level.getMap().getValue(1, x / blockSize, y / blockSize));
        if (id == 0 || id >= level.getBlockCount()) return 0;
        var chunkDesc = level.getBlock(id).getChunkDesc(x % blockSize / 16, y % blockSize / 16);
        if (chunkDesc == null || chunkDesc.getChunkIndex() >= level.getChunkCount()) return 0;
        boolean hFlip = chunkDesc.getHFlip(), vFlip = chunkDesc.getVFlip();
        int patternX = (x >> 3) & 1, patternY = (y >> 3) & 1;
        var pattern = level.getChunk(chunkDesc.getChunkIndex())
                .getPatternDesc(hFlip ? 1 - patternX : patternX, vFlip ? 1 - patternY : patternY);
        if (pattern == null) return 0;
        return pattern.get() ^ (hFlip ? 0x0800 : 0) ^ (vFlip ? 0x1000 : 0);
    }

    private boolean replaces(int zone) {
        return active && zone > 0 && previewLevel(zone) != null;
    }

    private ZoneScrollHandler handler(int zone) {
        if (!loaded) {
            try {
                scroll.load(null);
            } catch (IOException impossible) {
                throw new IllegalStateException(impossible);
            }
            loaded = true;
        }
        return scroll.getHandler(zone);
    }

    private Palette faded(Palette palette, SegaPaletteFade.Mode fadeMode, int fadeSteps) {
        if (fadeMode != SegaPaletteFade.Mode.NONE) return SegaPaletteFade.apply(palette, fadeMode, fadeSteps);
        if (fade >= FADE_FRAMES) return palette;
        int steps = (fade + 1) * (SegaPaletteFade.ROM_FADE_FRAMES - 1) / FADE_FRAMES;
        return SegaPaletteFade.apply(palette, SegaPaletteFade.Mode.FROM_BLACK, steps);
    }

    private void drawPlane(GraphicsManager gm, Level level, int viewportWidth, int vscroll) {
        int columns = Sonic1TitleScreenManager.bgTileColumns(viewportWidth);
        int subTileY = vscroll & 7;
        for (int row = 0; row < SCREEN_ROWS; row++) {
            int drawY = row * 8 - subTileY;
            int scanline = Math.max(0, drawY);
            if (scanline >= VISIBLE_LINES) break;
            int bgX = -(short) lines[scanline];
            int worldY = (vscroll & ~7) + row * 8;
            for (int column = 0; column < columns; column++) {
                int word = backgroundTileWord(level, (bgX & ~7) + column * 8, worldY);
                if (word == 0) continue;
                desc.set(word);
                gm.renderPatternWithId(Sonic1TitleScreenManager.BACKGROUND_OVERRIDE_PATTERN_BASE + desc.getPatternIndex(),
                        desc, column * 8 - (bgX & 7), drawY);
            }
        }
    }

    private final class OverrideAdapter implements Sonic1TitleScreenManager.BackgroundOverride {
        @Override public void update(int frameCounter) {
            int zone = selectedZone.getAsInt();
            if (!replaces(zone)) { shown = -1; return; }
            cameraX += SCROLL_STEP;
            if (zone != shown) {
                shown = zone;
                fade = 0;
            } else if (fade < FADE_FRAMES) {
                fade++;
            }
            handler(zone).update(lines, cameraX, actOneCameraY(zone), frameCounter, 0);
        }

        @Override public boolean draw(GraphicsManager gm, int viewportWidth, SegaPaletteFade.Mode fadeMode, int fadeSteps) {
            int zone = selectedZone.getAsInt();
            if (!replaces(zone)) return false;
            Level level = previewLevel(zone);
            if (zone != shown) {
                shown = zone;
                fade = 0;
                handler(zone).update(lines, cameraX, actOneCameraY(zone), 0, 0);
            }
            if (uploaded != zone) {
                int count = Math.min(level.getPatternCount(), Sonic1TitleScreenManager.BACKGROUND_OVERRIDE_PATTERN_LIMIT);
                for (int i = 0; i < count; i++) {
                    gm.cachePatternTexture(level.getPattern(i), Sonic1TitleScreenManager.BACKGROUND_OVERRIDE_PATTERN_BASE + i);
                }
                uploaded = zone;
            }
            for (int line = 0; line < 4; line++) {
                gm.cachePaletteTexture(faded(level.getPalette(line), fadeMode, fadeSteps), line);
            }
            gm.beginPatternBatch();
            drawPlane(gm, level, viewportWidth, handler(zone).getVscrollFactorBG() & 0xFFFF);
            gm.flushPatternBatch();
            gm.flushScreenSpace();
            return true;
        }

        @Override public Palette.Color backdrop(SegaPaletteFade.Mode fadeMode, int fadeSteps) {
            int zone = selectedZone.getAsInt();
            if (!replaces(zone)) return null;
            return faded(previewLevel(zone).getPalette(2), fadeMode, fadeSteps).getColor(0);
        }
    }
}
