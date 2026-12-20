package openggf.bossrush;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.ui.CompactFont;

import java.util.Arrays;

import static com.openggf.mods.scene.RomSpriteRequest.Compression.*;
import static com.openggf.mods.ui.MenuTheme.GOLD;
import static com.openggf.mods.ui.MenuTheme.HEAD;
import static com.openggf.mods.ui.MenuTheme.HEADER_H;

/** A scene-owned snapshot of the finishing cartridge's results graphics. */
record BossRushTally(SceneImage heading, SceneSprite total, SceneImage digits, SceneImage colon) {
    private static final int SEPARATOR_ADVANCE = 6;

    static BossRushTally load(SceneArt art, BossRushRun run) {
        return load(art, run.currentEncounter().gameId(), run.settings().character(), run.result().cleared());
    }

    static BossRushTally load(SceneArt art, String game, BossRushSettings.Character runner, boolean cleared) {
        if (art == null) return null;
        SceneRomArt rom = art.rom(game);
        if (rom == null) return null;
        // Operands from Sonic1RomProfile and Sonic2RomAddresses. Use them only
        // with the exact cartridge revision they describe.
        return switch (rom.romSha1()) {
            case "6ddb7de1e17e7f6cdb88927bd906352030daa194" -> sonic1(rom, cleared, true);
            case "69e102855d4389c3fd1a8f3dc7d193f8eee5fe5b" -> sonic1(rom, cleared, false);
            case "14dd06fc3aa19a59a818ea1f6de150c9061b14d4" -> sonic2(rom, runner, cleared, true);
            case "8bca5dcef1af3e00098666fd892dc1c2a76333f9" -> sonic2(rom, runner, cleared, false);
            case "cfbf98c36c776677290a872547ac47c53d2761d6" -> sonic3k(rom, runner, cleared);
            default -> null;
        };
    }

    private static BossRushTally sonic1(SceneRomArt rom, boolean cleared, boolean rev00) {
        int[] palette = rom.palette(rev00 ? 0x23A8 : 0x23A0, 16);
        // Nem_TitleCard (sonic.asm:4676) supplies M_Got_SonicHas (_maps/Title Cards.asm:185-195)
        // and M_Got_Passed (_maps/Title Cards.asm:197-204). Spell TOTAL from the same
        // alphabet, including T and L from M_Card_LZ (_maps/Title Cards.asm:46-55).
        var font = rom.tiles(rev00 ? 0x38D5A : 0x39204, NEMESIS, 0, 35, 2, true, palette);
        var title = cleared
                ? join(8, letters(font, 0x3E, 0x32, 0x2E, 0x20, 8), letters(font, 0x1C, 0, 0x3E),
                        letters(font, 0x36, 0, 0x3E, 0x3E, 0x10, 0xC))
                : gameOver(rom, palette, rev00 ? 0x3A1CE : 0x3A678, rev00 ? 0xCBA4 : 0xD232);
        return classic(title, letters(font, 0x42, 0x32, 0x42, 0, 0x26),
                rom, rev00 ? 0x1CADA : 0x1D2A6, palette);
    }

    private static SceneImage letters(SceneImage font, int... tiles) {
        SceneImage[] word = new SceneImage[tiles.length];
        for (int i = 0; i < tiles.length; i++) {
            // Two vertically stacked tiles per column. I occupies just one column.
            word[i] = font.crop(tiles[i] * 4, 0, tiles[i] == 0x20 ? 8 : 16, 16);
        }
        return join(0, word);
    }

