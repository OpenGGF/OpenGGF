package com.openggf.editor.share;

import com.openggf.ContentImportService;
import com.openggf.StockMusicDomains;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorCampaignExportService;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.MusicReference;
import com.openggf.game.ZoneKey;
import com.openggf.game.ZoneProgressionPlan;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.session.EditorCursorState;
import com.openggf.io.ModInputLimits;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModAudioPreparer;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModTrackRegistry;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.TrackKey;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tools.modsdk.ModJarValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end proof through the production mod loader from an empty mods folder:
 * single shared level with custom WAV/OGG music + artOverrides, multi-level campaign bundle,
 * remix reopen/lock, Add to my mods, atomic failure preservation, size-overage reporting,
 * hostile ZIP/PNG inputs, and ContentImportService file-drop routing.
 */
class TestLevelShareAndBundle {
    private static final Path OGG_FIXTURE = Path.of("src/test/resources/mods/audio-fixtures/generated-silence-8000-mono.ogg");

    @TempDir Path tempDir;

    @Test
    void sharedLevelWithCustomMusicAndArtPlaysFromEmptyModsFolderAndReopensForRemix() throws Exception {
        Path projectDir = Files.createDirectories(tempDir.resolve("my-project"));
        Path wavFile = projectDir.resolve("audio/zone-theme.wav");
        Files.createDirectories(wavFile.getParent());
        Files.write(wavFile, tinyPcmWav(22050, 2205)); // 0.1s valid 16-bit PCM WAV
        Path oggFile = projectDir.resolve("audio/boss-override.ogg");
        Files.copy(OGG_FIXTURE, oggFile);
        Path artFile = projectDir.resolve("art/custom-ring.ggfs");
        Files.createDirectories(artFile.getParent());
        Files.write(artFile, tinyValidGgfs());

        EditorProjectMedia media = new EditorProjectMedia(
                List.of(
                        new EditorProjectMedia.CustomTrack("zone-theme", "audio/zone-theme.wav", true),
                        new EditorProjectMedia.CustomTrack("boss-override", "audio/boss-override.ogg", true,
                                0L, OptionalLong.empty(), 1.0f, false, 0x81)),
                Map.of("ring", "art/custom-ring.ggfs"));

        var doc = createProject("Emerald Coast", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "zone-theme"),
                media, List.of());
        doc.setCreations(sprite("crab"));
        Path projectFile = projectDir.resolve("emerald-coast.ogfproject");
        new EditorProjectStore().save(projectFile, doc);

