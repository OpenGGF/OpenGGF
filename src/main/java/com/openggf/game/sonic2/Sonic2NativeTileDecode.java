package com.openggf.game.sonic2;

import com.openggf.data.RomByteReader;
import com.openggf.game.InitStep;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.internal.NativeLevelLoadPlan.Section;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.level.resources.LoadOp;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The synchronous ROM pattern decode preceding the counted LoadZoneTiles uploads. */
record Sonic2NativeTileDecode(RomByteReader rom, int call, int patternWindowBase) {
    void appendSections(List<Section> sections, Supplier<Sonic2Level> level, TitleCardManager title) {
        sections.add(Section.waitFor(title::zoneTileDecodeRequested));
        sections.add(new Section(Phase.LEVEL_DATA_DECODE,
                () -> select(level.get().preparedTileDecodeOperations()),
                () -> true, List.of(),
                List.of(new InitStep("DecodeNativeTitleTiles",
                        "LoadZoneTiles (s2.asm:6471-6499) decodes the selected zone art before the counted waits",
                        () -> commit(level.get(), title)))));
        sections.add(Section.waitFor(title::finalTileUploadReturned));
    }

    NativeLevelLoadInputs select(List<LoadOp> operations) {
        if (rom.readU16BE(call) != 0x6100) {
            throw new IllegalArgumentException("Unverified S2 tile decode call");
        }
        int target = call + 2 + (short) rom.readU16BE(call + 2);
        var regions = new ArrayList<RegionSelection>();
        regions.add(new RegionSelection(call, 4));
        regions.add(new RegionSelection(target, 2));
        for (var operation : operations) {
            regions.add(new RegionSelection(patternWindowBase + operation.romAddr(), 2));
        }
        return NativeLevelLoadInputs.fromRom(rom, regions,
                operations.stream().map(LoadOp::destOffsetBytes).toList());
    }

    private static void commit(Sonic2Level level, TitleCardManager title) {
        try {
            level.materializeTitlePatterns();
            title.beginDecodedZoneTileUploads();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
