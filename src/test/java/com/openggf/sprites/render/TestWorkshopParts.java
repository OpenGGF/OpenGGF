package com.openggf.sprites.render;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.LookArt;
import com.openggf.game.resources.DynamicArtDecisionOwner;
import com.openggf.game.resources.DynamicArtLifecycleService;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.game.workshop.CharacterRecipe.Slot;
import com.openggf.game.workshop.WorkshopParts;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.PlayerResidentBanks.Pose;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
@Isolated
class TestWorkshopParts {
    private static SpriteArtSet load(Moves moves) throws Exception {
        try (var rom = new Rom()) {
            assertTrue(rom.open(RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath()));
            var donor = GameModuleRegistry.createStockModule(GameId.S2).getCrossGameDonorProvider();
            return donor.createPlayerArtProvider(RomByteReader.fromRom(rom))
                    .loadPlayerSpriteArt(moves.character().persisted());
        }
    }

    private static CharacterRecipe outfit(Moves moves, String hat) {
        return CharacterRecipe.create("Sky", moves).wearing(Slot.HEAD, hat).wearing(Slot.SHOES, "comet")
                .wearing(Slot.NECK, "scarf").wearing(Slot.BODY, "jacket");
    }

    @Test void everyPoseKeepsItsAdmittedPiecesAndTheSourceBank() throws Exception {
        for (var moves : List.of(Moves.SONIC, Moves.TAILS)) {
            var art = load(moves);
            var profile = PlayerHeadProfile.resolve(art);
            for (String hat : List.of("lynx", "rook")) {
                var parts = WorkshopParts.fit(art, outfit(moves, hat));
                int edited = 0;
                for (int i = 0; i < art.mappingFrames().size(); i++) {
                    var picture = parts.picture(i);
                    if (picture == null) continue;
                    edited++;
                    var output = picture.dressed();
                    assertTrue(output.tiles().length <= WorkshopParts.LIMIT);
                    var pieces = art.mappingFrames().get(i).pieces();
                    assertEquals(pieces.size(), output.mapping().pieces().size());
                    int cursor = 0;
                    for (int p = 0; p < pieces.size(); p++) {
                        var a = pieces.get(p);
                        assertEquals(new SpriteMappingPiece(a.xOffset(), a.yOffset(), a.widthTiles(), a.heightTiles(),
                                cursor, a.hFlip(), a.vFlip(), a.paletteIndex(), a.priority()), output.mapping().pieces().get(p));
                        cursor += a.widthTiles() * a.heightTiles();
                    }
                    assertEquals(cursor, output.tiles().length);
                    assertFalse(Arrays.equals(picture.original().raster().argb(), output.raster().argb()));
                }
                assertEquals(moves == Moves.SONIC ? 200 : 103, edited);
                assertSame(profile, PlayerHeadProfile.resolve(art), "Native art fingerprint changed");
                assertNull(parts.picture(moves == Moves.SONIC ? 65 : 70), "A rolled ball has no attachments");
            }
        }
    }

    @Test void rewindDuringAHeldTransferRecoversDressedPixelsAndBothFlips() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            try {
                graphics.init("shaders/shader_the_hedgehog.glsl");
                for (var moves : List.of(Moves.SONIC, Moves.TAILS)) {
                    var art = load(moves);
                    var renderer = new PlayerSpriteRenderer(art, graphics);
                    var design = outfit(moves, "rook");
                    var fitted = WorkshopParts.fit(art, design);
                    var bank = PlayerResidentBanks.dress(renderer, design);
                    try {
                        var life = new DynamicArtLifecycleService(null);
                        var owner = new DynamicArtDecisionOwner(life, moves.character().persisted(), renderer,
                                moves.character().persisted());
                        var run = new Pose(moves == Moves.SONIC ? 45 : 46, false, false);
                        var slope = new Pose(moves == Moves.SONIC ? 49 : 52, true, true);
                        owner.prepareInitialSubmission(run).run();
                        life.serviceResidentPlayerArt();
                        owner.observe(slope);
                        var pending = life.capture();
                        for (int pass = 0; pass < 2; pass++) {
                            if (pass == 1) life.restore(pending);
                            check(graphics, renderer, fitted, slope, run);
                            life.serviceResidentPlayerArt();
                            check(graphics, renderer, fitted, slope, slope);
                        }
                        // Stand, brake, look up, duck, hang, hurt, spring and powered mappings.
                        int[] poses = moves == Moves.SONIC
                                ? new int[]{1,72,11,77,82,105,91,117,181,213}
                                : new int[]{1,99,91,94,103,116,133};
                        for (int frame : poses) {
                            for (boolean mirror : List.of(false, true)) {
                                var pose = new Pose(frame, mirror, false);
                                owner.observe(pose);
                                life.serviceResidentPlayerArt();
                                check(graphics, renderer, fitted, pose, pose);
                            }
                        }
                    } finally { bank.release(); }
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    private static void check(GraphicsManager graphics, PlayerSpriteRenderer renderer,
                              WorkshopParts fitted, Pose request, Pose expected) {
        var picture = fitted.picture(expected.frame());
        var reference = picture.dressed().raster();
        int[] pixels = new int[64 * 64];
        int[] target = new int[pixels.length];
        for (int i = 0; i < reference.argb().length; i++) {
            int x = i % reference.width() - reference.originX(), y = i / reference.width() - reference.originY();
            target[(expected.vFlip() ? 31 - y : 32 + y) * 64 + (expected.hFlip() ? 31 - x : 32 + x)] =
                    reference.argb()[i] & 15;
        }
        var frame = SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            graphics.beginSpriteSatCollection();
            renderer.drawFrame(request.frame(), 160, 112, request.hFlip(), request.vFlip());
            graphics.endSpriteSatCollectionAndReplay();
        });
        for (var tile : frame.tiles()) {
            var pattern = SpritePresentationRenderer.pattern(frame.patternVersions().get(tile.patternId()));
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                int c = pattern.getPixel(tile.hFlip() ? 7 - x : x, tile.vFlip() ? 7 - y : y) & 15;
                if (c != 0) pixels[((int) tile.y() - 80 + y) * 64 + (int) tile.x() - 128 + x] = c;
            }
        }
        assertArrayEquals(target, pixels, expected.toString());
        var nativeTiles = PlayerResidentBanks.capture(renderer).tiles();
        var original = picture.original();
        var live = new LookArt.Source(original.mapping(), nativeTiles, original.line());
        assertArrayEquals(original.raster().argb(), live.raster().argb(), "Draw wrote into native tiles");
    }
}