    private static BossRushTally sonic2(SceneRomArt rom, BossRushSettings.Character runner,
                                        boolean cleared, boolean rev00) {
        // Pal_BGND (s2.asm:3910) includes both shared palette lines.
        int[] palette = rom.palette(rev00 ? 0x29D6 : 0x29E2, 32);
        // PlrList_ResultsTails (s2.asm:90025-90030) combines TitleCard at $580
        // and ResultsText at $5B0 for MapUnc_EOLTitleCards (s2.asm:28824-28841).
        var results = rom.sprites(RomSpriteRequest.of(0x7E86A, NEMESIS, 0x14CBC, 0)
                .withTileOffset(0x5B0).withMappingFrameCount(10), palette);
        SceneImage title;
        if (cleared) {
            // EOL_Sonic, EOL_Tails and EOL_Through (s2.asm:28844-28891) reuse
            // N and O from the title card. Fill only the gaps in the results map.
            var no = rom.tiles(0x7D22C, NEMESIS, 4, 4, 2, true, palette);
            boolean tails = runner == BossRushSettings.Character.TAILS;
            var got = results.frame(tails ? 2 : 0).image();
            var through = results.frame(3).image();
            var o = no.crop(16, 0, 16, 16);
            if (!tails) {
                got = insert(got, 16, o);
                got = insert(got, 32, no.crop(0, 0, 16, 16));
            }
            title = join(8, insert(got, tails ? 93 : 96, o), insert(through, 48, o));
        } else {
            title = gameOver(rom, palette, 0x7B400, 0x14C6C);
        }
        // EOL_Total (s2.asm:28904-28910), omitting the score columns and trailing zero.
        return classic(title, results.frame(9).image().crop(0, 0, 44, 16),
                rom, rev00 ? 0x4133C : 0x4134C, palette);
    }

    private static SceneImage insert(SceneImage line, int x, SceneImage letter) {
        int[] row = line.pixels();
        copyWord(letter, row, line.width(), x);
        return new SceneImage(line.width(), line.height(), row);
    }

    private static BossRushTally sonic3k(SceneRomArt rom, BossRushSettings.Character runner, boolean cleared) {
        // Obj_LevelResultsInit (sonic3k.asm:62557-62569) and loc_2DB1C (sonic3k.asm:62572-62585).
        // Use the act-one name destination from loc_2DB58 (sonic3k.asm:62587-62592)
        // and Pal_SonicTails (sonic3k.asm:200671-200673) after gameplay teardown.
        int[] palette = rom.palette(0xA8A3C, 32);
        var general = rom.sprites(RomSpriteRequest.of(0xD6A62, KOSINSKI_MODULED, 0x2F26A, 0)
                .withTileOffset(0x520), palette);
        SceneImage title;
        if (cleared) {
            var name = switch (runner) {
                case SONIC -> character(rom, palette, 0x15B95C, 0x13);
                case TAILS -> character(rom, palette, 0x39AB6A, 0x15);
                case KNUCKLES -> character(rom, palette, 0xD67F0, 0x16);
            };
            // ObjArray_LevResults (sonic3k.asm:62964-62992) places THROUGH on
            // a second line. Keep the mapped words intact on one line above the splits.
            title = join(8, name, general.frame(0x11).image(), general.frame(0x10).image());
        } else {
            title = gameOver(rom, palette, 0x191DE4, 0x2EDD0);
        }
        // Map_Results (sonic3k.asm:64315-64316) starts the digits at word_2F2E2.
        // word_2F332 (General/Sprites/Results/Map - Results.asm:82-85) places the ball
        // at (36, -10). Keep the sprite origin on the TOTAL letters and digits.
        var digits = new SceneImage[10];
        for (int i = 0; i < digits.length; i++) digits[i] = general.frame(i + 1).image();
        // ArtUnc_HUDDigits (sonic3k.asm:18241-18243) ends with the colon.
        // Use the same palette line as the mapped results numerals.
        var colon = rom.tiles(0xE18A, UNCOMPRESSED, 20, 1, 2, true, Arrays.copyOfRange(palette, 16, 32));
        return new BossRushTally(title, general.frame(0xB), join(0, digits), colon.crop(2, 0, 3, 16));
    }

    private static SceneImage character(SceneRomArt rom, int[] palette, int address, int frame) {
        return rom.sprites(RomSpriteRequest.of(address, KOSINSKI_MODULED, 0x2F26A, 0)
                .withTileOffset(0x578), palette).frame(frame).image();
    }

