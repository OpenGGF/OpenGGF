package com.openggf.mods;

import com.openggf.StockMusicDomains;
import com.openggf.game.GameModule;
import com.openggf.game.PlayableArtOverrideKey;
import com.openggf.game.PlayableArtOverlay;
import com.openggf.game.PlayableSkinDomain;
import com.openggf.game.PlayableSkinValidation;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRomResolver;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.mods.catalogue.CataloguePack;
import com.openggf.mods.code.EffectiveCatalogPatchEnablement;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.PlayerSpriteRenderer;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tools.modsdk.ArtConverter;
import com.openggf.tools.modsdk.BakedSheetWriter;
import com.openggf.tools.modsdk.GgfModCli;
import com.openggf.tools.modsdk.JarPackager;
import com.openggf.tools.modsdk.ModJarValidator;
import com.openggf.tools.modsdk.PlayableSkinTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Behavioural tests for data-only sparse playable skins: packaging, validation, rejection,
 * zero-trust activation, actual rendering flow (override, stock fallback, flips, alignment,
 * palette/priority preservation), cross-game isolation, composition order, unload, and SDK
 * template generation.
 */
@ExtendWith(SingletonResetExtension.class)
@FullReset
@Isolated
class TestPlayableSkinOverrides {
    private static final List<String> GENESIS_PALETTE = List.of(
            "#FF00FF", "#000000", "#2424DB", "#4949FF",
            "#9292FF", "#DBDBFF", "#FFFFFF", "#DB0000",
            "#920000", "#FFDB92", "#DB9249", "#924900",
            "#FFFF00", "#00DB00", "#009200", "#494949");

    @TempDir Path temp;

