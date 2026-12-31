package com.openggf.mods;

import com.openggf.StockMusicDomains;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableArtOverlay;
import com.openggf.game.PlayableSkinDomain;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRomResolver;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.Sonic2PlayerArt;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kPlayerArt;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.mods.code.EffectiveCatalogPatchEnablement;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.modsdk.GgfModCli;
import com.openggf.tools.modsdk.PlayableSkinTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ROM-backed proof that a data-only sparse playable skin replaces one pose on a real playable
 * through the full level/art initialization and rendering pipeline while keeping neighbouring
 * poses, physics, and disabling/restore intact.
 */
@Isolated
class TestPlayableSkinRomIntegration {
    @TempDir Path temp;

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void poseListingUsesTheSelectedCartridgeAndRejectsAMismatchedGameBeforeWriting() throws Exception {
        Path rom = RomTestUtils.ensureSonic1RomAvailable().toPath();
        var output = new ByteArrayOutputStream();
        PlayableSkinTool.listPoses("s1", rom, "sonic", new PrintStream(output));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("frames="
                + PlayableSkinDomain.forBaseGame("s1").frameCount("sonic") + " "));
        var wrongGame = assertThrows(java.io.IOException.class,
                () -> PlayableSkinTool.generateTemplate(rom, "s2", "sonic", 1, temp.resolve("wrong"), false));
        assertTrue(wrongGame.getMessage().contains("--game s2"), wrongGame::getMessage);
        assertFalse(Files.exists(temp.resolve("wrong")));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void multipleTemplatesShareOneManifestAndDoNotOverwriteEarlierDrawings() throws Exception {
        Path work = temp.resolve("poses");
        String[] args = {"skin", "template", "--rom", RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath(),
                "--game", "s2", "--char", "sonic", "--frame", "1,2", "--out-dir", work.toString(),
                "--id", "two-poses"};
        var output = new ByteArrayOutputStream();
        try (var log = new PrintStream(output)) {
            Path second = Files.createDirectories(work).resolve("pose-2.png");
            Files.writeString(second, "existing drawing");
            assertEquals(1, GgfModCli.run(args, log));
            assertEquals("existing drawing", Files.readString(second));
            assertFalse(Files.exists(work.resolve("pose-1.png")));
            Files.delete(second);
            assertEquals(0, GgfModCli.run(args, log), output::toString);
        }
        ModManifest manifest = new ModManifestParser().parse(Files.readAllBytes(
                work.resolve("pack/META-INF/openggf-mod.yaml")));
        assertEquals(2, manifest.artOverrides().size());
        for (int frame : List.of(1, 2)) {
            String stem = "pose-" + frame;
            assertEquals("art/" + stem + ".ggfs", manifest.artOverrides().get("playable:sonic:" + frame));
            assertTrue(Files.isRegularFile(work.resolve(stem + ".png")));
            assertTrue(Files.isRegularFile(work.resolve(stem + "-sheet.yaml")));
            assertFalse(Files.exists(work.resolve(stem + "-reference.png")));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void dataOnlySkinReplacesOneRealSonic2PoseKeepsNeighborAndRestoresOnDisable() throws Exception {
        File romFile = RomTestUtils.ensureSonic2RomAvailable();
        assertNotNull(romFile, "Sonic 2 ROM must be available under @RequiresRom(SONIC_2)");

        // 1. Verify PlayableSkinDomain matches actual Sonic 2 ROM frame counts.
        PlayableSkinDomain s2Domain = PlayableSkinDomain.forBaseGame("s2");
        int standingFrame;
        int neighborFrame;
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romFile.getAbsolutePath()));
            Sonic2PlayerArt playerArt = new Sonic2PlayerArt(RomByteReader.fromRom(rom));
            SpriteArtSet sonicArt = playerArt.loadSonic();
            SpriteArtSet tailsArt = playerArt.loadTails();
            assertEquals(sonicArt.mappingFrames().size(), s2Domain.frameCount("sonic"));
            assertEquals(tailsArt.mappingFrames().size(), s2Domain.frameCount("tails"));
            standingFrame = sonicArt.animationSet().getScript(5).frames().getFirst(); // Sonic2AnimationIds.WAIT = 5
            neighborFrame = sonicArt.animationSet().getScript(0).frames().getFirst(); // Sonic2AnimationIds.WALK = 0
            assertNotEquals(standingFrame, neighborFrame);
        }

        // 2. Exercise PlayableSkinTool CLI against the local ROM to derive a blank original-art template.
        ByteArrayOutputStream posesOut = new ByteArrayOutputStream();
        assertEquals(0, PlayableSkinTool.run(new String[] {
                "poses", "--game", "s2", "--rom", romFile.getAbsolutePath(), "--char", "sonic"
        }, new PrintStream(posesOut)));
        assertTrue(posesOut.toString(StandardCharsets.UTF_8).contains("WAIT"));

