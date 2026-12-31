package com.openggf.game.sonic3k;

import com.openggf.Engine;
import com.openggf.LevelFrameContext;
import com.openggf.LevelFrameStep;
import com.openggf.game.GameServices;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.WorldPlcLifecycleAccess;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.animation.AniPlcScriptState;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.level.resources.PlcParser;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.RgbaTextureTestReadback;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kPatternAtlasBatches {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mixedVBlankPublishesFinalPixelsOnceAndRestoresPendingAnimation(boolean unpackOffsets) throws Exception {
        var graphics = GameServices.graphics();
        graphics.initHeadless();
        var sonic = new Sonic("sonic", (short) 100, (short) 400);
        GameServices.sprites().addSprite(sonic);
        GameServices.camera().setFocusedSprite(sonic);
        GameServices.camera().setFrozen(false);
        var manager = GameServices.level();
        manager.loadZoneAndAct(Sonic3kZoneIds.ZONE_FBZ, 0);
        var level = (Sonic3kLevel) manager.getCurrentLevel();
        var services = manager.getObjectManager().getObjectServices();
        var rom = TestEnvironment.currentRom();
        var animations = (Sonic3kLevelAnimationManager) manager.getAnimatedPatternManager();
        var animator = animations.patternAnimatorForTesting();
        var plc = WorldPlcLifecycleAccess.require(manager.getWorldSession(), Sonic3kLevelTitlePlcService.class);
        plc.resetForMissingSnapshot();
        int table = Sonic3kConstants.OFFS_PLC_ADDR;
        plc.appendRaw(table + rom.read16BitAddr(table + 2 * Sonic3kPlcLoader.fbzLevelPlcIds(0)[0]));
        plc.prepareAfterLoop(PlcLifecyclePhase.ORDINARY_LEVEL);
        var entry = plc.capture().activeEntry();
        int remaining = entry.remainingPatterns();
        assertTrue(remaining > 6);
        // The second ordinary VBlank starts three tiles into this real Nemesis archive.
        int overlap = entry.destinationTile() + 3;
        byte[] archive = PlcParser.decompressEntryRaw(rom, new PlcParser.PlcEntry(
                entry.sourceAddress(), entry.destinationTile()));
        var ordinary = new Pattern();
        ordinary.fromSegaFormat(Arrays.copyOfRange(archive, 3 * 32, 4 * 32));

        // Only the second destination also receives ordinary PLC art on this VBlank.
        int dmaOnly = overlap - 1;
        var mode = TestEnvironment.activeGameplayMode();
        var context = LevelFrameContext.from(mode);
        var kosm = context.kosinskiModuleQueue();
        var cloud = Sonic3kPlcLoader.fbz2SubbossDefeatKosmEntries().getFirst();
        assertTrue(kosm.isIdle());
        assertTrue(S3kRuntimeArtCoordinator.queueGlobalPatternModule(services, cloud.sourceAddress(), dmaOnly * 32));
        stepModuleQueue(context);
        assertEquals(KosinskiModuleQueue.Phase.DECOMPRESSION_IN_PROGRESS, kosm.phase());
        byte[] pendingModule = kosm.capture().pendingModuleData();
        var module = new Pattern();
        module.fromSegaFormat(Arrays.copyOf(pendingModule, Pattern.PATTERN_SIZE_IN_ROM));
        assertFalse(Arrays.equals(pendingModule, 32, 64, archive, 3 * 32, 4 * 32),
                "Ordinary PLC must change the module's second tile");
        stepModuleQueue(context);
        assertTrue(kosm.isIdle(), "The module is queued for VBlank, not yet visible");

        try (var surface = PresentationOffscreenTestContext.openConfigured(320, 224, ENGINE_CORE)) {
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            doReturn(unpackOffsets).when(calls).supportsPixelUnpackOffsets();
            graphics.setHeadlessMode(false);
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                int atlas = graphics.getPatternAtlasTextureId();
                GL.install(calls);
                // The first batch initializes the whole texture page, even for a small PLC.
                Sonic3kPlcLoader.applyRawToLevel(Sonic3kPlcLoader.monitorSpikesSpringsPlcEntries(), level, rom);
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);
                clearInvocations(calls);

                // Adjacent allocations should reach both upload paths as a single rectangle.
                byte[] tile = new byte[32];
                tile[0] = 0x12;
                Sonic3kPlcLoader.applyPreDecompressed(List.of(
                        new Sonic3kPlcLoader.PreDecompressedEntry(1, tile),
                        new Sonic3kPlcLoader.PreDecompressedEntry(2, tile)), level);
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);
                if (unpackOffsets) {
                    verify(calls).glTexSubImage2D(eq(GL_TEXTURE_2D), eq(0), anyInt(), anyInt(),
                            eq(16), eq(8), eq(GL_RED), eq(GL_UNSIGNED_BYTE), anyLong());
                } else {
                    verify(calls).glTexSubImage2D(eq(GL_TEXTURE_2D), eq(0), anyInt(), anyInt(),
                            eq(16), eq(8), eq(GL_RED), eq(GL_UNSIGNED_BYTE), any(ByteBuffer.class));
                }

                clearInvocations(calls);
                plc.publishOrdinaryPatterns(manager, services.kosinskiModuleQueue());
                assertEquals(remaining - 3, plc.capture().activeEntry().remainingPatterns());
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);

                // Cache independent sprite copies. Refreshing the level slot alone must fail this test.
                Sonic3kPlcLoader.applyPreDecompressed(List.of(
                        new Sonic3kPlcLoader.PreDecompressedEntry(dmaOnly, tile),
                        new Sonic3kPlcLoader.PreDecompressedEntry(overlap, tile)), level);
                int animatedSprite = cacheSpriteCopy(level, 1, "animated", PatternAtlasRange.OBJECTS.endExclusive() - 3);
                int overlapSprite = cacheSpriteCopy(level, overlap, "overlap", animatedSprite + 1);
                int moduleSprite = cacheSpriteCopy(level, dmaOnly, "module", animatedSprite + 2);
                var original = new Pattern();
                original.fromSegaFormat(tile);
                var source = new Pattern();
                source.setPixel(0, 0, (byte) 7);
                for (int destination : new int[] {1, 2, dmaOnly, overlap}) {
                    animator.tickScript(new AniPlcScriptState((byte) 1, destination,
                            new int[] {0}, null, 1, new Pattern[] {source}));
                }
                assertNotEquals(source.getPixel(0, 0), module.getPixel(0, 0),
                        "Reversing the two queued writes must change the first tile");
                var before = animations.capture();
                var rewind = mode.getRewindRegistry();
                var pending = rewind.capture();
                var journal = kosm.capture();
                var inner = ByteBuffer.wrap(before.extra());
                inner.get();
                byte[] innerBytes = new byte[inner.getInt()];
                inner.get(innerBytes);
                assertArrayEquals(animator.capture().extra(), innerBytes);
                assertPixels(original, 1, 2, dmaOnly, overlap, animatedSprite, moduleSprite, overlapSprite);

                for (int pass = 0; pass < 2; pass++) {
                    if (pass == 1) {
                        rewind.restore(pending);
                        assertEquals(journal, kosm.capture());
                        assertArrayEquals(before.extra(), animations.capture().extra());
                        assertTile(original, level.getPattern(dmaOnly));
                        assertTile(original, level.getPattern(overlap));
                        assertPixels(original, 1, 2, dmaOnly, overlap, animatedSprite, moduleSprite, overlapSprite);
                    }
                    clearInvocations(calls);
                    var frame = new PlcFrameLifecycleCoordinator(plc).latchBeforeFadeUpdate();
                    assertTrue(frame.claim(PlcLifecyclePhase.ORDINARY_LEVEL));
                    // Production drains animation, then KosM, then ordinary PLC.
                    LevelFrameStep.dispatchGameVBlank(context, frame);
                    frame.prepareAfterLoop(PlcLifecyclePhase.ORDINARY_LEVEL);
                    frame.finish();
                    assertFalse(kosm.capture().appliedWrites().isEmpty());
                    assertEquals(remaining - 6, plc.capture().activeEntry().remainingPatterns());
                    verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);
                    assertTile(source, level.getPattern(1));
                    assertTile(source, level.getPattern(2));
                    assertTile(module, level.getPattern(dmaOnly));
                    assertTile(ordinary, level.getPattern(overlap));
                    assertPixels(source, 1, 2, animatedSprite);
                    assertPixels(module, dmaOnly, moduleSprite);
                    assertPixels(ordinary, overlap, overlapSprite);
                }
                assertCapsuleAnimationRefresh(level, animator);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
                graphics.initHeadless();
            }
        }
    }

    private static void assertCapsuleAnimationRefresh(Sonic3kLevel level, Sonic3kPatternAnimator animator) {
        var graphics = GameServices.graphics();
        var provider = Sonic3kObjectArtProvider.of(GameServices.level().getObjectRenderManager().getArtProvider());
        var key = Sonic3kObjectArtKeys.FBZ_EGG_CAPSULE;
        var sheet = provider.getSheet(key);
        int base = PatternAtlasRange.OBJECTS.endExclusive() - 0x500;
        provider.getRenderer(key).ensurePatternsCached(graphics, base);

        // FBZ scenery animates inside the gap between the capsule's two groups
        // of pieces. Another writer also changed a neighbouring unmapped
        // tile and the last mapped tile before this one-tile transfer.
        int scenery = 0x200;
        int index = Arrays.asList(sheet.getPatterns()).indexOf(level.getPattern(scenery));
        assertTrue(index >= 0);
        var neighbour = sheet.getPatterns()[index + 1];
        neighbour.setPixel(7, 7, (byte) (neighbour.getPixel(7, 7) ^ 0xF));
        var last = sheet.getPatterns()[sheet.getPatterns().length - 1];
        last.setPixel(0, 0, (byte) (last.getPixel(0, 0) ^ 0xF));
        var tile = new Pattern();
        tile.setPixel(0, 0, (byte) 9);
        animator.tickScript(new AniPlcScriptState((byte) 1, scenery,
                new int[] {0}, null, 1, new Pattern[] {tile}));
        animator.publishAniPlcAtVBlank();
        assertPixels(tile, scenery, base + index);
        assertPixels(neighbour, base + index + 1);
        assertPixels(last, base + sheet.getPatterns().length - 1);
    }

    private static void stepModuleQueue(LevelFrameContext context) {
        LevelFrameStep.serviceHardwarePostObjectsOnly(context);
        context.kosinskiModuleQueue().processNativeFrame();
        LevelFrameStep.serviceHardwarePreMainLoopOnly(context);
    }

    private static int cacheSpriteCopy(Sonic3kLevel level, int tile, String key, int slot) {
        var provider = Sonic3kObjectArtProvider.of(GameServices.level().getObjectRenderManager().getArtProvider());
        var art = new Sonic3kObjectArt(level);
        var frame = new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0)));
        provider.refreshLevelArtSheet(key, art.buildLevelArtSheet(tile, 0, List.of(frame), 0, 1), art);
        provider.getRenderer(key).ensurePatternsCached(GameServices.graphics(), slot);
        return slot;
    }

    private static void assertTile(Pattern expected, Pattern actual) {
        byte[] wanted = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        byte[] found = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        expected.copyInto(wanted, 0);
        actual.copyInto(found, 0);
        assertArrayEquals(wanted, found);
    }

    private static void assertPixels(Pattern expected, int... ids) {
        var atlas = GameServices.graphics().getPatternAtlas();
        for (int id : ids) {
            var entry = atlas.getEntry(id);
            assertNotNull(entry, "Missing atlas entry " + id);
            byte[] rgba = RgbaTextureTestReadback.read(atlas.getTextureId(entry.atlasIndex()),
                    entry.tileX() * 8, entry.tileY() * 8, 8, 8);
            for (int i = 0; i < 64; i++) {
                assertEquals(expected.getPixel(i % 8, i / 8), rgba[i * 4], "Atlas id " + id + ", pixel " + i);
            }
        }
    }
}