    @Test
    void dataOnlySkinOverridesOnePosePreservesNeighborFlipsAlignmentPalettePriorityAndUnloads() throws Exception {
        Path modsRoot = Files.createDirectory(temp.resolve("mods"));
        Path skinJar = packageSkinMod(modsRoot.resolve("sonic-pose.jar"), "sonic-pose", "s2",
                Map.of("playable:sonic:1", bakeCreatorPose(temp.resolve("pose1-src"), 16, 16, -8, -12, 3, 7)),
                null);

        // Strict validation and CataloguePack both accept the data-only .ggfs playable skin.
        ModJarValidator.Report jarReport = new ModJarValidator().validate(skinJar);
        assertTrue(jarReport.valid(), jarReport.findings()::toString);
        assertTrue(jarReport.findings().isEmpty(), jarReport.findings()::toString);
        try (var packed = ModAssetRoot.jar(modsRoot, skinJar, CataloguePack.LIMITS)) {
            assertEquals("sonic-pose", CataloguePack.inspect(packed).id());
        }

        // Activate WITHOUT Java entrypoint and WITHOUT code trust (trusted=false, Set.of() trusted owners).
        ModCatalog activeCatalog = loadCatalog(modsRoot, List.of(new ModState.Entry("sonic-pose", true, 0)));
        assertEquals(List.of("sonic-pose"),
                activeCatalog.effective().orderedEnabled().stream().map(d -> d.manifest().id()).toList());

        SpriteArtSet stockArt = syntheticStockArt();
        Pattern originalStockTile0 = copyPattern(stockArt.artTiles()[0]);
        Pattern originalStockTile1 = copyPattern(stockArt.artTiles()[1]);

        try (ModRuntime runtime = new ModClassLoaderFactory(getClass().getClassLoader())
                .create(activeCatalog.effective(), Set.of())) {
            assertEquals(List.of("sonic-pose"), runtime.owners());
            ModuleResolutionService resolver = new ModuleResolutionService(
                    List.of(),
                    new EffectiveCatalogPatchEnablement(activeCatalog.effective()),
                    new LogicalRomResolver(() -> null),
                    com.openggf.configuration.SonicConfigurationService.createStandalone(),
                    ignored -> runtime.newRegistrationPlan());

            GameModule s2Module = resolver.resolveForLaunch(new Sonic2GameModule(),
                    new GameplayLaunchRequest("s2", "sonic", List.of()),
                    ModuleResolutionService.LaunchPolicy.STANDARD);
            GameModule s3kModule = resolver.resolveForLaunch(new Sonic3kGameModule(),
                    new GameplayLaunchRequest("s3k", "sonic", List.of()),
                    ModuleResolutionService.LaunchPolicy.STANDARD);
            GameModule s1Module = resolver.resolveForLaunch(new Sonic1GameModule(),
                    new GameplayLaunchRequest("s1", "sonic", List.of()),
                    ModuleResolutionService.LaunchPolicy.STANDARD);

            // Cross-game isolation: s2 pack must not affect s3k or s1.
            assertNull(s3kModule.getGameService(PlayableArtOverlay.class));
            assertNull(s1Module.getGameService(PlayableArtOverlay.class));

            PlayableArtOverlay overlay = s2Module.getGameService(PlayableArtOverlay.class);
            assertNotNull(overlay);
            assertTrue(overlay.hasOverridesFor("sonic"));
            assertFalse(overlay.hasOverridesFor("tails"));

            SpriteArtSet overlaid = overlay.apply("sonic", stockArt);
            // Stock art must never be mutated in place.
            assertPatternEquals(originalStockTile0, stockArt.artTiles()[0]);
            assertPatternEquals(originalStockTile1, stockArt.artTiles()[1]);
            assertEquals(stockArt.mappingFrames().size(), overlaid.mappingFrames().size());
            assertEquals(stockArt.dplcFrames().size(), overlaid.dplcFrames().size());
            assertSame(stockArt.animationProfile(), overlaid.animationProfile());
            assertSame(stockArt.animationSet(), overlaid.animationSet());
            assertEquals(stockArt.paletteIndex(), overlaid.paletteIndex());
            assertEquals(stockArt.basePatternIndex(), overlaid.basePatternIndex());
            // Bank expanded safely from stock 2 tiles to creator's 4 tiles (16x16).
            assertEquals(4, overlaid.bankSize());
            // Unmapped pose 2 stays identical to stock.
            assertEquals(stockArt.mappingFrames().get(2), overlaid.mappingFrames().get(2));
            assertEquals(stockArt.dplcFrames().get(2), overlaid.dplcFrames().get(2));

            // Render through the real PlayerSpriteRenderer + SpritePresentationRenderer pipeline.
            GraphicsManager graphics = GraphicsManager.getInstance();
            graphics.initHeadless();
            RenderContext customPaletteContext = RenderContext.createSidekickContext(null);
            int expectedEffectivePalette = customPaletteContext.getEffectivePaletteLine(0);

            PlayerSpriteRenderer renderer = new PlayerSpriteRenderer(overlaid, graphics);
            renderer.setRenderContext(customPaletteContext);

            for (boolean sat : new boolean[] {false, true}) {
                // Overridden pose 1 renders creator pixels at creator alignment (-8, -12) with active palette context.
                var pose1Normal = renderPose(graphics, renderer, 1, 100, 100, false, false, false, sat);
                assertFalse(pose1Normal.tiles().isEmpty());
                assertEquals(3, samplePixel(pose1Normal, 100 - 8, 100 - 12), "top-left creator pixel sat=" + sat);
                assertEquals(7, samplePixel(pose1Normal, 100 + 7, 100 + 3), "bottom-right creator pixel sat=" + sat);
                for (var tile : pose1Normal.tiles()) {
                    assertEquals(expectedEffectivePalette, tile.palette(), "active RenderContext palette preserved");
                    assertFalse(tile.priority(), "low native priority preserved when globalHighPriority=false");
                }

                // Native high priority from plane switchers propagates into overridden pose tiles.
                var pose1High = renderPose(graphics, renderer, 1, 100, 100, false, false, true, sat);
                if (sat) {
                    assertTrue(pose1High.tiles().stream().allMatch(t -> t.priority()),
                            "native SAT globalHighPriority preserved on overridden pose");
                }

                // Horizontal flip mirrors creator pixels around originX=100.
                var pose1Flipped = renderPose(graphics, renderer, 1, 100, 100, true, false, false, sat);
                // Source x=-8 (leftmost) mirrors to 100 + (-1 - (-8)) = 107; source x=7 (rightmost) mirrors to 92.
                assertEquals(3, samplePixel(pose1Flipped, 107, 100 - 12), "hFlip mirrors left corner sat=" + sat);
                assertEquals(7, samplePixel(pose1Flipped, 92, 100 + 3), "hFlip mirrors right corner sat=" + sat);

                // Neighbouring unmapped pose 2 still renders exact stock pixel (index 5 at (0,0)).
                var pose2Stock = renderPose(graphics, renderer, 2, 100, 100, false, false, false, sat);
                assertEquals(5, samplePixel(pose2Stock, 100, 100), "unmapped neighbor stays stock sat=" + sat);
            }
        }

        // Unload / disable: disabling the pack restores original stock art completely.
        ModCatalog disabledCatalog = loadCatalog(modsRoot, List.of(new ModState.Entry("sonic-pose", false, 0)));
        assertTrue(disabledCatalog.effective().orderedEnabled().isEmpty());
        try (ModRuntime disabledRuntime = new ModClassLoaderFactory(getClass().getClassLoader())
                .create(disabledCatalog.effective(), Set.of())) {
            ModuleResolutionService resolver = new ModuleResolutionService(
                    List.of(),
                    new EffectiveCatalogPatchEnablement(disabledCatalog.effective()),
                    new LogicalRomResolver(() -> null),
                    com.openggf.configuration.SonicConfigurationService.createStandalone(),
                    ignored -> disabledRuntime.newRegistrationPlan());
            GameModule restored = resolver.resolveForLaunch(new Sonic2GameModule(),
                    new GameplayLaunchRequest("s2", "sonic", List.of()),
                    ModuleResolutionService.LaunchPolicy.STANDARD);
            assertNull(restored.getGameService(PlayableArtOverlay.class));
        }
    }

