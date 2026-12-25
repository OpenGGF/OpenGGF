package com.openggf.game.soniccd.level;

import com.openggf.game.internal.LevelDebugPlacementProvider.Entry;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;

import java.util.ArrayList;
import java.util.List;

/** One row from the active stage's DebugItemIndex / DebugObjects. */
public record CdDebugItem(int id, int mappingAddress, int tile, int subtype, int flips, int subtype2, int frame) {
    // UpdateDebugMode (Level/Debug Mode.asm:48-108) and DebugModeLegacy (common/debug_mode.asm:39-105).
    static List<CdDebugItem> read(CdStageImage image, int table) {
        int count = image.u8(table);
        var items = new ArrayList<CdDebugItem>(count);
        for (int i = 0; i < count; i++) {
            int row = table + 2 + i * 12;
            items.add(new CdDebugItem(image.u8(row), image.u32(row + 2), image.u16(row + 6),
                    image.u8(row + 8), image.u8(row + 9) & 3, image.u8(row + 10), image.u8(row + 11)));
        }
        return List.copyOf(items);
    }

    public String artKey() {
        return "cd.debug." + mappingAddress + "." + tile + "." + frame;
    }

    Entry entry() {
        return new Entry(id, subtype, (level, x, y, flipX, flipY) -> {
            var renderer = level.getGameModule().getObjectArtProvider().getRenderer(artKey());
            if (renderer != null) renderer.drawFrameIndex(0, x, y, (flips & 1) != 0, (flips & 2) != 0,
                    CdObjectArtProvider.tilePalette(tile));
        });
    }
}