        Path templateDir = temp.resolve("template");
        ByteArrayOutputStream templateOut = new ByteArrayOutputStream();
        assertEquals(0, PlayableSkinTool.run(new String[] {
                "template", "--rom", romFile.getAbsolutePath(), "--game", "s2",
                "--char", "sonic", "--frame", Integer.toString(standingFrame),
                "--out-dir", templateDir.toString(), "--id", "rom-sonic-pose"
        }, new PrintStream(templateOut)));
        Path templatePng = templateDir.resolve("pose-" + standingFrame + ".png");
        Path templateYaml = templateDir.resolve("pose-" + standingFrame + "-sheet.yaml");
        assertTrue(Files.isRegularFile(templatePng));
        assertTrue(Files.isRegularFile(templateYaml));

        // 3. Paint an original solid-stripe creator mark on the blank canvas using palette entry 6 (white/shoe)
        //    so every pixel in the bounding box is distinguishable from stock Sonic standing art.
        List<String> paletteLines = Files.readAllLines(templateYaml, StandardCharsets.UTF_8).stream()
                .map(String::trim).filter(line -> line.startsWith("- \"#")).toList();
        assertEquals(16, paletteLines.size());
        int creatorRgb = 0xFF000000 | Integer.parseInt(paletteLines.get(6).substring(4, 10), 16);
        PixelImage edited = PngCodec.decode(Files.readAllBytes(templatePng));
        for (int y = 0; y < edited.getHeight(); y++) {
            for (int x = 0; x < edited.getWidth(); x++) {
                edited.setRGB(x, y, creatorRgb);
            }
        }
        PngCodec.write(templatePng, edited);

        // 4. Follow the template's one-step command and activate its data-only result below.
        Path modSrc = templateDir.resolve("pack");
        assertTrue(Files.isRegularFile(modSrc.resolve("META-INF/openggf-mod.yaml")));
        assertTrue(templateOut.toString(StandardCharsets.UTF_8).contains(
                "ggfmod skin pack --input \"" + templateDir + "\" --out rom-sonic-pose.jar"));

        Path modsRoot = Files.createDirectory(temp.resolve("mods"));
        Path skinJar = modsRoot.resolve("rom-sonic-pose.jar");
        assertEquals(0, GgfModCli.run(new String[] {"skin", "pack", "--input", templateDir.toString(),
                "--out", skinJar.toString()}, new PrintStream(templateOut)), templateOut::toString);
        assertFalse(Files.exists(modSrc.resolve("art/pose-" + standingFrame + ".ggfs")));

        // 5. Capture stock baseline rendering for standingFrame and neighborFrame on a real Sonic 2 playable.
        HeadlessTestFixture stockFixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        AbstractPlayableSprite stockSonic = stockFixture.sprite();
        SpritePresentation.Frame stockStanding = capturePose(stockSonic, standingFrame);
        short stockStartX = stockSonic.getCentreX();
        short stockStartY = stockSonic.getCentreY();
        var stockNeighbor = walkToPose(stockFixture, neighborFrame);
        TestEnvironment.resetAll();

        // 6. Activate the data-only pack with ZERO code trust and boot Sonic 2 EHZ Act 1.
        List<ModCatalogEntry> scanned = new DefaultModRepositoryScanner().scan(modsRoot);
        var validated = new ModCatalogValidator(modsRoot, ModInputLimits.production(),
                StockMusicDomains::containsSupported).validate(scanned);
        ModCatalog catalog = new EffectiveCatalogBuilder().build(validated.entries(),
                new ModState(ModState.CURRENT_FORMAT_VERSION, List.of(new ModState.Entry("rom-sonic-pose", true, 0))));
        assertEquals(List.of("rom-sonic-pose"),
                catalog.effective().orderedEnabled().stream().map(d -> d.manifest().id()).toList());

