package com.openggf.graphics;

import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.PatternDesc;
import com.openggf.level.render.SpritePresentationRenderer;
import org.junit.jupiter.api.*;
import java.util.ArrayList;
import java.util.function.Predicate;
import static org.junit.jupiter.api.Assertions.*;

class TestSpritePresentation {
    private GraphicsManager graphics;
    @BeforeEach void setup() {
        GraphicsManager.destroyForReinit();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
    }
    @AfterEach void cleanup() { SessionManager.clear(); GraphicsManager.destroyForReinit(); }

    @Test void hasLayerFindsOnlyLayersUsedByPackedTiles() {
        Predicate<SpritePresentation.Layer> isHud = SpritePresentation.Layer::isHud;
        var desc = new PatternDesc();
        assertFalse(SpritePresentation.Frame.empty().hasLayer(layer -> true));

        var world = SpritePresentationRenderer.prepare(graphics, 0, 0,
                () -> graphics.renderPatternWithId(1, desc, 0, 0));
        assertTrue(world.hasLayer(layer -> layer == SpritePresentation.Layer.OBJECT));
        assertFalse(world.hasLayer(isHud));

        var mixed = SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            graphics.renderPatternWithId(1, desc, 0, 0);
            graphics.renderPatternWithId(2, desc, 8, 0);
            desc.setPaletteIndex(1);
            graphics.renderPatternWithId(3, desc, 16, 0);
            SpritePresentation.layer(graphics, SpritePresentation.Layer.HUD_COUNTERS);
            graphics.renderPatternWithId(4, desc, 24, 0);
        });
        assertTrue(mixed.hasLayer(layer -> layer == SpritePresentation.Layer.OBJECT));
        assertTrue(mixed.hasLayer(isHud));
        assertFalse(mixed.hasLayer(layer -> layer == SpritePresentation.Layer.HUD));
    }

    @Test void headlessPreparationCopiesMutableDescriptorsAndCameraCoordinatesWithoutDrawing() {
        PatternDesc desc = new PatternDesc();
        desc.setPaletteIndex(3); desc.setHFlip(true); desc.setPriority(true);
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 100, 200, () -> {
            SpritePresentation.layer(graphics, SpritePresentation.Layer.PLAYER);
            graphics.setUseSpritePriorityShader(true);
            graphics.setCurrentSpriteHighPriority(true);
            graphics.renderPatternWithId(9000, desc, 125, 240);
            desc.setPaletteIndex(1); desc.setHFlip(false);
            SpritePresentation.layer(graphics, SpritePresentation.Layer.HUD);
            graphics.setUseSpritePriorityShader(false);
            graphics.renderPatternWithId(42, desc, 108, 208);
        });
        assertEquals(2, frame.tiles().size());
        var player = frame.tiles().getFirst();
        assertEquals(9000, player.patternId()); assertEquals(3, player.palette());
        assertTrue(player.hFlip()); assertTrue(player.priority());
        assertEquals(25, player.x()); assertEquals(40, player.y());
        assertEquals(SpritePresentation.Layer.HUD, frame.tiles().getLast().layer());
        assertEquals(8, frame.tiles().getLast().x());
        assertTrue(graphics.commands.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> frame.tiles().clear());
    }

    @Test void replayFiltersPublishedLayersAndKeepsScreenPositionsWithAnotherCamera() {
        PatternDesc desc = new PatternDesc();
        var original = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 100, 200, () -> {
            SpritePresentation.layer(graphics, SpritePresentation.Layer.OBJECT);
            graphics.renderPatternWithId(3, desc, 132, 216);
            SpritePresentation.layer(graphics, SpritePresentation.Layer.HUD);
            graphics.renderPatternWithId(4, desc, 108, 208);
        });
        var replay = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 900, 700,
                () -> com.openggf.level.render.SpritePresentationRenderer.draw(graphics, original, 900, 700,
                        layer -> layer == SpritePresentation.Layer.OBJECT));
        assertEquals(1, replay.tiles().size());
        assertEquals(32, replay.tiles().getFirst().x());
        assertEquals(16, replay.tiles().getFirst().y());
        assertEquals(3, replay.tiles().getFirst().patternId());
    }

    @Test void failedProducerCannotLeaveCaptureModeOrAlterTheLastImmutableFrame() {
        var input = new ArrayList<SpritePresentation.Tile>();
        var immutable = new SpritePresentation.Frame(input);
        input.add(new SpritePresentation.Tile(SpritePresentation.Layer.OBJECT, 1, 0,
                false, false, false, 0, 0, 8, 8, false, 15, false, 1));
        assertThrows(IllegalArgumentException.class, () -> com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            throw new IllegalArgumentException("producer failed");
        }));
        assertNull(graphics.spritePresentationBuilder);
        assertTrue(immutable.tiles().isEmpty());
    }

    @Test void satCollectionRetainsPriorityAndLayerBeforeItsTransientScratchIsCleared() {
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            graphics.beginSpriteSatCollection();
            graphics.setCurrentSpriteSatBucket(2);
            SpritePresentation.layer(graphics, SpritePresentation.Layer.PLAYER);
            graphics.submitSpriteSatPiece(new com.openggf.level.render.SpritePieceRenderer.PreparedPiece(
                    10, 20, 1, 1, 3, 3, 2, false, false, true, false,
                    SpriteMaskReplayRole.NORMAL, 0, 1, 0, 1, "player"));
            graphics.endSpriteSatCollectionAndReplay();
        });
        assertEquals(1, frame.tiles().size());
        assertTrue(frame.tiles().getFirst().priority());
        assertEquals(SpritePresentation.Layer.PLAYER, frame.tiles().getFirst().layer());
        assertFalse(graphics.isSpriteSatCollectionActive());
        assertTrue(graphics.commands.isEmpty());
    }

    @Test void injectedHeadReplayReceivesNativeAdmissionAndFaultsCannotLeaveSatCollectionActive() {
        var mask = new SpritePresentation.HeadMask(0, 4, java.util.Set.of(0),
                java.util.List.of(new SpritePresentation.MaskPoint(0, 0),
                        new SpritePresentation.MaskPoint(8, 0), new SpritePresentation.MaskPoint(8, 4)));
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        SpritePresentation.HeadSatReplay replay = (host, entries, emitter) -> {
            assertSame(graphics, host);
            assertFalse(host.isSpriteSatCollectionActive(), "native admission finishes before the adapter runs");
            assertEquals(1, entries.size());
            assertEquals(3, entries.getFirst().piece().firstPatternIndex());
            assertEquals("sonic", entries.getFirst().presentationSubject().id());
            calls.incrementAndGet();
            throw new IllegalStateException("adapter failed");
        };
        var head = new SpritePresentation.HeadTransform(mask, 0, 10, 20, false, false,
                150, PatternAtlasRange.PLAYER_PRESENTATION.base(), java.util.Map.of(), replay);
        graphics.beginSpriteSatCollection();
        SpritePresentation.withSubject(graphics,
                new SpritePresentation.Subject("sonic", SpritePresentation.Part.BODY, false, 150, head),
                () -> graphics.submitSpriteSatPiece(new com.openggf.level.render.SpritePieceRenderer.PreparedPiece(
                        10, 20, 1, 1, 3, 3, 2, false, false, true, false,
                        SpriteMaskReplayRole.NORMAL, 0, 1, 0, 1, "player")));
        assertThrows(IllegalStateException.class, graphics::endSpriteSatCollectionAndReplay);
        assertEquals(1, calls.get());
        assertFalse(graphics.isSpriteSatCollectionActive());
        graphics.beginSpriteSatCollection();
        graphics.endSpriteSatCollectionAndReplay();
        assertEquals(1, calls.get(), "failed replay cannot survive into another native table");
    }

    @Test void mutableDplcBanksCannotChangeAnAlreadyPreparedPresentation() {
        var pattern = new com.openggf.level.Pattern();
        pattern.setPixel(2, 3, (byte) 7);
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            com.openggf.level.render.SpritePresentationRenderer.bindPatternBank(graphics, 9000, new com.openggf.level.Pattern[]{pattern});
            graphics.renderPatternWithId(9000, new PatternDesc(), 0, 0);
        });
        pattern.setPixel(2, 3, (byte) 12);
        assertEquals(7, com.openggf.level.render.SpritePresentationRenderer.pattern(frame.patternVersions().get(9000)).getPixel(2, 3));
        var second = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            com.openggf.level.render.SpritePresentationRenderer.bindPatternBank(graphics, 9000, new com.openggf.level.Pattern[]{pattern});
            graphics.renderPatternWithId(9000, new PatternDesc(), 0, 0);
        });
        assertEquals(12, com.openggf.level.render.SpritePresentationRenderer.pattern(second.patternVersions().get(9000)).getPixel(2, 3));
        assertNotEquals(frame.patternVersions(), second.patternVersions());
    }

    @Test void packedViewsAndRetainedColumnsSurviveScratchReuse() {
        var first = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 100, 200, () -> {
            // Exercise rehashing, sorting and the wide-id branch of the referenced-pattern filter.
            for (int id = 100; id > 0; id--) SpritePresentation.bindPatternVersion(graphics, id, id, 2, 3, 4);
            SpritePresentation.bindPatternVersion(graphics, Integer.MIN_VALUE, 5, 6, 7, 8);
            graphics.renderPatternWithId(82, new PatternDesc(), 125, 240);
            graphics.renderPatternRowsWithId(Integer.MIN_VALUE, new PatternDesc(), 0,
                    false, false, false, 110, 210, 1, 7);
        });
        var expected = new SpritePresentation.Frame(java.util.List.copyOf(first.tiles()), first.primitives(),
                java.util.Map.copyOf(first.patternVersions()));
        assertEquals(java.util.Map.of(82, new SpritePresentation.PatternVersion(82, 2, 3, 4),
                Integer.MIN_VALUE, new SpritePresentation.PatternVersion(5, 6, 7, 8)), expected.patternVersions());
        assertEquals(1, first.tile(1).rowStart());
        assertEquals(7, first.tile(1).rowEnd());
        assertInstanceOf(java.util.RandomAccess.class, first.tiles());
        assertNotSame(first.tile(0), first.tile(0));
        assertThrows(UnsupportedOperationException.class, () -> first.tiles().set(0, first.tile(1)));
        assertThrows(UnsupportedOperationException.class, () -> first.patternVersions().clear());

        var scratch = graphics.spritePresentationScratch;
        com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            SpritePresentation.bindPatternVersion(graphics, 82, 9, 8, 7, 6);
            graphics.renderPatternWithId(82, new PatternDesc(), 1, 2);
        });
        assertSame(scratch, graphics.spritePresentationScratch);
        assertEquals(expected, first);
        assertEquals(expected.hashCode(), first.hashCode());
        assertEquals(expected.tiles(), first.tiles());
        assertEquals(expected.patternVersions(), first.patternVersions());
        assertSame(SpritePresentation.Frame.empty(), SpritePresentation.Frame.empty());
        var emptyPublication = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {});
        assertEquals(SpritePresentation.Frame.empty(), emptyPublication);
        assertNotSame(SpritePresentation.Frame.empty(), emptyPublication);
    }

    @Test void equalLivePreparationsShareImmutableColumnsWithoutAliasingChanges() {
        Runnable stable = () -> {
            SpritePresentation.bindPatternVersion(graphics, 7, 1, 2, 3, 4);
            graphics.renderPatternWithId(7, new PatternDesc(), 10, 20);
            graphics.renderPatternWithId(8, new PatternDesc(), 18, 20);
        };
        var first = SpritePresentationRenderer.prepare(graphics, 0, 0, stable);
        var hud = SpritePresentationRenderer.prepare(graphics, 0, 0,
                () -> graphics.renderPatternWithId(3, new PatternDesc(), 1, 1));
        var second = SpritePresentationRenderer.prepare(graphics, 0, 0, stable);
        assertEquals(first, second);
        assertTrue(first.sharesStorageWith(second), "an interleaved producer does not defeat column reuse");
        var expected = new SpritePresentation.Frame(java.util.List.copyOf(first.tiles()), first.primitives(),
                java.util.Map.copyOf(first.patternVersions()));
        var moved = SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            SpritePresentation.bindPatternVersion(graphics, 7, 1, 2, 3, 4);
            graphics.renderPatternWithId(7, new PatternDesc(), 11, 20);
            graphics.renderPatternWithId(8, new PatternDesc(), 18, 20);
        });
        assertNotEquals(first, moved);
        assertFalse(first.sharesStorageWith(moved));
        assertEquals(expected, first, "a later preparation never rewrites a published column");
        assertEquals(expected, second);
        assertNotEquals(hud, first);
    }

    @Test void unusedDplcTailDoesNotBecomeDisplayedOrRewindState() {
        var used = new com.openggf.level.Pattern();
        var unused = new com.openggf.level.Pattern();
        Runnable produce = () -> {
            com.openggf.level.render.SpritePresentationRenderer.bindPatternBank(graphics, 9000, new com.openggf.level.Pattern[]{used, unused});
            graphics.renderPatternWithId(9000, new PatternDesc(), 0, 0);
        };
        var before = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, produce);
        unused.setPixel(0, 0, (byte) 12);
        var after = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, produce);
        assertEquals(java.util.Set.of(9000), before.patternVersions().keySet());
        assertEquals(before, after, "unreferenced animation history cannot change the displayed frame");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false, false", "false, true", "true, false", "true, true"})
    @com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_3K)
    void tailsRollingTailKeepsItsRomArtAfterWalking(boolean sidekick, boolean sat) throws Exception {
        var loader = new com.openggf.game.sonic3k.Sonic3kPlayerArt(
                com.openggf.data.RomByteReader.fromRom(com.openggf.tests.TestEnvironment.currentRom()));
        var bodyArt = loader.loadTails();
        if (sidekick) {
            bodyArt = new com.openggf.sprites.art.SpriteArtSet(bodyArt.artTiles(), bodyArt.mappingFrames(),
                    bodyArt.dplcFrames(), bodyArt.paletteIndex(), 0x10000, bodyArt.frameDelay(),
                    bodyArt.bankSize(), bodyArt.animationProfile(), bodyArt.animationSet());
        }
        var tailArt = loader.loadTailsTail();
        var body = new com.openggf.sprites.render.PlayerSpriteRenderer(bodyArt, graphics);
        var tail = new com.openggf.sprites.render.PlayerSpriteRenderer(tailArt, graphics);
        // AniTails00 frame 7 fills 18 slots, including feet at offsets 16..17.
        // AniTails02 frame $96 uses only 16; Obj_Tails_Tail frame 5 uses $6B0.
        body.drawFrame(7, 0, 0, false, false);
        var expected = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0,
                () -> tail.drawFrame(5, 64, 64, false, false));
        // Keep the comparison art inside the evaluated native raster.
        var combined = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            if (sat) graphics.beginSpriteSatCollection();
            tail.drawFrame(5, 64, 64, false, false);
            body.drawFrame(0x96, 64, 64, false, false);
            if (sat) graphics.endSpriteSatCollectionAndReplay();
        });
        assertFalse(expected.patternVersions().isEmpty());
        expected.patternVersions().forEach((id, pixels) -> assertEquals(pixels,
                combined.patternVersions().get(id), "tail ROM pixels at tile " + id));
    }

    @Test void primitiveGeometryIsRetainedWithoutKeepingAnExecutableCommand() {
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 100, 200, () -> {
            graphics.registerCommand(new GLCommand(GLCommand.CommandType.RECTI,
                    org.lwjgl.opengl.GL11.GL_QUADS, 1, 0, 0, 105, 210, 115, 220));
        });
        assertEquals(1, frame.primitives().size());
        var primitive = assertInstanceOf(GLCommand.PresentationPrimitive.class, frame.primitives().getFirst().primitive());
        assertEquals(5, primitive.x1()); assertEquals(10, primitive.y1());
        assertEquals(15, primitive.x2()); assertEquals(20, primitive.y2());
        assertTrue(graphics.commands.isEmpty());
    }

    @Test void groupedObjectVerticesRetainTheirDrawModeAndIndependentGeometry() {
        var commands = new ArrayList<GLCommand>();
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, 1, 0, 0, 105, 210, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, 1, 0, 0, 115, 220, 0, 0));
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 100, 200, () -> {
            graphics.enqueueDebugLineState();
            graphics.registerCommand(new GLCommandGroup(org.lwjgl.opengl.GL11.GL_LINES, commands));
            graphics.enqueueDefaultShaderState();
        });
        commands.clear();
        var group = assertInstanceOf(GLCommandGroup.PresentationGroup.class, frame.primitives().getFirst().primitive());
        assertEquals(org.lwjgl.opengl.GL11.GL_LINES, group.method());
        assertEquals(2, group.vertices().size());
        assertEquals(5, group.vertices().getFirst().x1());
        assertEquals(20, group.vertices().getLast().y1());
        assertTrue(graphics.commands.isEmpty());
    }

    @Test void verticalWrapIsResolvedAtPreparationRatherThanAgainstTheLaterCamera() {
        graphics.enableVerticalWrapAdjust(2048, 2000);
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(graphics, 0, 2000,
                () -> graphics.renderPatternWithId(1, new PatternDesc(), 0, 16));
        graphics.disableVerticalWrapAdjust();
        assertEquals(64, frame.tiles().getFirst().y());
    }
}
