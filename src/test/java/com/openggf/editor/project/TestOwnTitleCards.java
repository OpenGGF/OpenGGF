package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.*;
import com.openggf.game.sonic1.titlecard.Sonic1TitleCardManager;
import com.openggf.game.sonic1.titlecard.Sonic1TitleCardState;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.game.sonic2.titlecard.TitleCardState;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardState;
import com.openggf.graphics.RgbaImage;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The title cards of a creator's acts, taken from the running games. Pictures: {@code -Dtitle.pictures=<folder>}. */
@Isolated
class TestOwnTitleCards {
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "none",
            "off", null, null, null, null, true, false);
    @TempDir Path directory;

    /** The ROM's own card is the measure: the same words must look the same, wherever they come from. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void anActNamedLikeAStockZoneHasThatZonesCard(GameId game) throws Exception {
        String name = switch (game) { case S1 -> "Star Light"; case S2 -> "Metropolis Zone"; default -> "Lava Reef"; };
        int stockZone = switch (game) { case S1 -> 4; case S2 -> 7; default -> 9; };
        Path mod = mod(game, name, name, "Alone");
        for (int act = 0; act < 2; act++) {
            var stock = card(game, null, stockZone, act, "stock-" + act);
            var own = card(game, mod, -1, act, "own-" + act);
            // Sonic 2 colours the panels behind the letters from the level, so there only the lettering is compared.
            var expected = lettering(stock);
            var actual = lettering(own);
            assertTrue(expected.equals(actual), "act " + (act + 1) + ": " + difference(expected, actual));
        }
    }

    /** Letters that no ROM has, and an act that is alone with its name. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void everyNameIsShownWholeAndASingleActHasNoNumber(GameId game) throws Exception {
        String[] names = {"Alone", "Jazzy Quartz 2", "Où est l'été?", "Тайная база", "ひみつの森", "القلعة", "The Very Long Name of a Level"};
        Path mod = mod(game, names);
        var seen = new ArrayList<List<Integer>>();
        for (int act = 0; act < names.length; act++) {
            var ink = lettering(card(game, mod, -1, act, "name-" + act));
            assertTrue(ink.size() > 150, names[act] + " has " + ink.size() + " pixels of lettering");
            assertTrue(ink.stream().allMatch(at -> at % 320 >= 8 && at % 320 < 312), names[act] + " keeps to the screen");
            assertFalse(seen.contains(ink), names[act] + " looks like another name");
            seen.add(ink);
        }
    }

    private Path mod(GameId game, String... names) throws Exception {
        var files = new ArrayList<Path>();
        for (String name : names) {
            var source = new TestEditorProjects.Fixture(game);
            source.getPalette(1).getColor(8).fromSegaFormat(0xc00); // Exports take native colours only.
            if (game == GameId.S1) source.getChunk(1).restoreState(new int[]{0, 0, 0, 0, 0, 0}); // One collision path.
            files.add(directory.resolve(files.size() + ".ogfproject"));
            new EditorProjectStore().save(files.getLast(),
                    EditorProjectDocument.blank(TestEditorProjects.metadata(game, source).withName(name), source, 6, 4));
        }
        Path jar = directory.resolve("titles.jar");
        new EditorCampaignExportService().export(files, new EditorCampaignExportService.Request(
                jar, "titles", "Titles", "1.0.0", "Test", "titles"), GameModuleRegistry.createStockModule(game));
        return jar;
    }

    /** The card as it comes to rest, when Sonic 3&K has not lit the level behind it yet. The picture is the last one. */
    private RgbaImage card(GameId game, Path mod, int zone, int act, String picture) throws Exception {
        File rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Configured host ROM required");
        if (mod != null) zone = GameModuleRegistry.createStockModule(game).getZoneRegistry().getZoneCount();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            if (mod != null) session.applyMod(mod);
            session.boot(rom.toPath(), zone, act, SETTINGS);
            RgbaImage first = null, last = null;
            for (int frame = 0; frame < 600; frame++) {
                session.step(IDLE);
                if (!atRest(session.loop().getTitleCardProvider())) {
                    if (last != null) break;
                    continue;
                }
                last = session.render();
                if (first == null) first = last;
            }
            assertNotNull(last, "the card never came to rest");
            String output = System.getProperty("title.pictures");
            if (output != null) {
                Files.createDirectories(Path.of(output));
                PngCodec.write(Path.of(output, game.code() + "-" + picture + ".png"),
                        new PixelImage(last.width(), last.height(), last.pixels()));
            }
            return first;
        }
    }

    private static boolean atRest(TitleCardProvider card) {
        return switch (card) {
            case Sonic1TitleCardManager s1 -> s1.getState() == Sonic1TitleCardState.DISPLAY;
            case TitleCardManager s2 -> s2.getState() == TitleCardState.DISPLAY || s2.getState() == TitleCardState.ZONE_TILE_UPLOAD;
            case Sonic3kTitleCardManager s3k -> s3k.capture().state() == Sonic3kTitleCardState.DISPLAY;
            default -> throw new AssertionError(card);
        };
    }

    private static String difference(List<Integer> expected, List<Integer> actual) {
        var missing = new ArrayList<>(expected);
        var added = new ArrayList<>(actual);
        missing.removeAll(actual);
        added.removeAll(expected);
        return missing.size() + " pixels missing, " + added.size() + " added";
    }

    /** Where the pixels are that have the colour of the card's letters: 6 of the player's palette, or 1 in Sonic 3&K. */
    private static List<Integer> lettering(RgbaImage picture) {
        var at = new ArrayList<Integer>();
        var white = java.util.stream.IntStream.range(0, 320 * 224).map(i -> picture.argb(i % 320, i / 320) & 0xffffff)
                .max().orElseThrow();
        for (int i = 0; i < 320 * 224; i++) if ((picture.argb(i % 320, i / 320) & 0xffffff) == white) at.add(i);
        return at;
    }
}
