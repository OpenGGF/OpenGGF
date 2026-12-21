package com.openggf.mods.code;

import com.openggf.control.InputHandler;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneRomArtFactory;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.tools.modsdk.GgfModCli;
import com.openggf.mods.testing.ModTestKit;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRomResolver;
import com.openggf.configuration.SonicConfigurationService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.tools.ToolProvider;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Builds an example mod from its source tree ({@code examples/<name>}), packages and validates
 * it through {@code ggfmod}, registers it as the engine would, and runs its startup scene
 * against the current session. Tests and {@link ExampleModCapture} use it; it is not part of
 * any mod. The mod's id, base game and entry point come from its manifest.
 *
 * <p>Origin: the Slay the Robotnik example mod's harness (2026-10-05), generalised to any
 * example mod with a startup scene on 2026-10-06.
 */
public final class ExampleModHarness implements AutoCloseable {
    private final ModManifest manifest;
    private final ModTestKit kit;
    private final ModSceneHost host = new ModSceneHost();
    private final InputHandler input = new InputHandler();
    private final List<String> exits = new ArrayList<>();
    private final Path repository;
    private com.openggf.SessionExternalContentView preparedAudio;

    private ExampleModHarness(ModManifest manifest, ModTestKit kit, Path repository) {
        this.manifest = manifest;
        this.kit = kit;
        this.repository = repository;
    }

    /**
     * Compiles {@code project/src/main/java} into {@code work}, packages it with its resources
     * through {@code ggfmod package} (which runs the mod validator) and registers it.
     */
    public static ExampleModHarness build(Path project, Path work) throws Exception {
        return compile(project, work).open(work.resolve("storage"));
    }

