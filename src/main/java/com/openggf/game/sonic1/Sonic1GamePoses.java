package com.openggf.game.sonic1;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameDataSource;
import com.openggf.game.LookArt;
import com.openggf.game.internal.GamePoseSource;
import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.game.sonic1.specialstage.Sonic1SpecialStageDataLoader;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Pattern;
import com.openggf.level.objects.creation.CreationDefinition.Frame;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The identifiers and pose order are storage contracts, independent of ROM addresses or editor language. */
enum Sonic1GamePoses implements GamePoseSource {
    INSTANCE;

    // SS_BGLoad (_inc/Special Stage Background & Palette Cycle.asm:6-62) alternates chunks 0
    // and 1 for the grid. SS_BG_Modes (_inc/Special Stage Background & Palette Cycle.asm:226-234)
    // identifies the other six. Walk from the bird towards the grid, then out to the fish.
    private static final int[] BIRD_TO_FISH = {7, 6, 5, 2, 3, 4};

    private static final List<Sheet> SHEETS = List.of(
            new Sheet("special-bird-fish", () -> UiMessages.text("editor.pose.birdFish"), Sonic1GamePoses::special),
            new Sheet("chopper", () -> UiMessages.text("editor.pose.chopper"), Sonic1GamePoses::chopper));

    @Override public List<Sheet> sheets() { return SHEETS; }

    private static Pictures chopper(GameDataSource media) throws IOException {
        var rom = media.rom().orElseThrow();
        var art = new Sonic1ObjectArt(rom, RomByteReader.fromRom(rom));
        var sheet = art.buildArtSheetFromRom(Sonic1Constants.ART_NEM_CHOPPER_ADDR,
                Sonic1Constants.MAP_CHOPPER_ADDR, 0, 1);
        // Map_Chop_internal (_maps/Chopper.asm:4-14) centres both 4×4 pieces at the same anchor.
        if (sheet == null || sheet.getFrameCount() != 2) throw new IOException("Missing Chopper poses");
        var poses = new ArrayList<Frame>();
        for (int i = 0; i < sheet.getFrameCount(); i++) {
            var raster = LookArt.source(sheet, i).raster();
            poses.add(new Frame(LookArt.canvas(raster, -16, -16, 32, 32)));
        }
        return new Pictures(32, 32, 0, poses);
    }

    private static Pictures special(GameDataSource media) throws IOException {
        var loader = new Sonic1SpecialStageDataLoader(media.rom().orElseThrow());
        return birdFish(loader.birdFishMappings(), loader.getBgFishPatterns());
    }

    static Pictures birdFish(byte[] mappings, Pattern[] art) throws IOException {
        if (mappings.length != 8 * 0x80) throw new IOException("Missing special stage poses");
        var poses = new ArrayList<Frame>();
        for (int chunk : BIRD_TO_FISH) {
            byte[] pixels = new byte[64 * 64];
            for (int tile = 0; tile < 64; tile++) {
                int at = chunk * 0x80 + tile * 2;
                int word = (mappings[at] & 255) << 8 | (mappings[at + 1] & 255);
                int index = (word & 0x7ff) - Sonic1Constants.ARTTILE_SS_BG_FISH;
                if (index < 0 || index >= art.length) throw new IOException("Invalid special stage pose tile");
                int left = (tile % 8) * 8, top = (tile / 8) * 8;
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        pixels[(top + y) * 64 + left + x] = art[index].getPixel(
                                (word & 0x0800) == 0 ? x : 7 - x, (word & 0x1000) == 0 ? y : 7 - y);
                    }
                }
            }
            poses.add(new Frame(pixels));
        }
        // Match the source palette line. The current level supplies its colours, as for an ordinary drawing.
        return new Pictures(64, 64, 2, poses);
    }
}
