package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.graphics.SpritePresentation;
import com.openggf.graphics.SpritePresentation.Frame;
import com.openggf.graphics.SpritePresentation.PatternVersion;
import com.openggf.graphics.SpritePresentation.Tile;
import java.util.*;

/**
 * Prepared and published tables may outlive the atlas layout that assigned their object IDs.
 * Freeze those references, then keep mismatched art out of the cold world's live banks.
 */
final class RetainedArt implements AutoCloseable {
    private final Map<PatternVersion, Integer> ids = new HashMap<>();
    private PresentationGraphicsAccess.TrailBank bank;
    static Frame freeze(Frame f) {
        var versions = new TreeMap<>(f.patternVersions());
        for (var tile : f.tiles())
            versions.computeIfAbsent(
                tile.patternId(), id -> SpritePresentation.patternSample(GameServices.graphics(), id));
        return new Frame(f.tiles(), f.primitives(), versions);
    }
    Frame rebind(Frame f) {
        var graphics = GameServices.graphics();
        var versions = new TreeMap<Integer, PatternVersion>();
        var tiles = new ArrayList<Tile>();
        for (var t : f.tiles()) {
            int id = t.patternId();
            var sample = f.patternVersion(id);
            if (sample != null && !sample.equals(SpritePresentation.patternSample(graphics, id))) {
                if (bank == null)
                    bank = PresentationGraphicsAccess.acquire(graphics, this);
                if (ids.size() >= 4096)
                    throw new IllegalStateException("too many frozen tiles");
                int base = PresentationGraphicsAccess.base(bank, graphics, this);
                id = ids.computeIfAbsent(sample, v -> base + ids.size());
                t = new Tile(t.layer(), id, t.palette(), t.hFlip(), t.vFlip(), t.priority(), t.x(), t.y(),
                    t.width(), t.height(), t.priorityShader(), t.occlusionMask(), t.ghost(), t.ghostAlpha(),
                    t.rowStart(), t.rowEnd(), t.subject(), t.ghostColour(), t.pixelOperation());
            }
            if (sample != null)
                versions.put(id, sample);
            tiles.add(t);
        }
        return new Frame(tiles, f.primitives(), versions);
    }
    public void close() {
        if (bank != null)
            PresentationGraphicsAccess.release(bank, this);
    }
}
