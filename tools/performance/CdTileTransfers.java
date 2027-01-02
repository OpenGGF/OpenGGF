package com.openggf.graphics;

import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.level.LevelGraphicsPublisher;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Check the rectangles that reach the atlas sink against decoded Sonic CD tiles.
 * Supply a USA CHD or CUE. Writes counts and hashes to stdout, no images or GL context.
 * Origin: December 2026 level transition investigation, Sonic CD stage publication.
 */
final class CdTileTransfers extends GraphicsManager implements PatternAtlas.AtlasUploadSink {
    private static final int SIDE = 2048;
    private final PatternAtlas atlas = new PatternAtlas(SIDE, SIDE);
    private final byte[] image = new byte[SIDE * SIDE];
    private final boolean embedded;
    private boolean active;
    private int calls, bytes, sessions, palettes, submitted;

    private CdTileTransfers(boolean embedded) {
        this.embedded = embedded;
        atlas.setUploadSink(this);
        // Give the headless page an ID so endBatch flushes into the memory sink.
        atlas.cachePatternHeadless(new Pattern(), 0);
        atlas.assignHeadlessTextureIdsForTesting();
        atlas.init();
    }

    @Override public boolean embedded() { return embedded; }
    @Override public boolean isGlInitialized() { return true; }
    @Override public void beginPatternAtlasBatch() { atlas.beginBatch(); }
    @Override public void endPatternAtlasBatch() { atlas.endBatch(); }

    @Override public void cachePatternTexture(Pattern pattern, int id) {
        if (id != submitted++ || pattern == null || atlas.cachePattern(pattern, id) == null) {
            throw new AssertionError("Missing or out-of-order pattern " + id);
        }
    }

    @Override public void cachePaletteTexture(Palette palette, int line) {
        if (palette == null || line != palettes++) throw new AssertionError("Invalid palette " + line);
    }

    @Override public void begin(int id) {
        if (active || id != 1) throw new AssertionError("Unexpected atlas page " + id);
        active = true;
        sessions++;
    }

    @Override public void upload(byte[] src, int offset, int stride, int x, int y, int width, int height) {
        if (!active || x < 0 || y < 0 || width <= 0 || height <= 0 || x + width > SIDE || y + height > SIDE) {
            throw new AssertionError("Invalid upload");
        }
        for (int row = 0; row < height; row++) {
            System.arraycopy(src, offset + row * stride, image, (y + row) * SIDE + x, width);
        }
        calls++;
        bytes += width * height;
    }

    @Override public void end() {
        if (!active) throw new AssertionError("Unmatched end");
        active = false;
    }

    private void publish(CdStagePayload stage, CdLevel level, String scenario) throws Exception {
        submitted = palettes = calls = sessions = bytes = 0;
        LevelGraphicsPublisher.publish(level, this);
        if (active || palettes != level.getPaletteCount() || submitted != level.getPatternCount()) {
            throw new AssertionError("Incomplete stage " + stage);
        }
        byte[] expected = new byte[64], seen = new byte[64];
        var hash = MessageDigest.getInstance("SHA-256");
        for (int id = 0; id < submitted; id++) {
            level.getPattern(id).copyInto(expected, 0);
            var entry = atlas.getEntry(id);
            if (entry == null || entry.atlasIndex() != 0) throw new AssertionError("Missing tile " + id);
            for (int row = 0; row < 8; row++) {
                int offset = (8 * entry.tileY() + row) * SIDE + 8 * entry.tileX();
                System.arraycopy(image, offset, seen, row * 8, 8);
            }
            if (!Arrays.equals(expected, seen)) throw new AssertionError(stage + " " + scenario + " tile " + id);
            hash.update(seen);
        }
        System.out.printf("%s,%s,%s,%d,%d,%d,%d,%s%n", stage, embedded ? "embedded" : "desktop",
                scenario, submitted, sessions, calls, bytes, HexFormat.of().formatHex(hash.digest()));
    }

    private void check(CdStagePayload stage, CdLevel level) throws Exception {
        atlas.reclaimLevelPatterns();
        publish(stage, level, "switch");
        publish(stage, level, "same");
        if (calls != 0) throw new AssertionError("Resent unchanged tiles in " + stage);
        int index = level.getPatternCount() / 2;
        var replacement = new Pattern();
        replacement.setPixel(0, 0, (byte) (level.getPattern(index).getPixel(0, 0) ^ 1));
        atlas.cachePattern(replacement, index);
        publish(stage, level, "repair");
        if (calls == 0) throw new AssertionError("Missing repair in " + stage);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass a USA CHD or CUE");
        var desktop = new CdTileTransfers(false);
        var embedded = new CdTileTransfers(true);
        try (var disc = CdDiscDataSource.open(Path.of(args[0]))) {
            var loader = new CdStageLoader(disc);
            System.out.println("stage,packing,scenario,tiles,sessions,calls,bytes,sha256");
            for (var stage : CdStagePayload.values()) {
                var level = loader.load(stage, SonicCdZoneRegistry.zoneIndex(stage), false);
                desktop.check(stage, level);
                embedded.check(stage, level);
            }
        }
    }
}
