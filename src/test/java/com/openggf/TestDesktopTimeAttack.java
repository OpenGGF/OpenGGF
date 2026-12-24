package com.openggf;

import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.game.session.EngineContext;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.code.ModRuntime;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.host.SceneHostTestAccess;
import com.openggf.net.protocol.Protocol;
import com.openggf.platform.PlatformRuntime;
import com.openggf.tools.modsdk.BundledModPackager;
import openggf.timeattack.ui.RecordingSceneCanvas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Exercise the player from a fresh profile, with no author override, ROM or network connection. */
class TestDesktopTimeAttack {
    @Test void desktopBootLoadsTheBundledModInProcessAndOffersOnlineRacing(@TempDir Path root) throws Exception {
        Path install = root.resolve("install");
        Path classes = install.resolve("classes");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        BundledModPackager.packageProjects(Path.of("").toAbsolutePath(), install.resolve("bundled"),
                classes.resolve(BundledModManifest.RESOURCE), List.of("racing/time-attack"), classpath, System.out);

        // Maven also compiles the mod into test-classes. The engine's parent-first loader
        // would find that copy even if the shipped JAR contained no working mod classes.
        Path tests = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
        for (Class<?> helper : List.of(getClass(), SceneHostTestAccess.class, RecordingSceneCanvas.class)) {
            for (Class<?> member : helper.getNestMembers()) {
                String resource = member.getName().replace('.', '/') + ".class";
                Files.createDirectories(classes.resolve(resource).getParent());
                Files.copy(tests.resolve(resource), classes.resolve(resource));
            }
        }
        String player = Arrays.stream(classpath.split(Pattern.quote(File.pathSeparator)))
                .map(path -> Path.of(path).toAbsolutePath().normalize()).filter(path -> !path.equals(tests))
                .map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        Path log = root.resolve("boot.log");
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-XX:ActiveProcessorCount=2", "-Xmx400m", "--enable-native-access=ALL-UNNAMED",
                "-Djava.io.tmpdir=" + root, "-Duser.home=" + root, "-D" + BundledModSource.INSTALL_DIR_PROPERTY + "=" + install,
                "-cp", classes + File.pathSeparator + player, TestDesktopTimeAttack.class.getName())
                .directory(root.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(180, TimeUnit.SECONDS), () -> "Timed out during desktop boot: " + log);
            String output = Files.readString(log);
            assertEquals(0, process.exitValue(), output);
            assertTrue(output.contains("Checked Time Attack multiplayer modes"), output);
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
    }

    public static void main(String[] args) throws Exception {
        PlatformRuntime.install(PlatformRuntime.desktopHost());
        assertTrue(PlatformRuntime.capabilities().multiplayer());
        // This is a disposable JVM. Catch any HTTPS request before it can reach the network.
        var connections = new java.util.concurrent.atomic.AtomicInteger();
        java.net.URL.setURLStreamHandlerFactory(protocol -> !"https".equals(protocol) ? null
                : new java.net.URLStreamHandler() {
                    @Override protected java.net.URLConnection openConnection(java.net.URL url) {
                        connections.incrementAndGet();
                        throw new AssertionError("Unexpected connection during desktop boot");
                    }
                });
        Path mods = PlatformRuntime.storage().mods().toAbsolutePath().normalize();
        assertNotNull(CatalogueClient.configured(mods, Set.of(), true), "Missing desktop data catalogue");
        assertNull(CatalogueClient.configured(mods, Set.of(), false), "Prelinked hosts choose their own feed");
        System.setProperty(CatalogueClient.URL_PROPERTY, "");
        assertNull(CatalogueClient.configured(mods, Set.of(), true), "Allow an offline-only desktop");
        System.setProperty(CatalogueClient.URL_PROPERTY, "https://example.invalid/");
        assertNull(CatalogueClient.configured(mods, Set.of(), true), "No public key for a partial override");
        System.clearProperty(CatalogueClient.URL_PROPERTY);
        EngineContext services = EngineContext.fromLegacySingletonsForBootstrap();
        services.configuration().setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        services.audio().setBackend(new NullAudioBackend());
        services.graphics().initHeadless();
        Engine engine = new Engine(services);
        invoke(engine, "initializeExternalContentAtBoot");
        var field = Engine.class.getDeclaredField("modRuntime");
        field.setAccessible(true);
        try (ModRuntime runtime = (ModRuntime) field.get(engine)) {
            assertTrue(ModSubsystem.current().trustedCodeOwners().contains("time-attack"));
            var title = invoke(engine, "createMasterTitleScreen");
            var entry = runtime.titleEntries().stream().filter(e -> e.ownerModId().equals("time-attack"))
                    .findFirst().orElseThrow(() -> new AssertionError(runtime.registrationFailures()));
            assertTrue(((List<?>) invoke(title, "extrasRowsForTest")).contains(entry.displayLabel()));
            // Offer one game to the real scene. Do not launch a run or connect to the master.
            engine.openTitleEntryScene(entry, List.of("s2"));
            var host = engine.getGameLoop().modSceneHost;
            var scene = assertInstanceOf(ModScene.class, SceneHostTestAccess.scene(host));
            assertNotSame(Engine.class.getClassLoader(), scene.getClass().getClassLoader(),
                    "the packaged mod must supply the scene");
            InputHandler input = new InputHandler();
            Runnable tick = () -> {
                input.refreshLogicalSnapshot();
                host.update(input);
                input.update();
            };
            java.util.function.IntConsumer press = key -> {
                input.handleKeyEvent(key, GLFW_PRESS);
                tick.run();
                input.handleKeyEvent(key, GLFW_RELEASE);
                tick.run();
            };
            if (host.capturesTextInput()) {
                "Player".codePoints().forEach(c -> { MenuInput.handleCharEvent(input, c); tick.run(); });
                press.accept(GLFW_KEY_ENTER);
            }
            for (int i = 0; i < 4; i++) press.accept(GLFW_KEY_DOWN); // Game to Mode
            for (String key : List.of("mode.host_lan", "mode.join_lan", "mode.browse")) {
                press.accept(GLFW_KEY_RIGHT);
                var canvas = new RecordingSceneCanvas(400);
                scene.draw(null, canvas);
                assertTrue(canvas.shows(entry.scene().messages().text(key)), key);
            }
            assertEquals(256, Protocol.MAX_PLAYERS_RELAY);
            assertEquals(0, connections.get(), "The desktop must boot and show modes offline");
            host.cleanup();
            System.out.println("Checked Time Attack multiplayer modes");
        } finally {
            engine.getGameLoop().closePresence();
            ModSubsystem.clearProcess();
            services.audio().destroy();
            PlatformRuntime.clear();
        }
    }

    private static Object invoke(Object target, String name) throws ReflectiveOperationException {
        var method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }
}
