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
