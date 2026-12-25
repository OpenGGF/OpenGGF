package com.openggf.editor.share;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.ContentImportService;
import com.openggf.ModStreamedMusicPort;
import com.openggf.StockMusicDomains;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.PlayableArtOverlay;
import com.openggf.game.ZoneKey;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.session.PlayedZone;
import com.openggf.game.session.SessionManager;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModAudioPreparer;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.StreamedMusicPlayer;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A shared level brings its own music and art, and the stock game stays as it was. Every mod here is
 * installed, scanned, prepared and registered by its production owner.
 */
@ExtendWith(SingletonResetExtension.class)
@FullReset
class TestSharedLevelReach {
    private static final int EMERALD_HILL = 0x81;
    private static final String STOCK = "stock";
    private static final String LEVEL = "level";
    private static final String REMIX = "remix";

    @TempDir Path temporary;

    @AfterEach void closeSession() { SessionManager.clear(); }

    @Test
    void aSharedLevelReplacesMusicAndArtOnlyInItsOwnZones() throws Exception {
        String level = shareLevel();
        play(List.of(level), new Reach(Map.of(level, LEVEL), STOCK, LEVEL));
    }

    @Test
    void aModForTheWholeGameKeepsItsReachBesideASharedLevel() throws Exception {
        String level = shareLevel();
        String remix = wholeGameRemix();
        var names = Map.of(level, LEVEL, remix, REMIX);
        // The later mod wins, as it does between any two mods.
        play(List.of(remix, level), new Reach(names, REMIX, LEVEL));
        SessionManager.clear();
        play(List.of(level, remix), new Reach(names, REMIX, REMIX));
    }

    /** Refusing at import is the only chance to tell the player; a refused registration only shows up later. */
    @Test
    void aSharedLevelThatCannotRegisterIsRefusedBeforeItIsInstalled() throws Exception {
        Path shared = exportLevel();
        var broken = new LinkedHashMap<String, UnaryOperator<Map<String, byte[]>>>();
        broken.put("inserts itself into the stock campaign", files ->
                edit(files, "META-INF/openggf-mod.yaml", manifest -> manifest.put("insertAfter", "HTZ:2")));
        broken.put("has a level for another game", files -> {
            edit(files, "META-INF/openggf-mod.yaml", manifest -> manifest.put("baseGame", "s1"));
            return edit(files, "campaign.json", campaign -> campaign.put("game", "s1"));
        });
        broken.put("has damaged art", files -> {
            files.put("art/ring.ggfs", new byte[]{1, 2, 3});
            return files;
        });
        broken.put("lost a level", files -> {
            files.keySet().removeIf(name -> name.endsWith("/level.json"));
            return files;
        });
        for (var change : broken.entrySet()) {
            Path jar = temporary.resolve("changed.jar");
            write(jar, change.getValue().apply(read(shared)));
            Path folder = temporary.resolve("import");
            assertThrows(ContentImportService.ImportException.class,
                    () -> new ContentImportService(folder).inspect(jar).close(), "A shared level that " + change.getKey());
            assertFalse(Files.exists(folder), "Nothing is installed or switched on");
        }
        write(temporary.resolve("same.jar"), read(shared));
        var importer = new ContentImportService(mods());
        try (var prepared = importer.inspect(temporary.resolve("same.jar"))) {
            assertTrue(prepared.isSharedEditorLevel());
            importer.installSharedLevel(prepared);
        }
    }

    private static Map<String, byte[]> edit(Map<String, byte[]> files, String name, Consumer<ObjectNode> change) {
        try {
            var json = new ObjectMapper();
            var node = (ObjectNode) json.readTree(files.get(name));
            change.accept(node);
            files.put(name, json.writeValueAsBytes(node));
            return files;
        } catch (IOException impossible) { throw new UncheckedIOException(impossible); }
    }