    /** Immutable package preparation; each open still validates and registers a fresh runtime. */
    public static CompiledExample compile(Path project, Path work) throws Exception {
        ModManifest manifest = new ModManifestParser().parse(
                Files.readAllBytes(project.resolve("src/main/resources/META-INF/openggf-mod.yaml")));
        Path classes = Files.createDirectories(work.resolve("classes"));
        List<String> args = new ArrayList<>(List.of("--release", "25", "-cp", System.getProperty("java.class.path"),
                "-d", classes.toString()));
        try (Stream<Path> files = Files.walk(project.resolve("src/main/java"))) {
            files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> args.add(p.toString()));
        }
        if (ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)) != 0) {
            throw new IllegalStateException(manifest.id() + " failed to compile");
        }
        copyResources(project, classes);
        generateResources(project, classes);
        Path jar = work.resolve(manifest.id() + ".jar");
        if (GgfModCli.run(new String[] {"package", "--input", classes.toString(), "--out", jar.toString()},
                System.out) != 0) {
            throw new IllegalStateException(manifest.id() + " failed to package");
        }
        return new CompiledExample(manifest, work);
    }

    /** Class-scoped compiled input, never a shared loader, registration plan, host or storage. */
    public record CompiledExample(ModManifest manifest, Path repository) {
        public ExampleModHarness open(Path storage) throws Exception {
            ModTestKit kit = ModTestKit.openTrusted(repository, storage,
                    LogicalRomResolver.fromRomManager(GameServices.rom()),
                    SonicConfigurationService.createStandalone(), List.of());
            return new ExampleModHarness(manifest, kit, repository);
        }
    }

    /** Same optional trusted generator convention as both example build launchers. */
    static void generateResources(Path project, Path classes) throws Exception {
        Path generator = project.resolve("generate_resources.py").toAbsolutePath();
        if (!Files.isRegularFile(generator)) return;
        ProcessBuilder builder = new ProcessBuilder(System.getenv().getOrDefault("PYTHON_BIN", "python3"),
                generator.toString(), classes.toAbsolutePath().toString())
                .directory(project.toAbsolutePath().toFile()).inheritIO();
        // The launchers' converter classpath: this test JVM's own engine classes.
        builder.environment().put("OPENGGF_CLI_CLASSPATH", System.getProperty("java.class.path"));
        Process process = builder.start();
        if (process.waitFor() != 0) throw new IllegalStateException("Resource generation failed: " + project);
    }

    public static void copyResources(Path project, Path to) throws IOException {
        Path from = project.resolve("src/main/resources");
        if (!Files.isDirectory(from)) {
            return;
        }
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    static void assertOnlyPreviewArtwork(Path project, Path archive) throws IOException {
        String preview = "art/card.png";
        try (var jar = new ZipFile(archive.toFile())) {
            assertEquals(List.of(preview), jar.stream()
                    .map(ZipEntry::getName).filter(name -> name.endsWith(".png")).toList());
            try (var image = jar.getInputStream(jar.getEntry(preview))) {
                assertArrayEquals(
                        Files.readAllBytes(project.resolve("src/main/resources").resolve(preview)), image.readAllBytes());
            }
            assertTrue(
                    jar.stream().noneMatch(entry -> entry.getName().endsWith(".gen") || entry.getName().endsWith(".wav")),
                    "Native gameplay assets come from the supplied ROMs");
        }
    }

    public ModManifest manifest() {
        return manifest;
    }

    /** Faults the engine's fault boundary caught from the mod, by owner (empty when it ran cleanly). */
    public Map<String, List<com.openggf.mods.ModFinding>> findings() {
        return kit.findings();
    }

    public com.openggf.level.objects.RewindClassResolver rewindClassResolver() {
        return kit.rewindClassResolver();
    }

    public ModRegistrationPlan plan() {
        return kit.plan(manifest.id());
    }

    /** The example's master-title entry, as the engine would show and open it. */
    public OwnedTitleEntry titleEntry() {
        return kit.titleEntry(manifest.id());
    }

    public OwnedTitleEntry cardEntry(String key) {
        return kit.cardEntry(manifest.id(), key);
    }

    /** The module the engine would run with the mod applied on top of {@code base}. */
    public GameModule apply(GameModule base) {
        return launch(base, "sonic");
    }

    /** The same, launched solo as {@code mainCharacter} (a persisted character key). */
    public GameModule launch(GameModule base, String mainCharacter) {
        return kit.launch(base, new GameplayLaunchRequest(base.getGameCode(), mainCharacter, List.of()));
    }

    /** Opens the startup scene with ROM art from the current session and storage under {@code saves}, silently. */
    public void open(GameModule effective, Path saves, int width, int height) {
        open(effective, saves, width, height, false);
    }

    /**
     * Opens the startup scene with ROM art from the current session and storage under
     * {@code saves}; with {@code audio}, its music and sound effects go to the session's audio
     * manager (for recording), otherwise nowhere. With audio, the mod's own declared music and
     * sound effects (its audio manifest, e.g. voice clips) are prepared and installed first, as
     * the engine's boot does; without that every {@code SceneAudio.playSfx(String)} fails the
     * session's {@code hasSfx} preflight and is dropped silently.
     */
    public void open(GameModule effective, Path saves, int width, int height, boolean audio) {
        OwnedSceneFactory factory = effective.getGameService(OwnedSceneFactory.class);
        if (factory == null) {
            throw new IllegalStateException(manifest.id() + " registers no startup scene");
        }
        try {
            if (audio) {
                installModAudio(effective.getGameCode());
            }
            // The same ROM art the engine gives the scene: the module's characters, zone pictures
            // and title cards.
            SceneServices services = new SceneServices(audio ? GameServices.audio() : null,
                    SceneRomArtFactory.forModule(effective, GameServices.rom().getRom()),
                    saves, (x, y) -> new int[] {(int) x, (int) y, 1}, () -> exits.add("game"),
                    () -> exits.add("master"), new com.openggf.mods.scene.host.SceneRomLibrary(
                            effective, GameServices.rom().getRom(), GameServices.rom()));
            host.open(factory, services, width, height);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Prepares the packaged mod's declared audio through the engine's production path
     * ({@link com.openggf.ModSubsystem#preparedAudioFactory}) and installs it as the session's
     * streamed music port; {@link #close()} removes it again.
     */
    private void installModAudio(String gameCode) throws IOException {
        Path root = repository.toAbsolutePath().normalize();
        var validation = new com.openggf.mods.ModCatalogValidator(root, com.openggf.io.ModInputLimits.production(),
                com.openggf.StockMusicDomains::containsSupported)
                .validate(new com.openggf.mods.DefaultModRepositoryScanner().scan(root));
        List<com.openggf.mods.ModDescriptor> descriptors = new ArrayList<>();
        for (var entry : validation.entries()) {
            if (!(entry instanceof com.openggf.mods.ModDescriptor descriptor) || descriptor.hasErrors()) {
                throw new IOException("Creator repository scan failed: " + entry.findings());
            }
            descriptors.add(descriptor);
        }
        var preparer = new com.openggf.mods.ModAudioPreparer(root, com.openggf.io.ModInputLimits.production(),
                new com.openggf.mods.ModRuntimeFindingStore(),
                owners -> new com.openggf.mods.ModStateSaveResult.Saved());
        var audio = GameServices.audio();
        closePreparedAudio();
        preparedAudio = com.openggf.ModSubsystem.preparedAudioFactory(preparer,
                new com.openggf.mods.EffectiveModCatalog(descriptors), validation.registry(),
                validation.sfxRegistry()).prepare(audio.outputSampleRate(), gameCode);
        audio.installStreamedMusicPort(preparedAudio.streamedMusicPort());
    }

    private void closePreparedAudio() {
        if (preparedAudio == null) {
            return;
        }
        try {
            GameServices.audio().resetStreamedMusicPort();
        } finally {
            preparedAudio.close();
            preparedAudio = null;
        }
    }

    public ModSceneHost host() {
        return host;
    }

    public InputHandler input() {
        return input;
    }

    /** Where the scene asked to go ("game" or "master"), in order. */
    public List<String> exits() {
        return exits;
    }

    /** One tick with the current input state, advancing key edges afterwards. */
    public void tick() {
        // The game loop samples the mapped controls each frame; without this, directions never arrive.
        input.refreshLogicalSnapshot();
        host.update(input);
        input.update();
    }

    /** Presses and releases a key over two ticks. */
    public void press(int glfwKey) {
        input.handleKeyEvent(glfwKey, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        tick();
        input.handleKeyEvent(glfwKey, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        tick();
    }

    /**
     * Sends a debug command to the open scene through {@code DebuggableScene}, inside the mod's
     * fault boundary; false when the scene has no debug entry or did not take the command.
     */
    public boolean debugJump(String command) {
        return host.debugJump(command);
    }

    /** The open scene object (from the mod's class loader), for tests that drive it directly. */
    public Object scene() {
        return com.openggf.mods.scene.host.SceneHostTestAccess.scene(host);
    }

    public ClassLoader loader() {
        try {
            return kit.loader(manifest.id());
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("Example entry point was not loaded", failure);
        }
    }

    @Override
    public void close() throws IOException {
        try {
            host.close();
        } finally {
            try {
                closePreparedAudio();
            } finally {
                kit.close();
            }
        }
    }
}
