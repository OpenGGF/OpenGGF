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
 * Which of the ROMs' own art sets (bodies, Super Sonic, tails, dust and the insta-shield)
 * {@link SharedPlayableArt#drawsWithoutComposites} proves drawable from resident tiles, and that
 * each proven set draws exactly what a private DPLC bank draws over long random sequences of
 * its animation scripts. Reports what each set costs once resident.
 */
@ExtendWith(SingletonResetExtension.class)
class TestSharedPlayableArtRom {
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1ArtMatchesThePrivateBank() throws Exception {
        var reader = RomByteReader.fromRom(TestEnvironment.currentRom());
        verify("S1", Map.of("sonic", new Sonic1PlayerArt(reader).loadSonic()), List.of());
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
        verify("S2", sets, List.of("sonic dust", "tails dust"));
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
        verify("S3K", sets, List.of("dust"));
    }

    /**
     * @param unprovable the sets with a piece that some DPLC writes only in part while another
     *                   frame reads it unwritten (the dust), so some frame sequence would
     *                   need composite tiles: their followers keep private banks
     */
    private static void verify(String game, Map<String, SpriteArtSet> sets, List<String> unprovable) {
        StringBuilder report = new StringBuilder("Shared follower art cost (" + game + "):");
        List<String> found = new ArrayList<>();
        for (var entry : sets.entrySet()) {
            SpriteArtSet art = entry.getValue();
            assertNotNull(art, entry.getKey());
            int cost = SharedPlayableArt.cost(art);
            boolean provable = SharedPlayableArt.drawsWithoutComposites(art);
            report.append(String.format("%n  %-12s bank %3d tiles, %3d frames, shared %5d pattern IDs "
                            + "(+%d blank run; cheaper from %d followers), drawable from resident tiles: %s",
                    entry.getKey(), art.bankSize(), art.mappingFrames().size(), cost, SharedPlayableArt.BLANK_RUN,
                    (cost + SharedPlayableArt.BLANK_RUN) / art.bankSize() + 1, provable));
            assertTrue(cost > 0, entry.getKey());
            if (!provable) {
                found.add(entry.getKey());
                assertFalse(SharedPlayableArt.cheaperShared(java.util.Collections.nCopies(1000, art))[0],
                        entry.getKey() + " is never shared");
                continue;
            }
            compareRandomSequences(game + " " + entry.getKey(), art);
        }
        System.out.println(report);
        assertEquals(unprovable, found, "shipped art sets drawable from resident tiles");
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
