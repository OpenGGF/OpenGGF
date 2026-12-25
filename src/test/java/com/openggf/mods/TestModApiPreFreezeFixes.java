package com.openggf.mods;

import com.openggf.data.Rom;
import com.openggf.game.DamageCause;
import com.openggf.game.EngineOnly;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.mods.code.ModApiSignatureSurface;
import com.openggf.sprites.playable.Sonic;
import com.openggf.stageplay.runtime.TerrainRehearsal;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.SortedSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for Mod API 0.8 pre-freeze audit findings (H1, H2, H3, M1, M7). */
class TestModApiPreFreezeFixes {

    @Test
    void forcedDeathClearsShieldAndKillsPlayer() {
        Sonic sonic = new Sonic("sonic", (short) 100, (short) 100);
        sonic.giveShield(com.openggf.game.ShieldType.BASIC);
        assertTrue(sonic.hasShield());

        assertTrue(sonic.applyForcedDeath(DamageCause.NORMAL));
        assertTrue(sonic.getDead());
        assertFalse(sonic.hasShield());
    }

    @Test
    void motionOnlyHurtKnockbackIgnoresRecoveryAndDoesNotKillAtZeroRings() {
        Sonic sonic = new Sonic("sonic", (short) 100, (short) 100);
        sonic.setRingCount(0);
        sonic.setInvulnerableFrames(60);

        // Positive recovery must NOT suppress knockback.
        assertTrue(sonic.applyMotionOnlyHurtKnockback(80, DamageCause.NORMAL));
        assertFalse(sonic.getDead());
        assertTrue(sonic.isHurt());
        assertEquals(60, sonic.getInvulnerableFrames());
        assertEquals((short) 0x200, sonic.getXSpeed());
        assertEquals((short) -0x400, sonic.getYSpeed());

        // Zero recovery + zero rings + no shield must NOT kill the player.
        Sonic sonicZero = new Sonic("sonic", (short) 100, (short) 100);
        sonicZero.setRingCount(0);
        sonicZero.setInvulnerableFrames(0);
        assertTrue(sonicZero.applyMotionOnlyHurtKnockback(120, DamageCause.NORMAL));
        assertFalse(sonicZero.getDead());
        assertTrue(sonicZero.isHurt());
        assertEquals(0, sonicZero.getInvulnerableFrames());
        assertEquals((short) -0x200, sonicZero.getXSpeed());
    }