    // Art_Hud (sonic.asm:4339-4340) and Art_Hud (s2.asm:88564-88566).
    // The colon follows ten pairs of digit tiles, one pixel farther right than in S3&K.
    private static BossRushTally classic(SceneImage title, SceneImage total, SceneRomArt rom,
                                         int address, int[] palette) {
        var clock = rom.tiles(address, UNCOMPRESSED, 0, 11, 2, true, palette);
        return new BossRushTally(title, SceneSprite.of(total), clock.crop(0, 0, 80, 16), clock.crop(83, 0, 3, 16));
    }

    private static SceneImage gameOver(SceneRomArt rom, int[] palette, int art, int map) {
        // Map_Over_internal (_maps/Game Over.asm:4-18), Obj39_MapUnc_14C6C (s2.asm:28816)
        // and Map_GameOver (sonic3k.asm:64311-64312) all use the same 16-pixel gap.
        var words = rom.sprites(RomSpriteRequest.of(art, NEMESIS, map, 0).withMappingFrameCount(2), palette);
        return join(16, words.frame(0).image(), words.frame(1).image());
    }

    private static SceneImage join(int gap, SceneImage... words) {
        int width = gap * (words.length - 1);
        for (var word : words) width += word.width();
        int[] row = new int[width * 16];
        int x = 0;
        for (var word : words) {
            copyWord(word, row, width, x);
            x += word.width() + gap;
        }
        return new SceneImage(width, 16, row);
    }

    private static void copyWord(SceneImage word, int[] row, int width, int x) {
        int[] pixels = word.pixels();
        for (int y = 0; y < 16; y++) {
            System.arraycopy(pixels, y * word.width(), row, y * width + x, word.width());
        }
    }

    void drawHeading(SceneCanvas canvas, String pages) {
        drawHeading(canvas, pages, null);
    }

    void drawHeading(SceneCanvas canvas, String pages, ModMessages messages) {
        // Centre the cartridge lettering in the header. The page caption
        // interrupts the gold rule instead of competing for its top margin.
        int ruleY = HEADER_H + 4;
        canvas.fill(0, HEADER_H - 2, canvas.width(), ruleY - (HEADER_H - 2), HEAD);
        canvas.fill(0, ruleY, canvas.width(), 1, GOLD);
        canvas.fill(0, ruleY + 1, canvas.width(), 1, 0xFF664405); // SceneMenuChrome.page rule shadow
        canvas.draw(heading, (canvas.width() - heading.width()) / 2, (ruleY - heading.height()) / 2);
        String title = BossRushText.msg(messages, "menu.title", "BOSS RUSH");
        String caption = title + pages;
        int width = BossRushText.compactWidth(canvas, caption);
        int height = BossRushText.compactHeight(caption);
        int left = (canvas.width() - width) / 2;
        if (BossRushText.compactSafe(caption)) {
            canvas.fill(left - 5, ruleY - 4, width + 10, 9, HEAD);
            CompactFont.draw(canvas, caption, left, ruleY - 3, 1, GOLD);
        } else {
            int top = Math.max(heading.height() + 2, ruleY - height / 2);
            canvas.fill(left - 5, top - 1, width + 10, height + 2, HEAD);
            canvas.text(caption, left, top, GOLD);
        }
    }

    static int timeWidth(String time) {
        return (time.length() - 2) * 8 + 2 * SEPARATOR_ADVANCE;
    }

    void drawTime(SceneCanvas canvas, String time, int left, int centre, int y) {
        canvas.draw(total, left, y, SceneDraw.plain());
        int x = centre - timeWidth(time) / 2;
        for (int i = 0; i < time.length(); i++) {
            char c = time.charAt(i);
            if (c == ':' || c == '.') {
                if (c == ':') {
                    canvas.draw(colon, x + 2, y);
                } else {
                    // As in the in-run HUD, carry both ink rows and the shadow
                    // across the tile boundary. Align the shadow with the digits.
                    canvas.drawRegion(colon, 0, 7, 3, 3, x + 2, y + 9, 3, 3, SceneDraw.plain());
                }
                x += SEPARATOR_ADVANCE;
            } else {
                canvas.drawRegion(digits, (c - '0') * 8, 0, 8, 16, x, y, 8, 16, SceneDraw.plain());
                x += 8;
            }
        }
    }
}
