package com.openggf.editor.project;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.editor.welcome.EditorStarterTemplates.Template;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.modzone.ModLevelSettings.SourceStage;
import com.openggf.level.Level;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A copied stage, shared and played, redraws the same tiles and cycles the same colours as the stage of the game. */
@Isolated
class TestCopiedLevelMotion {
    private static final GameplayCaptureSession.Settings SETTINGS = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    /** Longer than the longest cycle (Scrap Brain's 16 colours of 29 frames). */
    private static final int FRAMES = 560;

    /** Angel Island to Lava Reef and Death Egg. The story moves Sky Sanctuary's tiles and colours, and the game shows the other stages in modes of their own. */
    private static final Set<Integer> S3K_ZONES = Set.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 11);

    @TempDir Path directory;

    /** Every state each changing tile and each changing colour (line * 16 + colour) went through. */
    private record Motion(Map<Integer, Set<Integer>> tiles, Map<Integer, Set<Integer>> colors) { }
    private record Stage(int zone, int act, SourceStage rom, Path project, BitSet tiles, int[] colors, Motion motion) {
        @Override public String toString() { return "zone " + zone + " act " + act; }
    }

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void copiesMoveLikeTheStageTheyWereMadeFrom(GameId game) throws Exception {
        var rom = rom(game);
        assumeTrue(rom != null, game + " is not here");
        var stages = new ArrayList<Stage>();
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            var manager = GameServices.level();
            var module = manager.getGameModule();
            for (int zone = 0; zone < module.getZoneRegistry().getZoneCount(); zone++) {
                if (game == GameId.S3K && !S3K_ZONES.contains(zone)) continue;
                for (int act = 0; act < module.getZoneRegistry().getActCount(zone); act++) {
                    manager.loadZoneAndAct(zone, act, LevelLoadMode.FULL);
                    var project = copy(zone, act);
                    var path = directory.resolve("z" + zone + "a" + act + ".ogfproject");
                    new EditorProjectStore().save(path, project);
                    stages.add(new Stage(zone, act, SourceStages.of(project), path, SourceStages.movingTiles(game, SourceStages.of(project)), SourceStages.cycledColors(game, SourceStages.of(project)), watch(session)));
                }
            }
        }
        var problems = new ArrayList<String>();
        for (var stage : stages) {
            var tiles = new TreeSet<>(stage.motion().tiles().keySet());
            var listed = new TreeSet<Integer>();
            stage.tiles().stream().forEach(listed::add);
            var colors = new TreeSet<>(stage.motion().colors().keySet());
            var listedColors = new TreeSet<Integer>();
            for (int cell = 0; cell < 64; cell++) if ((stage.colors()[cell >> 4] & 1 << (cell & 15)) != 0) listedColors.add(cell);
            // Some listed tiles look the same in every picture of their cycle, and Hill Top's mountains wait for the view to move.
            // In Sonic 3 & Knuckles more of them wait for another part of the stage.
            boolean all = game != GameId.S3K;
            if (!listed.containsAll(tiles) || all && tiles.size() < listed.size() / 3) problems.add(stage + ": tiles " + ranges(tiles) + " move, " + ranges(listed) + " are listed");
            if (all ? !colors.equals(listedColors) : !listedColors.containsAll(colors)) problems.add(stage + ": colours " + ranges(colors) + " cycle, " + ranges(listedColors) + " are listed");
        }
        for (int from = 0, part = 1; from < stages.size(); from += 6, part++) {
            var some = stages.subList(from, Math.min(stages.size(), from + 6));
            var jar = directory.resolve("part" + part + ".jar");
            new EditorCampaignExportService().export(some.stream().map(Stage::project).toList(),
                    new EditorCampaignExportService.Request(jar, "copies-" + part, "Copies", "1.0.0", "Test", "copies"), GameModuleRegistry.createStockModule(game));
            try (var session = new GameplayCaptureSession(SETTINGS)) {
                session.applyMod(jar);
                session.boot(rom.toPath(), 0, 0, SETTINGS);
                session.step(IDLE);
                var manager = GameServices.level();
                int zone = manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("copies-" + part, "copies")).orElseThrow();
                for (var stage : some) {
                    manager.loadZoneAndAct(zone, some.indexOf(stage), LevelLoadMode.FULL);
                    var copy = watch(session);
                    compare(problems, stage + " tile ", stage.motion().tiles(), copy.tiles());
                    compare(problems, stage + " colour ", stage.motion().colors(), copy.colors());
                }
            }
        }
        assertEquals(List.of(), problems);
    }

    /** One colour of a cycle was changed by hand: it stays, the others go on, and rewinding runs all of it backwards. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void changedColoursStandStillAndRewindingTurnsTheMotionBack(GameId game) throws Exception {
        var rom = rom(game);
        assumeTrue(rom != null, game + " is not here");
        var path = directory.resolve("changed.ogfproject");
        BitSet tiles;
        int[] cycled;
        int changed, red;
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            // Caught in the middle of a cycle, like a level opened from play.
            for (int i = 0; i < 100; i++) session.step(IDLE);
            var project = copy(0, 0);
            assertEquals(List.of(), project.playSettings().source().steadyColors(), "a copy keeps every cycle");
            tiles = SourceStages.movingTiles(game, SourceStages.of(project));
            cycled = SourceStages.cycledColors(game, SourceStages.of(project));
            int line = cycled[1] != 0 ? 1 : cycled[2] != 0 ? 2 : 3;
            changed = line * 16 + Integer.numberOfTrailingZeros(cycled[line]);
            var color = project.level().getPalette(line).getColor(changed & 15);
            color.fromSegaFormat(0x00E);
            red = rgb(project.level(), changed);
            assertEquals(List.of(changed), project.playSettings().source().steadyColors());
            new EditorProjectStore().save(path, project);
        }
        var jar = directory.resolve("changed.jar");
        new EditorCampaignExportService().export(List.of(path),
                new EditorCampaignExportService.Request(jar, "changed", "Changed", "1.0.0", "Test", "changed"), GameModuleRegistry.createStockModule(game));
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.applyMod(jar);
            session.enableLiveRewind();
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(IDLE);
            var manager = GameServices.level();
            manager.loadZoneAndAct(manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("changed", "changed")).orElseThrow(), 0, LevelLoadMode.FULL);
            var level = manager.getCurrentLevel();
            var states = new TreeMap<Integer, List<Integer>>();
            for (int i = 0; i < 300; i++) {
                session.step(IDLE);
                states.put(manager.getFrameCounter(), state(level, tiles, cycled));
                assertEquals(red, rgb(level, changed), "frame " + i);
            }
            assertTrue(states.values().stream().distinct().count() > 10, "nothing moved");
            int from = manager.getFrameCounter(), last = from;
            session.holdLiveRewind(true);
            for (int i = 0; i < 150; i++) {
                session.step(IDLE);
                last = manager.getFrameCounter();
                assertEquals(states.get(last), state(level, tiles, cycled), "rewound to frame " + last);
            }
            session.holdLiveRewind(false);
            assertTrue(last < from - 60, "rewound from " + from + " to " + last);
            for (int i = 0; i < 60; i++) {
                session.step(IDLE);
                int frame = manager.getFrameCounter();
                assertEquals(states.get(frame), state(level, tiles, cycled), "played on to frame " + frame);
            }
        }
    }

    private static File rom(GameId game) {
        return switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
    }

    /** The loaded stage as a project without its things. One with Sonic 1's loops becomes a new level in its style, as it does in the editor. */
    private static EditorProjectDocument copy(int zone, int act) throws Exception {
        var module = GameServices.module();
        var level = GameServices.level().getCurrentLevel();
        EditorProjectDocument project;
        try {
            project = EditorStarterTemplates.build(module, level, zone, act, "test", Template.STOCK_COPY, "Copy");
        } catch (IllegalArgumentException loops) {
            project = EditorStarterTemplates.build(module, level, zone, act, "test", Template.FLAT_GROUND, "Copy");
            project.setMetadata(project.metadata().withSettings(SourceStages.settings(module, level, zone, act, true)));
        }
        project.leaveOut(spawn -> true);
        return project;
    }

    private static List<Integer> state(Level level, BitSet tiles, int[] cycled) {
        var values = new ArrayList<Integer>();
        tiles.stream().forEach(tile -> values.add(content(level, tile)));
        for (int cell = 0; cell < 64; cell++) if ((cycled[cell >> 4] & 1 << (cell & 15)) != 0) values.add(rgb(level, cell));
        return values;
    }

    private static void compare(List<String> problems, String what, Map<Integer, Set<Integer>> stock, Map<Integer, Set<Integer>> copy) {
        var different = new TreeSet<Integer>(stock.keySet());
        different.addAll(copy.keySet());
        different.removeIf(key -> stock.getOrDefault(key, Set.of()).equals(copy.getOrDefault(key, Set.of())));
        if (!different.isEmpty()) problems.add(what + ranges(different) + ": the stage has " + stock.getOrDefault(different.first(), Set.of()).size()
                + " states of the first, the copy " + copy.getOrDefault(different.first(), Set.of()).size());
    }

    private static Motion watch(GameplayCaptureSession session) {
        var level = GameServices.level().getCurrentLevel();
        var tiles = new TreeMap<Integer, Set<Integer>>();
        var colors = new TreeMap<Integer, Set<Integer>>();
        for (int frame = 0; frame < FRAMES; frame++) {
            var player = session.player();
            player.setDebugMode(true);
            session.step(IDLE);
            if (frame < 40) continue;
            for (int tile = 0; tile < level.getPatternCount(); tile++) tiles.computeIfAbsent(tile, key -> new TreeSet<>()).add(content(level, tile));
            // The first line is the player's: Super Sonic and the water change it, not the stage.
            for (int cell = 16; cell < 64; cell++) {
                colors.computeIfAbsent(cell, key -> new TreeSet<>()).add(rgb(level, cell));
            }
        }
        assertSame(level, GameServices.level().getCurrentLevel(), "the stage went on by itself");
        tiles.values().removeIf(states -> states.size() < 2);
        colors.values().removeIf(states -> states.size() < 2);
        return new Motion(tiles, colors);
    }

    private static int rgb(Level level, int cell) {
        var color = level.getPalette(cell >> 4).getColor(cell & 15);
        return (color.r & 255) << 16 | (color.g & 255) << 8 | color.b & 255;
    }

    private static int content(Level level, int tile) {
        int hash = 1;
        var pattern = level.getPattern(tile);
        for (int i = 0; i < 64; i++) hash = hash * 31 + pattern.getPixel(i & 7, i >> 3);
        return hash;
    }

    private static String ranges(Set<Integer> values) {
        var bits = new BitSet();
        values.forEach(bits::set);
        var text = new ArrayList<String>();
        for (int from = bits.nextSetBit(0); from >= 0; ) {
            int to = bits.nextClearBit(from);
            text.add(to == from + 1 ? "%X".formatted(from) : "%X-%X".formatted(from, to - 1));
            from = bits.nextSetBit(to);
        }
        return text.toString();
    }
}
