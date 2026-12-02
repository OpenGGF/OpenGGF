package com.openggf.mods.code;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Z;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomGame;
import com.openggf.game.GameServices;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.tests.RomCatalogueFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.SharedLevel;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Three Islands against a real S3K session through the production scene host (draws are
 * recorded, no GL): a new game through the story to the island map and the village save, every
 * zone's real terrain and boss, and a battle fought with the keyboard. Sonic 1 and Sonic 2
 * chapters run when those ROMs are configured; otherwise the game skips them, which is also
 * checked. The fault boundary must catch nothing.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestThreeIslandsScene {
    private static final Path PROJECT = Path.of("examples/three-islands");
    private static final List<String> ZONES = List.of("ghz", "slz", "syz", "ehz", "cpz", "mcz", "aiz", "hcz", "lbz", "dez");
    private static final List<String> S3K_ZONES = List.of("aiz", "hcz", "lbz", "dez");

    @TempDir static Path compiledRoot;
    private static ExampleModHarness.CompiledExample compiled;

    @BeforeAll static void compileExample() throws Exception {
        compiled = ExampleModHarness.compile(PROJECT, compiledRoot);
    }

    @TempDir
    Path work;

    private SharedLevel level;
    private RomCatalogueFixture romCatalogue;

    @AfterEach
    void dispose() {
        try {
            if (level != null) level.dispose();
        } finally {
            if (romCatalogue != null) romCatalogue.close();
        }
    }

    private ExampleModHarness open() throws Exception {
        return open(false);
    }

    private ExampleModHarness open(boolean withAudio) throws Exception {
        level = SharedLevel.load(SonicGame.SONIC_3K, 0, 0);
        bindAvailableRoms();
        ExampleModHarness harness = compiled.open(work.resolve("build/storage"));
        harness.open(harness.apply(GameServices.module()), work.resolve("saves"), 400, 224, withAudio);
        return harness;
    }

    private ExampleModHarness openWithRequiredSonic1() throws Exception {
        level = SharedLevel.load(SonicGame.SONIC_3K, 0, 0);
        bindRequiredSonic1();
        ExampleModHarness harness = compiled.open(work.resolve("build/storage"));
        harness.open(harness.apply(GameServices.module()), work.resolve("saves"), 400, 224);
        return harness;
    }

    private void bindRequiredSonic1() {
        var image = RomTestUtils.ensureSonic1RomAvailable();
        assertNotNull(image, "this Three Islands route requires the Sonic 1 ROM");
        bindAvailableRoms();
    }

    private void bindAvailableRoms() {
        if (romCatalogue != null) return;
        var images = new EnumMap<RomGame, Path>(RomGame.class);
        var sonic1 = RomTestUtils.ensureSonic1RomAvailable();
        if (sonic1 != null) images.put(RomGame.S1, sonic1.toPath());
        var sonic2 = RomTestUtils.ensureSonic2RomAvailable();
        if (sonic2 != null) images.put(RomGame.S2, sonic2.toPath());
        romCatalogue = RomCatalogueFixture.bind(SonicConfigurationService.getInstance(),
                GameServices.rom(), images);
    }

    private static void assertSonic1Destination(ExampleModHarness harness, String zoneName,
                                               boolean marbleShrine) throws Exception {
        Object game = value(harness.scene(), "game");
        ClassLoader loader = game.getClass().getClassLoader();
        Object expectedZone = loader.loadClass("threeislands.core.Zone").getField(zoneName).get(null);
        Object destination = value(game, "screen");
        assertEquals(loader.loadClass("threeislands.screen.FieldScreen"), destination.getClass(),
                "the requested destination is a concrete field screen");
        assertSame(expectedZone, value(destination, "zone"), "the requested zone is ready");
        Object stage = value(destination, "stage");
        assertSame(expectedZone, stage.getClass().getField("zone").get(stage));
        Object field = value(destination, "field");
        assertSame(expectedZone, field.getClass().getField("zone").get(field));
        Object dungeon = field.getClass().getField("dungeon").get(field);
        if (marbleShrine) {
            assertNotNull(dungeon, "the indoor Continue reached the shrine");
            assertEquals(loader.loadClass("threeislands.field.Dungeon"), dungeon.getClass());
            assertSame(expectedZone, value(dungeon, "zone"));
            // Dungeon.of(GREEN_HILL) uses Marble act 1 and its own ROM song.
            assertEquals(1, value(dungeon, "artZone"));
            assertEquals(0, value(dungeon, "artAct"));
            assertEquals(0x83, value(dungeon, "music"));
        } else {
            assertNull(dungeon, "the requested destination is outdoors");
        }
    }

    private static String screen(ExampleModHarness harness) throws Exception {
        return (String) harness.scene().getClass().getMethod("screen").invoke(harness.scene());
    }

    private static void play(ExampleModHarness harness, int ticks) {
        for (int i = 0; i < ticks; i++) {
            harness.tick();
            harness.host().draw(null, null);
        }
    }

    /** Ticks until the screen name starts with {@code prefix}, pressing nothing. */
    private static boolean until(ExampleModHarness harness, String prefix, int limit) throws Exception {
        for (int i = 0; i < limit; i++) {
            if (screen(harness).startsWith(prefix)) return true;
            play(harness, 1);
        }
        return screen(harness).startsWith(prefix);
    }

    private static void clean(ExampleModHarness harness) {
        assertEquals(Map.of(), harness.findings(), "no faults");
        assertEquals(List.of(), harness.exits(), "the scene never left");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_1)
    void configuredOptionalRomsLoadRealFieldsWithoutWorkingDirectoryImages(boolean withAudio) throws Exception {
        Path sonic1 = RomTestUtils.ensureSonic1RomAvailable().toPath().toAbsolutePath().normalize();
        var sonic2Image = RomTestUtils.ensureSonic2RomAvailable();
        Path sonic2 = sonic2Image == null ? null : sonic2Image.toPath().toAbsolutePath().normalize();
        Path emptyDirectory = Files.createDirectory(work.resolve("empty-catalogue"));
        var callerProperties = new HashMap<String, String>();
        for (String key : List.of("user.dir", "sonic1.rom.path", "sonic2.rom.path")) {
            callerProperties.put(key, System.getProperty(key));
        }
        var configuration = SonicConfigurationService.getInstance();
        Object originalSonic1 = configuration.getConfigValue(RomGame.S1.configurationKey());
        Object originalSonic2 = configuration.getConfigValue(RomGame.S2.configurationKey());
        try {
            // user.dir controls catalogue discovery, while relative NIO project paths still
            // resolve against the JVM's original cwd; @BeforeAll has already compiled the mod.
            System.setProperty("user.dir", emptyDirectory.toString());
            System.setProperty("sonic1.rom.path", sonic1.toString());
            if (sonic2 != null) System.setProperty("sonic2.rom.path", sonic2.toString());
            try (ExampleModHarness harness = open(withAudio)) {
                assertEquals(emptyDirectory.toString(), System.getProperty("user.dir"),
                        "the primary S3K boot preserves the empty logical discovery directory");
                Object game = value(harness.scene(), "game");
                Object art = game.getClass().getField("art").get(game);
                for (String gameKey : List.of("s1", "s2")) {
                    Path image = gameKey.equals("s1") ? sonic1 : sonic2;
                    if (image == null) continue;
                    var rom = (SceneRomArt) art.getClass().getMethod("rom", String.class)
                            .invoke(art, gameKey);
                    assertNotNull(rom, gameKey + " supplied test image reaches SceneRomLibrary");
                    // Include each game's title, beyond the shared console signature.
                    try (var input = Files.newInputStream(image)) {
                        input.skipNBytes(0x100);
                        assertArrayEquals(input.readNBytes(0x100), rom.read(0x100, 0x100));
                    }
                    RomGame stockGame = gameKey.equals("s1") ? RomGame.S1 : RomGame.S2;
                    assertEquals(image, GameServices.rom().resolveLogicalRom(stockGame.identity())
                            .orElseThrow().wholeImagePath().orElseThrow());
                }
                play(harness, 2);
                assertTrue(harness.debugJump("field:ghz"), "the supplied Sonic 1 chapter is playable");
                assertSonic1Destination(harness, "GREEN_HILL", false);
                if (sonic2 != null) {
                    assertTrue(harness.debugJump("field:ehz"), "the supplied Sonic 2 chapter is playable");
                    Object destination = value(value(harness.scene(), "game"), "screen");
                    assertEquals("EMERALD_HILL", value(destination, "zone").toString());
                    Object stage = value(destination, "stage");
                    assertNotNull(stage.getClass().getField("kit").get(stage), "the field uses decoded ROM terrain");
                }
                // Requiring an already bound donor must retain the first restoration snapshot.
                bindRequiredSonic1();
                clean(harness);
            }
            dispose();
            assertEquals(originalSonic1, configuration.getConfigValue(RomGame.S1.configurationKey()),
                    "repeated binding keeps the first S1 restoration snapshot");
            assertEquals(originalSonic2, configuration.getConfigValue(RomGame.S2.configurationKey()),
                    "repeated binding keeps the first S2 restoration snapshot");
            assertEquals(sonic1.toString(), System.getProperty("sonic1.rom.path"));
            if (sonic2 != null) assertEquals(sonic2.toString(), System.getProperty("sonic2.rom.path"));
        } finally {
            callerProperties.forEach((key, value) -> {
                if (value == null) System.clearProperty(key);
                else System.setProperty(key, value);
            });
        }
    }

    @Test
    void startupIsPlayableAndArrivalDialogueAndRestStayInTheField() throws Exception {
        try (ExampleModHarness harness = open()) {
            play(harness, 2);
            assertEquals("TITLE", screen(harness), "startup waits for a menu choice");
            harness.press(GLFW_KEY_ENTER);
            assertTrue(until(harness, "FIELD", 700), "New Game opens the field");
            assertFalse(harness.host().recordedFrame().isEmpty());
            harness.input().handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
            assertTrue(until(harness, "STORY", 80), "arrival begins after Sonic starts walking");
            harness.input().handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
            for (int i = 0; i < 4 && screen(harness).equals("STORY"); i++) {
                harness.press(GLFW_KEY_M); play(harness, 2);
            }
            assertEquals("FIELD", screen(harness));
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object fieldScreen = game.getClass().getMethod("screen").invoke(game);
            Object field = fieldScreen.getClass().getMethod("field").invoke(fieldScreen);
            field.getClass().getMethod("setPosition", double.class, double.class).invoke(field, 144.0, 356.0);
            harness.press(GLFW_KEY_Z); play(harness, 2);
            if (screen(harness).equals("STORY")) { harness.press(GLFW_KEY_M); play(harness, 2); }
            assertEquals("FIELD", screen(harness));
            Path save;
            try (Stream<Path> files = Files.walk(work.resolve("saves"))) {
                save = files.filter(p -> p.getFileName().toString().equals("save.txt")).findFirst().orElseThrow();
            }
            String text = Files.readString(save);
            assertTrue(text.startsWith("three-islands-save 1"));
            assertTrue(text.contains("-arrive"), "arrival happened within gameplay");
            assertTrue(text.contains("-field-camp"), "resting at the real Starpost saved");
            harness.host().close();
            harness.open(harness.apply(GameServices.module()), work.resolve("saves"), 400, 224);
            play(harness, 30);
            assertEquals("TITLE", screen(harness), "an existing save must not bypass the title");
            assertEquals(text, Files.readString(save), "waiting at the title preserves the save");
            harness.press(GLFW_KEY_ENTER);
            assertTrue(until(harness, "FIELD", 700), "Continue resumes only after confirmation");
            clean(harness);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillWaterUsesNativeReflectionPixelsAndSixTickPaletteCycle() throws Exception {
        try (ExampleModHarness harness = openWithRequiredSonic1()) {
            play(harness, 3);
            assertTrue(harness.debugJump("field:ghz"));
            assertSonic1Destination(harness, "GREEN_HILL", false);
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object screen = game.getClass().getMethod("screen").invoke(game);
            Object stage = screen.getClass().getMethod("stage").invoke(screen);
            Object fieldArt = stage.getClass().getField("fieldArt").get(stage);
            var frame = fieldArt.getClass().getDeclaredMethod("waterFrame", long.class);
            frame.setAccessible(true);
            Object art = game.getClass().getField("art").get(game);
            var rom = (SceneRomArt) art.getClass().getMethod("rom", String.class).invoke(art, "s1");
            byte[] patterns = com.openggf.data.compression.NemesisReader.decompress(
                    java.nio.channels.Channels.newChannel(new java.io.ByteArrayInputStream(rom.read(0x3CB3C, 16384))));
            // Independent ROM oracle: Blk16 $61 has four unflipped, row-major patterns.
            for (int tick = 0; tick <= 24; tick++) {
                var image = (com.openggf.mods.scene.SceneImage) frame.invoke(fieldArt, (long) tick);
                assertEquals(16, image.width());
                assertEquals(16, image.height());
                int[] colours = rom.palette(0x1B7E + (tick / 6 % 4) * 8, 4);
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                    int tile = 0xF6 + y / 8 * 2 + x / 8;
                    int packed = patterns[tile * 32 + y % 8 * 4 + x % 8 / 2] & 255;
                    int index = (packed >> (x % 2 == 0 ? 4 : 0)) & 15;
                    assertTrue(index >= 8 && index <= 11, "only the four cycling water colours");
                    assertEquals(colours[index - 8], image.pixel(x, y), "native water pixel at tick " + tick);
                }
            }
            assertEquals(frame.invoke(fieldArt, 0L), frame.invoke(fieldArt, 24L), "cached cycle wraps");
            clean(harness);
        }
    }

    @Test
    void everyZoneLoadsItsRealTerrainAndEveryBossFallsToTheParty() throws Exception {
        try (ExampleModHarness harness = open()) {
            play(harness, 3);
            int played = 0;
            for (String zone : ZONES) {
                boolean loaded = harness.debugJump("field:" + zone);
                if (!loaded) {
                    assertFalse(S3K_ZONES.contains(zone), zone + " must load from the S3K ROM");
                    continue;
                }
                played++;
                harness.input().handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
                play(harness, 40);
                harness.input().handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
                play(harness, 2);
                assertFalse(harness.host().recordedFrame().isEmpty(), zone + " draws");
                assertTrue(harness.debugJump("boss:" + zone), zone + " boss");
                assertTrue(until(harness, "BATTLE_COMMAND", 900), zone + " boss waits for a command: " + screen(harness));
                harness.press(GLFW_KEY_ENTER);
                harness.press(GLFW_KEY_ENTER);
                play(harness, 30);
                assertTrue(harness.debugJump("win"));
                assertTrue(until(harness, "BATTLE_RESULTS", 300), zone + " results: " + screen(harness));
                // The results ignore presses for half a second so a held button cannot skip them.
                play(harness, 40);
                harness.press(GLFW_KEY_ENTER);
                play(harness, 4);
                String after = screen(harness);
                assertTrue(after.equals("STORY") || after.equals("FIELD") || after.equals("ENDING"), zone + " -> " + after);
                clean(harness);
            }
            System.out.println("Three Islands zones played: " + played + " of " + ZONES.size());
            assertTrue(played >= S3K_ZONES.size());
        }
    }

    @Test
    void aSonic1ZonePlaysItsOwnRomSongWithoutPlaceholderSwitches() throws Exception {
        try (ExampleModHarness harness = open(true)) {
            play(harness, 3);
            if (!harness.debugJump("field:ghz")) return; // No Sonic 1 ROM configured: its chapter is skipped.
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object audio = game.getClass().getField("audio").get(game);
            var active = audio.getClass().getMethod("playerActive");
            var describe = audio.getClass().getMethod("describe");
            play(harness, 2);
            assertFalse(((String) describe.invoke(audio)).contains("playing s3k:20"), "no unrelated stand-in");
            // Real time: the background synthesis needs wall-clock time, not ticks.
            long deadline = System.nanoTime() + 60_000_000_000L;
            while (!(boolean) active.invoke(audio) && System.nanoTime() < deadline) {
                play(harness, 1);
                Thread.sleep(16);
            }
            assertTrue((boolean) active.invoke(audio), "Green Hill's own song took over: " + describe.invoke(audio));
            assertTrue(((String) describe.invoke(audio)).contains("playing s1:81"), (String) describe.invoke(audio));
            audio.getClass().getMethod("music", String.class, int.class).invoke(audio, "s3k", 0x18);
            audio.getClass().getMethod("jingle", int.class).invoke(audio, 0x29);
            audio.getClass().getMethod("music", String.class, int.class, int.class).invoke(audio, "s1", 0x81, 0x20);
            assertTrue((boolean) active.invoke(audio), "return from combat starts the ROM driver immediately");
            assertTrue(((String) describe.invoke(audio)).contains("playing s1:81"), (String) describe.invoke(audio));
            Object outside = value(game, "screen");
            near(value(outside, "field"), "DUNGEON");
            harness.press(GLFW_KEY_Z);
            play(harness, 2);
            finishDialogue(harness);
            assertEquals("DUNGEON", screen(harness));
            assertTrue((boolean) active.invoke(audio), "the shrine starts its ROM song immediately");
            assertTrue(((String) describe.invoke(audio)).contains("want s1:83 playing s1:83"),
                    "the Marble shrine uses Marble Zone music: " + describe.invoke(audio));
            clean(harness);
        }
    }

    @Test
    void continueStartsStarLightImmediatelyAndIndoorContinueSelectsMarble() throws Exception {
        level = SharedLevel.load(SonicGame.SONIC_3K, 0, 0);
        bindRequiredSonic1();
        try (ExampleModHarness harness = compiled.open(work.resolve("build/storage"))) {
            Path saves = work.resolve("saves");
            Path save = saves.resolve("mods/three-islands/save.txt");
            Files.createDirectories(save.getParent());
            var effective = harness.apply(GameServices.module());
            for (boolean inside : new boolean[] {false, true}) {
                Files.writeString(save, "three-islands-save 1\nresume=" + (inside ? "0,1" : "1,1")
                        + "\ndungeon=" + (inside ? "1" : "0") + "\nscene=ghz-dungeon-enter\n");
                harness.open(effective, saves, 400, 224, true);
                play(harness, 2);
                assertEquals("TITLE", screen(harness));
                harness.press(GLFW_KEY_ENTER); // Continue is selected from the real disk save.
                assertTrue(until(harness, inside ? "DUNGEON" : "FIELD", 700));
                assertSonic1Destination(harness, inside ? "GREEN_HILL" : "STAR_LIGHT", inside);
                Object game = value(harness.scene(), "game");
                Object audio = game.getClass().getField("audio").get(game);
                String expected = inside ? "s1:83" : "s1:84";
                assertTrue(value(audio, "describe").toString().contains("playing " + expected),
                        "destination song starts before the first field update: " + value(audio, "describe"));
                assertTrue((boolean) value(audio, "playerActive"));
                var manager = GameServices.audio();
                manager.beginCaptureMode(manager.outputSampleRate(), manager.presentationFrameRate());
                try {
                    short[] pcm = new short[8192];
                    long sum = 0, squares = 0, samples = 0;
                    for (int frame = 0; frame < 60; frame++) {
                        play(harness, 1);
                        manager.presentFrame(com.openggf.audio.presentation.PresentationMode.FORWARD);
                        int frames = manager.drainCaptureFrame(pcm);
                        for (int i = 0; i < frames * 2; i++) {
                            sum += pcm[i]; squares += (long) pcm[i] * pcm[i]; samples++;
                        }
                        manager.update();
                    }
                    assertTrue(samples > 0);
                    assertTrue((double) squares / samples - Math.pow((double) sum / samples, 2) > 100,
                            "Continue produces actual music PCM in its first second");
                } finally { manager.endCaptureMode(); }
                clean(harness);
            }
        }
    }

    @Test
    void aBattleFoughtWithTheKeyboardEndsBackOnTheField() throws Exception {
        try (ExampleModHarness harness = open()) {
            play(harness, 3);
            // The jump sets the party up at Angel Island's suggested level.
            assertTrue(harness.debugJump("battle:aiz:RHINOBOT"));
            for (int i = 0; i < 4000 && !screen(harness).startsWith("BATTLE_RESULTS"); i++) {
                if (screen(harness).equals("BATTLE_COMMAND")) {
                    harness.press(GLFW_KEY_ENTER);
                    harness.press(GLFW_KEY_ENTER);
                }
                play(harness, 1);
            }
            assertEquals("BATTLE_RESULTS", screen(harness), "attacking wins the fight");
            play(harness, 40);
            harness.press(GLFW_KEY_ENTER);
            play(harness, 3);
            assertEquals("FIELD", screen(harness));
            clean(harness);
        }
    }
    @Test
    void explorationUsesTwoAxesAndStoryDiscoveriesPersistAcrossContinue() throws Exception {
        try (ExampleModHarness harness = open()) {
            play(harness, 3);
            assertTrue(harness.debugJump("field:aiz"));
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object screen = game.getClass().getMethod("screen").invoke(game);
            Object field = screen.getClass().getMethod("field").invoke(screen);
            var setPosition = field.getClass().getMethod("setPosition", double.class, double.class);
            var y = field.getClass().getMethod("y");
            double before = (double) y.invoke(field);
            harness.input().handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_UP, GLFW_PRESS);
            play(harness, 20);
            harness.input().handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_UP, GLFW_RELEASE);
            assertTrue((double) y.invoke(field) < before - 20, "vertical field movement is real");
            // Jump to landmarks to exercise the host's real interaction/story/save flow.
            near(field, "BOSS");
            harness.press(GLFW_KEY_Z); play(harness, 3);
            assertEquals("STORY", screen(harness), "shield is explained by the party");
            finishDialogue(harness);
            near(field, "DISCOVERY");
            harness.press(GLFW_KEY_Z); play(harness, 3); finishDialogue(harness);
            assertEquals(0, field.getClass().getMethod("discoveries").invoke(field), "locked relay grants no discovery");
            Object progress = game.getClass().getField("progress").get(game);
            progress.getClass().getMethod("markSeen", String.class).invoke(progress, "aiz-field-memory");
            field.getClass().getMethod("restore", progress.getClass()).invoke(field, progress);
            for (double[] position : new double[][] {{736, 516}}) {
                near(field, "DISCOVERY");
                harness.press(GLFW_KEY_Z); play(harness, 3);
                assertEquals("STORY", screen(harness), "a discovery opens dialogue");
                harness.press(GLFW_KEY_M); play(harness, 3);
                assertEquals("FIELD", screen(harness));
            }
            assertEquals(2, field.getClass().getMethod("discoveries").invoke(field));
            // The relay saves at the eastern sanctuary; dungeon discoveries are checked separately.
            java.util.Optional<?> saved = (java.util.Optional<?>) game.getClass().getMethod("readSave").invoke(game);
            assertTrue(saved.isPresent());
            game.getClass().getMethod("continueGame", saved.get().getClass()).invoke(game, saved.get());
            assertTrue(until(harness, "LOADING", 60));
            for (int tick = 0; tick < 700 && !screen(harness).equals("FIELD"); tick++) {
                if (screen(harness).equals("STORY")) harness.press(GLFW_KEY_M);
                play(harness, 1);
            }
            assertEquals("FIELD", screen(harness));
            Object resumedScreen = game.getClass().getMethod("screen").invoke(game);
            Object resumed = resumedScreen.getClass().getMethod("field").invoke(resumedScreen);
            assertEquals(2, resumed.getClass().getMethod("discoveries").invoke(resumed));
            Object sanctuary = ((List<?>) resumed.getClass().getField("spots").get(resumed)).stream()
                    .filter(it -> { try { return it.getClass().getField("id").get(it).equals("sanctuary"); } catch (Exception e) { throw new RuntimeException(e); } }).findFirst().orElseThrow();
            assertEquals(sanctuary.getClass().getField("homeX").get(sanctuary), value(resumed, "x"));
            assertEquals((double) sanctuary.getClass().getField("homeY").get(sanctuary) + 24, value(resumed, "y"));
            assertEquals(false, resumed.getClass().getMethod("bossReady").invoke(resumed), "Flame Craft still guards the anchor");
            clean(harness);
        }
    }

    @Test
    void greenHillMysteriesUseRealInteractionsAndPersistThroughContinue() throws Exception {
        try (ExampleModHarness harness = openWithRequiredSonic1()) {
            play(harness, 2);
            assertTrue(harness.debugJump("field:ghz"), "this route requires the configured Sonic 1 ROM");
            assertSonic1Destination(harness, "GREEN_HILL", false);
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object fieldScreen = game.getClass().getMethod("screen").invoke(game);
            Object field = fieldScreen.getClass().getMethod("field").invoke(fieldScreen);
            Object progress = game.getClass().getField("progress").get(game);
            // An empty journal cannot supply either puzzle's clues.
            fieldScreen.getClass().getMethod("journal", game.getClass()).invoke(fieldScreen, game);
            assertEquals(false, progress.getClass().getMethod("seen", String.class).invoke(progress, "ghz-field-garden-verse"));
            finishDialogue(harness);
            harness.press(GLFW_KEY_ESCAPE); play(harness, 2);
            assertSame(fieldScreen, value(game, "screen"), "closing the journal returns to the field");
            for (String id : List.of("garden-verse", "bell-dusk", "bell-dawn", "bell-noon", "sluice-west", "sluice-east", "orchard-letter")) {
                Object target = ((List<?>) field.getClass().getField("spots").get(field)).stream().filter(it -> {
                    try { return it.getClass().getField("id").get(it).equals(id); } catch (Exception e) { throw new RuntimeException(e); }
                }).findFirst().orElseThrow();
                position(field, (double) target.getClass().getField("homeX").get(target), (double) target.getClass().getField("homeY").get(target));
                play(harness, 1);
                harness.press(GLFW_KEY_Z); play(harness, 2);
                assertEquals("STORY", screen(harness));
                harness.press(GLFW_KEY_M); play(harness, 2);
                assertEquals("FIELD", screen(harness));
            }
            assertEquals(true, field.getClass().getMethod("bellsOpen").invoke(field));
            assertEquals(true, field.getClass().getMethod("orchardOpen").invoke(field));
            assertEquals(true, progress.getClass().getMethod("seen", String.class).invoke(progress, "ghz-field-orchard-letter"));
            Object oneUp = Stream.of(field.getClass().getClassLoader().loadClass("threeislands.core.Item").getEnumConstants())
                    .filter(item -> item.toString().equals("ONE_UP")).findFirst().orElseThrow();
            int count = (int) progress.getClass().getMethod("count", oneUp.getClass()).invoke(progress, oneUp);
            harness.press(GLFW_KEY_Z); play(harness, 2);
            harness.press(GLFW_KEY_M); play(harness, 2);
            assertEquals(count, progress.getClass().getMethod("count", oneUp.getClass()).invoke(progress, oneUp), "letter reward cannot be farmed");
            var saved = (java.util.Optional<?>) game.getClass().getMethod("readSave").invoke(game);
            assertTrue(saved.isPresent());
            game.getClass().getMethod("continueGame", saved.get().getClass()).invoke(game, saved.get());
            assertTrue(until(harness, "LOADING", 60));
            assertTrue(until(harness, "FIELD", 700));
            assertSonic1Destination(harness, "GREEN_HILL", false);
            Object resumed = game.getClass().getMethod("screen").invoke(game);
            Object model = resumed.getClass().getMethod("field").invoke(resumed);
            assertEquals(true, model.getClass().getMethod("bellsOpen").invoke(model));
            assertEquals(true, model.getClass().getMethod("orchardOpen").invoke(model));
            assertEquals(0, model.getClass().getMethod("discoveries").invoke(model));
            clean(harness);
        }
    }

    @Test
    void physicalTrailsConnectFieldsAndBattleUsesTheEncounterField() throws Exception {
        try (ExampleModHarness harness = open()) {
            play(harness, 2);
            if (harness.debugJump("field:ghz")) {
                Object startGame = harness.scene().getClass().getMethod("game").invoke(harness.scene());
                Object start = startGame.getClass().getMethod("screen").invoke(startGame);
                Object startModel = start.getClass().getMethod("field").invoke(start);
                double edge = ((Number) value(startModel, "exitX")).doubleValue();
                position(startModel, edge - 18, 336);
                harness.press(GLFW_KEY_RIGHT); play(harness, 3);
                assertEquals("STORY", screen(harness), "the Green Hill trail explains its seal");
                finishDialogue(harness);
                assertEquals(start, value(startGame, "screen"), "cannot walk straight into Star Light");
                assertEquals(false, startGame.getClass().getMethod("travel", start.getClass(), boolean.class)
                        .invoke(startGame, start, true), "travel API enforces the same seal");
            }
            assertTrue(harness.debugJump("field:aiz"));
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object f = game.getClass().getMethod("screen").invoke(game);
            Object model = f.getClass().getMethod("field").invoke(f);
            var setPosition = model.getClass().getMethod("setPosition", double.class, double.class);
            position(model, ((Number) value(model, "exitX")).doubleValue() - 18, 336);
            harness.press(GLFW_KEY_RIGHT); play(harness, 3);
            assertEquals("STORY", screen(harness), "story seal blocks the onward trail");
            finishDialogue(harness);
            // Touch the actual first patrol, without constructing a separate battle stage.
            near(model, "ENCOUNTER"); play(harness, 1);
            assertTrue(screen(harness).startsWith("BATTLE"));
            Object battle = game.getClass().getMethod("screen").invoke(game);
            assertEquals(f, battle.getClass().getMethod("battlefield").invoke(battle));
            double cameraBefore = (double) f.getClass().getMethod("worldX", int.class).invoke(f, 0);
            play(harness, 80);
            assertEquals(cameraBefore, f.getClass().getMethod("worldX", int.class).invoke(f, 0), "combat never changes the field camera");
            assertTrue(harness.debugJump("win"));
            assertTrue(until(harness, "BATTLE_RESULTS", 300));
            play(harness, 40); harness.press(GLFW_KEY_Z); play(harness, 3);
            assertEquals(f, game.getClass().getMethod("screen").invoke(game), "victory returns to the same field instance");
            // Clear through the public story owner, then physically cross the exit and return.
            Object zone = f.getClass().getMethod("zone").invoke(f);
            Object progress = game.getClass().getField("progress").get(game);
            progress.getClass().getMethod("markSeen", String.class).invoke(progress, "aiz-clear");
            game.getClass().getMethod("zoneCleared", zone.getClass(), f.getClass().getInterfaces()[0]).invoke(game, zone, f);
            assertEquals("FIELD", screen(harness), "a cleared area is not replaced by a menu");
            play(harness, 100); // let the blocked-exit message/cooldown expire
            position(model, ((Number) value(model, "exitX")).doubleValue(), 336);
            harness.press(GLFW_KEY_RIGHT);
            assertTrue(until(harness, "LOADING", 60));
            assertTrue(until(harness, "FIELD", 600));
            Object hcz = game.getClass().getMethod("screen").invoke(game);
            assertEquals("HYDROCITY", hcz.getClass().getMethod("zone").invoke(hcz).toString());
            Object hczModel = hcz.getClass().getMethod("field").invoke(hcz);
            hczModel.getClass().getMethod("setPosition", double.class, double.class).invoke(hczModel, 64.0, 336.0);
            harness.press(GLFW_KEY_LEFT);
            assertTrue(until(harness, "LOADING", 60));
            assertTrue(until(harness, "FIELD", 600));
            Object returned = game.getClass().getMethod("screen").invoke(game);
            assertEquals("ANGEL_ISLAND", returned.getClass().getMethod("zone").invoke(returned).toString());
            clean(harness);
        }
    }

    @Test
    void tailsJoinsInTheFieldAndTheTravellingShopReturnsToTheSameSpot() throws Exception {
        try (ExampleModHarness harness = open()) {
            play(harness, 2);
            if (!harness.debugJump("field:syz")) return; // Sonic 1 is optional.
            Object game = harness.scene().getClass().getMethod("game").invoke(harness.scene());
            Object f = game.getClass().getMethod("screen").invoke(game);
            Object zone = f.getClass().getMethod("zone").invoke(f);
            game.getClass().getMethod("zoneCleared", zone.getClass(), f.getClass().getInterfaces()[0]).invoke(game, zone, f);
            if (screen(harness).equals("STORY")) { harness.press(GLFW_KEY_M); play(harness, 2); }
            Object model = f.getClass().getMethod("field").invoke(f);
            position(model, ((Number) value(model, "exitX")).doubleValue(), 336);
            harness.press(GLFW_KEY_RIGHT);
            assertTrue(until(harness, "LOADING", 60));
            assertTrue(until(harness, "FIELD", 600));
            Object west = game.getClass().getMethod("screen").invoke(game);
            if (!west.getClass().getMethod("zone").invoke(west).toString().equals("EMERALD_HILL")) return;
            Object progress = game.getClass().getField("progress").get(game);
            assertEquals(1, ((List<?>) progress.getClass().getMethod("party").invoke(progress)).size());
            harness.input().handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
            assertTrue(until(harness, "STORY", 80));
            harness.input().handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
            for (int n = 0; n < 3 && screen(harness).equals("STORY"); n++) {
                harness.press(GLFW_KEY_M); play(harness, 2);
            }
            assertEquals("FIELD", screen(harness));
            assertEquals(2, ((List<?>) progress.getClass().getMethod("party").invoke(progress)).size());
            Object westModel = west.getClass().getMethod("field").invoke(west);
            westModel.getClass().getMethod("setPosition", double.class, double.class).invoke(westModel, 192.0, 396.0);
            harness.press(GLFW_KEY_Z); play(harness, 2);
            assertEquals("SHOP", screen(harness));
            harness.press(GLFW_KEY_ESCAPE); play(harness, 2);
            assertEquals(west, game.getClass().getMethod("screen").invoke(game));
            assertEquals(192.0, westModel.getClass().getMethod("x").invoke(westModel));
            assertEquals(396.0, westModel.getClass().getMethod("y").invoke(westModel));
            clean(harness);
        }
    }

    private static Object value(Object owner, String method) throws Exception {
        return owner.getClass().getMethod(method).invoke(owner);
    }

    private static void position(Object field, double x, double y) throws Exception {
        field.getClass().getMethod("setPosition", double.class, double.class).invoke(field, x, y);
    }

    private static void near(Object field, String kind) throws Exception {
        Object target = spot(field, kind);
        position(field, (double) target.getClass().getField("homeX").get(target),
                (double) target.getClass().getField("homeY").get(target) + (kind.equals("ENCOUNTER") ? 0 : 20));
    }

    private static void solvePuzzle(ExampleModHarness harness, Object game, Object field) throws Exception {
        Object puzzle = field.getClass().getField("puzzle").get(field);
        String rule = puzzle.getClass().getField("rule").get(puzzle).toString();
        int count = ((String[]) puzzle.getClass().getField("labels").get(puzzle)).length;
        if (rule.equals("ROTATE")) {
            for (int index = 0; index < count; index++) {
                var facing = puzzle.getClass().getMethod("facing", int.class);
                var target = puzzle.getClass().getMethod("target", int.class);
                for (int turn = 0; turn < 4 && !(boolean) value(field, "puzzleOpen")
                        && !facing.invoke(puzzle, index).equals(target.invoke(puzzle, index)); turn++) {
                    for (Object spot : (List<?>) field.getClass().getField("spots").get(field)) {
                        if (!spot.getClass().getField("id").get(spot).toString().endsWith("-switch-" + index)) continue;
                        position(field, (double) spot.getClass().getField("homeX").get(spot),
                                (double) spot.getClass().getField("homeY").get(spot) + 20);
                        harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                    }
                }
            }
            assertEquals(true, value(field, "puzzleOpen"));
            return;
        }
        int[] order = rule.equals("CIRCUIT") ? new int[] {0,2} : rule.equals("SEQUENCE")
                ? count == 4 ? new int[] {2,0,3,1} : count == 3 ? new int[] {2,0,1} : new int[] {1,0}
                : java.util.stream.IntStream.range(0, count).toArray();
        for (int index : order) {
            for (Object target : (List<?>) field.getClass().getField("spots").get(field)) {
                if (!target.getClass().getField("id").get(target).toString().endsWith("-switch-" + index)) continue;
                position(field, (double) target.getClass().getField("homeX").get(target),
                        (double) target.getClass().getField("homeY").get(target) + 20);
                harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                assertEquals(field, value(value(game, "screen"), "field"));
            }
        }
        assertEquals(true, value(field, "puzzleOpen"));
    }

    private static Object spot(Object field, String kind) throws Exception {
        for (Object entry : (List<?>) field.getClass().getField("spots").get(field)) {
            if (entry.getClass().getField("kind").get(entry).toString().equals(kind)) return entry;
        }
        throw new AssertionError("No " + kind);
    }

    // M is Three Islands' explicit keyboard menu/skip key. Z confirms without
    // also delivering a mapped Start edge on the first tick after a debug jump.
    private static void finishDialogue(ExampleModHarness harness) throws Exception {
        for (int i = 0; i < 4 && screen(harness).equals("STORY"); i++) {
            harness.press(GLFW_KEY_M); play(harness, 2);
        }
    }

    @Test
    void travellerDialogueWaitsForTheDiscoveryOrRescueItDescribes() throws Exception {
        try (ExampleModHarness harness = open()) {
            for (String zone : ZONES) {
                if (!harness.debugJump("field:" + zone)) continue;
                Object game = value(harness.scene(), "game");
                Object outside = value(game, "screen");
                Object field = value(outside, "field");
                Object progress = game.getClass().getField("progress").get(game);
                // Old saves can contain a relay discovery without having visited the dungeon.
                for (String evidence : List.of("-field-signal", "-field-memory", "-rescue")) {
                    progress.getClass().getMethod("markSeen", String.class).invoke(progress, zone + evidence);
                    field.getClass().getMethod("restore", progress.getClass()).invoke(field, progress);
                    near(field, "FRIEND");
                    harness.press(GLFW_KEY_Z); play(harness, 2);
                    assertEquals("STORY", screen(harness));
                    Object dialogue = value(game, "screen");
                    var lines = dialogue.getClass().getDeclaredField("lines");
                    lines.setAccessible(true);
                    boolean followUp = zone.equals("ghz") ? evidence.equals("-rescue") : !evidence.equals("-field-signal");
                    Object story = game.getClass().getField("story").get(game);
                    Object expected = story.getClass().getMethod("scene", String.class)
                            .invoke(story, zone + (followUp ? "-friend-after" : "-friend"));
                    assertEquals(expected, lines.get(dialogue), zone + " dialogue must not assume unearned knowledge");
                    finishDialogue(harness);
                }
            }
            clean(harness);
        }
    }

    @Test
    void allStoryLandmarksHavePlayableInteriorsWithIndependentGatesSavesAndRewards() throws Exception {
        try (ExampleModHarness harness = open()) {
            int played = 0;
            for (String zone : ZONES) {
                if (!harness.debugJump("field:" + zone)) {
                    assertFalse(S3K_ZONES.contains(zone));
                    continue;
                }
                played++;
                Object game = value(harness.scene(), "game");
                Object outside = value(game, "screen");
                near(value(outside, "field"), "DUNGEON");
                harness.press(GLFW_KEY_Z); play(harness, 2);
                finishDialogue(harness);
                assertEquals("DUNGEON", screen(harness), zone + " enters through its actual doorway");
                Object room = value(game, "screen");
                Object field = value(room, "field");
                Object progress = game.getClass().getField("progress").get(game);
                Object cleared = value(progress, "clearedMask");
                Object joined = value(progress, "joinedMask");
                Object emeralds = value(progress, "emeralds");
                assertTrue((boolean) value(progress, "resumeDungeon"));
                assertFalse(harness.host().recordedFrame().isEmpty(), zone + " renders indoors");
                for (int gate = 0; gate < 2; gate++) {
                    List<?> spots = (List<?>) field.getClass().getField("spots").get(field);
                    Object guard = null;
                    for (Object candidate : spots) if (candidate.getClass().getField("id").get(candidate)
                            .equals("dungeon-guard-" + gate)) guard = candidate;
                    org.junit.jupiter.api.Assertions.assertNotNull(guard);
                    position(field, (double) guard.getClass().getField("homeX").get(guard) - 24,
                            (double) guard.getClass().getField("homeY").get(guard));
                    harness.press(GLFW_KEY_Z); play(harness, 2);
                    assertTrue(screen(harness).startsWith("BATTLE"), zone + " gate " + gate + " starts a fight, got " + screen(harness));
                    Object battle = value(game, "screen");
                    assertEquals(room, value(battle, "battlefield"), "battle retains interior artwork/camera");
                    assertTrue(harness.debugJump("win"));
                    assertTrue(until(harness, "BATTLE_RESULTS", 300));
                    play(harness, 40); harness.press(GLFW_KEY_Z); play(harness, 3);
                    assertEquals("DUNGEON", screen(harness));
                    assertEquals(cleared, value(progress, "clearedMask"), "indoor sentries never clear the outdoor chapter");
                    assertEquals(joined, value(progress, "joinedMask"), "no premature Knuckles recruitment");
                    assertEquals(emeralds, value(progress, "emeralds"), "no duplicate chapter emerald");
                    if (gate == 0) {
                        var saved = (java.util.Optional<?>) value(game, "readSave");
                        assertTrue(saved.isPresent());
                        game.getClass().getMethod("continueGame", saved.get().getClass()).invoke(game, saved.get());
                        assertTrue(until(harness, "LOADING", 60));
                        for (int tick = 0; tick < 700 && !screen(harness).equals("DUNGEON"); tick++) {
                            finishDialogue(harness); play(harness, 1);
                        }
                        assertEquals("DUNGEON", screen(harness), zone + " reloads inside");
                        room = value(game, "screen"); field = value(room, "field");
                        progress = game.getClass().getField("progress").get(game);
                        assertEquals(true, field.getClass().getMethod("guardDefeated", int.class).invoke(field, 0));
                        assertEquals(false, field.getClass().getMethod("guardDefeated", int.class).invoke(field, 1));
                    }
                }
                solvePuzzle(harness, game, field);
                Object relic = spot(field, "RELIC");
                position(field, (double) relic.getClass().getField("homeX").get(relic),
                        (double) relic.getClass().getField("homeY").get(relic) + 24);
                harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                assertEquals(true, value(field, "dungeonComplete"), zone + " reward collected in the room");
                assertEquals(true, progress.getClass().getMethod("seen", String.class).invoke(progress, zone + "-field-memory"));
                Class<?> bagType = Class.forName("threeislands.core.Item", true, progress.getClass().getClassLoader());
                Object superRing = bagType.getField("SUPER_RING").get(null);
                Object count = progress.getClass().getMethod("count", bagType).invoke(progress, superRing);
                harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                assertEquals(count, progress.getClass().getMethod("count", bagType).invoke(progress, superRing), "no repeated rewards");
                position(field, 56, 336); harness.press(GLFW_KEY_LEFT); play(harness, 2); finishDialogue(harness);
                assertEquals("FIELD", screen(harness));
                assertEquals(false, value(progress, "resumeDungeon"));
                assertEquals(spot(value(outside, "field"), "DUNGEON").getClass().getField("homeX").get(spot(value(outside, "field"), "DUNGEON")),
                        value(value(value(game, "screen"), "field"), "x"), "return to the actual doorway");
                harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                assertEquals("DUNGEON", screen(harness), "completed entrances remain usable");
                assertEquals(true, value(value(value(game, "screen"), "field"), "dungeonComplete"));
                position(value(value(game, "screen"), "field"), 56, 336);
                harness.press(GLFW_KEY_LEFT); play(harness, 2); finishDialogue(harness);
                outside = value(game, "screen");
                Object outdoor = value(outside, "field");
                Object zoneValue = value(outside, "zone");
                assertEquals(false, game.getClass().getMethod("canTravelForward", zoneValue.getClass()).invoke(game, zoneValue));
                assertEquals(false, value(outdoor, "anchorExposed"), "dungeon alone doesn't remove the shield");
                if (!zone.equals("ghz")) solvePuzzle(harness, game, outdoor);
                near(outdoor, "DISCOVERY");
                harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                assertEquals(true, value(outdoor, "anchorExposed"), "the actual relay interaction removes the shield");
                var relaySave = (java.util.Optional<?>) value(game, "readSave");
                game.getClass().getMethod("continueGame", progress.getClass()).invoke(game, relaySave.orElseThrow());
                assertTrue(until(harness, "LOADING", 60));
                assertTrue(until(harness, "FIELD", 700));
                outside = value(game, "screen"); outdoor = value(outside, "field");
                assertEquals(true, value(outdoor, "anchorExposed"), "shield stays down after continue");
                for (Object foe : (List<?>) outdoor.getClass().getField("spots").get(outdoor)) {
                    String kind = foe.getClass().getField("kind").get(foe).toString();
                    if (!kind.equals("MIDBOSS") && !kind.equals("BOSS")) continue;
                    position(outdoor, (double) foe.getClass().getField("homeX").get(foe),
                            (double) foe.getClass().getField("homeY").get(foe) + 24);
                    harness.press(GLFW_KEY_Z); play(harness, 2); finishDialogue(harness);
                    assertTrue(screen(harness).startsWith("BATTLE"), zone + " guardian admits battle after unlocking");
                    assertTrue(harness.debugJump("win"));
                    assertTrue(until(harness, "BATTLE_RESULTS", 300));
                    play(harness, 40); harness.press(GLFW_KEY_Z); play(harness, 3); finishDialogue(harness);
                }
                progress = game.getClass().getField("progress").get(game);
                assertEquals(true, progress.getClass().getMethod("isCleared", zoneValue.getClass()).invoke(progress, zoneValue));
                assertEquals(!zone.equals("dez"), game.getClass().getMethod("canTravelForward", zoneValue.getClass()).invoke(game, zoneValue));
                if (zone.equals("dez")) assertEquals(true, value(progress, "finished"), "final boss completes the journey");
                else {
                    position(outdoor, ((Number) value(outdoor, "exitX")).doubleValue(), 336);
                    harness.press(GLFW_KEY_RIGHT);
                    assertTrue(until(harness, "LOADING", 60));
                    assertTrue(until(harness, "FIELD", 700));
                    assertNotEquals(zoneValue, value(value(game, "screen"), "zone"), "victory opens the next actual field");
                }
                clean(harness);
            }
            System.out.println("Three Islands interiors exercised: " + played + " of " + ZONES.size());
            assertTrue(played >= S3K_ZONES.size());
        }
    }

}
