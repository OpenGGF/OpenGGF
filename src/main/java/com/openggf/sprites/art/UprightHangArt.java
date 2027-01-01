package com.openggf.sprites.art;

import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.TileLoadRequest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/**
 * Hanging poses for a borrowed Sonic whose own sheet lacks the host's. Sonic 1 draws one grip,
 * stretched sideways on Labyrinth's poles (fr_Hang1/fr_Hang2, s1disasm/_anim/Sonic.asm), which
 * reads as flying when he holds a vine. Turning those ROM tiles a quarter keeps every pixel and
 * hangs him by his hands. The frames sit past every one-byte mapping number, so no game selects
 * them by accident; only drawing asks for them.
 */
public final class UprightHangArt {
    /** Above every native mapping byte. */
    private static final int BASE = 0x100;
    private static final int PHASES = 2;
    private static final int SWING = BASE + PHASES;
    /** How far ahead of the rider Marble Garden's pulley ring hangs (Obj_MGZPulley, sub_349BA). */
    private static final int AHEAD_SHIFT = 8;
    /** Centres his hands on the handle; fr_Hang1's sit below his middle, beside the pole. */
    private static final int GRIP_SHIFT = -6;
    /**
     * The handle, seen from his centre, for swing poses $78-$7F: the offsets with which
     * AIZRideVineHandle_HoldPlayerSwinging places the rider, negated.
     */
    private static final int[][] HANDLE = {
            {0, -0x18}, {-0x12, -0x13}, {-0x18, 0}, {-0x12, 0x13},
            {0, 0x18}, {0x12, 0x13}, {0x18, 0}, {0x12, -0x13}
    };

    private UprightHangArt() { }

    /**
     * Adds the hanging frames.
     *
     * @param poses    the sheet's own grip frames
     * @param sideways whether those frames grip to the left with the feet trailing right
     * @param scripted whether the host plays just the two grip phases through animation scripts
     */
    public static SpriteArtSet extend(SpriteArtSet art, List<Integer> poses, boolean sideways, boolean scripted) {
        if (poses.isEmpty() || art.mappingFrames().size() > BASE) return art;
        var tiles = new ArrayList<>(Arrays.asList(art.artTiles()));
        var frames = new ArrayList<>(art.mappingFrames());
        var cues = new ArrayList<>(art.dplcFrames());
        while (frames.size() < BASE) frames.add(new SpriteMappingFrame(List.of()));
        while (cues.size() < BASE) cues.add(new SpriteDplcFrame(List.of()));
        var poseList = new ArrayList<Pose>();
        for (int phase = 0; phase < PHASES; phase++) {
            int source = poses.get(phase % poses.size());
            var pose = new Pose(art.mappingFrames().get(source), art.dplcFrames().get(source));
            poseList.add(sideways ? pose.transposed(tiles).shifted(GRIP_SHIFT, 0) : pose);
        }
        if (!scripted) {
            Pose down = poseList.getFirst();
            Pose across = down.transposed(tiles).flipped(false, true);
            Pose[] quarters = {down, across, down.flipped(true, true), across.flipped(true, true)};
            // Eight angles, anticlockwise from hanging. Diagonals borrow a quarter turn and keep hold.
            for (int step = 0; step < HANDLE.length; step++) {
                int quarter = (step + 1) / 2 % quarters.length;
                int[] reach = HANDLE[quarter * 2];
                poseList.add(quarters[quarter].shifted(HANDLE[step][0] - reach[0], HANDLE[step][1] - reach[1]));
            }
            for (int phase = 0; phase < PHASES; phase++) poseList.add(poseList.get(phase).shifted(AHEAD_SHIFT, 0));
        }
        for (Pose pose : poseList) {
            frames.add(pose.mapping());
            cues.add(pose.cues());
        }
        return new SpriteArtSet(tiles.toArray(Pattern[]::new), List.copyOf(frames), List.copyOf(cues),
                art.paletteIndex(), art.basePatternIndex(), art.frameDelay(), art.bankSize(),
                art.animationProfile(), art.animationSet());
    }

