package com.openggf.sprites.render;

import com.openggf.data.RomByteReader;
import com.openggf.game.sonic1.Sonic1PlayerArt;
import com.openggf.game.sonic2.Sonic2DustArt;
import com.openggf.game.sonic2.Sonic2PlayerArt;
import com.openggf.game.sonic3k.S3kSpriteDataLoader;
import com.openggf.game.sonic3k.Sonic3kDustArt;
import com.openggf.game.sonic3k.Sonic3kPlayerArt;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Shared follower art draws exactly what a private DPLC bank draws for the ROMs' own art sets
 * (bodies, Super Sonic, tails, dust and the insta-shield), over long random sequences of their
 * animation scripts, and reports what each art set costs once resident.
 */
@ExtendWith(SingletonResetExtension.class)
class TestSharedPlayableArtRom {
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1ArtMatchesThePrivateBank() throws Exception {
        var reader = RomByteReader.fromRom(TestEnvironment.currentRom());
        verify("S1", Map.of("sonic", new Sonic1PlayerArt(reader).loadSonic()));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2ArtMatchesThePrivateBank() throws Exception {
        var reader = RomByteReader.fromRom(TestEnvironment.currentRom());
        var player = new Sonic2PlayerArt(reader);
        var dust = new Sonic2DustArt(reader);
        Map<String, SpriteArtSet> sets = new LinkedHashMap<>();
        sets.put("sonic", player.loadSonic());
        sets.put("tails", player.loadTails());
        sets.put("sonic dust", dust.loadSonicDust());
        sets.put("tails dust", dust.loadTailsDust());
        verify("S2", sets);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kArtMatchesThePrivateBank() throws Exception {
        var reader = RomByteReader.fromRom(TestEnvironment.currentRom());
        var player = new Sonic3kPlayerArt(reader);
        Map<String, SpriteArtSet> sets = new LinkedHashMap<>();
        sets.put("sonic", player.loadSonic());
        sets.put("super sonic", player.loadSuperSonicArtSet());
        sets.put("tails", player.loadTails());
        sets.put("tails tail", player.loadTailsTail());
        sets.put("knuckles", player.loadKnuckles());
        sets.put("dust", new Sonic3kDustArt(reader).loadForCharacter("sonic"));
        sets.put("insta-shield", instaShield(reader));
        verify("S3K", sets);
    }

    private static void verify(String game, Map<String, SpriteArtSet> sets) {
        StringBuilder report = new StringBuilder("Shared follower art cost (" + game + "):");
        for (var entry : sets.entrySet()) {
            SpriteArtSet art = entry.getValue();
            assertNotNull(art, entry.getKey());
            int cost = SharedPlayableArt.cost(art);
            long distinct = art.dplcFrames().stream().map(SpriteDplcFrame::requests)
                    .filter(requests -> !requests.isEmpty()).distinct().count();
            report.append(String.format("%n  %-12s bank %3d tiles, %3d frames, %3d distinct DPLCs, "
                            + "shared %5d pattern IDs (= %.1f private banks)",
                    entry.getKey(), art.bankSize(), art.mappingFrames().size(),
                    distinct, cost, cost / (double) art.bankSize()));
            assertTrue(cost > 0, entry.getKey());
            report.append(diagnose(art));
            compareRandomSequences(game + " " + entry.getKey(), art);
        }
        System.out.println(report);
    }

    private static String diagnose(SpriteArtSet art) {
        int staleFrames = 0, emptyFrames = 0, pieces = 0, splitPieces = 0, stalePieces = 0;
        StringBuilder which = new StringBuilder();
        int cap = art.bankSize();
        for (int f = 0; f < art.mappingFrames().size(); f++) {
            var dplc = f < art.dplcFrames().size() ? art.dplcFrames().get(f) : null;
            if (dplc == null || dplc.requests().isEmpty()) { emptyFrames++; continue; }
            int[] src = new int[Math.max(cap, 1)];
            java.util.Arrays.fill(src, -1);
            int dst = 0;
            outer:
            for (var r : dplc.requests()) {
                if (r.destinationOffset() >= 0) dst = r.destinationOffset();
                for (int i = 0; i < r.count(); i++) { if (dst >= cap) break outer; src[dst++] = r.startTile() + i; }
            }
            boolean stale = false;
            for (var piece : art.mappingFrames().get(f).pieces()) {
                pieces++;
                int n = piece.widthTiles() * piece.heightTiles();
                boolean pieceStale = false, split = false;
                for (int i = 0; i < n; i++) {
                    int slot = piece.tileIndex() + i;
                    if (slot < 0 || slot >= cap || src[slot] < 0) pieceStale = true;
                    else if (i > 0 && slot - 1 < cap && src[slot - 1] >= 0 && src[slot] != src[slot - 1] + 1) split = true;
                }
                if (pieceStale) { stalePieces++; stale = true; }
                if (split) splitPieces++;
            }
            if (stale) { staleFrames++; if (which.length() < 200) which.append(f).append(' '); }
        }
        return String.format("%n      empty-DPLC frames %d, frames reading unwritten slots %d [%s], pieces %d, "
                + "stale pieces %d, pieces spanning source runs %d", emptyFrames, staleFrames, which.toString().trim(),
                pieces, stalePieces, splitPieces);
    }

    private static void compareRandomSequences(String name, SpriteArtSet art) {
        var graphics = new GraphicsManager();
        var privateRenderer = new PlayerSpriteRenderer(art, graphics);
        var follower = new SharedPlayableArt(TestSharedPlayableArt.allocator()).renderer(art, graphics);
        List<List<Integer>> scripts = scripts(art);
        Random random = new Random(0x5EED);
        for (int round = 0; round < 1500; round++) {
            if (random.nextInt(50) == 0) {
                privateRenderer.invalidateDplcCache();
                follower.invalidateDplcCache();
            }
            for (int frame : scripts.get(random.nextInt(scripts.size()))) {
                assertEquals(TestSharedPlayableArt.drawn(privateRenderer, frame),
                        TestSharedPlayableArt.drawn(follower, frame), name + " round " + round + " frame " + frame);
            }
        }
    }

    /** The art's own animation scripts, or every frame in order when it has none. */
    private static List<List<Integer>> scripts(SpriteArtSet art) {
        List<List<Integer>> scripts = new ArrayList<>();
        int frames = art.mappingFrames().size();
        if (art.animationSet() != null) {
            for (SpriteAnimationScript script : art.animationSet().getAllScripts().values()) {
                List<Integer> valid = script.frames().stream().filter(frame -> frame >= 0 && frame < frames).toList();
                if (!valid.isEmpty()) scripts.add(valid);
            }
        }
        if (scripts.isEmpty()) {
            List<Integer> all = new ArrayList<>();
            for (int frame = 0; frame < frames; frame++) all.add(frame);
            scripts.add(all);
        }
        return scripts;
    }

    /** Built as Sonic3kObjectArtProvider loads Obj_InstaShield's art. */
    private static SpriteArtSet instaShield(RomByteReader reader) throws Exception {
        var tiles = S3kSpriteDataLoader.loadArtTiles(reader,
                Sonic3kConstants.ART_UNC_INSTA_SHIELD_ADDR, Sonic3kConstants.ART_UNC_INSTA_SHIELD_SIZE);
        var mappings = S3kSpriteDataLoader.loadMappingFrames(reader, Sonic3kConstants.MAP_INSTA_SHIELD_ADDR);
        List<SpriteDplcFrame> dplcs = new ArrayList<>(
                S3kSpriteDataLoader.loadDplcFrames(reader, Sonic3kConstants.DPLC_INSTA_SHIELD_ADDR));
        if (dplcs.size() > mappings.size()) dplcs = new ArrayList<>(dplcs.subList(0, mappings.size()));
        while (dplcs.size() < mappings.size()) dplcs.add(new SpriteDplcFrame(List.of()));
        var animations = S3kSpriteDataLoader.loadAnimationSet(reader,
                Sonic3kConstants.ANI_INSTA_SHIELD_ADDR, Sonic3kConstants.ANI_INSTA_SHIELD_COUNT);
        return new SpriteArtSet(tiles, mappings, dplcs, 0, 0x79C, 1,
                S3kSpriteDataLoader.resolveBankSize(dplcs, mappings), null, animations);
    }
}
