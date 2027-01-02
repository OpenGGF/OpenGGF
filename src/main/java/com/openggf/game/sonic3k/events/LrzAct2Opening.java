package com.openggf.game.sonic3k.events;

import com.openggf.data.Rom;
import com.openggf.game.internal.HostedEncounterEntry.Onward;
import com.openggf.game.sonic3k.Sonic3k;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.Block;

import java.io.IOException;

/**
 * Act 2's first columns, for a hosted exit which runs on out of the drill's arena. {@code loc_56CAA}
 * (sonic3k.asm:115393-115420) puts act 2's column 0 where act 1 has {@code $2C00}, so its rocks, cooled
 * lava and crystal cave continue the arena's own ground. Only the layout row and the floor shapes come
 * from act 2 here. {@link Sonic3kLRZEvents} has already queued its blocks and art as the game does.
 */
public final class LrzAct2Opening {
    /** Where act 2's first column lies in act 1. */
    public static final int LEFT = 0x2C00;
    private static final int ACT2 = Sonic3kZoneIds.ZONE_LRZ * 2 + 1;
    private static final int COLUMN = 0x80;
    /** The last rock ends here, on block $C8. */
    private static final int ROCKS_END = 0x2B2;
    /** Column 6 is nothing but cooled lava, and the crystals begin at column 9. */
    private static final int LAVA_COLUMN = 6, CRYSTALS = 0x480;
    /** Columns 10 to 14 are the same piece of cave. */
    private static final int CAVE_COLUMN = 10;
    /** More than a step of the fastest runner, and the picture can be a step late. */
    private static final int MARGIN = 32;

    private LrzAct2Opening() { }

    /**
     * {@code loc_78B08} (sonic3k.asm:160612-160628) recolours the whole picture once the rocks have left
     * its 320 pixels, before the crystals enter them. A wider view needs more lava between the two.
     */
    static int extraColumns(int viewWidth) {
        return Math.max(0, Math.ceilDiv(viewWidth + MARGIN - (CRYSTALS - ROCKS_END), COLUMN));
    }

    static boolean rocksLeft(int viewLeft) { return viewLeft >= LEFT + com.openggf.game.sonic3k.objects.LrzPostDefeatCameraReleaseInstance.SIBLING_CAMERA_X; }

    static Onward columns(Rom rom, Sonic3kLevel level, int viewWidth) throws IOException {
        int address = rom.read32BitAddr(Sonic3kConstants.LEVEL_PTRS_ADDR
                + ACT2 * Sonic3kConstants.LEVEL_PTRS_ENTRY_SIZE) & 0xFFFFFF;
        byte[] layout = rom.readBytes(address, Sonic3kConstants.LEVEL_LAYOUT_TOTAL_SIZE);
        int rows = word(layout, 4), extra = extraColumns(viewWidth);
        var ids = new Block[rows][CAVE_COLUMN + 1];
        for (int row = 0; row < rows; row++) {
            int start = Sonic3kLevel.decodeLayoutRowOffset(word(layout, Sonic3kConstants.LEVEL_LAYOUT_HEADER_SIZE + row * 4));
            for (int column = 0; start >= 0 && column <= CAVE_COLUMN; column++) {
                ids[row][column] = level.getBlock(Byte.toUnsignedInt(layout[start + column]));
            }
        }
        return new Onward(LEFT + (CAVE_COLUMN + extra) * COLUMN, (x, y) -> {
            int column = Math.floorDiv(x - LEFT, COLUMN), row = Math.floorDiv(y, COLUMN);
            // Act 2's blocks have replaced act 1's own, which only a wide view could still see left of the arena.
            if (column > LAVA_COLUMN) column = Math.max(LAVA_COLUMN, column - extra);
            return row < 0 || row >= rows ? null : ids[row][Math.clamp(column, 0, CAVE_COLUMN)];
        });
    }

    /** {@code loc_56CAA}'s LoadSolids. The blocks' numbers mean other shapes in act 1. */
    static void applyChunks(Rom rom, Sonic3kLevel level, byte[] chunks, int offset) throws IOException {
        level.applyChunkOverlay(chunks, offset, Sonic3k.solidIndices(rom, ACT2));
    }

    private static int word(byte[] data, int at) { return (data[at] & 0xFF) << 8 | data[at + 1] & 0xFF; }
}