    @Test
    void multipleSkinPacksComposeDistinctPosesAndHonorOrderingForOverlaps() throws Exception {
        Path modsRoot = Files.createDirectory(temp.resolve("multi-mods"));
        byte[] poseA = bakeCreatorPose(temp.resolve("poseA"), 8, 8, -4, -4, 2, 2);
        byte[] poseB = bakeCreatorPose(temp.resolve("poseB"), 8, 8, -4, -4, 6, 6);
        byte[] poseC = bakeCreatorPose(temp.resolve("poseC"), 8, 8, -4, -4, 9, 9);

        packageSkinMod(modsRoot.resolve("skin-first.jar"), "skin-first", "s2",
                Map.of("playable:sonic:1", poseA, "playable:sonic:2", poseC),
                "composition:\n  exclusiveContributions: [\"art:playable:sonic:1\"]\n");
        packageSkinMod(modsRoot.resolve("skin-second.jar"), "skin-second", "s2",
                Map.of("playable:sonic:1", poseB), null);

        // skin-first is order 0, skin-second is order 1 -> later application (skin-second) wins pose 1,
        // while skin-first's pose 2 still composes additively.
        ModCatalog catalog = loadCatalog(modsRoot, List.of(
                new ModState.Entry("skin-first", true, 0),
                new ModState.Entry("skin-second", true, 1)));
        assertEquals(List.of("skin-first", "skin-second"),
                catalog.effective().orderedEnabled().stream().map(d -> d.manifest().id()).toList());

        try (ModRuntime runtime = new ModClassLoaderFactory(getClass().getClassLoader())
                .create(catalog.effective(), Set.of())) {
            ModuleResolutionService resolver = new ModuleResolutionService(
                    List.of(),
                    new EffectiveCatalogPatchEnablement(catalog.effective()),
                    new LogicalRomResolver(() -> null),
                    com.openggf.configuration.SonicConfigurationService.createStandalone(),
                    ignored -> runtime.newRegistrationPlan());
            GameModule resolved = resolver.resolveForLaunch(new Sonic2GameModule(),
                    new GameplayLaunchRequest("s2", "sonic", List.of()),
                    ModuleResolutionService.LaunchPolicy.STANDARD);
            PlayableArtOverlay overlay = resolved.getGameService(PlayableArtOverlay.class);
            assertNotNull(overlay);
            SpriteArtSet merged = overlay.apply("sonic", syntheticStockArt());
            int pose1Start = merged.dplcFrames().get(1).requests().getFirst().startTile();
            int pose2Start = merged.dplcFrames().get(2).requests().getFirst().startTile();
            assertEquals(6, merged.artTiles()[pose1Start].getPixel(0, 0) & 0xF, "later owner wins overlapping pose");
            assertEquals(9, merged.artTiles()[pose2Start].getPixel(0, 0) & 0xF, "earlier owner's non-overlapping pose kept");
            assertTrue(runtime.contributionReport().targets().stream()
                    .anyMatch(t -> t.contribution().equals("art:playable:sonic:1")
                            && "skin-second".equals(t.winner())
                            && t.shadowedOwners().equals(List.of("skin-first"))));
        }
    }

