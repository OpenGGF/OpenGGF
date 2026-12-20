package com.openggf.game.sonic3k;

import com.openggf.Engine;
import com.openggf.game.GameServices;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.WorldPlcLifecycleAccess;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.Pattern;
import com.openggf.level.animation.AniPlcScriptState;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kPatternAtlasBatches {
    @Test
    void clientMemoryFlushesOncePerPlcOrMixedVBlank() throws Exception {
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
        int remaining = plc.capture().activeEntry().remainingPatterns();
        assertTrue(remaining > 6);

        var kosm = new KosinskiModuleQueue();
        Sonic3kPlcLoader.bindRuntimePatternDmaTarget(kosm, services);
        var cloud = Sonic3kPlcLoader.fbz2SubbossDefeatKosmEntries().getFirst();
        assertTrue(kosm.enqueue(rom, cloud.sourceAddress(), cloud.destinationVramBytes()));
        kosm.processNativeFrame();

        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224, CORE_41)) {
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            doReturn(false).when(calls).supportsPixelUnpackOffsets();
            graphics.setHeadlessMode(false);
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                int atlas = graphics.getPatternAtlasTextureId();
                GL.install(calls);
                // The first batch initializes the whole texture page, even for a small PLC.
                Sonic3kPlcLoader.applyRawToLevel(Sonic3kPlcLoader.monitorSpikesSpringsPlcEntries(), level, rom);
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);
                clearInvocations(calls);

                // Adjacent allocations should reach the client-memory path as a single rectangle.
                byte[] tile = new byte[32];
                tile[0] = 0x12;
                Sonic3kPlcLoader.applyPreDecompressed(List.of(
                        new Sonic3kPlcLoader.PreDecompressedEntry(1, tile),
                        new Sonic3kPlcLoader.PreDecompressedEntry(2, tile)), level);
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);
                verify(calls).glTexSubImage2D(eq(GL_TEXTURE_2D), eq(0), anyInt(), anyInt(),
                        eq(16), eq(8), eq(GL_RED), eq(GL_UNSIGNED_BYTE), any(ByteBuffer.class));

                clearInvocations(calls);
                plc.publishOrdinaryPatterns(manager, services.kosinskiModuleQueue());
                assertEquals(remaining - 3, plc.capture().activeEntry().remainingPatterns());
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);

                var source = new Pattern();
                source.setPixel(0, 0, (byte) 7);
                for (int destination : new int[] {1, 2}) {
                    animator.tickScript(new AniPlcScriptState((byte) 1, destination,
                            new int[] {0}, null, 1, new Pattern[] {source}));
                }
                var before = animations.capture();
                var inner = ByteBuffer.wrap(before.extra());
                inner.get();
                byte[] innerBytes = new byte[inner.getInt()];
                inner.get(innerBytes);
                assertArrayEquals(animator.capture().extra(), innerBytes);

                clearInvocations(calls);
                var frame = new PlcFrameLifecycleCoordinator(plc).latchBeforeFadeUpdate();
                assertTrue(frame.claim(PlcLifecyclePhase.ORDINARY_LEVEL));
                assertTrue(frame.dispatchGameVBlank(() -> {
                    kosm.processNativeFrame();
                    animator.publishAniPlcAtVBlank();
                }, manager, services.kosinskiModuleQueue()));
                frame.prepareAfterLoop(PlcLifecyclePhase.ORDINARY_LEVEL);
                frame.finish();
                assertFalse(kosm.capture().appliedWrites().isEmpty());
                assertEquals(7, level.getPattern(1).getPixel(0, 0));
                assertEquals(7, level.getPattern(2).getPixel(0, 0));
                assertEquals(remaining - 6, plc.capture().activeEntry().remainingPatterns());
                verify(calls).glBindTexture(GL_TEXTURE_2D, atlas);
                animations.restore(before);
                assertArrayEquals(before.extra(), animations.capture().extra());
                assertEquals(1, level.getPattern(1).getPixel(0, 0));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
                graphics.initHeadless();
            }
        }
    }
}
