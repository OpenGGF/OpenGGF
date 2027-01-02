package com.openggf.game.sonic3k.levelselect;

import java.util.List;

import static com.openggf.game.sonic3k.levelselect.Sonic3kLevelSelectConstants.PLANE_HEIGHT;
import static com.openggf.game.sonic3k.levelselect.Sonic3kLevelSelectConstants.PLANE_WIDTH;
import static com.openggf.game.sonic3k.levelselect.Sonic3kLevelSelectConstants.ZONE_NAME_TOTAL_CHARS;
import static com.openggf.game.sonic3k.levelselect.Sonic3kLevelSelectConstants.charToTile;

/** LS_Level_Order (sonic3k.asm:10169-10202) and LevelSelectText (sonic3k.asm:10589-10606). */
public final class Sonic3kLockedOnLevelSelect {
    private static final int LEFT_ROWS = 9;
    static final int SOUND_TEST = 32;
    static final int COUNT = SOUND_TEST + 1;

    private record Row(String name, int first, int second, char firstAct) {
        Row(String name, int first, int second) {
            this(name, first, second, '1');
        }
    }

    private static final List<Row> ROWS = List.of(
            new Row("ANGEL ISLAND", 0x0000, 0x0001),
            new Row("HYDROCITY", 0x0100, 0x0101),
            new Row("MARBLE GARDEN", 0x0200, 0x0201),
            new Row("CARNIVAL NIGHT", 0x0300, 0x0301),
            new Row("ICECAP", 0x0500, 0x0501),
            new Row("LAUNCH BASE", 0x0600, 0x0601),
            new Row("MUSHROOM HILL", 0x0700, 0x0701),
            new Row("FLYING BATTERY", 0x0400, 0x0401),
            new Row("SANDOPOLIS", 0x0800, 0x0801),
            new Row("LAVA REEF", 0x0900, 0x0901),
            new Row("LAVA REEF", 0x1600, 0x1601, '3'),
            new Row("SKY SANCTUARY", 0x0A00, 0x0A01),
            new Row("DEATHEGG", 0x0B00, 0x0B01),
            new Row("THE DOOMSDAY", 0x0C00, 0x1700),
            new Row("BONUS", 0x1400, 0x1500),
            new Row("SPECIAL STAGE", 0x4000, 0x4001),
            new Row("SOUND TEST  *", 0xFFFF, 0xFFFF, '*'));

    private Sonic3kLockedOnLevelSelect() {
    }

    /** The campaign rows precede the bonus and special stages and sound test. */
    public static void campaignEntries(java.util.function.ObjIntConsumer<String> visit) {
        for (Row row : ROWS) {
            if (row.first() == 0x1400) break;
            visit.accept(row.first() == 0x0C00 ? row.name() : row.name() + " " + row.firstAct(), row.first());
            String second = switch (row.second()) {
                case 0x1601 -> "HIDDEN PALACE";
                case 0x1700 -> "DEATH EGG BOSS";
                default -> row.name() + " " + (char) (row.firstAct() + 1);
            };
            visit.accept(second, row.second());
        }
    }

    static int word(int index) {
        Row row = ROWS.get(index / 2);
        return index % 2 == 0 ? row.first() : row.second();
    }

    // LevelSelect_SwitchTable (sonic3k.asm:10383-10416). Sound test consumes L/R itself.
    static int otherColumn(int index) {
        int leftCount = LEFT_ROWS * 2;
        return index < leftCount ? Math.min(index + leftCount, SOUND_TEST) : index - leftCount;
    }

    // LevSel_MarkTable (sonic3k.asm:10535-10570) and LevSel_MappingOffsets (sonic3k.asm:10571-10588).
    static int labelRow(int row) {
        return 1 + 3 * (row % LEFT_ROWS);
    }

    static int labelColumn(int row) {
        return row < LEFT_ROWS ? 3 : 22;
    }

    static int[] screenLayout() {
        int[] plane = new int[PLANE_WIDTH * PLANE_HEIGHT];
        for (int index = 0; index < ROWS.size(); index++) {
            Row row = ROWS.get(index);
            int label = labelRow(index) * PLANE_WIDTH + labelColumn(index);
            for (int character = 0; character < row.name().length(); character++) {
                plane[label + character] = charToTile(row.name().charAt(character));
            }
            int act = label + ZONE_NAME_TOTAL_CHARS;
            plane[act] = charToTile(row.firstAct());
            if (row.first() != row.second()) {
                plane[act + PLANE_WIDTH] = charToTile((char) (row.firstAct() + 1));
            }
        }
        return plane;
    }
}