    @Test
    void rejectsInvalidIndicesUnsafePathsAndMalformedArtThroughActualPackagingAndCatalogValidation() throws Exception {
        byte[] validPose = bakeCreatorPose(temp.resolve("valid-pose"), 8, 8, -4, -4, 3, 3);

        // 1. Invalid frame index (out of S2 Sonic range 0..213) rejected by JarPackager & ModCatalogValidator.
        assertPackagingRejected("bad-index-range", "s2", Map.of("playable:sonic:214", validPose),
                "PLAYABLE_SKIN_KEY_INVALID");
        // 2. Non-canonical / negative / hex / malformed playable keys rejected.
        assertPackagingRejected("bad-index-leading-zero", "s2", Map.of("playable:sonic:01", validPose),
                "PLAYABLE_SKIN_KEY_INVALID");
        assertPackagingRejected("bad-index-negative", "s2", Map.of("playable:sonic:-1", validPose),
                "PLAYABLE_SKIN_KEY_INVALID");
        assertPackagingRejected("bad-character-for-game", "s1", Map.of("playable:tails:1", validPose),
                "PLAYABLE_SKIN_KEY_INVALID");
        assertPackagingRejected("bad-key-syntax", "s2", Map.of("playable:sonic", validPose),
                "PLAYABLE_SKIN_KEY_INVALID");

        // 3. Unsafe traversal / absolute asset paths rejected at manifest/packaging time.
        for (String unsafePath : List.of("../escape.ggfs", "/abs/pose.ggfs", "art\\backslash.ggfs")) {
            Path dir = Files.createDirectory(temp.resolve("unsafe-" + Math.abs(unsafePath.hashCode())));
            Files.createDirectories(dir.resolve("META-INF"));
            Files.writeString(dir.resolve("META-INF/openggf-mod.yaml"), manifestYaml(
                    "unsafe-path", "s2", Map.of("playable:sonic:1", unsafePath), null), StandardCharsets.UTF_8);
            assertRejected(dir, "MANIFEST_INVALID");
        }

        // 4. Missing asset rejected.
        Path missingDir = Files.createDirectory(temp.resolve("missing-asset"));
        Files.createDirectories(missingDir.resolve("META-INF"));
        Files.writeString(missingDir.resolve("META-INF/openggf-mod.yaml"), manifestYaml(
                "missing-asset", "s2", Map.of("playable:sonic:1", "art/missing.ggfs"), null), StandardCharsets.UTF_8);
        assertRejected(missingDir, "ASSET_MISSING");

        // 5. Corrupt/truncated bytes rejected.
        assertPackagingRejected("corrupt-bytes", "s2",
                Map.of("playable:sonic:1", new byte[] {'G', 'G', 'F', 'S', 0, 1}), "ASSET_FORMAT_INVALID");

        // 6. Multi-frame GGFS rejected for single-pose override.
        Pattern p = solidPattern((byte) 2);
        SpriteMappingFrame onePiece = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0, false)));
        byte[] twoFrames = BakedSheetWriter.write(new BakedSheetReader.BakedSheet(
                new Pattern[] {p},
                List.of(new BakedSheetReader.Frame(0, onePiece), new BakedSheetReader.Frame(0, onePiece)),
                Optional.of(new BakedSheetReader.Palette(0, new int[16]))));
        assertPackagingRejected("two-frames", "s2", Map.of("playable:sonic:1", twoFrames), "ASSET_FORMAT_INVALID");

        // 7. Non-zero piece paletteIndex rejected (must respect active playable palette).
        byte[] wrongPiecePalette = BakedSheetWriter.write(new BakedSheetReader.BakedSheet(
                new Pattern[] {p},
                List.of(new BakedSheetReader.Frame(0, new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 1, false))))),
                Optional.of(new BakedSheetReader.Palette(0, new int[16]))));
        assertPackagingRejected("wrong-piece-palette", "s2",
                Map.of("playable:sonic:1", wrongPiecePalette), "ASSET_FORMAT_INVALID");

        // 8. Piece priority=true rejected (must preserve native sprite priority).
        byte[] forcedPriority = BakedSheetWriter.write(new BakedSheetReader.BakedSheet(
                new Pattern[] {p},
                List.of(new BakedSheetReader.Frame(0, new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0, true))))),
                Optional.of(new BakedSheetReader.Palette(0, new int[16]))));
        assertPackagingRejected("forced-priority", "s2",
                Map.of("playable:sonic:1", forcedPriority), "ASSET_FORMAT_INVALID");

        // 9. Oversized VDP piece (>4 tiles wide) rejected.
        Pattern[] fiveTiles = new Pattern[] {p, p, p, p, p};
        byte[] oversizedPiece = BakedSheetWriter.write(new BakedSheetReader.BakedSheet(
                fiveTiles,
                List.of(new BakedSheetReader.Frame(0, new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 5, 1, 0, false, false, 0, false))))),
                Optional.of(new BakedSheetReader.Palette(0, new int[16]))));
        assertPackagingRejected("oversized-piece", "s2",
                Map.of("playable:sonic:1", oversizedPiece), "ASSET_FORMAT_INVALID");

        // 10. Exceeding 64-tile pose budget rejected.
        Pattern[] sixtyFiveTiles = new Pattern[65];
        java.util.Arrays.fill(sixtyFiveTiles, p);
        byte[] tooManyTiles = BakedSheetWriter.write(new BakedSheetReader.BakedSheet(
                sixtyFiveTiles,
                List.of(new BakedSheetReader.Frame(0, new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 4, 4, 0, false, false, 0, false),
                        new SpriteMappingPiece(32, 0, 4, 4, 16, false, false, 0, false),
                        new SpriteMappingPiece(0, 32, 4, 4, 32, false, false, 0, false),
                        new SpriteMappingPiece(32, 32, 4, 4, 48, false, false, 0, false),
                        new SpriteMappingPiece(64, 0, 1, 1, 64, false, false, 0, false))))),
                Optional.of(new BakedSheetReader.Palette(0, new int[16]))));
        assertPackagingRejected("too-many-tiles", "s2",
                Map.of("playable:sonic:1", tooManyTiles), "ASSET_FORMAT_INVALID");

        // Stage-specific art may have a shorter pose table than the game's full domain.
        var pose = PlayableSkinValidation.validateAndNormalize(BakedSheetReader.read(validPose));
        var absentKey = new PlayableArtOverrideKey("sonic", 10);
        var stock = syntheticStockArt();
        assertSame(stock, PlayableArtOverlay.of(Map.of(absentKey, pose)).apply("sonic", stock));
        var partial = PlayableArtOverlay.of(Map.of(absentKey, pose, new PlayableArtOverrideKey("sonic", 1), pose));
        var mixed = partial.apply("sonic", stock);
        assertTrue(mixed.artTiles().length > stock.artTiles().length);
        assertSame(stock.mappingFrames().get(0), mixed.mappingFrames().get(0));
    }

    @Test
    void sdkHelperListsStockDomainsAndGeneratesCleanOriginalTemplate() throws Exception {
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        int exit = PlayableSkinTool.run(new String[] {"poses", "--game", "s3k"}, new PrintStream(stdout));
        assertEquals(0, exit);
        String text = stdout.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("sonic: frames 0..250"), text);
        assertTrue(text.contains("tails: frames 0..250"), text);
        assertTrue(text.contains("knuckles: frames 0..250"), text);

        // Invalid game returns exit code 1.
        ByteArrayOutputStream badOut = new ByteArrayOutputStream();
        assertEquals(1, PlayableSkinTool.run(new String[] {"poses", "--game", "unknown"}, new PrintStream(badOut)));
        assertTrue(badOut.toString(StandardCharsets.UTF_8).contains("PLAYABLE_SKIN_INPUT_INVALID"));

        // Verify domain metadata across all stock games has no hardcoded mismatches.
        assertEquals(List.of("sonic"), PlayableSkinDomain.forBaseGame("s1").characters());
        assertEquals(List.of("sonic", "tails"), PlayableSkinDomain.forBaseGame("s2").characters());
        assertEquals(List.of("knuckles", "sonic", "tails"), PlayableSkinDomain.forBaseGame("s3k").characters());
        assertEquals(List.of("sonic"), PlayableSkinDomain.forBaseGame("scd").characters());

        // Exercise template writer directly via a stock SpriteArtSet: blank PNG must have zero stock pixels
        // and must convert cleanly through ArtConverter + PlayableSkinValidation.
        Path templateDir = temp.resolve("template-out");
        Palette stockPalette = new Palette();
        stockPalette.getColor(2).fromSegaFormat(0x0C22);
        stockPalette.getColor(5).fromSegaFormat(0x0EEE);
        PlayableSkinTool.TemplateResult result = PlayableSkinTool.writeTemplate(
                "s2", new PlayableArtOverrideKey("sonic", 1), syntheticStockArt(), stockPalette, templateDir, true);
        assertTrue(Files.isRegularFile(result.imagePath()));
        assertTrue(Files.isRegularFile(result.sheetPath()));
        assertTrue(Files.isRegularFile(result.referencePath()));

        PixelImage blank = PngCodec.decode(Files.readAllBytes(result.imagePath()));
        int bgColor = blank.getRGB(0, 0);
        for (int y = 0; y < blank.getHeight(); y++) {
            for (int x = 0; x < blank.getWidth(); x++) {
                assertEquals(bgColor, blank.getRGB(x, y), "blank template canvas must contain zero ROM pixels");
            }
        }
        Path baked = temp.resolve("template-converted.ggfs");
        new ArtConverter().convert(result.imagePath(), result.sheetPath(), baked);
        PlayableSkinValidation.validateSheet(BakedSheetReader.read(Files.readAllBytes(baked)));

        // No-clobber: re-running into the same directory refuses to overwrite creator files.
        assertThrows(IOException.class, () -> PlayableSkinTool.writeTemplate(
                "s2", new PlayableArtOverrideKey("sonic", 1), syntheticStockArt(), stockPalette, templateDir, false));
    }

    private void assertPackagingRejected(String id, String baseGame, Map<String, byte[]> entries,
                                         String expectedCode) throws Exception {
        Path src = Files.createDirectory(temp.resolve("reject-" + id));
        Files.createDirectories(src.resolve("META-INF"));
        Files.createDirectories(src.resolve("art"));
        Map<String, String> overrides = new java.util.LinkedHashMap<>();
        int index = 0;
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String assetPath = "art/pose-" + (index++) + ".ggfs";
            Files.write(src.resolve(assetPath), entry.getValue());
            overrides.put(entry.getKey(), assetPath);
        }
        Files.writeString(src.resolve("META-INF/openggf-mod.yaml"),
                manifestYaml(id, baseGame, overrides, null), StandardCharsets.UTF_8);
        assertRejected(src, expectedCode);
    }

    private void assertRejected(Path project, String expectedCode) {
        Path jar = temp.resolve(project.getFileName() + ".jar");
        var bytes = new java.io.ByteArrayOutputStream();
        int exit = com.openggf.tools.modsdk.GgfModCli.run(new String[]{"package", "--input",
                project.toString(), "--out", jar.toString(), "--warnings", "error"},
                new java.io.PrintStream(bytes, true, StandardCharsets.UTF_8));
        String diagnostic = bytes.toString(StandardCharsets.UTF_8);
        assertEquals(1, exit, diagnostic);
        assertTrue(diagnostic.contains(expectedCode), diagnostic);
        assertFalse(Files.exists(jar));
    }

    private Path packageSkinMod(Path outJar, String id, String baseGame, Map<String, byte[]> poseBytes,
                                String extraYaml) throws Exception {
        Path src = Files.createDirectory(temp.resolve("src-" + id));
        Files.createDirectories(src.resolve("META-INF"));
        Files.createDirectories(src.resolve("art"));
        Map<String, String> overrides = new java.util.LinkedHashMap<>();
        int index = 0;
        for (Map.Entry<String, byte[]> entry : poseBytes.entrySet()) {
            String path = "art/pose-" + (index++) + ".ggfs";
            Files.write(src.resolve(path), entry.getValue());
            overrides.put(entry.getKey(), path);
        }
        Files.writeString(src.resolve("META-INF/openggf-mod.yaml"),
                manifestYaml(id, baseGame, overrides, extraYaml), StandardCharsets.UTF_8);
        ModJarValidator.Report report = JarPackager.packageDirectoryWithReport(src, outJar, true);
        assertTrue(report.valid(), report.findings()::toString);
        return outJar;
    }

    private byte[] bakeCreatorPose(Path workDir, int width, int height, int xOffset, int yOffset,
                                   int topLeftPaletteIdx, int bottomRightPaletteIdx) throws Exception {
        Files.createDirectories(workDir);
        PixelImage image = PixelImage.blank(width, height);
        int bg = 0xFF000000 | Integer.parseInt(GENESIS_PALETTE.get(0).substring(1), 16);
        int tl = 0xFF000000 | Integer.parseInt(GENESIS_PALETTE.get(topLeftPaletteIdx).substring(1), 16);
        int br = 0xFF000000 | Integer.parseInt(GENESIS_PALETTE.get(bottomRightPaletteIdx).substring(1), 16);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, bg);
            }
        }
        image.setRGB(0, 0, tl);
        image.setRGB(width - 1, height - 1, br);
        Path png = workDir.resolve("pose.png");
        PngCodec.write(png, image);
        StringBuilder yaml = new StringBuilder();
        yaml.append("formatVersion: 1\npaletteLine: 0\npalette:\n");
        for (String hex : GENESIS_PALETTE) {
            yaml.append("  - \"").append(hex).append("\"\n");
        }
        yaml.append("frames:\n  - delay: 0\n    pieces:\n");
        yaml.append("      - sourceX: 0\n        sourceY: 0\n");
        yaml.append("        widthPixels: ").append(width).append("\n        heightPixels: ").append(height).append('\n');
        yaml.append("        xOffset: ").append(xOffset).append("\n        yOffset: ").append(yOffset).append('\n');
        yaml.append("        hFlip: false\n        vFlip: false\n        paletteIndex: 0\n        priority: false\n");
        Path sheetYaml = workDir.resolve("pose.yaml");
        Files.writeString(sheetYaml, yaml.toString(), StandardCharsets.UTF_8);
        Path ggfs = workDir.resolve("pose.ggfs");
        new ArtConverter().convert(png, sheetYaml, ggfs);
        return Files.readAllBytes(ggfs);
    }

    @Test
    void skinPackBakesOnlyDeclaredPaintingsAndLeavesTheWorkspaceAlone() throws Exception {
        Path work = skinWorkspace();
        Path old = Files.writeString(work.resolve("pack/art/pose-1.ggfs"), "stale conversion");
        Files.writeString(work.resolve("pack/Something.class"), "never include this");
        Files.writeString(work.resolve("pack/pose-1-reference.png"), "private");
        Files.writeString(work.resolve("pose-3.png"), "work in progress");
        Path first = temp.resolve("first.jar");
        assertTrue(pack(work, first, 0).contains("2 poses"));
        try (var jar = new java.util.zip.ZipFile(first.toFile())) {
            assertEquals(List.of("META-INF/openggf-mod.yaml", "art/pose-1.ggfs", "art/pose-2.ggfs"),
                    jar.stream().map(java.util.zip.ZipEntry::getName).sorted().toList());
            for (int frame : List.of(1, 2)) {
                var entry = jar.getEntry("art/pose-" + frame + ".ggfs");
                try (var input = jar.getInputStream(entry)) {
                    Pattern pose = BakedSheetReader.read(input.readAllBytes()).patterns()[0];
                    assertEquals(5, pose.getPixel(frame, 0));
                    assertEquals(0, pose.getPixel(0, 0));
                }
            }
        }
        Path second = temp.resolve("second.jar");
        pack(work, second, 0);
        assertEquals(-1L, Files.mismatch(first, second));
        assertTrue(pack(work, first, 1).contains("already exists"));
        assertEquals(-1L, Files.mismatch(first, second));
        assertEquals("stale conversion", Files.readString(old));
        assertFalse(Files.exists(work.resolve("pack/art/pose-2.ggfs")));
    }

    @Test
    void aBlankOrMissingSecondPoseDoesNotPublishHalfASkin() throws Exception {
        Path work = skinWorkspace();
        Path png = work.resolve("pose-2.png");
        var image = PngCodec.decode(Files.readAllBytes(png));
        image.setRGB(2, 0, image.getRGB(0, 0));
        PngCodec.write(png, image);
        Path output = temp.resolve("skin.jar");
        assertTrue(pack(work, output, 1).contains("pose-2: Blank pose"));
        assertFalse(Files.exists(output));
        Files.delete(png);
        assertTrue(pack(work, output, 1).contains("pose-2.png"));
        assertFalse(Files.exists(output));
        assertFalse(Files.exists(work.resolve("pack/art/pose-1.ggfs")));
    }

    @Test
    void aSkinCannotRenameAReferenceOrSilentlyReuseAnotherCharactersCanvas() throws Exception {
        Path work = skinWorkspace();
        Path manifest = work.resolve("pack/META-INF/openggf-mod.yaml");
        Path output = temp.resolve("other.jar");
        Files.writeString(manifest, manifestYaml("ambiguous", "s2", Map.of(
                "playable:sonic:1", "art/pose-1.ggfs", "playable:tails:1", "art/pose-1.ggfs"), null));
        assertTrue(pack(work, output, 1).contains("Only one character"));
        Files.writeString(manifest, manifestYaml("misnamed", "s2", Map.of(
                "playable:sonic:1", "art/pose-1-reference.ggfs"), null));
        assertTrue(pack(work, output, 1).contains("must map to art/pose-1.ggfs"));
        assertFalse(Files.exists(output));
    }

    private Path skinWorkspace() throws IOException {
        Path work = temp.resolve("my new poses");
        var palette = new Palette();
        palette.getColor(5).fromSegaFormat(0x0EEE);
        for (int frame : List.of(1, 2)) {
            var pose = PlayableSkinTool.writeTemplate("s2", new PlayableArtOverrideKey("sonic", frame),
                    syntheticStockArt(), palette, work, true);
            var image = PngCodec.decode(Files.readAllBytes(pose.imagePath()));
            image.setRGB(frame, 0, 0xFFFFFFFF);
            PngCodec.write(pose.imagePath(), image);
        }
        Files.createDirectories(work.resolve("pack/art"));
        Files.createDirectories(work.resolve("pack/META-INF"));
        Files.writeString(work.resolve("pack/META-INF/openggf-mod.yaml"), manifestYaml("my-skin", "s2",
                Map.of("playable:sonic:1", "art/pose-1.ggfs", "playable:sonic:2", "art/pose-2.ggfs"), null));
        return work;
    }

    private static String pack(Path work, Path jar, int expect) {
        var output = new ByteArrayOutputStream();
        int exit = GgfModCli.run(new String[]{"skin", "pack", "--input", work.toString(), "--out", jar.toString()},
                new PrintStream(output));
        assertEquals(expect, exit, output::toString);
        return output.toString(StandardCharsets.UTF_8);
    }

    private static String manifestYaml(String id, String baseGame, Map<String, String> artOverrides,
                                       String extraYaml) {
        StringBuilder sb = new StringBuilder();
        sb.append("formatVersion: 1\n");
        sb.append("id: ").append(id).append('\n');
        sb.append("name: ").append(id).append('\n');
        sb.append("version: 1.0.0\n");
        sb.append("authors: [OpenGGF Tests]\n");
        sb.append("description: Data-only sparse playable skin fixture.\n");
        sb.append("engineApiRange: \"").append(CURRENT_API_RANGE).append("\"\n");
        sb.append("type: patch\n");
        sb.append("baseGame: ").append(baseGame).append('\n');
        sb.append("dependencies: []\n");
        sb.append("audioOverrides: {}\n");
        sb.append("artOverrides:\n");
        artOverrides.forEach((key, value) -> sb.append("  \"").append(key).append("\": \"").append(value.replace("\\", "\\\\")).append("\"\n"));
        if (extraYaml != null) {
            sb.append(extraYaml);
        }
        return sb.toString();
    }

    private static ModCatalog loadCatalog(Path modsRoot, List<ModState.Entry> entries) {
        Path normalized = modsRoot.toAbsolutePath().normalize();
        List<ModCatalogEntry> scanned = new DefaultModRepositoryScanner().scan(normalized);
        ModCatalogValidator.ValidationResult validated = new ModCatalogValidator(
                normalized, ModInputLimits.production(), StockMusicDomains::containsSupported).validate(scanned);
        return new EffectiveCatalogBuilder().build(validated.entries(),
                new ModState(ModState.CURRENT_FORMAT_VERSION, entries));
    }

    private static SpriteArtSet syntheticStockArt() {
        Pattern frame1Tile = solidPattern((byte) 4);
        Pattern frame2Tile = solidPattern((byte) 5);
        SpriteMappingFrame empty = new SpriteMappingFrame(List.of());
        SpriteMappingFrame f1 = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0, false)));
        SpriteMappingFrame f2 = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0, false)));
        return new SpriteArtSet(
                new Pattern[] {frame1Tile, frame2Tile},
                List.of(empty, f1, f2),
                List.of(
                        new SpriteDplcFrame(List.of()),
                        new SpriteDplcFrame(List.of(new TileLoadRequest(0, 1, 0))),
                        new SpriteDplcFrame(List.of(new TileLoadRequest(1, 1, 0)))),
                0, 0x780, 1, 2, null, null);
    }

    private static com.openggf.graphics.SpritePresentation.Frame renderPose(
            GraphicsManager graphics, PlayerSpriteRenderer renderer, int frame,
            int originX, int originY, boolean hFlip, boolean vFlip, boolean highPriority, boolean sat) {
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            if (sat) {
                graphics.beginSpriteSatCollection();
                graphics.setCurrentSpriteHighPriority(highPriority);
            }
            renderer.drawFrame(frame, originX, originY, hFlip, vFlip);
            if (sat) {
                graphics.endSpriteSatCollectionAndReplay();
            }
        });
    }

    private static int samplePixel(com.openggf.graphics.SpritePresentation.Frame frame, int px, int py) {
        int result = 0;
        for (var tile : frame.tiles()) {
            int dx = px - (int) tile.x();
            int dy = py - (int) tile.y();
            if (dx < 0 || dx >= 8 || dy < 0 || dy >= 8) continue;
            var pattern = SpritePresentationRenderer.pattern(frame.patternVersions().get(tile.patternId()));
            int color = pattern.getPixel(tile.hFlip() ? 7 - dx : dx, tile.vFlip() ? 7 - dy : dy) & 0xF;
            if (color != 0) result = color;
        }
        return result;
    }

    private static Pattern solidPattern(byte colorIndex) {
        Pattern p = new Pattern();
        for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                p.setPixel(x, y, colorIndex);
            }
        }
        return p;
    }

    private static Pattern copyPattern(Pattern source) {
        Pattern copy = new Pattern();
        copy.copyFrom(source);
        return copy;
    }

    private static void assertPatternEquals(Pattern expected, Pattern actual) {
        for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                assertEquals(expected.getPixel(x, y), actual.getPixel(x, y), "pixel (" + x + "," + y + ")");
            }
        }
    }
}
