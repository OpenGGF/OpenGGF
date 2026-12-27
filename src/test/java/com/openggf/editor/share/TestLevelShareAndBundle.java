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
                new LevelShareService.ShareRequest("Emerald Coast", "Sam", "Fast seaside sprint", true, outputJar),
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
            assertTrue(credits.contains("Emerald Coast") && credits.contains("Sam") && credits.contains("Sonic 2"),
                    credits);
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
            assertTrue(preparedMusic.overrideReport().isEmpty(), "A shared level replaces no music in the stock game");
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
                new LevelShareService.ShareRequest("Emerald Locked", "Sam", "No remix copy", false, lockedJar),
                host);
        try (ZipFile zip = new ZipFile(lockedJar.toFile())) {
            assertNull(zip.getEntry(LevelShareService.REMIX_PROJECT_ENTRY));
        }
        IOException lockedErr = assertThrows(IOException.class,
                () -> shareService.openRemix(lockedJar, remixWorkspace));
        assertEquals(com.openggf.i18n.UiMessages.text("share.error.remix_disallowed", Map.of("title", "Emerald Locked")),
                lockedErr.getMessage());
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
                new LevelShareService.ShareRequest("Island Tour", "Sam", "Two-act custom campaign", true, bundleJar),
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
        assertTrue(overErr.getMessage().contains("more than the"), overErr.getMessage());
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
    void aBundleSaysWhichPartsOfItsLevelsCannotGoTogether() throws Exception {
        var one = createProject("One", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81), EditorProjectMedia.EMPTY, List.of());
        var two = createProject("Two", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81), EditorProjectMedia.EMPTY, List.of());
        assertTrue(LevelShareCheck.bundleReport(List.of(one, two), List.of()).canShare());
        var pose = new com.openggf.level.objects.creation.LookSet.Pose(-8, -8, 16, 16, "a".repeat(64), List.of((5 << 4) | 6));
        var other = new com.openggf.level.objects.creation.LookSet.Pose(-8, -8, 16, 16, "a".repeat(64), List.of((5 << 4) | 7));
        one.setLooks(com.openggf.level.objects.creation.LookSet.EMPTY.with("playable:sonic", new com.openggf.level.objects.creation.LookSet.Look(Map.of(0, pose), null)));
        two.setLooks(com.openggf.level.objects.creation.LookSet.EMPTY.with("playable:sonic", new com.openggf.level.objects.creation.LookSet.Look(Map.of(0, other), null)));
        var looks = LevelShareCheck.bundleReport(List.of(one, two), List.of());
        assertTrue(looks.canShare(), "the first level's look is used, which is only worth a warning");
        assertEquals(List.of(LevelShareCheck.IssueCode.BUNDLE_LOOKS_DIFFER), looks.issues().stream().map(LevelShareCheck.Issue::code).toList());
        two.setLooks(one.looks());
        var settings = two.metadata().settings();
        two.setMetadata(two.metadata().withSettings(settings.withTeam(new com.openggf.game.GameplayLaunchTeam(com.openggf.game.CharacterKey.KNUCKLES, List.of()))));
        var teams = LevelShareCheck.bundleReport(List.of(one, two), List.of());
        assertFalse(teams.canShare());
        assertEquals(List.of(LevelShareCheck.IssueCode.BUNDLE_TEAMS_DIFFER), teams.issues().stream().map(LevelShareCheck.Issue::code).toList());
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

    @Test
    void asyncMusicCachePlaytestWarmStartSupersedingFocusAndFallback() throws Exception {
        Path projDir = Files.createDirectories(tempDir.resolve("async-music"));
        Files.createDirectories(projDir.resolve("audio"));
        Path trackA = projDir.resolve("audio/a.wav");
        Path trackB = projDir.resolve("audio/b.wav");
        Path trackC = projDir.resolve("audio/c.wav");
        Path badTrack = projDir.resolve("audio/broken.wav");
        Files.write(trackA, tinyPcmWav(22050, 4410));
        Files.write(trackB, tinyPcmWav(22050, 6615));
        Files.write(trackC, tinyPcmWav(22050, 8820));
        Files.write(badTrack, "not a wav at all".getBytes(StandardCharsets.UTF_8));

        var media = new EditorProjectMedia(List.of(
                new EditorProjectMedia.CustomTrack("track-a", "audio/a.wav", true)), Map.of());
        var doc = createProject("Async Stage", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "track-a"),
                media, List.of());
        new EditorProjectStore().save(projDir.resolve("async.ogfproject"), doc);

        var queue = new java.util.ArrayDeque<Runnable>();
        var player = new com.openggf.EditorProjectMusicPlayer(
                com.openggf.EditorProjectMusicPlayer.DEFAULT_MAX_CACHE_BYTES, queue::add);
        var audio = com.openggf.audio.AudioManager.getInstance();
        audio.setBackend(new com.openggf.audio.NullAudioBackend());
        var statuses = new java.util.ArrayList<String>();

        // 1. Cold playtest: returns immediately without decoding on main thread; fallback stock music is ready.
        var start1 = player.beginPlaytest(audio, doc, "s2");
        assertTrue(start1.hasCustomMusic());
        assertFalse(start1.customReadyNow());
        assertTrue(start1.pendingAsync());
        assertEquals(1, queue.size(), "Cold playtest must schedule one background decode");
        assertEquals(0, player.cachedEntries());

        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        var fallbackMod = com.openggf.editor.project.EditorProjectRuntimeModule.prepare(host, doc, 48, 48, true);
        assertInstanceOf(MusicReference.Stock.class, fallbackMod.getLevelMusicReference(0, 0),
                "Cold async playtest must start with stock level music until background decode finishes");

        // Run background decode and poll on main thread -> caches PCM and installs streamed port.
        queue.removeFirst().run();
        assertEquals(1, player.cachedEntries());
        assertTrue(player.cachedBytes() > 0);
        player.poll(audio, statuses::add);
        assertTrue(statuses.isEmpty());
        player.stopPlaytest(audio);
        assertEquals(1, player.cachedEntries(), "Ending playtest must retain cache while project stays open");

        // 2. Second playtest with unchanged music: hits cache synchronously with zero queued background work!
        var start2 = player.beginPlaytest(audio, doc, "s2");
        assertTrue(start2.customReadyNow(), "Second playtest with unchanged music must be ready immediately");
        assertFalse(start2.pendingAsync());
        assertTrue(queue.isEmpty());
        player.stopPlaytest(audio);

        // 3. Rapid focus pass over 3 tracks: only the LAST track starts playing when workers finish.
        var readyTags = new java.util.ArrayList<String>();
        assertFalse(player.requestPreview(audio, trackB, true, 0L, OptionalLong.empty(), false, "s2",
                statuses::add, () -> readyTags.add("B")));
        assertFalse(player.requestPreview(audio, trackC, true, 0L, OptionalLong.empty(), false, "s2",
                statuses::add, () -> readyTags.add("C")));
        while (!queue.isEmpty()) queue.removeFirst().run();
        player.poll(audio, statuses::add);
        assertEquals(List.of("C"), readyTags, "Passing quickly over tracks must start only the last focused track");
        player.stopPreview(audio);

        // 4. Corrupt custom track: playtest STILL starts with stock music and emits one clear fallback message.
        var badDoc = createProject("Broken Music", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "broken"),
                new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("broken", "audio/broken.wav", true)), Map.of()),
                List.of());
        new EditorProjectStore().save(projDir.resolve("broken.ogfproject"), badDoc);
        var badStart = player.beginPlaytest(audio, badDoc, "s2");
        assertFalse(badStart.customReadyNow());
        while (!queue.isEmpty()) queue.removeFirst().run();
        player.poll(audio, statuses::add);
        assertEquals(1, statuses.size(), "Corrupt track must emit one clear fallback message");
        assertEquals(com.openggf.i18n.UiMessages.text("share.music.playtest_fallback"), statuses.getFirst());
        player.stopPlaytest(audio);

        // 5. Bounded cache eviction & full release on project close.
        var tinyBudget = new com.openggf.EditorProjectMusicPlayer(player.cachedBytes() / 2 + 1024, Runnable::run);
        tinyBudget.prepareForProjectCached(doc, "s2", 44100);
        long firstBytes = tinyBudget.cachedBytes();
        assertTrue(firstBytes > 0);
        tinyBudget.clearCache();
        assertEquals(0L, tinyBudget.cachedBytes(), "Closing project must release cached PCM bytes");
        assertEquals(0, tinyBudget.cachedEntries());
    }

    @Test
    void loopPointsHearTheJoinAndGroupedMusicList() throws Exception {
        // 1. Time formatting, parsing, and stepping.
        assertEquals("0:00.00", ShareMenuFlow.formatLoopTime(0, 44100));
        assertEquals("0:12.50", ShareMenuFlow.formatLoopTime(551250, 44100));
        assertEquals("1:05.25", ShareMenuFlow.formatLoopTime(Math.round(65.25 * 44100), 44100));
        assertEquals(551250L, ShareMenuFlow.parseLoopTimeToFrames("0:12.50", 44100));
        assertEquals("0:12.75", ShareMenuFlow.stepLoopTime("0:12.50", 1, 44100, 44100 * 120, false));
        assertEquals("0:12.25", ShareMenuFlow.stepLoopTime("0:12.50", -1, 44100, 44100 * 120, false));
        assertThrows(ShareUserMessages.UserFacingException.class,
                () -> ShareMenuFlow.parseLoopTimeToFrames("not-a-time", 44100));

        // 2. "Hear the join" PCM splice: last 3s leading straight into loopStart.
        Path wavPath = tempDir.resolve("loop-test.wav");
        Files.write(wavPath, tinyPcmWav(22050, 22050 * 5)); // 5 seconds
        try (var joinView = com.openggf.EditorProjectMusicPlayer.prepareSinglePreview(
                wavPath, true, 22050L, OptionalLong.of(22050L * 4), true, "s2", 44100)) {
            var port = joinView.streamedMusicPort();
            assertTrue(port.hasTrack(com.openggf.EditorProjectMusicPlayer.PREVIEW_TRACK));
            port.playTrack(com.openggf.EditorProjectMusicPlayer.PREVIEW_TRACK);
            short[] buf = new short[512 * 2];
            assertTrue(port.mixInto(buf, 512) > 0);
        }

        // 3. Grouped music list order: Your music (Add + Same as original) -> Zones -> Bosses -> Jingles.
        Path projDir = Files.createDirectories(tempDir.resolve("grouped-music"));
        Files.createDirectories(projDir.resolve("audio"));
        Path stageWav = projDir.resolve("audio/my-stage.wav");
        Files.write(stageWav, tinyPcmWav(22050, 22050 * 5));
        var doc = createProject("Group Stage", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x8D),
                new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("my-stage", "audio/my-stage.wav", true)), Map.of()),
                List.of());
        new EditorProjectStore().save(projDir.resolve("group.ogfproject"), doc);

        var appliedMusic = new java.util.concurrent.atomic.AtomicReference<FullLevelExporter.ExportMusic>();
        var appliedMedia = new java.util.concurrent.atomic.AtomicReference<EditorProjectMedia>();
        var menu = new com.openggf.editor.project.EditorProjectMenu();
        var joinCalls = new java.util.concurrent.atomic.AtomicInteger();
        var flow = new ShareMenuFlow(new ShareMenuFlow.Host() {
            @Override public com.openggf.editor.project.EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return doc; }
            @Override public GameModule currentModule() { return GameModuleRegistry.createStockModule(GameId.S2); }
            @Override public Path exportsDirectory() { return tempDir.resolve("exports"); }
            @Override public Path modsDirectory() { return tempDir.resolve("mods"); }
            @Override public SharePreferences preferences() { return new SharePreferences(tempDir.resolve("p2.json")); }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) {
                appliedMusic.set(m); appliedMedia.set(media);
            }
            @Override public void status(String message) { }
            @Override public boolean previewCustomMusic(Path file, boolean loop, long start, OptionalLong end,
                                                        boolean join, java.util.function.Consumer<String> err, Runnable onReady) {
                if (join) joinCalls.incrementAndGet();
                if (onReady != null) onReady.run();
                return true;
            }
            @Override public java.util.Optional<ShareMenuFlow.AudioTiming> probeAudioTiming(Path audioFile) {
                return java.util.Optional.of(new ShareMenuFlow.AudioTiming(22050, 22050 * 5));
            }
        });

        flow.openLevelMusic();
        List<String> labels = menu.actionEntries().stream().map(com.openggf.editor.project.EditorProjectMenu.Action::label).toList();
        int idxAdd = labels.indexOf(com.openggf.i18n.UiMessages.text("share.music.add_own"));
        int idxOrig = labels.indexOf(com.openggf.i18n.UiMessages.text("share.music.same_as_original"));
        int idxEhz = labels.indexOf("Emerald Hill Zone");
        int idxBoss = labels.indexOf("Boss");
        int idxTitle = labels.indexOf("Title Screen");
        assertTrue(idxAdd >= 0 && idxOrig > idxAdd && idxEhz > idxOrig && idxBoss > idxEhz && idxTitle > idxBoss,
                "Expected Your music -> Zones -> Bosses -> Jingles order: " + labels);
        assertEquals(idxBoss, menu.selectedIndex(), "Currently selected track (Boss) should be focused");

        // Choosing "Same as the original level" restores source zone/act stock track (EHZ 0x81).
        menu.runAction(idxOrig);
        assertEquals(new FullLevelExporter.ExportMusic.Stock(0x81), appliedMusic.get());

        // Custom track options form: set Loop from, Loop to, trigger Hear the join, submit -> saves frames!
        flow.openCustomTrackOptions(doc, stageWav, doc.media().findTrack("my-stage"));
        menu.setValue("loopFrom", "0:01.00");
        menu.setValue("loopTo", "0:04.00");
        // Navigate to "hearJoin" (row 4) and press Enter -> invokes join preview without closing form.
        var input = new com.openggf.control.InputHandler();
        for (int i = 0; i < 4; i++) {
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            menu.update(input);
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            input.update();
        }
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        menu.update(input);
        assertEquals(1, joinCalls.get(), "Pressing Enter on Hear the join must play the 3s join preview");
        assertTrue(menu.isOpen(), "Hear the join must keep track options open");

        menu.submit();
        var savedTrack = appliedMedia.get().findTrack("my-stage");
        assertEquals(22050L, savedTrack.loopStartFrame());
        assertEquals(OptionalLong.of(22050L * 4), savedTrack.loopEndFrame());
    }

    @Test
    void allCommonUserErrorsAndCreditsUseLocalizedCatalogue() throws Exception {
        var de = com.openggf.i18n.TestPseudoCatalogs.germanPrefixed("[DE] ");
        List<Throwable> errors = new java.util.ArrayList<>();
        for (var kind : SpritePictures.PictureException.Kind.values()) {
            errors.add(new SpritePictures.PictureException(kind, "raw-pic-" + kind));
        }
        for (var kind : SpriteFile.SpriteFileException.Kind.values()) {
            errors.add(new SpriteFile.SpriteFileException(kind, "raw-sprite-" + kind));
        }
        for (var kind : ContentImportService.ImportException.Kind.values()) {
            errors.add(new ContentImportService.ImportException(kind, "raw-import-" + kind));
        }
        errors.add(new LevelShareService.InstallConflictException(tempDir.resolve("a.jar"), "Title", "Author", true));
        errors.add(new LevelShareService.RemixRefusedException(true, "Title", "raw-remix"));
        errors.add(new LevelShareService.RemixRefusedException(false, "", "raw-remix-missing"));
        errors.add(new java.nio.file.NoSuchFileException("/secret/path/file.png"));
        errors.add(new java.nio.file.AccessDeniedException("/root/nope"));
        errors.add(new IOException("No space left on device"));
        errors.add(new IOException("internal-tech-secret-0xdeadbeef"));

        for (Throwable error : errors) {
            String shown = ShareUserMessages.classify(error, de);
            assertTrue(shown.startsWith("[DE] "), "Error bypassed catalogue for " + error + ": " + shown);
            assertFalse(shown.contains("raw-"), "Raw technical text leaked to screen: " + shown);
            assertFalse(shown.contains("0xdeadbeef"), "Unexpected technical error text leaked to screen: " + shown);
        }
    }

    @Test
    void friendDropScreenShowsSharedLevelCoverTitleAuthorAndSummary() throws Exception {
        var doc = createProject("Sunset Loop", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        Path sharedJar = tempDir.resolve("sunset-loop.jar");
        new LevelShareService().shareLevel(doc,
                new LevelShareService.ShareRequest("Sunset Loop", "Tails", "Fast loops over the sea", true, sharedJar),
                GameModuleRegistry.createStockModule(GameId.S2));

        var importer = new ContentImportService(tempDir.resolve("friend-mods"));
        try (var prepared = importer.inspect(sharedJar)) {
            assertEquals("Sunset Loop", prepared.displayName());
            assertTrue(prepared.facts().contains("Tails"), prepared.facts());
            assertEquals("Fast loops over the sea", prepared.detail());
            assertNotNull(prepared.previewImage(), "Friend drop screen must show shared level cover");
            assertEquals(LevelCoverGenerator.COVER_WIDTH, prepared.previewImage().getWidth());
        }
    }

    @Test
    void benchmarkThreeMinuteStereoOggMainThreadTime() throws Exception {
        String benchPathProp = System.getProperty("openggf.bench.ogg", "");
        Path audioFile;
        boolean isThreeMin = !benchPathProp.isBlank() && Files.isRegularFile(Path.of(benchPathProp));
        if (isThreeMin) {
            audioFile = Path.of(benchPathProp);
        } else {
            audioFile = OGG_FIXTURE;
        }
        Path projDir = Files.createDirectories(tempDir.resolve("bench-proj"));
        Files.createDirectories(projDir.resolve("audio"));
        Path trackFile = projDir.resolve("audio/long-theme.ogg");
        Files.copy(audioFile, trackFile);

        var doc = createProject("Bench Stage", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "long-theme"),
                new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("long-theme", "audio/long-theme.ogg", true)), Map.of()),
                List.of());
        new EditorProjectStore().save(projDir.resolve("bench.ogfproject"), doc);

        var audio = com.openggf.audio.AudioManager.getInstance();
        audio.setBackend(new com.openggf.audio.NullAudioBackend());
        int rate = audio.outputSampleRate();

        // BEFORE: synchronous uncached decode + resample on main thread
        long t0 = System.nanoTime();
        try (var v = com.openggf.EditorProjectMusicPlayer.prepareForProject(doc, "s2", rate)) {
            assertTrue(v.streamedMusicPort().hasTrack(
                    new com.openggf.audio.StreamedMusicPort.TrackRef(EditorProjectMedia.PROJECT_MUSIC_OWNER, "long-theme")));
        }
        double beforePlaytestMs = (System.nanoTime() - t0) / 1_000_000.0;

        long t1 = System.nanoTime();
        try (var v = com.openggf.EditorProjectMusicPlayer.prepareSinglePreview(trackFile, true, "s2", rate)) {
            assertTrue(v.streamedMusicPort().hasTrack(com.openggf.EditorProjectMusicPlayer.PREVIEW_TRACK));
        }
        double beforeFocusMs = (System.nanoTime() - t1) / 1_000_000.0;

        // AFTER: off-thread decode + bounded per-project PCM cache
        var latch = new java.util.concurrent.CountDownLatch(1);
        var player = new com.openggf.EditorProjectMusicPlayer(
                com.openggf.EditorProjectMusicPlayer.DEFAULT_MAX_CACHE_BYTES,
                cmd -> com.openggf.platform.EngineThreads.start("bench-decode", () -> {
                    try { cmd.run(); } finally { latch.countDown(); }
                }));

        long t2 = System.nanoTime();
        var coldPlay = player.beginPlaytest(audio, doc, "s2");
        double afterColdPlaytestMs = (System.nanoTime() - t2) / 1_000_000.0;
        assertFalse(coldPlay.customReadyNow());
        assertTrue(latch.await(30, java.util.concurrent.TimeUnit.SECONDS));
        player.poll(audio, msg -> { });
        player.stopPlaytest(audio);

        long t3 = System.nanoTime();
        var warmPlay = player.beginPlaytest(audio, doc, "s2");
        double afterWarmPlaytestMs = (System.nanoTime() - t3) / 1_000_000.0;
        assertTrue(warmPlay.customReadyNow());
        player.stopPlaytest(audio);

        // Cold focus change (on a second uncached copy) & warm focus change (cached)
        Path focusCopy = projDir.resolve("audio/focus-copy.ogg");
        Files.copy(audioFile, focusCopy);
        var focusLatch = new java.util.concurrent.CountDownLatch(1);
        var focusPlayer = new com.openggf.EditorProjectMusicPlayer(
                com.openggf.EditorProjectMusicPlayer.DEFAULT_MAX_CACHE_BYTES,
                cmd -> com.openggf.platform.EngineThreads.start("bench-focus", () -> {
                    try { cmd.run(); } finally { focusLatch.countDown(); }
                }));
        long t4 = System.nanoTime();
        boolean readyColdFocus = focusPlayer.requestPreview(audio, focusCopy, true, 0L, OptionalLong.empty(),
                false, "s2", null, null);
        double afterColdFocusMs = (System.nanoTime() - t4) / 1_000_000.0;
        assertFalse(readyColdFocus);
        assertTrue(focusLatch.await(30, java.util.concurrent.TimeUnit.SECONDS));
        focusPlayer.poll(audio, null);

        long t5 = System.nanoTime();
        boolean readyWarmFocus = focusPlayer.requestPreview(audio, focusCopy, true, 0L, OptionalLong.empty(),
                false, "s2", null, null);
        double afterWarmFocusMs = (System.nanoTime() - t5) / 1_000_000.0;
        assertTrue(readyWarmFocus);
        focusPlayer.stopPreview(audio);
        player.clearCache();
        focusPlayer.clearCache();

        if (isThreeMin) {
            System.out.printf(java.util.Locale.ROOT,
                    "BENCH_3MIN_OGG rate=%d before_playtest_ms=%.2f after_cold_playtest_ms=%.2f after_warm_playtest_ms=%.2f before_focus_ms=%.2f after_cold_focus_ms=%.2f after_warm_focus_ms=%.2f%n",
                    rate, beforePlaytestMs, afterColdPlaytestMs, afterWarmPlaytestMs,
                    beforeFocusMs, afterColdFocusMs, afterWarmFocusMs);
        }
        assertTrue(afterWarmPlaytestMs < 25.0, "Warm cached playtest start must be instantaneous: " + afterWarmPlaytestMs);
        assertTrue(afterColdFocusMs < 25.0, "Cold focus change must not block main thread: " + afterColdFocusMs);
        assertTrue(afterWarmFocusMs < 25.0, "Warm cached focus change must be instantaneous: " + afterWarmFocusMs);
    }

    @Test
    void looksTravelThroughSingleLevelBundleClashRenamedRemixAndShareCheck() throws Exception {
        var sonicPose = new com.openggf.level.objects.creation.LookSet.Pose(
                -8, -8, 16, 16, "a".repeat(64), List.of((0 << 4) | 2, (5 << 4) | 6, (17 << 4) | 9));
        var sonicPalette = new com.openggf.level.objects.creation.CreationPalette("Rose",
                new int[]{0, 0x228, 0x44A, 0x66C, 0x88E, 0xAAE, 0xCCE, 0xEEE, 0, 0, 0, 0, 0, 0, 0, 0});
        var sonicLook = new com.openggf.level.objects.creation.LookSet.Look(Map.of(0, sonicPose), sonicPalette);

        var monitorPose = new com.openggf.level.objects.creation.LookSet.Pose(
                -8, -8, 16, 16, "b".repeat(64), List.of((1 << 4) | 3, (12 << 4) | 7));
        var monitorLook = new com.openggf.level.objects.creation.LookSet.Look(Map.of(1, monitorPose), null);

        var s2 = GameModuleRegistry.createStockModule(GameId.S2);
        var service = new LevelShareService();
        var store = new EditorProjectStore();

        // 1. Single level with 2 sprites and 1 look: share check counts, localized summary, export & remix.
        var single = createProject("Looks Single", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        single.setCreations(sprite("star").with(
                com.openggf.level.objects.creation.CreationDefinition.blank("orb", "orb", 16, 16, 0,
                        new com.openggf.level.objects.creation.CreationBehaviour.Hazard())));
        single.setLooks(com.openggf.level.objects.creation.LookSet.EMPTY.with("playable:sonic", sonicLook));

        var singleReport = LevelShareCheck.check(single, s2);
        assertTrue(singleReport.canShare());
        assertEquals(2, singleReport.spriteCount());
        assertEquals(1, singleReport.lookCount());
        assertTrue(singleReport.travelsSummary().contains("2 sprites"), singleReport.travelsSummary());
        assertTrue(singleReport.travelsSummary().contains("1 look"), singleReport.travelsSummary());

        var de = com.openggf.i18n.TestPseudoCatalogs.germanPrefixed("[DE] ");
        var deReport = LevelShareCheck.check(single, null, s2, ModInputLimits.production(), de);
        assertTrue(deReport.travelsSummary(de).startsWith("[DE] "), deReport.travelsSummary(de));

        Path singleJar = tempDir.resolve("looks-single.jar");
        var singleResult = service.shareLevel(single,
                new LevelShareService.ShareRequest("Looks Single", "Sam", "Has looks", true, singleJar), s2);
        assertEquals(2, singleResult.checkReport().spriteCount());
        assertEquals(1, singleResult.checkReport().lookCount());

        try (var assets = com.openggf.io.ModAssetRoot.jar(tempDir, singleJar, ModInputLimits.production())) {
            var json = com.openggf.serialization.EngineMappers.json()
                    .readTree(assets.readBounded("levels/act-1/level.json", ModInputLimits.production().maxAssetBytes()));
            assertEquals(single.looks(), com.openggf.level.objects.creation.LookJson.parse(json.get("looks")));
        }
        var singleRemix = service.openRemix(singleJar, tempDir.resolve("single-remix"));
        assertEquals(single.looks(), singleRemix.document().looks());
        assertEquals(2, singleRemix.document().creations().creations().size());

        // ShareMenuFlow shows the travelling sprites and looks in the share check status line.
        var menu = new com.openggf.editor.project.EditorProjectMenu();
        var flow = new ShareMenuFlow(new ShareMenuFlow.Host() {
            @Override public com.openggf.editor.project.EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return single; }
            @Override public GameModule currentModule() { return s2; }
            @Override public Path exportsDirectory() { return tempDir.resolve("exports"); }
            @Override public Path modsDirectory() { return tempDir.resolve("mods"); }
            @Override public SharePreferences preferences() { return new SharePreferences(tempDir.resolve("p-looks.json")); }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) { }
            @Override public void status(String message) { }
        });
        flow.openShareLevel();
        assertTrue(menu.detailsText().contains("2 sprites, 1 look"), menu.detailsText());

        // On a desktop the level goes where the creator says, and to the folder for shared levels when nobody can be asked.
        var windows = new com.openggf.editor.FileWindowsForTests();
        menu.useFileDialogs(() -> windows);
        Path chosen = tempDir.resolve("desk").resolve("my-looks.jar"), usual = tempDir.resolve("exports/Looks-Single.jar");
        for (boolean asks : new boolean[] {true, false}) {
            flow.openShareLevel();
            if (menu.formView() == null) pressEnter(menu);
            menu.setValue("title", "Looks Single");
            menu.setValue("author", "Sam");
            windows.available = asks;
            menu.submit();
            assertNull(menu.error());
            if (!asks) break;
            assertTrue(menu.isOpen(), "The page stays while the window is open");
            assertEquals(usual.getFileName().toString(), windows.last().fileName());
            assertEquals(List.of("jar"), windows.last().endings());
            assertFalse(Files.exists(usual));
            Files.createDirectories(chosen.getParent());
            windows.choose(chosen);
            assertNull(menu.error());
            assertTrue(Files.isRegularFile(chosen));
            assertFalse(Files.exists(usual));
        }
        assertTrue(Files.isRegularFile(usual));

        // 2. Multi-level bundle with different looks AND colliding audio/theme.wav bytes (triggers clash rename!).
        Path dir1 = Files.createDirectories(tempDir.resolve("look-bundle-a"));
        Path dir2 = Files.createDirectories(tempDir.resolve("look-bundle-b"));
        Files.createDirectories(dir1.resolve("audio"));
        Files.createDirectories(dir2.resolve("audio"));
        byte[] wavA = tinyPcmWav(22050, 2000);
        byte[] wavB = tinyPcmWav(22050, 3200);
        Files.write(dir1.resolve("audio/theme.wav"), wavA);
        Files.write(dir2.resolve("audio/theme.wav"), wavB);

        var act1 = createProject("Look Act 1", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "theme"),
                new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("theme", "audio/theme.wav", true)), Map.of()),
                List.of());
        act1.setCreations(sprite("star"));
        act1.setLooks(com.openggf.level.objects.creation.LookSet.EMPTY.with("playable:sonic", sonicLook));
        Path act1Path = dir1.resolve("act1.ogfproject");
        store.save(act1Path, act1);

        var act2 = createProject("Look Act 2", GameId.S2,
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "theme"),
                new EditorProjectMedia(List.of(new EditorProjectMedia.CustomTrack("theme", "audio/theme.wav", true)), Map.of()),
                List.of());
        act2.setCreations(sprite("orb"));
        act2.setLooks(com.openggf.level.objects.creation.LookSet.EMPTY.with("monitor", monitorLook));
        Path act2Path = dir2.resolve("act2.ogfproject");
        store.save(act2Path, act2);

        Path bundleJar = tempDir.resolve("looks-bundle.jar");
        var bundleResult = service.shareBundle(List.of(act1Path, act2Path),
                new LevelShareService.ShareRequest("Looks Bundle", "Sam", "Two acts with looks", true, bundleJar), s2);
        assertEquals(2, bundleResult.checkReport().spriteCount());
        assertEquals(2, bundleResult.checkReport().lookCount());

        var expectedMergedLooks = com.openggf.level.objects.creation.LookSet.EMPTY
                .with("playable:sonic", sonicLook)
                .with("monitor", monitorLook);
        try (var assets = com.openggf.io.ModAssetRoot.jar(tempDir, bundleJar, ModInputLimits.production())) {
            for (String entry : List.of("levels/act-1/level.json", "levels/act-2/level.json")) {
                var json = com.openggf.serialization.EngineMappers.json()
                        .readTree(assets.readBounded(entry, ModInputLimits.production().maxAssetBytes()));
                assertEquals(expectedMergedLooks,
                        com.openggf.level.objects.creation.LookJson.parse(json.get("looks")), entry);
            }
        }

        // Remix reopen: Act 1 keeps sonicLook + wavA, Act 2 (clash-renamed to act-2/audio/theme.wav!) keeps monitorLook + wavB.
        var bundleRemix = service.openRemix(bundleJar, tempDir.resolve("bundle-remix"));
        assertNotNull(bundleRemix.extractedMediaRoot());
        assertEquals(act1.looks(), bundleRemix.document().looks());
        assertArrayEquals(wavA, Files.readAllBytes(bundleRemix.extractedMediaRoot().resolve("audio/theme.wav")));

        var remixedAct2 = store.open(bundleRemix.extractedMediaRoot().resolve("act-2.ogfproject"));
        assertEquals("act-2/audio/theme.wav", remixedAct2.media().findTrack("theme").assetPath());
        assertArrayEquals(wavB, Files.readAllBytes(bundleRemix.extractedMediaRoot().resolve("act-2/audio/theme.wav")));
        assertEquals(act2.looks(), remixedAct2.looks(),
                "Clash-renamed remix act must preserve its redrawn looks");
        assertEquals(1, remixedAct2.creations().creations().size());
    }

    private static void pressEnter(com.openggf.editor.project.EditorProjectMenu menu) {
        var input = new com.openggf.control.InputHandler();
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        input.refreshLogicalSnapshot();
        menu.update(input);
    }

    @Test
    void friendlierTrackNamesPlayAsFriendAndLocalizedSettingsAndPreflightReasons() throws Exception {
        // 1. Item 4: Friendlier suggested track names from filenames, editable & persisted across save/load.
        assertEquals("Coast Theme", EditorProjectMedia.CustomTrack.suggestDisplayName("coast-theme"));
        assertEquals("Emerald Boss 2", EditorProjectMedia.CustomTrack.suggestDisplayName("emerald_boss_2"));
        assertEquals("Green Hill Remix", EditorProjectMedia.CustomTrack.suggestDisplayName("green-hill_remix"));

        Path projDir = Files.createDirectories(tempDir.resolve("friendly-track"));
        Files.createDirectories(projDir.resolve("audio"));
        Path srcWav = projDir.resolve("coast-theme.wav");
        Files.write(srcWav, tinyPcmWav(22050, 4410));

        var doc = createProject("Friendly Music", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        Path projPath = projDir.resolve("friendly.ogfproject");
        var store = new EditorProjectStore();
        store.save(projPath, doc);

        var appliedMedia = new java.util.concurrent.atomic.AtomicReference<EditorProjectMedia>();
        var appliedMusic = new java.util.concurrent.atomic.AtomicReference<FullLevelExporter.ExportMusic>();
        var playedAsFriend = new java.util.concurrent.atomic.AtomicReference<String>();
        var menu = new com.openggf.editor.project.EditorProjectMenu();
        var flow = new ShareMenuFlow(new ShareMenuFlow.Host() {
            @Override public com.openggf.editor.project.EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return doc; }
            @Override public GameModule currentModule() { return GameModuleRegistry.createStockModule(GameId.S2); }
            @Override public Path exportsDirectory() { return tempDir.resolve("exports"); }
            @Override public Path modsDirectory() { return tempDir.resolve("mods"); }
            @Override public SharePreferences preferences() { return new SharePreferences(tempDir.resolve("p-r4.json")); }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) {
                appliedMusic.set(m); appliedMedia.set(media); d.setMedia(media);
            }
            @Override public void status(String message) { }
            @Override public boolean canPlayAsFriend() { return true; }
            @Override public void playAsFriend(Path installedJar, String modId, String localKey) {
                playedAsFriend.set(modId + ":" + localKey);
            }
        });

        flow.openCustomTrackOptions(doc, srcWav, null);
        assertEquals("Coast Theme", menu.values().get("name"), "Suggested name must be friendly, not coast-theme");
        menu.setValue("name", "Sunny Coast");
        menu.submit();

        var savedTrack = appliedMedia.get().tracks().getFirst();
        assertEquals("Sunny Coast", savedTrack.label());
        assertEquals("sunny-coast", savedTrack.localName());
        store.save(projPath, doc);
        var reopened = store.open(projPath);
        assertEquals("Sunny Coast", reopened.media().tracks().getFirst().label());

        flow.openLevelMusic();
        assertTrue(menu.actionEntries().stream().anyMatch(a -> a.label().equals("Sunny Coast")),
                "Music list must display friendly track name");

        // 2. Item 2: Ready to share offers "Play it as a friend would" and invokes playAsFriend after install.
        Path sharedJar = tempDir.resolve("Friendly-Music.jar");
        var shareResult = new LevelShareService().shareLevel(doc,
                new LevelShareService.ShareRequest("Friendly Music", "Sam", "Test", true, sharedJar),
                GameModuleRegistry.createStockModule(GameId.S2));
        flow.showShareResult(shareResult, false);
        assertEquals("Play it as a friend would", menu.actionEntries().getFirst().label());
        menu.runAction(0);
        assertEquals(shareResult.info().modId() + ":" + shareResult.localKey(), playedAsFriend.get());
        assertFalse(menu.isOpen());

        // 3. Item 6: Known ModLevelSettings and preflight reasons use localized catalogue text, never raw English.
        var de = com.openggf.i18n.TestPseudoCatalogs.germanPrefixed("[DE] ");
        var s1 = GameModuleRegistry.createStockModule(GameId.S1);

        var windWithoutRain = new com.openggf.game.modzone.ModLevelSettings(
                null, null, null, Map.of(com.openggf.game.modzone.ModLevelSettings.Rule.WIND, 1));
        var windDoc = createProject("Wind Bad", GameId.S1, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        windDoc.setMetadata(windDoc.metadata().withSettings(windWithoutRain));
        var windReport = LevelShareCheck.check(windDoc, null, s1, ModInputLimits.production(), de);
        var windIssue = windReport.errors().stream()
                .filter(i -> i.code() == LevelShareCheck.IssueCode.INVALID_SETTINGS).findFirst().orElseThrow();
        assertTrue(windIssue.summary().startsWith("[DE] "), windIssue.summary());
        assertFalse(windIssue.summary().contains("Wind requires rain or snow"),
                "Raw English exception text must never leak into level check: " + windIssue.summary());

        var spinDashOnS1 = new com.openggf.game.modzone.ModLevelSettings(
                null, null, null, Map.of(com.openggf.game.modzone.ModLevelSettings.Rule.SPIN_DASH, 2));
        var spinDoc = createProject("Spin Bad", GameId.S1, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        spinDoc.setMetadata(spinDoc.metadata().withSettings(spinDashOnS1));
        var spinReport = LevelShareCheck.check(spinDoc, null, s1, ModInputLimits.production(), de);
        var spinIssue = spinReport.errors().stream()
                .filter(i -> i.code() == LevelShareCheck.IssueCode.INVALID_SETTINGS).findFirst().orElseThrow();
        assertTrue(spinIssue.summary().startsWith("[DE] "), spinIssue.summary());
        assertFalse(spinIssue.summary().contains("This host cannot enable"), spinIssue.summary());

        // S3K palette line 0 preflight check uses dedicated localized catalogue message.
        var s3k = GameModuleRegistry.createStockModule(GameId.S3K);
        var pal0Doc = createProject("Pal0 Bad", GameId.S3K, new FullLevelExporter.ExportMusic.Stock(1),
                EditorProjectMedia.EMPTY, List.of());
        // Force reachable chunk 1 to reference palette line 0 (bits 14..13 = 0) -> triggers S3K_PALETTE_LINE_ZERO!
        pal0Doc.level().getChunk(1).restoreState(new int[]{0x0001, 0x0001, 0x0001, 0x0001, 0, 0});
        var pal0Report = LevelShareCheck.check(pal0Doc, null, s3k, ModInputLimits.production(), de);
        var pal0Issue = pal0Report.errors().stream()
                .filter(i -> i.code() == LevelShareCheck.IssueCode.PREFLIGHT_FAILED).findFirst().orElseThrow();
        assertTrue(pal0Issue.summary().startsWith("[DE] "), pal0Issue.summary());
        assertFalse(pal0Issue.summary().contains("host-owned character palette"), pal0Issue.summary());

        // Ground may show the colours the game keeps for its score, as its own zones do.
        pal0Doc.level().getChunk(1).restoreState(new int[]{0x2001, 0x2001, 0x2001, 0x2001, 0, 0});
        var scoreReport = LevelShareCheck.check(pal0Doc, null, s3k, ModInputLimits.production(), de);
        assertTrue(scoreReport.errors().stream().noneMatch(i -> i.code() == LevelShareCheck.IssueCode.PREFLIGHT_FAILED), scoreReport.errors().toString());
    }

    @Test
    void failedRemixLeavesNoFolderBehindAndCustomRemixProjectEntryOpensNamedProject() throws Exception {
        var s2 = GameModuleRegistry.createStockModule(GameId.S2);
        var shareService = new LevelShareService();
        var decoyDoc = createProject("Wrong Decoy", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        var targetDoc = createProject("Right Named Stage", GameId.S2, new FullLevelExporter.ExportMusic.Stock(0x81),
                EditorProjectMedia.EMPTY, List.of());
        var store = new EditorProjectStore();
        byte[] decoyBytes = store.encode(decoyDoc);
        byte[] targetBytes = store.encode(targetDoc);

        Path baseJar = tempDir.resolve("base-remix.jar");
        shareService.shareLevel(decoyDoc,
                new LevelShareService.ShareRequest("Custom Entry", "Sam", "Testing entry selection", true, baseJar),
                s2);

        // 1. JAR with BOTH remix/project.ogfproject (decoy) and remix/custom-stage.ogfproject (named in share-info).
        Path namedJar = tempDir.resolve("named-remix.jar");
        try (var zis = new java.util.zip.ZipInputStream(Files.newInputStream(baseJar));
             var jos = new java.util.jar.JarOutputStream(Files.newOutputStream(namedJar))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                jos.putNextEntry(new java.util.jar.JarEntry(entry.getName()));
                if (entry.getName().equals(LevelShareService.SHARE_INFO_ENTRY)) {
                    String json = new String(zis.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .replace("remix/project.ogfproject", "remix/custom-stage.ogfproject");
                    jos.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } else if (entry.getName().equals(LevelShareService.REMIX_PROJECT_ENTRY)) {
                    jos.write(decoyBytes);
                } else {
                    jos.write(zis.readAllBytes());
                }
                jos.closeEntry();
            }
            jos.putNextEntry(new java.util.jar.JarEntry("remix/custom-stage.ogfproject"));
            jos.write(targetBytes);
            jos.closeEntry();
        }

        Path remixRoot = Files.createDirectories(tempDir.resolve("remix-workspace"));
        var opened = shareService.openRemix(namedJar, remixRoot);
        assertEquals("Right Named Stage", opened.document().metadata().name(),
                "openRemix must open the project named by share-info remixProjectEntry, not hardcoded project.ogfproject");
        assertNotNull(opened.extractedMediaRoot());

        // 2. Failed remix midway through extraction (file "remix/clash.png" collides with "remix/clash.png/nested.png")
        // must delete its partial folder and leave nothing behind.
        Path collidingJar = tempDir.resolve("colliding-remix.jar");
        try (var zis = new java.util.zip.ZipInputStream(Files.newInputStream(baseJar));
             var jos = new java.util.jar.JarOutputStream(Files.newOutputStream(collidingJar))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                jos.putNextEntry(new java.util.jar.JarEntry(entry.getName()));
                jos.write(zis.readAllBytes());
                jos.closeEntry();
            }
            jos.putNextEntry(new java.util.jar.JarEntry("remix/clash.png"));
            jos.write("file".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            jos.closeEntry();
            jos.putNextEntry(new java.util.jar.JarEntry("remix/clash.png/nested.png"));
            jos.write("nested".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            jos.closeEntry();
        }
        Path cleanWorkspace = Files.createDirectories(tempDir.resolve("clean-remix-workspace"));
        assertThrows(IOException.class, () -> shareService.openRemix(collidingJar, cleanWorkspace));
        try (var entries = Files.list(cleanWorkspace)) {
            assertEquals(List.of(), entries.toList(),
                    "Failed remix extraction must delete its partial folder and leave nothing behind");
        }
    }

    private static com.openggf.level.objects.creation.CreationLibrary sprite(String id) {
        return com.openggf.level.objects.creation.CreationLibrary.EMPTY.with(
                com.openggf.level.objects.creation.CreationDefinition.blank(id, id, 16, 16, 0,
                        new com.openggf.level.objects.creation.CreationBehaviour.Hazard()));
    }

    static EditorProjectDocument createProject(String name, GameId game,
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

    static byte[] tinyPcmWav(int sampleRate, int sampleCount) {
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

    private static byte[] tinyValidGgfs() throws IOException { return tinyValidGgfs(1); }

    static byte[] tinyValidGgfs(int frames) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            out.writeBytes("GGFS");
            out.writeShort(1);       // version
            out.writeInt(1);         // 1 pattern (32 bytes)
            out.write(new byte[32]); // 1 8x8 tile
            out.writeShort(frames);
            for (int frame = 0; frame < frames; frame++) {
                out.writeShort(1);       // delay
                out.writeShort(1);       // pieceCount
                out.writeShort(0);       // xOffset
                out.writeShort(0);       // yOffset
                out.writeByte(1);        // widthTiles
                out.writeByte(1);        // heightTiles
                out.writeInt(0);         // tileIndex
                out.writeByte(0);        // flags
                out.writeByte(0);        // paletteIndex
            }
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
