package com.openggf.mods.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.save.SavePaths;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

/**
 * The packaged Doom example, opened from its title entry and driven by key presses alone: the help page without a
 * WAD, then (with an IWAD named by DOOM_WAD) the first level with the Sonic look on, and off again from the Options menu.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestWillItRunExample {
    private static final List<String> STOCK = List.of("s1", "s2", "s3k");

    @TempDir Path work;

    private String previousSaveRoot;
    private GameModule previousModule;
    private int previousProjectionWidth;
    private HeadlessGameBoot boot;
    private ExampleModHarness example;
    private short[] packet;

    @BeforeEach
    void openFromTheTitle() throws Exception {
        previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        previousModule = GameServices.module();
        previousProjectionWidth = GameServices.graphics().getProjectionWidth();
        System.setProperty(SavePaths.ROOT_PROPERTY, work.resolve("saves").toString());
        GameServices.graphics().initHeadless();
        boot = new HeadlessGameBoot(400, 224, 400, 224);
        boot.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0);
        example = ExampleModHarness.build(Path.of("examples/will-it-run"), work.resolve("build"));
        assertEquals("Will It Run?", example.titleEntry().label());
        var effective = example.apply(GameServices.module());
        GameModuleRegistry.setCurrent(effective);
        example.open(effective, work.resolve("saves"), 400, 224, true);
        var audio = GameServices.audio();
        audio.beginCaptureMode(audio.outputSampleRate(), audio.presentationFrameRate());
        packet = new short[2 * (audio.outputSampleRate() / audio.presentationFrameRate() + 64)];
        // This computer may have a Doom of its own, so look only where the test says.
        lookIn(Files.createDirectories(work.resolve("none")));
    }

    @AfterEach
    void close() throws Exception {
        try {
            GameServices.audio().endCaptureMode();
            if (example != null) example.close();
        } finally {
            if (boot != null) boot.close();
            GameServices.graphics().setProjectionWidth(previousProjectionWidth);
            GameModuleRegistry.setCurrent(previousModule);
            if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
        }
    }

    @Test
    void withoutAWadItHelpsLooksAgainAndLeaves() throws Exception {
        assertEquals("NO_WAD", page());
        press(GLFW.GLFW_KEY_ENTER);
        assertEquals("NO_WAD", page(), "still nothing there");
        press(GLFW.GLFW_KEY_ESCAPE);
        assertEquals(List.of("master"), example.exits());
        assertTrue(example.findings().isEmpty(), () -> example.findings().toString());
    }

    @Test
    void theFirstLevelPlaysWithTheSonicLookAndWithoutIt() throws Exception {
        String wad = System.getenv("DOOM_WAD");
        assumeTrue(wad != null, "DOOM_WAD names the player's IWAD");
        Path folder = Files.createDirectories(work.resolve("wads"));
        Files.createSymbolicLink(folder.resolve("doom1.wad"), Path.of(wad).toAbsolutePath());
        lookIn(folder);
        assertEquals("CONTROLS", page());
        press(GLFW.GLFW_KEY_ENTER);
        advance(4);
        assertEquals("PLAYING", page());

        // Open the menu over the title, then new game, first episode, middle skill.
        for (int i = 0; i < 4; i++) {
            press(GLFW.GLFW_KEY_ENTER);
            advance(4);
        }
        advance(120); // the melt
        assertNotNull(see("app.doom.game.level"), "E1M1 has started");
        assertNotNull(see("app.doom.wad.skin"), "the look is on by default");
        assertTrue(STOCK.contains(song()), song() + ": the zone's song plays");
        assertTrue(loudness(60) > 100, "and is heard");

        int y = (int) see("app.doom.game.players.0.mo.y");
        example.input().handleKeyEvent(GLFW.GLFW_KEY_W, GLFW.GLFW_PRESS);
        advance(60);
        example.input().handleKeyEvent(GLFW.GLFW_KEY_W, GLFW.GLFW_RELEASE);
        assertTrue((int) see("app.doom.game.players.0.mo.y") - y > 64 << 16, "W walks north, the way E1M1 begins");

        switchLook();
        assertEquals(null, see("app.doom.wad.skin"), "the WAD's own pictures are back");
        assertTrue(song().equals("s3k:scene song"), song() + ": the WAD's song plays on the same driver");
        assertTrue(loudness(60) > 100, "the WAD's song is heard instead");

        switchLook();
        assertNotNull(see("app.doom.wad.skin"));
        assertTrue(STOCK.contains(song()), song());
        assertTrue(example.findings().isEmpty(), () -> example.findings().toString());
    }

    /** Escape, Options, the row that starts with L, and back to the game. */
    private void switchLook() throws Exception {
        for (int key : new int[] {GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_O, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_L,
                GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_ESCAPE}) {
            press(key);
            advance(6);
        }
        advance(30); // the effects of the menu die away
        assertEquals("PLAYING", page(), "" + see("failureDetail"));
    }

    private void press(int key) {
        example.input().handleKeyEvent(key, GLFW.GLFW_PRESS);
        advance(2);
        example.input().handleKeyEvent(key, GLFW.GLFW_RELEASE);
        advance(2);
    }

    private void advance(int ticks) { loudness(ticks); }

    /** Runs the scene and its sound, and gives the loudness of what came out. */
    private double loudness(int ticks) {
        double sum = 0;
        int count = 0;
        for (int i = 0; i < ticks; i++) {
            example.tick();
            HeadlessGameBoot.presentHeadlessOuterAudioFrame();
            int frames = GameServices.audio().drainCaptureFrame(packet);
            for (int s = 0; s < frames * 2; s++) sum += packet[s] * (double) packet[s];
            count += frames * 2;
        }
        return Math.sqrt(sum / Math.max(1, count));
    }

    /** The song on the sound driver, by who supplied it: "s3k:scene song" for Doom's own, otherwise a ROM's game. */
    private static String song() {
        return GameServices.audio().captureLogicalSnapshot().presentation().smpsLogical().sequencers().stream()
                .filter(entry -> !entry.sfx()).map(entry -> String.valueOf(entry.source().donorGameId()))
                .collect(Collectors.joining(","));
    }

    private String page() throws Exception { return see("page").toString(); }

    private void lookIn(Path folder) throws Exception {
        Object scene = example.scene();
        var make = scene.getClass().getClassLoader().loadClass("willitrun.host.WadFinder")
                .getDeclaredConstructor(Path.class, Map.class, List.class);
        make.setAccessible(true);
        field(scene, "finder").set(scene, make.newInstance(folder, Map.of(), List.of()));
        var search = scene.getClass().getDeclaredMethod("search");
        search.setAccessible(true);
        search.invoke(scene);
    }

    /** Follows fields (or methods without arguments, or list places) from the scene; the mod's classes have their own loader. */
    private Object see(String path) throws Exception {
        Object at = example.scene();
        for (String step : path.split("\\.")) {
            if (at instanceof Object[] array) at = array[Integer.parseInt(step)];
            else at = field(at, step) != null ? field(at, step).get(at) : call(at, step);
        }
        return at;
    }

    private static Object call(Object on, String name) throws Exception {
        var method = on.getClass().getMethod(name);
        method.setAccessible(true);
        return method.invoke(on);
    }

    private static Field field(Object on, String name) {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!f.getName().equals(name)) continue;
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }
}