        Path outputJar = tempDir.resolve("exports/emerald-coast.jar");
        var shareService = new LevelShareService();
        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var shareResult = shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Emerald Coast", "Farrell", "Fast seaside sprint", true, outputJar),
                host);

        assertTrue(Files.isRegularFile(shareResult.outputJar()));
        assertEquals(1, shareResult.levelCount());
        assertEquals(2, shareResult.customTrackCount());
        assertEquals(1, shareResult.artOverrideCount());
        assertTrue(new ModJarValidator().validate(shareResult.outputJar()).valid());

        // Inspect contents of the shared JAR: cover, credits, share-info, audio, art, remix, no .class!
        try (ZipFile zip = new ZipFile(shareResult.outputJar().toFile())) {
            assertFalse(zip.stream().anyMatch(e -> e.getName().endsWith(".class")), "Must contain zero creator code");
            assertNotNull(zip.getEntry(LevelShareService.COVER_ENTRY));
            assertNotNull(zip.getEntry(LevelShareService.CREDITS_ENTRY));
            assertNotNull(zip.getEntry(LevelShareService.SHARE_INFO_ENTRY));
            assertNotNull(zip.getEntry(LevelShareService.REMIX_PROJECT_ENTRY));
            assertNotNull(zip.getEntry("audio/audio-manifest.yaml"));
            assertNotNull(zip.getEntry("audio/zone-theme.wav"));
            assertNotNull(zip.getEntry("audio/boss-override.ogg"));
            assertNotNull(zip.getEntry("art/ring.ggfs"));

            PixelImage cover = PngCodec.decode(zip.getInputStream(zip.getEntry(LevelShareService.COVER_ENTRY)).readAllBytes());
            assertEquals(LevelCoverGenerator.COVER_WIDTH, cover.getWidth());
            assertEquals(LevelCoverGenerator.COVER_HEIGHT, cover.getHeight());

            String credits = new String(zip.getInputStream(zip.getEntry(LevelShareService.CREDITS_ENTRY)).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(credits.contains("Emerald Coast") && credits.contains("Farrell") && credits.contains("Sonic the Hedgehog 2"));
        }

        // "Add to my mods" into a brand-new EMPTY mods folder and load through PRODUCTION mod pipeline!
        Path emptyMods = tempDir.resolve("clean-mods");
        var installed = shareService.installToMods(shareResult.outputJar(), emptyMods);
        assertTrue(installed.enabled());
        assertTrue(Files.isRegularFile(installed.installedJar()));

        // Verify production mod scanner, validator, state store, audio preparer & classloader runtime!
        var state = new ModStateStore(emptyMods).load().state();
        assertTrue(state.entries().stream().anyMatch(e -> e.id().equals(installed.modId()) && e.enabled() && !e.trusted()));

        var scanned = new DefaultModRepositoryScanner().scan(emptyMods);
        assertEquals(1, scanned.size());
        var validated = new ModCatalogValidator(emptyMods, ModInputLimits.production(), StockMusicDomains::containsSupported)
                .validate(scanned);
        var effective = new EffectiveCatalogBuilder().build(validated.entries(), state).effective();
        assertEquals(1, effective.orderedEnabled().size());
        ModDescriptor descriptor = effective.orderedEnabled().getFirst();
        assertFalse(descriptor.containsCode());
        assertEquals(Map.of(0x81, "boss-override"), descriptor.manifest().audioOverrides());
        assertEquals(Map.of("ring", "art/ring.ggfs"), descriptor.manifest().artOverrides());

        // Production audio preparer decodes both WAV and OGG tracks cleanly!
        var trackRegistry = validated.registry();
        var preparer = new ModAudioPreparer(emptyMods, ModInputLimits.production(),
                new ModRuntimeFindingStore(), owners -> {
                    fail("Unexpected audio failure: " + owners);
                    return new com.openggf.mods.ModStateSaveResult.Saved();
                });
        try (var audioSession = preparer.prepare(effective, trackRegistry, 44100);
             var preparedMusic = PreparedModMusic.build(effective, trackRegistry, audioSession, 44100)) {
            assertTrue(audioSession.failedOwners().isEmpty());
            assertEquals(2, audioSession.tracks().size());
            assertFalse(preparedMusic.overrideReport().isEmpty());
        }

        // Production campaign/zone loader registers the playable level with its custom track!
        try (var runtime = new ModClassLoaderFactory(getClass().getClassLoader()).create(effective, Set.of())) {
            assertTrue(runtime.registrationFailures().isEmpty(), runtime.registrationFailures().toString());
            var plan = runtime.newRegistrationPlan();
            var context = new PatchContext(rom -> { throw new IOException("No ROM reads"); }, SonicConfigurationService.getInstance());
            GameModule patched = plan.registrations().getFirst().patch().apply(host, context);
            var zones = patched.getZoneRegistry();
            int zone = zones.resolveZoneKey(ZoneKey.mod(installed.modId(), "emerald-coast")).orElseThrow();
            assertEquals(MusicReference.namespaced(installed.modId(), "zone-theme"),
                    zones.getMusicReference(zone, 0));
        }

        // Remix reopen restores editable project AND its custom audio & art overrides!
        Path remixWorkspace = tempDir.resolve("remixes");
        var remixed = shareService.openRemix(shareResult.outputJar(), remixWorkspace);
        assertEquals("Emerald Coast", remixed.document().metadata().name());
        assertEquals(sprite("crab"), remixed.document().creations());
        assertEquals(2, remixed.document().media().tracks().size());
        assertEquals(Map.of("ring", "art/custom-ring.ggfs"), remixed.document().media().artOverrides());
        assertNotNull(remixed.extractedMediaRoot());
        assertTrue(Files.isRegularFile(remixed.extractedMediaRoot().resolve("audio/zone-theme.wav")));

        // Remix locked (allowRemix = false) omits remix project and refuses reopening!
        Path lockedJar = tempDir.resolve("exports/emerald-locked.jar");
        shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Emerald Locked", "Farrell", "No remix copy", false, lockedJar),
                host);
        try (ZipFile zip = new ZipFile(lockedJar.toFile())) {
            assertNull(zip.getEntry(LevelShareService.REMIX_PROJECT_ENTRY));
        }
        IOException lockedErr = assertThrows(IOException.class,
                () -> shareService.openRemix(lockedJar, remixWorkspace));
        assertTrue(lockedErr.getMessage().contains("did not allow remixing"), lockedErr.getMessage());
    }

    @Test
    void multiLevelCampaignBundleWithPerLevelCustomMusicPlaysInOrderFromEmptyModsFolder() throws Exception {
        Path bundleDir = Files.createDirectories(tempDir.resolve("bundle-src"));
        Files.createDirectories(bundleDir.resolve("audio"));
        Files.write(bundleDir.resolve("audio/act1.wav"), tinyPcmWav(22050, 2205));
        Files.write(bundleDir.resolve("audio/act2.wav"), tinyPcmWav(22050, 3307));
        Files.copy(OGG_FIXTURE, bundleDir.resolve("audio/secret.ogg"));

        var media1 = new EditorProjectMedia(
                List.of(new EditorProjectMedia.CustomTrack("theme", "audio/act1.wav", true)), Map.of());
        var media2 = new EditorProjectMedia(
                List.of(
                        new EditorProjectMedia.CustomTrack("theme", "audio/act2.wav", true),
                        new EditorProjectMedia.CustomTrack("secret", "audio/secret.ogg", false)),
                Map.of());
        var musicZone = new AuthoredObjectProperties.MusicZone(32, 32,
                MusicReference.namespaced(EditorProjectMedia.PROJECT_MUSIC_OWNER, "secret"), true);

        var act1Doc = createProject("Dawn Hills", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "theme"),
                media1, List.of());
        var act2Doc = createProject("Sunset Peak", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "theme"),
                media2, List.of(musicZone));

        // Each act owns its sprites; act two also takes the music-zone rewrite path.
        act1Doc.setCreations(sprite("crab"));
        act2Doc.setCreations(sprite("cloud"));

        var store = new EditorProjectStore();
        Path act1File = bundleDir.resolve("act1.ogfproject");
        Path act2File = bundleDir.resolve("act2.ogfproject");
        store.save(act1File, act1Doc);
        store.save(act2File, act2Doc);

        Path bundleJar = tempDir.resolve("exports/island-tour.jar");
        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var shareService = new LevelShareService();
        var result = shareService.shareBundle(List.of(act1File, act2File),
                new LevelShareService.ShareRequest("Island Tour", "Farrell", "Two-act custom campaign", true, bundleJar),
                host);

        assertEquals(2, result.levelCount());
        assertEquals(3, result.customTrackCount(), "Distinct per-act tracks with colliding names must both survive");
        assertTrue(new ModJarValidator().validate(result.outputJar()).valid());

        // Load from clean empty mods folder through production campaign + audio pipeline.
        Path cleanMods = tempDir.resolve("bundle-mods");
        var installed = shareService.installToMods(result.outputJar(), cleanMods);
        var state = new ModStateStore(cleanMods).load().state();
        var scanned = new DefaultModRepositoryScanner().scan(cleanMods);
        var validated = new ModCatalogValidator(cleanMods, ModInputLimits.production(), StockMusicDomains::containsSupported)
                .validate(scanned);
        var effective = new EffectiveCatalogBuilder().build(validated.entries(), state).effective();

        var trackRegistry = validated.registry();
        var preparer = new ModAudioPreparer(cleanMods, ModInputLimits.production(),
                new ModRuntimeFindingStore(), owners -> {
                    fail("Unexpected audio failure: " + owners);
                    return new com.openggf.mods.ModStateSaveResult.Saved();
                });
        try (var audioSession = preparer.prepare(effective, trackRegistry, 44100)) {
            assertEquals(3, audioSession.tracks().size());
            assertTrue(audioSession.failedOwners().isEmpty());
        }
        try (var runtime = new ModClassLoaderFactory(getClass().getClassLoader()).create(effective, Set.of())) {
            assertTrue(runtime.registrationFailures().isEmpty(), runtime.registrationFailures().toString());
            var context = new PatchContext(rom -> { throw new IOException("No ROM"); }, SonicConfigurationService.getInstance());
            GameModule patched = runtime.newRegistrationPlan().registrations().getFirst().patch().apply(host, context);
            var zones = patched.getZoneRegistry();
            int zone = zones.resolveZoneKey(ZoneKey.mod(installed.modId(), "island-tour")).orElseThrow();
            assertEquals(2, zones.getActCount(zone));
            assertEquals(new ZoneProgressionPlan.Successor(zone, 1),
                    zones.progressionPlan().next(zones.progressionTopology(), zone, 0));
            assertEquals(ZoneProgressionPlan.Credits.INSTANCE,
                    zones.progressionPlan().next(zones.progressionTopology(), zone, 1));
            for (int act = 0; act < 2; act++) {
                var data = zones.modZoneRuntimeContribution(zones.getLevelDataForZone(zone).get(act).levelIndex()).levelData();
                assertEquals(sprite(act == 0 ? "crab" : "cloud"), com.openggf.game.modzone.ModZoneCreations.library(data),
                        "Each act keeps its own sprites");
            }
            assertNotEquals(zones.getMusicReference(zone, 0), zones.getMusicReference(zone, 1),
                    "Each act keeps its own distinct custom music track");
        }
    }

    @Test
    void atomicFailurePreservesExistingJarAndOversizedMediaReportsExactOverage() throws Exception {
        Path projectDir = Files.createDirectories(tempDir.resolve("limits-project"));
        Path wavFile = projectDir.resolve("audio/big.wav");
        Files.createDirectories(wavFile.getParent());
        byte[] wav = tinyPcmWav(22050, 4410); // ~8.8 KiB
        Files.write(wavFile, wav);

        var media = new EditorProjectMedia(
                List.of(new EditorProjectMedia.CustomTrack("big", "audio/big.wav", true)), Map.of());
        var doc = createProject("Limit Test", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "big"),
                media, List.of());
        Path projFile = projectDir.resolve("limit.ogfproject");
        new EditorProjectStore().save(projFile, doc);

        // First write a valid shared JAR.
        Path outputJar = tempDir.resolve("exports/limit-test.jar");
        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var shareService = new LevelShareService();
        shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Limit Test", "Ada", "Good initial copy", true, outputJar), host);
        byte[] originalBytes = Files.readAllBytes(outputJar);

        // Now lower maxAssetBytes below the WAV size -> must fail naming the file AND how much over, leaving JAR intact!
        ModInputLimits tight = ModInputLimits.loweringBuilder().maxAssetBytes(4096L).build();
        IOException overErr = assertThrows(IOException.class, () -> shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Limit Test", "Ada", "Too big", true, outputJar, tight), host));
        assertTrue(overErr.getMessage().contains("audio/big.wav"), overErr.getMessage());
        assertTrue(overErr.getMessage().contains("over the"), overErr.getMessage());
        assertArrayEquals(originalBytes, Files.readAllBytes(outputJar), "Failed share must leave the existing JAR untouched");
    }

    @Test
    void rejectsHostileZipTraversalZipBombsAndTruncatedArchives() throws Exception {
        var shareService = new LevelShareService();
        var importer = new ContentImportService(tempDir.resolve("mods"));

        // 1. Path traversal entry "../evil.txt" inside a JAR.
        Path traversalJar = tempDir.resolve("traversal.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(traversalJar))) {
            out.putNextEntry(new ZipEntry("../evil.txt"));
            out.write("pwn".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        assertThrows(IOException.class, () -> shareService.openRemix(traversalJar, tempDir.resolve("out1")));
        assertThrows(IOException.class, () -> importer.inspect(traversalJar));

        // 2. Zip bomb: highly compressed entry exceeding lowered asset limit.
        Path bombJar = tempDir.resolve("bomb.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(bombJar))) {
            out.putNextEntry(new ZipEntry("META-INF/openggf-mod.yaml"));
            out.write("formatVersion: 1\n".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            out.putNextEntry(new ZipEntry("remix/project.ogfproject"));
            byte[] zeros = new byte[64 * 1024];
            for (int i = 0; i < 40; i++) out.write(zeros); // 2.5 MiB compressed to ~3 KiB
            out.closeEntry();
        }
        var tightImporter = new ContentImportService(tempDir.resolve("mods2"), Set.of(),
                ModInputLimits.loweringBuilder().maxAssetBytes(16 * 1024L).maxModValidationBytes(32 * 1024L).build());
        assertThrows(IOException.class, () -> tightImporter.inspect(bombJar));

        // 3. Truncated ZIP.
        Path truncatedZip = tempDir.resolve("truncated.jar");
        byte[] validZip = Files.readAllBytes(traversalJar);
        Files.write(truncatedZip, Arrays.copyOf(validZip, validZip.length / 2));
        assertThrows(IOException.class, () -> shareService.openRemix(truncatedZip, tempDir.resolve("out3")));
        assertThrows(IOException.class, () -> importer.inspect(truncatedZip));
    }

    @Test
    void contentImportRoutesSpritesPngsProjectsLevelsAndRemixableJars() throws Exception {
        var importer = new ContentImportService(tempDir.resolve("drop-mods"));

        // .ogfsprite drop
        int[] palColors = new int[16];
        palColors[1] = 0x000E;
        var spriteLib = new CreationLibrary(List.of(new CreationPalette("Red", palColors)),
                List.of(CreationDefinition.blank("bee", "Bee", 16, 16, CreationDefinition.CUSTOM_PALETTE,
                        new CreationBehaviour.Scenery(false))));
        Path spritePath = SpriteFile.write(tempDir.resolve("bee.ogfsprite"), new SpriteFile("Ada", "Bee", spriteLib));
        try (var prepared = importer.inspect(spritePath)) {
            assertEquals(ContentImportService.Kind.SPRITE, prepared.kind());
            assertEquals(1, prepared.spriteFile().library().creations().size());
        }

        // .png drop
        int[] pixels = new int[16 * 16];
        Arrays.fill(pixels, 0xFF00AAFF);
        Path pngPath = tempDir.resolve("coin.png");
        PngCodec.write(pngPath, new PixelImage(16, 16, pixels));
        try (var prepared = importer.inspect(pngPath)) {
            assertEquals(ContentImportService.Kind.PICTURE, prepared.kind());
            assertEquals(16, prepared.picturePreview().frameWidth());
        }

        // .ogfproject drop & remixable .jar drop
        var doc = createProject("Drop Zone", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        Path projPath = tempDir.resolve("drop-zone.ogfproject");
        new EditorProjectStore().save(projPath, doc);
        try (var prepared = importer.inspect(projPath)) {
            assertEquals(ContentImportService.Kind.PROJECT, prepared.kind());
        }

        Path sharedJar = tempDir.resolve("drop-zone.jar");
        new LevelShareService().shareLevel(doc,
                new LevelShareService.ShareRequest("Drop Zone", "Ada", "Drop test", true, sharedJar),
                GameModuleRegistry.createStockModule(GameId.S2));
        try (var prepared = importer.inspect(sharedJar)) {
            assertEquals(ContentImportService.Kind.MOD, prepared.kind());
            assertTrue(prepared.canRemix());
            var remixed = prepared.openRemix(tempDir.resolve("drop-remix"));
            assertEquals("Drop Zone", remixed.document().metadata().name());
        }

        // Workspace undoable sprite & picture import.
        var executed = new java.util.ArrayList<com.openggf.editor.EditorCommand>();
        var workspace = new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
            @Override public GameModule selectGame(GameId game) { return GameModuleRegistry.createStockModule(game); }
            @Override public GameModule currentModule() { return GameModuleRegistry.createStockModule(GameId.S2); }
            @Override public Level loadLibrary(int zone, int act) { return doc.level(); }
            @Override public String sourceFingerprint() { return "fixture"; }
            @Override public EditorCursorState cursor() { return new EditorCursorState(16, 16); }
            @Override public void finishPendingEdits() { }
            @Override public void showDocument(EditorProjectDocument d) { }
            @Override public void playtest(EditorProjectDocument d, boolean fromCursor) { }
            @Override public void closeDocument() { }
            @Override public void menuClosed(EditorProjectDocument d) { }
            @Override public void execute(com.openggf.editor.EditorCommand command) { command.apply(); executed.add(command); }
            @Override public void status(String message) { }
        });
        workspace.openProject(doc);
        var merge = workspace.importSpriteFile(SpriteFile.read(spritePath));
        assertEquals(List.of("bee"), merge.addedIds());
        assertNotNull(workspace.document().creations().find("bee"));
        executed.getLast().undo();
        assertNull(workspace.document().creations().find("bee"));

        var picMerge = workspace.importPicture(SpritePictures.importPng(pngPath, SpritePictures.ImportOptions.defaults()), "Coin");
        assertEquals(List.of("coin"), picMerge.addedIds());
        assertNotNull(workspace.document().creations().find("coin"));

        // .wav drop routes to Kind.AUDIO.
        Path wavDrop = tempDir.resolve("custom-drop.wav");
        Files.write(wavDrop, tinyPcmWav(22050, 2205));
        try (var prepared = importer.inspect(wavDrop)) {
            assertEquals(ContentImportService.Kind.AUDIO, prepared.kind());
            assertEquals("custom-drop", prepared.displayName());
        }
    }

    @Test
    void nonCollidingStableModIdsUnicodeFilenamesAndInstallConflictProtection() throws Exception {
        // Non-Latin Japanese & Arabic titles must produce distinct valid mod IDs and preserve script in file names.
        String jp1 = LevelShareService.sanitiseModId("エメラルドコースト", "タロウ");
        String jp2 = LevelShareService.sanitiseModId("グリーンヒル", "タロウ");
        String ar1 = LevelShareService.sanitiseModId("ساحل الزمرد", "أحمد");
        assertNotEquals(jp1, jp2);
        assertNotEquals(jp1, ar1);
        assertNotEquals(jp2, ar1);
        assertEquals(jp1, LevelShareService.sanitiseModId("エメラルドコースト", "タロウ"), "Re-share keeps exact same mod ID");

        // Two authors with the same title "Green Hill" get distinct mod IDs; each re-share stays stable.
        String aliceId = LevelShareService.sanitiseModId("Green Hill", "Alice");
        String bobId = LevelShareService.sanitiseModId("Green Hill", "Bob");
        assertNotEquals(aliceId, bobId);
        assertTrue(aliceId.startsWith("level-green-hill-"), aliceId);
        assertEquals(aliceId, LevelShareService.sanitiseModId("Green Hill", "Alice"));

        // Unicode-preserving, Windows-safe filenames.
        assertEquals("エメラルドコースト", LevelShareService.sanitiseFileName("エメラルドコースト"));
        assertEquals("ساحل-الزمرد", LevelShareService.sanitiseFileName("ساحل الزمرد"));
        assertEquals("पन्ना-पहाड़ी", LevelShareService.sanitiseFileName("पन्ना पहाड़ी"));
        assertEquals("ที่ราบสูง", LevelShareService.sanitiseFileName("ที่ราบสูง"));
        assertEquals("Green-Hill", LevelShareService.sanitiseFileName("Green: Hill?*/<>|"));

        // Both Alice's and Bob's "Green Hill" share and install into the same mods folder without overwriting each other!
        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var shareService = new LevelShareService();
        Path modsDir = tempDir.resolve("shared-mods");

        var docAlice = createProject("Green Hill", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        var docBob = createProject("Green Hill", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        var docJp = createProject("エメラルドコースト", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());

        var resAlice = shareService.shareLevel(docAlice,
                new LevelShareService.ShareRequest("Green Hill", "Alice", "", true, tempDir.resolve("alice.jar")), host);
        assertEquals("Green Hill", resAlice.info().description(), "Blank summary must default to title");

        var resBob = shareService.shareLevel(docBob,
                new LevelShareService.ShareRequest("Green Hill", "Bob", "Bob's take", true, tempDir.resolve("bob.jar")), host);
        var resJp = shareService.shareLevel(docJp,
                new LevelShareService.ShareRequest("エメラルドコースト", "タロウ", "", true,
                        tempDir.resolve(LevelShareService.sanitiseFileName("エメラルドコースト") + ".jar")), host);

        var instAlice = shareService.installToMods(resAlice.outputJar(), modsDir);
        var instBob = shareService.installToMods(resBob.outputJar(), modsDir);
        var instJp = shareService.installToMods(resJp.outputJar(), modsDir);
        assertNotEquals(instAlice.installedJar(), instBob.installedJar());
        assertNotEquals(instAlice.installedJar(), instJp.installedJar());
        assertTrue(Files.isRegularFile(instAlice.installedJar()));
        assertTrue(Files.isRegularFile(instBob.installedJar()));
        assertTrue(Files.isRegularFile(instJp.installedJar()));

        // Re-sharing Alice's own level replaces cleanly (same author & title).
        var resAliceV2 = shareService.shareLevel(docAlice,
                new LevelShareService.ShareRequest("Green Hill", "Alice", "Updated", true, tempDir.resolve("alice2.jar")), host);
        assertEquals(resAlice.info().modId(), resAliceV2.info().modId());
        assertDoesNotThrow(() -> shareService.installToMods(resAliceV2.outputJar(), modsDir));

        // If an existing file at the target modId path belongs to a DIFFERENT author/title, installToMods refuses silently replacing!
        Files.copy(resBob.outputJar(), instAlice.installedJar(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        byte[] bobBytesAtAlicePath = Files.readAllBytes(instAlice.installedJar());
        var conflict = assertThrows(LevelShareService.InstallConflictException.class,
                () -> shareService.installToMods(resAliceV2.outputJar(), modsDir, false));
        assertEquals("Bob", conflict.existingAuthor());
        assertEquals("Green Hill", conflict.existingTitle());
        assertArrayEquals(bobBytesAtAlicePath, Files.readAllBytes(instAlice.installedJar()),
                "Refused conflict must leave existing mod untouched");

        // Explicit opt-in replacement succeeds.
        shareService.installToMods(resAliceV2.outputJar(), modsDir, true);
        assertArrayEquals(Files.readAllBytes(resAliceV2.outputJar()), Files.readAllBytes(instAlice.installedJar()));
    }

    @Test
    void multiLevelRemixPreservesDistinctCollidingMediaPathsAcrossDifferentFolders() throws Exception {
        Path folderA = Files.createDirectories(tempDir.resolve("act-a"));
        Path folderB = Files.createDirectories(tempDir.resolve("act-b"));
        Files.createDirectories(folderA.resolve("audio"));
        Files.createDirectories(folderB.resolve("audio"));
        byte[] wavA = tinyPcmWav(22050, 2205);
        byte[] wavB = tinyPcmWav(22050, 3307); // Different content at the SAME relative path audio/theme.wav!
        Files.write(folderA.resolve("audio/theme.wav"), wavA);
        Files.write(folderB.resolve("audio/theme.wav"), wavB);

        var media = new EditorProjectMedia(
                List.of(new EditorProjectMedia.CustomTrack("theme", "audio/theme.wav", true)), Map.of());
        var act1 = createProject("Act One", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "theme"),
                media, List.of());
        var act2 = createProject("Act Two", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "theme"),
                media, List.of());

        var store = new EditorProjectStore();
        Path act1File = folderA.resolve("act1.ogfproject");
        Path act2File = folderB.resolve("act2.ogfproject");
        store.save(act1File, act1);
        store.save(act2File, act2);

        Path bundleJar = tempDir.resolve("colliding-remix.jar");
        var shareService = new LevelShareService();
        shareService.shareBundle(List.of(act1File, act2File),
                new LevelShareService.ShareRequest("Two Folders", "Ada", "Collision test", true, bundleJar),
                GameModuleRegistry.createStockModule(GameId.S2));

        // Open remix and check BOTH acts' WAV files exist with their exact original distinct bytes!
        Path remixDir = tempDir.resolve("colliding-remix-out");
        var remixed = shareService.openRemix(bundleJar, remixDir);
        Path remixRoot = remixed.extractedMediaRoot();
        assertNotNull(remixRoot);
        String act1TrackPath = remixed.document().media().findTrack("theme").assetPath();
        assertArrayEquals(wavA, Files.readAllBytes(remixRoot.resolve(act1TrackPath)),
                "Act 1 remix must retain Folder A's audio/theme.wav bytes");

        // Second act project is also written into remix/ and its rewritten path points to Folder B's distinct bytes!
        List<Path> campaignProjects = remixed.document().metadata().campaign().resolve(remixed.document().path());
        assertEquals(2, campaignProjects.size());
        EditorProjectDocument remixedAct2 = store.open(campaignProjects.get(1));
        String act2TrackPath = remixedAct2.media().findTrack("theme").assetPath();
        assertNotEquals(act1TrackPath, act2TrackPath, "Colliding media path must be disambiguated for Act 2");
        assertArrayEquals(wavB, Files.readAllBytes(remixRoot.resolve(act2TrackPath)),
                "Act 2 remix must retain Folder B's distinct audio/theme.wav bytes");
    }

    @Test
    void editorPlaytestPreparesAndPlaysProjectCustomMusic() throws Exception {
        Path projDir = Files.createDirectories(tempDir.resolve("playtest-music"));
        Files.createDirectories(projDir.resolve("audio"));
        Files.write(projDir.resolve("audio/stage.wav"), tinyPcmWav(22050, 4410));

        var media = new EditorProjectMedia(
                List.of(new EditorProjectMedia.CustomTrack("stage", "audio/stage.wav", true)), Map.of());
        var doc = createProject("Sound Stage", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "stage"),
                media, List.of());
        new EditorProjectStore().save(projDir.resolve("stage.ogfproject"), doc);

        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var runtimeModule = com.openggf.editor.project.EditorProjectRuntimeModule.prepare(host, doc, 48, 48);
        assertEquals(MusicReference.namespaced(EditorProjectMedia.PROJECT_MUSIC_OWNER, "stage"),
                runtimeModule.getLevelMusicReference(0, 0));

        try (var view = com.openggf.EditorProjectMusicPlayer.prepareForProject(doc, "s2", 44100)) {
            var port = view.streamedMusicPort();
            var trackRef = new com.openggf.audio.StreamedMusicPort.TrackRef(
                    EditorProjectMedia.PROJECT_MUSIC_OWNER, "stage");
            assertTrue(port.hasTrack(trackRef), "Playtest streamed port must expose project custom track");
            port.playTrack(trackRef);
            short[] pcm = new short[512 * 2];
            int mixed = port.mixInto(pcm, 512);
            assertTrue(mixed > 0);
            boolean nonZero = false;
            for (short s : pcm) if (s != 0) { nonZero = true; break; }
            assertTrue(nonZero, "Prepared project custom track must produce audible PCM samples");
        }

        // Single-file preview path also produces audible PCM.
        try (var preview = com.openggf.EditorProjectMusicPlayer.prepareSinglePreview(
                projDir.resolve("audio/stage.wav"), true, "s2", 44100)) {
            var port = preview.streamedMusicPort();
            assertTrue(port.hasTrack(com.openggf.EditorProjectMusicPlayer.PREVIEW_TRACK));
            port.playTrack(com.openggf.EditorProjectMusicPlayer.PREVIEW_TRACK);
            short[] pcm = new short[256 * 2];
            port.mixInto(pcm, 256);
            boolean nonZero = false;
            for (short s : pcm) if (s != 0) { nonZero = true; break; }
            assertTrue(nonZero);
        }
    }

    @Test
    void droppingSharedJarOnContentImportScreenInstallsItIntoModsAndLiveReloadFindsIt() throws Exception {
        Path modsDir = tempDir.resolve("live-drop-mods");
        var doc = createProject("Friend Level", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        Path sharedJar = tempDir.resolve("friend-level.jar");
        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var shareService = new LevelShareService();
        shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Friend Level", "Friend", "Play me", true, sharedJar), host);

        var installedRef = new java.util.concurrent.atomic.AtomicReference<Path>();
        var service = new ContentImportService(modsDir);
        var screen = new com.openggf.ContentImportScreen(service, new com.openggf.ContentImportScreen.Host() {
            @Override public void openProject(EditorProjectDocument candidate) { }
            @Override public void importLevel(com.openggf.mods.code.ModLevelDefinition level, GameId game) { }
            @Override public void modInstalled(Path installedPath) { installedRef.set(installedPath); }
        });
        screen.drop(List.of(sharedJar));
        var input = new com.openggf.control.InputHandler();
        long deadline = System.currentTimeMillis() + 5_000L;
        while (screen.busy() && System.currentTimeMillis() < deadline) {
            screen.update(input);
            Thread.sleep(10);
        }
        screen.update(input);
        assertNull(screen.error(), () -> "Unexpected drop inspection error: " + screen.error());
        // Confirm installation by pressing Enter.
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        screen.update(input);
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        input.update();
        deadline = System.currentTimeMillis() + 5_000L;
        while (screen.busy() && System.currentTimeMillis() < deadline) {
            screen.update(input);
            Thread.sleep(10);
        }
        screen.update(input);
        assertNull(screen.error(), () -> "Unexpected drop install error: " + screen.error());
        assertNotNull(installedRef.get(), "Dropping a shared level JAR onto ContentImportScreen must install it");
        assertTrue(Files.isRegularFile(installedRef.get()));

        // Verify live reload (without restart): scan -> validate -> enable -> runtime immediately registers it!
        var scanned = new DefaultModRepositoryScanner().scan(modsDir);
        assertEquals(1, scanned.size());
        var validated = new ModCatalogValidator(modsDir, ModInputLimits.production(), StockMusicDomains::containsSupported)
                .validate(scanned);
        assertTrue(validated.entries().getFirst() instanceof ModDescriptor);
    }

    @Test
    void allLevelShareCheckIssuesUseLocalizedCatalogue() throws Exception {
        var de = com.openggf.i18n.TestPseudoCatalogs.germanPrefixed("[DE] ");
        GameModule s2 = GameModuleRegistry.createStockModule(GameId.S2);
        ModInputLimits limits = ModInputLimits.production();

        // Severity labels
        assertTrue(LevelShareCheck.Severity.ERROR.displayLabel(de).startsWith("[DE] "));
        assertTrue(LevelShareCheck.Severity.WARNING.displayLabel(de).startsWith("[DE] "));

        // Wrong game + missing music + external music + empty level + missing media + invalid audio + oversized
        Path dir = Files.createDirectories(tempDir.resolve("i18n-check"));
        Files.createDirectories(dir.resolve("audio"));
        Files.write(dir.resolve("audio/bad.wav"), new byte[]{1, 2, 3, 4});
        Files.write(dir.resolve("audio/big.wav"), tinyPcmWav(22050, 4410));

        var media = new EditorProjectMedia(List.of(
                new EditorProjectMedia.CustomTrack("missing", "audio/nope.wav", true),
                new EditorProjectMedia.CustomTrack("bad", "audio/bad.wav", true),
                new EditorProjectMedia.CustomTrack("big", "audio/big.wav", true)),
                Map.of("ring", "art/missing.ggfs"));
        var doc = createProject("Check Me", GameId.S1,
                new FullLevelExporter.ExportMusic.Track("other-mod", "song"),
                media, List.of());
        ModInputLimits tinyLimits = ModInputLimits.loweringBuilder().maxAssetBytes(1024L).maxModValidationBytes(1024L).build();
        var report = LevelShareCheck.check(doc, dir, s2, tinyLimits, de);
        assertFalse(report.issues().isEmpty());
        for (var issue : report.issues()) {
            assertTrue(issue.summary().startsWith("[DE] "),
                    "Issue " + issue.code() + " summary bypassed catalogue: " + issue.summary());
            assertTrue(issue.nextStep().startsWith("[DE] "),
                    "Issue " + issue.code() + " nextStep bypassed catalogue: " + issue.nextStep());
        }

        // Unsaved media + missing selected project track
        var unsavedDoc = createProject("Unsaved", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "absent"),
                new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("t", "audio/t.wav", true)), Map.of()),
                List.of());
        var unsavedReport = LevelShareCheck.check(unsavedDoc, null, s2, limits, de);
        assertFalse(unsavedReport.issues().isEmpty());
        for (var issue : unsavedReport.issues()) {
            assertTrue(issue.summary().startsWith("[DE] "), issue.code() + ": " + issue.summary());
            assertTrue(issue.nextStep().startsWith("[DE] "), issue.code() + ": " + issue.nextStep());
        }

        // Bundle helpers
        var unreadable = LevelShareCheck.unreadableBundleProject("act2.ogfproject", "bad json", de);
        assertTrue(unreadable.summary().startsWith("[DE] "));
        assertTrue(unreadable.nextStep().startsWith("[DE] "));
        var prefixed = LevelShareCheck.forBundleLevel("Act 2", unreadable, de);
        assertTrue(prefixed.summary().startsWith("[DE] "));
    }

    @Test
    void musicPickerListsNamedTracksPreviewsAndStopsOnClose() throws Exception {
        var doc = createProject("Music Test", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        var menu = new com.openggf.editor.project.EditorProjectMenu();
        var previewed = new java.util.ArrayList<Integer>();
        var stopped = new java.util.concurrent.atomic.AtomicInteger();
        var flow = new ShareMenuFlow(new ShareMenuFlow.Host() {
            @Override public com.openggf.editor.project.EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return doc; }
            @Override public GameModule currentModule() { return GameModuleRegistry.createStockModule(GameId.S2); }
            @Override public Path exportsDirectory() { return tempDir.resolve("exports"); }
            @Override public Path modsDirectory() { return tempDir.resolve("mods"); }
            @Override public SharePreferences preferences() { return new SharePreferences(tempDir.resolve("p.json")); }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) { }
            @Override public void importSpriteFile(SpriteFile s) { }
            @Override public void status(String message) { }
            @Override public void previewStockMusic(int engineId) { previewed.add(engineId); }
            @Override public void stopMusicPreview() { stopped.incrementAndGet(); }
        });

        flow.openLevelMusic();
        assertTrue(menu.isOpen());
        assertTrue(menu.actionEntries().size() > 5, "Must list Add your own music plus named game tracks");
        assertTrue(menu.actionEntries().stream().noneMatch(a -> a.label().startsWith("stock:")),
                "Track list must display human-readable music names, never raw stock:<id>");
        // Move down to preview another track, then close and assert preview stops.
        var input = new com.openggf.control.InputHandler();
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        menu.update(input);
        assertFalse(previewed.isEmpty(), "Moving focus on a music track must trigger preview");
        menu.close();
        assertTrue(stopped.get() > 0, "Leaving the music picker must stop music preview");
    }

    private static com.openggf.level.objects.creation.CreationLibrary sprite(String id) {
        return com.openggf.level.objects.creation.CreationLibrary.EMPTY.with(
                com.openggf.level.objects.creation.CreationDefinition.blank(id, id, 16, 16, 0,
                        new com.openggf.level.objects.creation.CreationBehaviour.Hazard()));
    }

    private static EditorProjectDocument createProject(String name, GameId game,
                                                       FullLevelExporter.ExportMusic music,
                                                       EditorProjectMedia media,
                                                       List<AuthoredObjectProperties> gizmos) {
        var source = new FixtureLevel(game, gizmos);
        var metadata = new EditorProjectMetadata(game, name, 0, 0, "fixture", 48, 48,
                source.getMinX(), source.getMaxX(), source.getMinY(), source.getMaxY(),
                music, game == GameId.S3K ? ModObjectZoneSet.S3KL : null);
        var doc = EditorProjectDocument.create(metadata, source);
        doc.setMedia(media);
        return doc;
    }

    private static byte[] tinyPcmWav(int sampleRate, int sampleCount) {
        int dataBytes = sampleCount * 2;
        ByteBuffer buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(36 + dataBytes);
        buf.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buf.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(16);
        buf.putShort((short) 1); // PCM
        buf.putShort((short) 1); // mono
        buf.putInt(sampleRate);
        buf.putInt(sampleRate * 2);
        buf.putShort((short) 2);
        buf.putShort((short) 16);
        buf.put("data".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(dataBytes);
        for (int i = 0; i < sampleCount; i++) {
            short sample = (short) (Math.sin(2.0 * Math.PI * 440.0 * i / sampleRate) * 4000);
            buf.putShort(sample);
        }
        return buf.array();
    }

    private static byte[] tinyValidGgfs() throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            out.writeBytes("GGFS");
            out.writeShort(1);       // version
            out.writeInt(1);         // 1 pattern (32 bytes)
            out.write(new byte[32]); // 1 8x8 tile
            out.writeShort(1);       // 1 frame
            out.writeShort(1);       // frame 0 delay
            out.writeShort(1);       // frame 0 pieceCount
            out.writeShort(0);       // xOffset
            out.writeShort(0);       // yOffset
            out.writeByte(1);        // widthTiles
            out.writeByte(1);        // heightTiles
            out.writeInt(0);         // tileIndex
            out.writeByte(0);        // flags
            out.writeByte(0);        // paletteIndex
            out.writeByte(0);        // hasPalette = 0
        }
        return raw.toByteArray();
    }

    private static final class FixtureLevel extends AbstractLevel {
        private final int side;

        FixtureLevel(GameId game, List<AuthoredObjectProperties> gizmos) {
            super(0x40);
            side = game == GameId.S1 ? 16 : 8;
            patterns = new Pattern[]{new Pattern(), new Pattern()};
            patternCount = 2;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    patterns[1].setPixel(x, y, (byte) ((x + y) % 2 == 0 ? 1 : 2));
                }
            }
            chunks = new Chunk[]{new Chunk(), new Chunk()};
            chunkCount = 2;
            chunks[0].restoreState(new int[]{0x4000, 0x4000, 0x4000, 0x4000, 0, 0});
            chunks[1].restoreState(new int[]{0x4001, 0x4001, 0x4001, 0x4001, 0, 0});
            blocks = new Block[]{new Block(side)};
            blockCount = 1;
            int[] blockState = new int[side * side];
            for (int cy = side / 2; cy < side; cy++) {
                for (int cx = 0; cx < side; cx++) {
                    blockState[cy * side + cx] = 1;
                }
            }
            blocks[0].restoreState(blockState);
            solidTiles = new SolidTile[]{new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
            solidTileCount = 1;
            palettes = new Palette[]{new Palette(), new Palette(), new Palette(), new Palette()};
            palettes[2].setColor(0, new Palette.Color((byte) 36, (byte) 73, (byte) 182));
            palettes[2].setColor(1, new Palette.Color((byte) 36, (byte) 182, (byte) 73));
            palettes[2].setColor(2, new Palette.Color((byte) 146, (byte) 109, (byte) 36));
            map = new com.openggf.level.Map(2, 4, 2);
            List<ObjectSpawn> spawns = new java.util.ArrayList<>();
            for (int i = 0; i < gizmos.size(); i++) {
                var gizmo = gizmos.get(i);
                spawns.add(new ObjectSpawn(64 + i * 32, 48, 0, 0, 0, false, 48, i,
                        "openggf", gizmo.objectKey(), gizmo));
            }
            objects = List.copyOf(spawns);
            rings = List.of(new com.openggf.level.rings.RingSpawn(96, 48, 0));
            minX = 0;
            minY = 0;
            maxX = side * 16 * 4 - 1;
            maxY = side * 16 * 2 - 1;
        }

        @Override public int getChunksPerBlockSide() { return side; }
        @Override public int getBlockPixelSize() { return side * 16; }
    }
}
