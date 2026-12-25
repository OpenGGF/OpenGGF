package com.openggf.level.rings;

import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.sprites.animation.SpriteAnimationScript;

import java.util.ArrayList;
import java.util.List;

/** Adapts decoded ROM mappings to the ring renderer's frame contract. */
public final class RingMappingFrames {
    private RingMappingFrames() {
    }

    /** A pre-decrement timer includes the zero pass before it underflows. */
    public static RingSpriteSheet withSparkleScript(Pattern[] patterns, List<SpriteMappingFrame> mappings,
                                                    int paletteIndex, int spinDelay, int spinFrames,
                                                    SpriteAnimationScript sparkle) {
        List<RingFrame> art = fromMappings(mappings);
        var frames = new ArrayList<>(art.subList(0, spinFrames));
        for (int mapping : sparkle.frames()) frames.add(art.get(mapping));
        return new RingSpriteSheet(patterns, List.copyOf(frames), paletteIndex, spinDelay,
                sparkle.delay() + 1, spinFrames, sparkle.frames().size(), sparkle);
    }

    public static List<RingFrame> fromMappings(List<SpriteMappingFrame> mappings) {
        return mappings.stream().map(frame -> new RingFrame(frame.pieces().stream()
                .map(piece -> new RingFramePiece(piece.xOffset(), piece.yOffset(),
                        piece.widthTiles(), piece.heightTiles(), piece.tileIndex(),
                        piece.hFlip(), piece.vFlip(), piece.paletteIndex()))
                .toList())).toList();
    }
}
