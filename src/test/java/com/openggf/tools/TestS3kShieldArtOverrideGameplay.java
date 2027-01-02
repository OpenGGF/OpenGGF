package com.openggf.tools;

import com.openggf.StockMusicDomains;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ShieldType;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRomResolver;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.SszEndingIslandMask;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RgbaImage;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Pattern;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModApiFixtures;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModState;
import com.openggf.mods.code.EffectiveCatalogPatchEnablement;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.modsdk.BakedSheetWriter;
import com.openggf.tools.modsdk.JarPackager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A data-only pack's shield sheets, enabled as the launcher enables them, in a running level. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kShieldArtOverrideGameplay {
    /** The replacement is a solid block well above the player, where no ROM shield frame reaches. */
    private static final int SHIELD_BLOCK_Y = -72;
    private static final int SPLASH_BLOCK_Y = -40;
    private static final int BLOCK_TILES = 16;
    private static final int COLOUR = 6;

    @TempDir Path directory;
    private EffectiveModCatalog catalog;
    private int cameraX;
    private int cameraY;

    @Test
    void skySanctuaryEndingRebindsTheIslandMaskUnderAnArtPack() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "knuckles", "", "off", null, null, null);
        try (ModRuntime runtime = reskin(); var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> launch(runtime, module));
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SSZ, 1, settings);
            var art = GameServices.module().getObjectArtProvider();
            assertTrue(art instanceof ObjectArtOverlayProvider);
            SszEndingIslandMask.fillTiles(GameServices.level().getObjectManager().getObjectServices());
            // loc_58B20 (sonic3k.asm:117846-117859) fills the island mask with colour 6.
            var patterns = art.getSheet(Sonic3kObjectArtKeys.SSZ_ENDING_ISLAND_MASK).getPatterns();
            assertEquals(16, patterns.length);
            for (var tile : patterns) assertEquals(6, tile.getPixel(0, 0));
        }
    }

    @Test
    void replacementShieldsShowForSonicAndTailsAndOutliveArtLoadedDuringTheAct() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off",
                null, null, null, null, false, false);
        try (ModRuntime runtime = reskin(); var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> launch(runtime, module));
            // LBZ1 also opens with the surface splash, another streamed effect a pack can replace.
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_LBZ, 0, settings);
            assertTrue(GameServices.module().getObjectArtProvider() instanceof ObjectArtOverlayProvider,
                    "the pack is installed");
            var sonic = session.player();
            var tails = GameServices.sprites().getSidekicks().getFirst();

            for (int frame = 0; frame < 300 && !sonic.getSpindashDustController().isSurfaceSplashActive(); frame++) {
                session.step(null);
            }
            assertTrue(sonic.getSpindashDustController().isSurfaceSplashActive(), "Sonic left the ground");
            // Obj_LevelIntro_PlayerLaunchFromGround pins the splash to the surface at $05C0.
            var missing = new ArrayList<String>();
            show(session);
            if (!blockShownAt(session, sonic.getCentreX(), 0x5C0 + SPLASH_BLOCK_Y)) missing.add("surface splash");

            for (int frame = 0; frame < 180; frame++) session.step(null);
            show(session);
            // Control: this scene shows no solid block of its own there.
            assertFalse(blockShownOver(session, sonic), "nothing to replace yet");

            for (AbstractPlayableSprite holder : List.of(tails, sonic)) {
                checkElementalShields(session, holder, "", missing);
            }
            checkInstaShield(session, sonic, "", missing);

            // A transformation loads its art straight after the act's own, where the pack's tiles sit.
            var art = Sonic3kObjectArtProvider.of(GameServices.module().getObjectArtProvider());
            int before = art.getRegularPatternCount();
            assertTrue(art.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.SUPER_TAILS_BIRDS));
            assertTrue(art.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.HYPER_SONIC_STARS));
            assertTrue(art.getRegularPatternCount() - before > BLOCK_TILES, "reaches past any one replacement sheet");
            checkElementalShields(session, sonic, " after late art", missing);
            checkInstaShield(session, sonic, " after late art", missing);
            assertEquals(List.of(), missing, "effects not showing the replacement");
        }
    }

    private void checkElementalShields(GameplayCaptureSession session, AbstractPlayableSprite holder, String when,
                                       List<String> missing) {
        for (var type : List.of(ShieldType.FIRE, ShieldType.LIGHTNING, ShieldType.BUBBLE)) {
            holder.giveShield(type);
            show(session);
            if (!blockShownOver(session, holder)) missing.add(holder.getCode() + " " + type + when);
        }
        holder.removeShield();
        show(session);
        assertFalse(blockShownOver(session, holder), "the shield is gone");
    }

    private void checkInstaShield(GameplayCaptureSession session, AbstractPlayableSprite holder, String when,
                                  List<String> missing) {
        holder.getInstaShieldObject().triggerAttack();
        show(session);
        if (!blockShownOver(session, holder)) missing.add("insta-shield" + when);
        // Let the attack script finish.
        for (int frame = 0; frame < 30; frame++) session.step(null);
    }

    /** A picture shows the sprites and scroll of the frame before the newest one. */
    private void show(GameplayCaptureSession session) {
        session.step(null);
        cameraX = GameServices.camera().getX();
        cameraY = GameServices.camera().getY();
        session.step(null);
    }

    private boolean blockShownOver(GameplayCaptureSession session, AbstractPlayableSprite holder) {
        return blockShownAt(session, holder.getCentreX(), holder.getCentreY() + SHIELD_BLOCK_Y);
    }

    private boolean blockShownAt(GameplayCaptureSession session, int worldX, int worldTop) {
        RgbaImage picture = session.render();
        int colour = PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), 0)[COLOUR];
        int left = worldX - cameraX - 16;
        int top = worldTop - cameraY;
        assertTrue(left >= 0 && left + 32 <= picture.width() && top >= 0 && top + 32 <= picture.height(),
                "the block's place is on screen: " + left + "," + top);
        for (int y = top; y < top + 32; y++) {
            for (int x = left; x < left + 32; x++) {
                if (((picture.argb(x, y) ^ colour) & 0xFFFFFF) != 0) return false;
            }
        }
        return true;
    }

    /** A data-only pack, enabled in the catalogue without code trust. */
    private ModRuntime reskin() throws Exception {
        Path source = directory.resolve("shield-reskin");
        Files.createDirectories(source.resolve("META-INF"));
        Files.createDirectories(source.resolve("art"));
        Files.writeString(source.resolve("META-INF/openggf-mod.yaml"), """
                formatVersion: 1
                id: shield-reskin
                name: Shield reskin
                version: 1.0.0
                authors: [OpenGGF]
                description: Replacement shield sheets
                engineApiRange: "%s"
                type: patch
                baseGame: s3k
                dependencies: []
                audioOverrides: {}
                artOverrides:
                  fire_shield: art/shield.ggfs
                  lightning_shield: art/shield.ggfs
                  bubble_shield: art/shield.ggfs
                  insta_shield: art/shield.ggfs
                  surface_splash: art/splash.ggfs
                """.formatted(ModApiFixtures.CURRENT_API_RANGE));
        Files.write(source.resolve("art/shield.ggfs"), block(SHIELD_BLOCK_Y));
        Files.write(source.resolve("art/splash.ggfs"), block(SPLASH_BLOCK_Y));
        Path mods = Files.createDirectories(directory.resolve("mods"));
        assertTrue(JarPackager.packageDirectoryWithReport(source, mods.resolve("reskin.jar"), true).valid());

        var scanned = new DefaultModRepositoryScanner().scan(mods);
        var validated = new ModCatalogValidator(mods, ModInputLimits.production(),
                StockMusicDomains::containsSupported).validate(scanned);
        catalog = new EffectiveCatalogBuilder().build(validated.entries(), new ModState(
                ModState.CURRENT_FORMAT_VERSION, List.of(new ModState.Entry("shield-reskin", true, 0)))).effective();
        return new ModClassLoaderFactory(getClass().getClassLoader()).create(catalog, Set.of());
    }

    private GameModule launch(ModRuntime runtime, GameModule stock) {
        return new ModuleResolutionService(List.of(), new EffectiveCatalogPatchEnablement(catalog),
                new LogicalRomResolver(() -> null), GameServices.configuration(),
                ignored -> runtime.newRegistrationPlan()).resolveForLaunch(stock,
                GameplayLaunchRequest.fromConfig(GameServices.configuration(), "s3k"),
                ModuleResolutionService.LaunchPolicy.STANDARD);
    }

    /** Every frame is the same solid 32x32 block; more frames than any of the ROM scripts reach. */
    private static byte[] block(int y) throws Exception {
        var solid = new Pattern();
        for (int row = 0; row < Pattern.PATTERN_HEIGHT; row++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) solid.setPixel(x, row, (byte) COLOUR);
        }
        var frame = new BakedSheetReader.Frame(0, new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(-16, y, 4, 4, 0, false, false, 0))));
        return BakedSheetWriter.write(new BakedSheetReader.BakedSheet(
                Collections.nCopies(BLOCK_TILES, solid).toArray(Pattern[]::new),
                Collections.nCopies(0x30, frame), Optional.empty()));
    }
}