    /** Only the script-driven sheet has the two grips without the swing and reaching poses. */
    private static boolean hasScriptedGrip(List<SpriteMappingFrame> frames) {
        return frames.size() == BASE + PHASES;
    }

    /** Straight down by the hands, or -1 when the sheet has no such frames. */
    public static int hanging(List<SpriteMappingFrame> frames, int phase) {
        return hasScriptedGrip(frames) || added(frames) ? BASE + Math.floorMod(phase, PHASES) : -1;
    }

    /** Straight down from a handle ahead of him, or -1 when the sheet has no such frames. */
    public static int hangingAhead(List<SpriteMappingFrame> frames, int phase) {
        return added(frames) ? SWING + HANDLE.length + Math.floorMod(phase, PHASES) : -1;
    }

    /** One of the eight angles of a full swing, or -1 when the sheet has no such frames. */
    public static int swinging(List<SpriteMappingFrame> frames, int step) {
        return added(frames) ? SWING + Math.floorMod(step, HANDLE.length) : -1;
    }

    private static boolean added(List<SpriteMappingFrame> frames) {
        return frames.size() == SWING + HANDLE.length + PHASES;
    }

    private record Pose(SpriteMappingFrame mapping, SpriteDplcFrame cues) {
        /** Swaps the axes: left becomes up, and down becomes right. */
        Pose transposed(List<Pattern> tiles) {
            var bank = new HashMap<Integer, Integer>();
            int slot = 0;
            for (var request : cues.requests()) {
                if (request.destinationOffset() >= 0) slot = request.destinationOffset();
                for (int i = 0; i < request.count(); i++) bank.put(slot++, request.startTile() + i);
            }
            int start = tiles.size();
            var pieces = new ArrayList<SpriteMappingPiece>();
            for (var piece : mapping.pieces()) {
                int first = tiles.size() - start;
                for (int column = 0; column < piece.heightTiles(); column++) {
                    for (int row = 0; row < piece.widthTiles(); row++) {
                        Integer source = bank.get(piece.tileIndex() + row * piece.heightTiles() + column);
                        tiles.add(transposed(source == null ? new Pattern() : tiles.get(source)));
                    }
                }
                pieces.add(new SpriteMappingPiece(piece.yOffset(), piece.xOffset(),
                        piece.heightTiles(), piece.widthTiles(), first, piece.vFlip(), piece.hFlip(),
                        piece.paletteIndex(), piece.priority()));
            }
            return new Pose(new SpriteMappingFrame(List.copyOf(pieces)), new SpriteDplcFrame(
                    List.of(new TileLoadRequest(start, tiles.size() - start, 0))));
        }

        Pose flipped(boolean horizontal, boolean vertical) {
            var pieces = new ArrayList<SpriteMappingPiece>();
            for (var piece : mapping.pieces()) {
                pieces.add(new SpriteMappingPiece(
                        horizontal ? -piece.xOffset() - piece.widthTiles() * Pattern.PATTERN_WIDTH : piece.xOffset(),
                        vertical ? -piece.yOffset() - piece.heightTiles() * Pattern.PATTERN_HEIGHT : piece.yOffset(),
                        piece.widthTiles(), piece.heightTiles(), piece.tileIndex(),
                        piece.hFlip() ^ horizontal, piece.vFlip() ^ vertical,
                        piece.paletteIndex(), piece.priority()));
            }
            return new Pose(new SpriteMappingFrame(List.copyOf(pieces)), cues);
        }

        Pose shifted(int x, int y) {
            return new Pose(new SpriteMappingFrame(mapping.pieces().stream().map(piece -> new SpriteMappingPiece(
                    piece.xOffset() + x, piece.yOffset() + y, piece.widthTiles(), piece.heightTiles(), piece.tileIndex(),
                    piece.hFlip(), piece.vFlip(), piece.paletteIndex(), piece.priority())).toList()), cues);
        }

        private static Pattern transposed(Pattern source) {
            var turned = new Pattern();
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    turned.setPixel(y, x, source.getPixel(x, y));
                }
            }
            return turned;
        }
    }
}
