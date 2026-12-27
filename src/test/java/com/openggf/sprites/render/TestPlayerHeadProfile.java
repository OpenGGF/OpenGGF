package com.openggf.sprites.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.openggf.data.RomByteReader;
import com.openggf.game.sonic1.Sonic1;
import com.openggf.game.sonic2.Sonic2;
import com.openggf.game.sonic3k.Sonic3k;
import com.openggf.game.sonic3k.Sonic3kPlayerArt;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpriteSheet;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The reviewed head masks are found by digest, so the digested bytes may never change. */
class TestPlayerHeadProfile {
    /** Sizes on both sides of the gathering buffer's end, with ints between the tiles. */
    @Test
    void digestsMatchOneStreamOfTheSameBytes() throws Exception {
        for (int tiles : new int[] {0, 1, 126, 127, 128, 129, 300}) {
            Pattern[] art = tiles(tiles);
            var frames = new ArrayList<SpriteMappingFrame>();
            var loads = new ArrayList<SpriteDplcFrame>();
            for (int f = 0; f < 250; f++) {
                frames.add(new SpriteMappingFrame(tiles == 0 ? List.of() : List.of(
                        new SpriteMappingPiece(-f, f * 7, 1, 1, f % tiles, f % 2 == 0, f % 3 == 0, f % 4, f % 5 == 0),
                        new SpriteMappingPiece(f, -300, 1, 1, tiles - 1, false, true, 1, true))));
                loads.add(new SpriteDplcFrame(List.of(new TileLoadRequest(f * 300, f % 16 + 1, f))));
            }
            var set = new SpriteArtSet(art, frames, loads, 0, 0, 0, 0, null, null);
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            out.writeInt(art.length);
            for (Pattern tile : art) write(out, tile);
            out.writeInt(frames.size());
            for (var frame : frames) {
                out.writeInt(frame.pieces().size());
                for (var p : frame.pieces()) {
                    for (int value : new int[] {p.xOffset(), p.yOffset(), p.widthTiles(), p.heightTiles(), p.tileIndex(),
                            p.hFlip() ? 1 : 0, p.vFlip() ? 1 : 0, p.paletteIndex(), p.priority() ? 1 : 0}) {
                        out.writeInt(value);
                    }
                }
            }
            out.writeInt(loads.size());
            for (var load : loads) {
                out.writeInt(load.requests().size());
                for (var request : load.requests()) {
                    out.writeInt(request.startTile());
                    out.writeInt(request.count());
                    out.writeInt(request.destinationOffset());
                }
            }
            assertEquals(sha256(bytes), PlayerHeadProfile.fingerprint(set), tiles + " player tiles");

            bytes.reset();
            out.writeInt(frames.size());
            for (var frame : frames) {
                out.writeInt(frame.pieces().size());
                for (var p : frame.pieces()) {
                    for (int value : new int[] {p.xOffset(), p.yOffset(), p.widthTiles(), p.heightTiles(),
                            p.hFlip() ? 1 : 0, p.vFlip() ? 1 : 0}) {
                        out.writeInt(value);
                    }
                    write(out, art[p.tileIndex()]);
                }
            }
            assertEquals(sha256(bytes), PlayerHeadProfile.fingerprint(new Sheet(art, frames)), tiles + " object tiles");
        }
    }

    @Nested @RequiresRom(SonicGame.SONIC_1)
    class Sonic1Players {
        @Test
        void keepTheirReviewedMasks() throws Exception {
            var game = new Sonic1(TestEnvironment.currentRom());
            assertProfile("s1", game.loadPlayerSpriteArt("sonic"));
        }
    }

    @Nested @RequiresRom(SonicGame.SONIC_2)
    class Sonic2Players {
        @Test
        void keepTheirReviewedMasks() throws Exception {
            var game = new Sonic2(TestEnvironment.currentRom());
            assertProfile("s2", game.loadPlayerSpriteArt("sonic"));
            assertProfile("s2-tails", game.loadPlayerSpriteArt("tails"));
        }
    }

    @Nested @RequiresRom(SonicGame.SONIC_3K)
    class Sonic3kPlayers {
        @Test
        void keepTheirReviewedMasks() throws Exception {
            var rom = TestEnvironment.currentRom();
            var game = new Sonic3k(rom);
            assertProfile("s3k", game.loadPlayerSpriteArt("sonic"));
            assertProfile("s3k-tails", game.loadPlayerSpriteArt("tails"));
            assertProfile("s3k-knuckles", game.loadPlayerSpriteArt("knuckles"));
            assertProfile("s3k-super-sonic", new Sonic3kPlayerArt(RomByteReader.fromRom(rom)).loadSuperSonicArtSet());
        }
    }

    private static void assertProfile(String id, SpriteArtSet art) {
        var profile = PlayerHeadProfile.resolve(art);
        assertNotNull(profile, id + " art no longer matches a reviewed profile");
        assertEquals(id, profile.id());
    }

    /** Values above 15 must be masked to the low nibble, as the original digest did. */
    private static Pattern[] tiles(int count) {
        var tiles = new Pattern[count];
        for (int t = 0; t < count; t++) {
            tiles[t] = new Pattern();
            for (int i = 0; i < 64; i++) tiles[t].setPixel(i % 8, i / 8, (byte) (t * 13 + i * 5));
        }
        return tiles;
    }

    private static void write(DataOutputStream out, Pattern tile) throws Exception {
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) out.writeByte(tile.getPixel(x, y) & 15);
    }

    private static String sha256(ByteArrayOutputStream bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
    }

    private record Sheet(Pattern[] getPatterns, List<SpriteMappingFrame> frames) implements SpriteSheet<SpriteMappingFrame> {
        @Override public int getFrameCount() { return frames.size(); }
        @Override public SpriteMappingFrame getFrame(int index) { return frames.get(index); }
        @Override public int getPaletteIndex() { return 0; }
        @Override public int getFrameDelay() { return 0; }
    }
}
