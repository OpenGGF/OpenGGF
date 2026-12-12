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
        // verify width >= 2048 (previously zero/negative stride infinite loop) and <= 0 fail fast.
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(
                        org.mockito.Mockito.mock(Level.class),
                        org.mockito.Mockito.mock(com.openggf.game.GameModule.class),
                        0, 0,
                        org.mockito.Mockito.mock(com.openggf.sprites.art.SpriteArtSet.class),
                        0, 0, 1, 2049, 224, 180));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(
                        org.mockito.Mockito.mock(Level.class),
                        org.mockito.Mockito.mock(com.openggf.game.GameModule.class),
                        0, 0,
                        org.mockito.Mockito.mock(com.openggf.sprites.art.SpriteArtSet.class),
                        0, 0, 0, 320, 224, 180));
        assertThrows(IllegalArgumentException.class, () ->
                TerrainRehearsal.prepare(
                        org.mockito.Mockito.mock(Level.class),
                        org.mockito.Mockito.mock(com.openggf.game.GameModule.class),
                        0, 0,
                        org.mockito.Mockito.mock(com.openggf.sprites.art.SpriteArtSet.class),
                        0, 0, 1, 320, 224, 225));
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
