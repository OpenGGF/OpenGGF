package com.openggf.mods.scene.host;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.RomSpriteRequest.DplcLayout;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Streamed sprites read one set of tile cues per mapping frame, whatever the cue table's first word
 * says. Super Sonic's table continues Sonic's, so its first word is not its length.
 */
class TestSceneStreamedSpriteFrames {
    private static final int ART = 0x100, MAPPINGS = 0x200, CUES = 0x300;

    @ParameterizedTest
    @CsvSource({"S1,PLAYER", "SCD,PLAYER", "S2,PLAYER", "S3K,PLAYER", "S3K,OBJECT"})
    void aCueTableThatContinuesAnotherStopsAtTheMappingFrames(GameId game, DplcLayout layout) {
        SceneRomArt art = SceneRomArtFactory.create(rom(game, layout), game, () -> null, null);
        int[] palette = new int[64];
        for (int colour = 1; colour < 16; colour++) palette[colour] = 0xFF000000 | colour;

        var set = art.sprites(RomSpriteRequest.streamed(ART, 4 * 32, MAPPINGS, CUES, layout, 0), palette);

        assertEquals(2, set.frameCount());
        for (int frame = 0; frame < 2; frame++) {
            int colour = 0xFF000000 | (frame + 2); // the frame's own cue: tile 1, then tile 2
            assertTrue(Arrays.stream(set.frame(frame).image().pixels()).allMatch(pixel -> pixel == colour),
                    game + " " + layout + " frame " + frame);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void superSonicLoadsWithinAPhonesMemory() throws Exception {
        SceneRomArt art = SceneRomArtFactory.create(GameServices.rom().getRom(), GameId.S3K, () -> null, null);
        art.read(0, 1);
        var thread = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

        long before = thread.getCurrentThreadAllocatedBytes();
        var set = art.sprites(RomSpriteRequest.streamed(Sonic3kConstants.ART_UNC_SONIC_ADDR,
                0x40060, Sonic3kConstants.MAP_SUPER_SONIC_ADDR,
                Sonic3kConstants.DPLC_SUPER_SONIC_ADDR, DplcLayout.PLAYER, 0), new int[64]);
        long allocated = thread.getCurrentThreadAllocatedBytes() - before;

        assertEquals(Sonic3kConstants.SUPER_SONIC_FRAME_COUNT, set.frameCount());
        assertTrue(set.frame(0xBA).width() > 8, "Super Sonic's standing frame has a picture");
        assertTrue(allocated < 32L << 20, "loading Super Sonic allocated " + (allocated >> 20) + " MB");
    }

    /** Two one-tile frames whose cue table claims 64 frames; the other 62 point past the ROM's end. */
    private static Rom rom(GameId game, DplcLayout layout) {
        ByteBuffer rom = ByteBuffer.allocate(0x1000);
        for (int tile = 0; tile < 4; tile++) {
            for (int i = 0; i < 32; i++) rom.put(ART + tile * 32 + i, (byte) ((tile + 1) * 0x11));
        }
        boolean byteCounts = game == GameId.S1 || game == GameId.SCD;
        rom.putShort(MAPPINGS, (short) 4).putShort(MAPPINGS + 2, (short) 0x20);
        for (int at : new int[] {MAPPINGS + 4, MAPPINGS + 0x20}) {
            // One piece of one tile at the origin: every other field of it is zero.
            if (byteCounts) rom.put(at, (byte) 1); else rom.putShort(at, (short) 1);
        }
        for (int frame = 0; frame < 64; frame++) rom.putShort(CUES + frame * 2, (short) 0xF000);
        rom.putShort(CUES, (short) 0x80).putShort(CUES + 2, (short) 0x90);
        for (int frame = 0; frame < 2; frame++) {
            int at = CUES + 0x80 + frame * 0x10, tile = frame + 1;
            if (game == GameId.S1) rom.put(at, (byte) 1).putShort(at + 1, (short) tile);
            else if (layout == DplcLayout.OBJECT) rom.putShort(at, (short) 0).putShort(at + 2, (short) (tile << 4));
            else rom.putShort(at, (short) 1).putShort(at + 2, (short) tile);
        }
        return Rom.fromReader(new RomByteReader(rom.array()), "streamed sprite table");
    }
}