    private static Map<String, byte[]> read(Path jar) throws IOException {
        var files = new LinkedHashMap<String, byte[]>();
        try (var zip = new ZipInputStream(Files.newInputStream(jar))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), zip.readAllBytes());
            }
        }
        return files;
    }

    private static void write(Path jar, Map<String, byte[]> files) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (var file : files.entrySet()) entry(zip, file.getKey(), file.getValue());
        }
    }

    /** Whose replacements are expected in stock places, and whose in the shared level. */
    private record Reach(Map<String, String> names, String elsewhere, String inLevel) {}

    private void play(List<String> order, Reach reach) throws Exception {
        Path mods = mods();
        var entries = new ArrayList<ModState.Entry>();
        for (String id : order) entries.add(new ModState.Entry(id, true, entries.size()));
        var validated = new ModCatalogValidator(mods, ModInputLimits.production(), StockMusicDomains::containsSupported)
                .validate(new DefaultModRepositoryScanner().scan(mods));
        var effective = new EffectiveCatalogBuilder().build(validated.entries(),
                new ModState(ModState.CURRENT_FORMAT_VERSION, entries)).effective();
        assertEquals(order, effective.orderedEnabled().stream().map(mod -> mod.manifest().id()).toList());

        var preparer = new ModAudioPreparer(mods, ModInputLimits.production(), new ModRuntimeFindingStore(),
                owners -> {
                    fail("Audio not prepared: " + owners);
                    return new ModStateSaveResult.Saved();
                });
        try (var audio = preparer.prepare(effective, validated.registry(), 44100);
             var music = PreparedModMusic.build(effective, validated.registry(), audio, 44100);
             var port = new ModStreamedMusicPort(music, new StreamedMusicPlayer(44100), "s2");
             var runtime = new ModClassLoaderFactory(getClass().getClassLoader()).create(effective, Set.of())) {
            assertTrue(runtime.registrationFailures().isEmpty(), runtime.registrationFailures().toString());
            var context = new PatchContext(rom -> { throw new IOException("No ROM reads"); },
                    SonicConfigurationService.getInstance());
            GameModule module = GameModuleRegistry.createStockModule(GameId.S2);
            for (var registration : runtime.newRegistrationPlan().registrations()) {
                module = registration.patch().apply(module, context);
            }
            String level = order.stream().filter(id -> reach.names().get(id).equals(LEVEL)).findFirst().orElseThrow();
            var zones = module.getZoneRegistry();
            int own = zones.resolveZoneKey(ZoneKey.mod(level, "emerald-coast")).orElseThrow();

            assertReach(reach, false, port, module, "before a session");
            var world = SessionManager.openGameplaySession(module).getWorldSession();
            assertReach(reach, false, port, module, "a session without a zone");
            world.setCurrentZone(0);
            assertReach(reach, false, port, module, "a stock zone");
            world.setCurrentZone(own);
            assertReach(reach, true, port, module, "while its zone loads");
            for (var played : List.of(GameMode.TITLE_CARD, GameMode.LEVEL, GameMode.SPECIAL_STAGE,
                    GameMode.SPECIAL_STAGE_RESULTS, GameMode.BONUS_STAGE, GameMode.CONTINUE_SCREEN)) {
                PlayedZone.modeChanged(played);
                assertReach(reach, true, port, module, "its zone in " + played);
            }
            for (var left : List.of(GameMode.TITLE_SCREEN, GameMode.MASTER_TITLE_SCREEN, GameMode.DATA_SELECT,
                    GameMode.LEVEL_SELECT, GameMode.ENDING_CUTSCENE, GameMode.CREDITS_TEXT)) {
                PlayedZone.modeChanged(left);
                assertReach(reach, false, port, module, "its zone behind " + left);
            }
            PlayedZone.modeChanged(GameMode.LEVEL);
            assertReach(reach, true, port, module, "back in its zone");
            assertNull(PlayedZone.finishedOwner(), "the level is still being played");
            world.setCurrentZone(zones.getZoneCount());
            assertReach(reach, false, port, module, "the credits, one past the last zone");
            assertEquals(level, PlayedZone.finishedOwner());
            world.setCurrentZone(1);
            assertReach(reach, false, port, module, "a stock zone after it");
            world.setCurrentZone(zones.getZoneCount());
            assertNull(PlayedZone.finishedOwner(), "a stock zone came last");
        }
    }

    /** Music, one object sheet and one player pose have to agree about who replaces them. */
    private static void assertReach(Reach reach, boolean inLevel, ModStreamedMusicPort port, GameModule module,
                                    String where) {
        String expected = inLevel ? reach.inLevel() : reach.elsewhere();
        String music = STOCK;
        if (port.hasStockOverride(EMERALD_HILL)) {
            port.playStockOverride(EMERALD_HILL);
            assertTrue(port.isCurrentStockOverride(EMERALD_HILL), where);
            music = reach.names().get(port.captureState().orElseThrow().track().owner());
        }
        assertEquals(expected, music, "music in " + where);
        // Each mod replaces the ring, and a pose of its own.
        var poses = new TreeSet<String>();
        var overlay = module.getGameService(PlayableArtOverlay.class);
        if (overlay != null) {
            if (overlay.overridesFor("sonic").containsKey(1)) poses.add(LEVEL);
            if (overlay.overridesFor("sonic").containsKey(2)) poses.add(REMIX);
        }
        var expectedPoses = new TreeSet<String>();
        if (inLevel) expectedPoses.add(LEVEL);
        if (reach.names().containsValue(REMIX)) expectedPoses.add(REMIX);
        assertEquals(expectedPoses, poses, "poses in " + where);
        var art = module.getObjectArtProvider();
        assertEquals(!expected.equals(STOCK), ObjectArtOverlayProvider.overrides(art, "ring"), "ring in " + where);
        if (!expected.equals(STOCK)) {
            assertEquals(expected.equals(LEVEL) ? 1 : 2, art.getSheet("ring").getFrameCount(), "ring in " + where);
        }
    }

    private Path mods() { return temporary.resolve("mods").toAbsolutePath().normalize(); }

    private String shareLevel() throws Exception {
        return new LevelShareService().installToMods(exportLevel(), mods()).modId();
    }

    private Path exportLevel() throws Exception {
        Path project = Files.createDirectories(temporary.resolve("project"));
        Files.createDirectories(project.resolve("audio"));
        Files.createDirectories(project.resolve("art"));
        Files.write(project.resolve("audio/theme.wav"), TestLevelShareAndBundle.tinyPcmWav(22050, 2205));
        Files.write(project.resolve("art/ring.ggfs"), TestLevelShareAndBundle.tinyValidGgfs(1));
        Files.write(project.resolve("art/pose.ggfs"), TestLevelShareAndBundle.tinyValidGgfs(1));
        var media = new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("theme", "audio/theme.wav",
                true, 0, OptionalLong.empty(), 1, false, EMERALD_HILL)),
                Map.of("ring", "art/ring.ggfs", "playable:sonic:1", "art/pose.ggfs"));
        var document = TestLevelShareAndBundle.createProject("Emerald Coast", GameId.S2,
                new FullLevelExporter.ExportMusic.Stock(EMERALD_HILL), media, List.of());
        new EditorProjectStore().save(project.resolve("emerald-coast.ogfproject"), document);
        return new LevelShareService().shareLevel(document, new LevelShareService.ShareRequest("Emerald Coast", "Farrell",
                "Seaside", true, temporary.resolve("exports/emerald-coast.jar")),
                GameModuleRegistry.createStockModule(GameId.S2)).outputJar();
    }

    /** An ordinary data-only mod: no campaign, so it replaces stock music and art wherever it is used. */
    private String wholeGameRemix() throws IOException {
        try (var jar = new ZipOutputStream(Files.newOutputStream(mods().resolve("remix.jar")))) {
            entry(jar, "META-INF/openggf-mod.yaml", """
                    formatVersion: 1
                    id: remix
                    name: Remix
                    version: 1.0.0
                    authors: [OpenGGF Tests]
                    description: Replaces stock music and art everywhere.
                    engineApiRange: '*'
                    type: patch
                    baseGame: s2
                    dependencies: []
                    audioOverrides: {%d: song}
                    artOverrides: {ring: art/ring.ggfs, 'playable:sonic:2': art/pose.ggfs}
                    """.formatted(EMERALD_HILL).getBytes(StandardCharsets.UTF_8));
            entry(jar, "audio/audio-manifest.yaml", """
                    formatVersion: 1
                    tracks:
                      - {id: song, assetPath: audio/song.wav, loop: false, loopStartFrame: 0, gain: 1.0, tempoEffects: false}
                    sfx: []
                    """.getBytes(StandardCharsets.UTF_8));
            entry(jar, "audio/song.wav", TestLevelShareAndBundle.tinyPcmWav(22050, 2205));
            entry(jar, "art/ring.ggfs", TestLevelShareAndBundle.tinyValidGgfs(2));
            entry(jar, "art/pose.ggfs", TestLevelShareAndBundle.tinyValidGgfs(1));
        }
        return "remix";
    }

    private static void entry(ZipOutputStream jar, String name, byte[] bytes) throws IOException {
        jar.putNextEntry(new ZipEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }
}