    @Test
    void terrainRehearsalRejectsInvalidDimensionsBeforeScanning() {
        // Non-null dummy args are checked only after dimension validation fails;
        // verify width >= 2048 (previously zero/negative stride infinite loop), too-small
        // probe/raster dimensions, and invalid destinations fail fast.
        Level level = org.mockito.Mockito.mock(Level.class);
        com.openggf.game.GameModule module = org.mockito.Mockito.mock(com.openggf.game.GameModule.class);
        com.openggf.sprites.art.SpriteArtSet art = org.mockito.Mockito.mock(com.openggf.sprites.art.SpriteArtSet.class);
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 1, 2049, 224, 180));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 1, 80, 224, 180));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 0, 320, 224, 180));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 129, 320, 224, 180));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 1, 320, 12, 12));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 1, 320, 224, 8));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(level, module, 0, 0, art, 0, 0, 1, 320, 224, 225));
    }

    @Test
    void closingBorrowedRomViewLeavesHostRomOperational() throws Exception {
        byte[] romBytes = new byte[64];
        romBytes[0] = 0x42;
        romBytes[1] = 0x7F;
        Rom host = Rom.fromReader(new com.openggf.data.RomByteReader(romBytes), "test-host-rom");
        assertTrue(host.isOpen());

        Rom borrowed = com.openggf.data.RomBorrowedViewAccess.borrowedView(host);
        assertEquals((byte) 0x42, borrowed.readByte(0));
        borrowed.close();
        assertFalse(borrowed.isOpen());
        assertThrows(java.io.IOException.class, () -> borrowed.readByte(0));

        // Host ROM remains open and readable after a mod closes its borrowed view.
        assertTrue(host.isOpen());
        assertEquals((byte) 0x42, host.readByte(0));
        assertEquals((byte) 0x7F, host.readByte(1));

        // LevelLoadContext also hands out an independently closable borrowed view.
        com.openggf.game.LevelLoadContext ctx = new com.openggf.game.LevelLoadContext();
        ctx.setRom(host);
        try (Rom fromCtx = ctx.getRom()) {
            assertEquals((byte) 0x42, fromCtx.readByte(0));
        }
        assertTrue(host.isOpen());
        assertEquals((byte) 0x7F, host.readByte(1));
    }

    @Test
    void detachedSectionArtBankDeepCopiesPatternsAndMappingPieceLists() {
        Pattern srcPattern = new Pattern();
        srcPattern.setPixel(0, 0, (byte) 5);
        var mutablePieces = new java.util.ArrayList<com.openggf.level.render.SpriteMappingPiece>();
        mutablePieces.add(new com.openggf.level.render.SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0));
        var srcFrame = new com.openggf.level.render.SpriteMappingFrame(mutablePieces);
        ObjectSpriteSheet liveSheet = new ObjectSpriteSheet(
                new Pattern[] { srcPattern }, List.of(srcFrame), 0, 1);

        com.openggf.game.ObjectArtProvider provider = org.mockito.Mockito.mock(com.openggf.game.ObjectArtProvider.class);
        org.mockito.Mockito.when(provider.getSheet("ring")).thenReturn(liveSheet);
        com.openggf.level.objects.ObjectRenderManager renderManager =
                org.mockito.Mockito.mock(com.openggf.level.objects.ObjectRenderManager.class);
        org.mockito.Mockito.when(renderManager.getArtProvider()).thenReturn(provider);
        com.openggf.level.objects.ObjectServices services =
                org.mockito.Mockito.mock(com.openggf.level.objects.ObjectServices.class);
        org.mockito.Mockito.when(services.renderManager()).thenReturn(renderManager);

        var resolved = com.openggf.mods.world.DetachedSectionArtBank.resolveSheets(
                services, "s2", 0, 0, java.util.Set.of("ring"));
        ObjectSpriteSheet detached = resolved.get("ring");
        assertNotEquals(liveSheet, detached);

        // Mutate live source pattern and mutable frame piece list after resolution.
        srcPattern.setPixel(0, 0, (byte) 9);
        mutablePieces.clear();

        assertEquals((byte) 5, detached.getPatterns()[0].getPixel(0, 0));
        assertEquals(1, detached.getFrame(0).pieces().size());
        assertThrows(UnsupportedOperationException.class, () -> detached.getFrame(0).pieces().clear());
    }

    @Test
    void preparedStandaloneArtMarksIncompleteOnNullOrFailedRom() {
        var incomplete = com.openggf.game.sonic3k.Sonic3kObjectArtProvider.buildStandaloneArtSheets(null, 0, 0);
        assertFalse(incomplete.complete());
        assertTrue(incomplete.sheets().isEmpty());
    }

    @Test
    void hostLifecycleMethodsAreEngineOnlyAndOmittedFromSupportedSurface() throws Exception {
        for (Method m : List.of(
                GraphicsManager.class.getMethod("cleanup"),
                GraphicsManager.class.getMethod("destroyForReinit"),
                GraphicsManager.class.getMethod("resetState"),
                GraphicsManager.class.getMethod("resetPatternAndPaletteState"),
                Rom.class.getMethod("open", String.class))) {
            assertTrue(m.isAnnotationPresent(EngineOnly.class),
                    m.getDeclaringClass().getSimpleName() + "." + m.getName() + " must be @EngineOnly");
        }
        SortedSet<String> surface = ModApiSignatureSurface.snapshotLines();
        assertFalse(surface.stream().anyMatch(line -> line.contains("GraphicsManager") && line.contains("cleanup()")));
        assertFalse(surface.stream().anyMatch(line -> line.contains("data.Rom ") && line.contains("open(")));
        // Mods close the Rom.fromReader views they own with try-with-resources.
        assertFalse(Rom.class.getMethod("close").isAnnotationPresent(EngineOnly.class));
        assertTrue(surface.stream().anyMatch(line -> line.contains("data.Rom ") && line.contains("void close()")));
    }

    @Test
    void signatureSurfacePinsCompileTimeConstantValues() {
        SortedSet<String> lines = ModApiSignatureSurface.classfileAnnotationLines(ObjectArtKeys.class);
        assertTrue(lines.stream().anyMatch(line ->
                line.startsWith("CF-CONSTANT FIELD com.openggf.level.objects.ObjectArtKeys ")
                        && line.contains("\"")),
                "Expected CF-CONSTANT lines for ObjectArtKeys string constants");
    }

    @Test
    void patternSpriteRendererInvalidationMarksNotReady() {
        Pattern pattern = new Pattern();
        ObjectSpriteSheet sheet = new ObjectSpriteSheet(new Pattern[] { pattern }, List.of(), 0, 1);
        PatternSpriteRenderer renderer = new PatternSpriteRenderer(sheet, GraphicsManager.getInstance());
        renderer.invalidatePatternBase();
        assertFalse(renderer.isReady());
    }
}