        try (ModRuntime runtime = new ModClassLoaderFactory(getClass().getClassLoader())
                .create(catalog.effective(), Set.of())) {
            ModuleResolutionService resolver = new ModuleResolutionService(
                    List.of(),
                    new EffectiveCatalogPatchEnablement(catalog.effective()),
                    new LogicalRomResolver(() -> null),
                    com.openggf.configuration.SonicConfigurationService.createStandalone(),
                    ignored -> runtime.newRegistrationPlan());
            GameModule patched = resolver.resolveForLaunch(new Sonic2GameModule(),
                    new GameplayLaunchRequest("s2", "sonic", List.of()),
                    ModuleResolutionService.LaunchPolicy.STANDARD);
            assertNotNull(patched.getGameService(PlayableArtOverlay.class));
            TestEnvironment.configureGameModuleFixture(patched);

            HeadlessTestFixture skinnedFixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
            AbstractPlayableSprite skinnedSonic = skinnedFixture.sprite();
            assertEquals(stockStartX, skinnedSonic.getCentreX(), "physics/spawn unchanged");
            assertEquals(stockStartY, skinnedSonic.getCentreY(), "physics/spawn unchanged");

            SpritePresentation.Frame skinnedStanding = capturePose(skinnedSonic, standingFrame);
            var skinnedNeighbor = walkToPose(skinnedFixture, neighborFrame);

            // Overridden pose renders creator art (every drawn pixel is palette index 6), differing from stock.
            assertFalse(skinnedStanding.tiles().isEmpty());
            assertNotEquals(tilePixelsDigest(stockStanding), tilePixelsDigest(skinnedStanding),
                    "overridden standing pose must show creator art");
            assertEquals(Set.of(6), nonZeroColorIndices(skinnedStanding),
                    "overridden pose must draw exact creator palette index 6");

            // Neighbouring unmapped pose renders byte-for-byte identical stock pixels.
            assertEquals(stockNeighbor, skinnedNeighbor,
                    "neighbouring unmapped pose must retain exact stock art");
        }

        // 7. Disable/restore: stock module draws exact stock standing pixels again.
        TestEnvironment.resetAll();
        HeadlessTestFixture restoredFixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        SpritePresentation.Frame restoredStanding = capturePose(restoredFixture.sprite(), standingFrame);
        assertEquals(tilePixelsDigest(stockStanding), tilePixelsDigest(restoredStanding),
                "disabling skin pack must restore exact stock standing pose");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void s3kSkinDomainMatchesActualRomFrameCountsForAllStockCharacters() throws Exception {
        File romFile = RomTestUtils.ensureSonic3kRomAvailable();
        assertNotNull(romFile, "S3K ROM must be available under @RequiresRom(SONIC_3K)");
        PlayableSkinDomain domain = PlayableSkinDomain.forBaseGame("s3k");
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romFile.getAbsolutePath()));
            Sonic3kPlayerArt playerArt = new Sonic3kPlayerArt(RomByteReader.fromRom(rom));
            assertEquals(playerArt.loadSonic().mappingFrames().size(), domain.frameCount("sonic"));
            assertEquals(playerArt.loadTails().mappingFrames().size(), domain.frameCount("tails"));
            assertEquals(playerArt.loadKnuckles().mappingFrames().size(), domain.frameCount("knuckles"));
        }
    }

    private record Walk(int ticks, int x, int y, String tiles) { }

    private static Walk walkToPose(HeadlessTestFixture fixture, int frame) {
        var sprite = fixture.sprite();
        // A draw request alone cannot publish new art. Drive the normal movement and bank queue.
        for (int ticks = 1; ticks <= 180; ticks++) {
            fixture.stepFrame(false, false, false, true, false);
            var bank = com.openggf.sprites.render.PlayerResidentBanks.capture(sprite.getSpriteRenderer());
            if (bank.lastFrame() == frame) {
                var pose = capturePose(sprite, frame);
                assertFalse(pose.tiles().isEmpty());
                return new Walk(ticks, sprite.getCentreX(), sprite.getCentreY(), tilePixelsDigest(pose));
            }
        }
        throw new AssertionError("Sonic never displayed walking frame " + frame);
    }

    private static SpritePresentation.Frame capturePose(AbstractPlayableSprite sprite, int frameIndex) {
        GraphicsManager graphics = GameServices.graphics();
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () ->
                sprite.getSpriteRenderer().drawFrame(frameIndex, 160, 112, false, false));
    }

    private static Set<Integer> nonZeroColorIndices(SpritePresentation.Frame frame) {
        Set<Integer> indices = new java.util.TreeSet<>();
        for (var tile : frame.tiles()) {
            Pattern pattern = SpritePresentationRenderer.pattern(frame.patternVersions().get(tile.patternId()));
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    int color = pattern.getPixel(x, y) & 0xF;
                    if (color != 0) indices.add(color);
                }
            }
        }
        return indices;
    }

    private static String tilePixelsDigest(SpritePresentation.Frame frame) {
        StringBuilder sb = new StringBuilder();
        for (var tile : frame.tiles()) {
            sb.append((int) tile.x()).append(',').append((int) tile.y()).append(',')
                    .append(tile.hFlip()).append(',').append(tile.vFlip()).append(':');
            Pattern pattern = SpritePresentationRenderer.pattern(frame.patternVersions().get(tile.patternId()));
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    sb.append(Integer.toHexString(pattern.getPixel(x, y) & 0xF));
                }
            }
            sb.append(';');
        }
        return sb.toString();
    }
}
