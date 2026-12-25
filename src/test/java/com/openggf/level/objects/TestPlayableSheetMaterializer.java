package com.openggf.level.objects;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.SidekickRespawnStrategy;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.modsdk.PlayableSheetWriter;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestPlayableSheetMaterializer {
    @Test
    void materializesEveryRuntimeArtComponentAndEmbeddedPalette() throws Exception {
        var sheet = new PlayableSheetReader.PlayableSheet(base(),
                new PlayableSheetReader.Meta(0x120000, 4, 0),
                List.of(new PlayableSheetReader.Frame(-3, 4, 16, 20,
                        List.of(new PlayableSheetReader.DplcRun(0, 1, 2)))),
                Map.of("WAIT", new PlayableSheetReader.Animation(List.of(
                        new PlayableSheetReader.AnimationStep(0, 2, true)))), Map.of());

        PlayableSheetMaterializer.MaterializedArt materialized =
                PlayableSheetMaterializer.read(PlayableSheetWriter.write(sheet));

        assertEquals(1, materialized.art().artTiles().length);
        assertEquals(1, materialized.art().mappingFrames().size());
        assertEquals(1, materialized.art().dplcFrames().size());
        assertEquals(0x120000, materialized.art().basePatternIndex());
        assertEquals(4, materialized.art().bankSize());
        assertNotNull(materialized.art().animationProfile());
        assertNotNull(materialized.art().animationSet());
        assertEquals(1, materialized.art().animationSet().getScriptCount());
        assertEquals(0, materialized.palette().getColor(0).r & 0xff);
        assertEquals(255, materialized.palette().getColor(1).r & 0xff);
    }

    @Test
    void returningSidekickUsesAuthoredFlightAndKeepsSpringSeparate() throws Exception {
        var frame = new PlayableSheetReader.Frame(0, 0, 1, 1, List.of(new PlayableSheetReader.DplcRun(0, 1, 0)));
        var idle = new PlayableSheetReader.Animation(List.of(new PlayableSheetReader.AnimationStep(0, 1, true)));
        var sheet = new PlayableSheetReader.PlayableSheet(base(3), new PlayableSheetReader.Meta(0, 1, 0),
                List.of(frame, frame, frame), Map.of(
                        "WAIT", idle, "SPRING", idle,
                        "TAILS_FLY", new PlayableSheetReader.Animation(List.of(
                                new PlayableSheetReader.AnimationStep(1, 1, false),
                                new PlayableSheetReader.AnimationStep(2, 1, true)))),
                Map.of(), Map.of("wait/fidget", 0));
        var art = PlayableSheetMaterializer.read(PlayableSheetWriter.write(sheet)).art();
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
        try {
            var host = SessionManager.requireCurrentGameModule().getDonorCapabilities();
            var bound = PlayableSheetAnimationBinding.bind(art, host, new ScriptedVelocityAnimationProfile());
            int offset = bound.mappingFrames().size() - art.mappingFrames().size();
            int spring = host.resolveNativeId(CanonicalAnimation.SPRING);
            assertEquals(List.of(offset), bound.animationSet().getScript(spring).frames());

            var leader = new Sonic("sonic", (short) 160, (short) 400);
            var sidekick = new Tails("tails_p2", (short) 0, (short) 0);
            sidekick.setCpuControlled(true);
            var cpu = new SidekickCpuController(sidekick, leader);
            cpu.setRespawnStrategy(SidekickRespawnStrategy.tails(cpu));
            sidekick.setCpuController(cpu);
            sidekick.setAnimationSet(bound.animationSet());
            sidekick.setAnimationProfile(bound.animationProfile());
            sidekick.setAnimationFrameCount(bound.mappingFrames().size());
            cpu.despawn();
            cpu.update(64);
            assertTrue(cpu.isApproaching());
            sidekick.getAnimationManager().update(64);
            assertEquals(offset + 1, sidekick.getMappingFrame());
            cpu.update(65);
            sidekick.getAnimationManager().update(65);
            assertEquals(offset + 2, sidekick.getMappingFrame());
            int tick = 66;
            while (cpu.isApproaching() && tick < 300) {
                cpu.update(tick);
                sidekick.getAnimationManager().update(tick++);
            }
            assertFalse(cpu.isApproaching());
            assertEquals(-1, sidekick.getForcedAnimationId());
            assertEquals(host.resolveNativeId(CanonicalAnimation.WALK), sidekick.getAnimationId());

            // Losing a life enters flight directly, skipping the usual respawn teleport.
            leader.setDead(true);
            cpu.update(tick);
            assertTrue(cpu.isApproaching());
            sidekick.getAnimationManager().update(tick);
            assertEquals(offset + 1, sidekick.getMappingFrame());
        } finally {
            SessionManager.clear();
        }
    }

    @Test
    void nativePoseTableRoundTripsAndRejectsDanglingTargets() throws Exception {
        var sheet = new PlayableSheetReader.PlayableSheet(base(), new PlayableSheetReader.Meta(0, 1, 0),
                List.of(new PlayableSheetReader.Frame(0, 0, 1, 1, List.of(new PlayableSheetReader.DplcRun(0, 1, 0)))),
                Map.of("WAIT", new PlayableSheetReader.Animation(List.of(new PlayableSheetReader.AnimationStep(0, 1, true)))),
                Map.of(), Map.of("hang/front", 0));
        assertEquals(sheet, PlayableSheetReader.read(PlayableSheetWriter.write(sheet)));
        assertThrows(UnsupportedOperationException.class, () -> sheet.nativeFrames().put("hang/back", 0));
        var invalid = new PlayableSheetReader.PlayableSheet(sheet.baseSheetV1(), sheet.meta(), sheet.frames(), sheet.animations(),
                sheet.appendages(), Map.of("hang/front", 1));
        assertThrows(java.io.IOException.class, () -> PlayableSheetWriter.write(invalid));
    }

    @Test
    void rejectsLoopMarkerBeforeFinalAnimationStep() throws Exception {
        var sheet = new PlayableSheetReader.PlayableSheet(base(),
                new PlayableSheetReader.Meta(0, 1, 0),
                List.of(new PlayableSheetReader.Frame(0, 0, 16, 16,
                        List.of(new PlayableSheetReader.DplcRun(0, 1, 0)))),
                Map.of("WAIT", new PlayableSheetReader.Animation(List.of(
                        new PlayableSheetReader.AnimationStep(0, 1, true),
                        new PlayableSheetReader.AnimationStep(0, 1, false)))), Map.of());

        assertThrows(java.io.IOException.class,
                () -> PlayableSheetMaterializer.read(PlayableSheetWriter.write(sheet)));
    }

    @Test
    void longAnimationDurationsPreserveExactTimingWithoutFlagByteDelays() throws Exception {
        var sheet = new PlayableSheetReader.PlayableSheet(base(),
                new PlayableSheetReader.Meta(0, 1, 0),
                List.of(new PlayableSheetReader.Frame(0, 0, 16, 16,
                        List.of(new PlayableSheetReader.DplcRun(0, 1, 0)))),
                new java.util.TreeMap<>(Map.of(
                        "WAIT", new PlayableSheetReader.Animation(List.of(
                                new PlayableSheetReader.AnimationStep(0, 129, true))),
                        "SPRING", new PlayableSheetReader.Animation(List.of(
                                new PlayableSheetReader.AnimationStep(0, 300, true))),
                        "HURT", new PlayableSheetReader.Animation(List.of(
                                new PlayableSheetReader.AnimationStep(0, 65535, false),
                                new PlayableSheetReader.AnimationStep(0, 65535, true))),
                        "DEATH", new PlayableSheetReader.Animation(List.of(
                                new PlayableSheetReader.AnimationStep(0, 129, false),
                                new PlayableSheetReader.AnimationStep(0, 300, false))))), Map.of());

        var animations = PlayableSheetMaterializer.read(PlayableSheetWriter.write(sheet))
                .art().animationSet();

        assertExactOrdinaryTiming(animations.getScript(com.openggf.game.CanonicalAnimation.WAIT.ordinal()), 129);
        assertExactOrdinaryTiming(animations.getScript(com.openggf.game.CanonicalAnimation.SPRING.ordinal()), 300);
        assertExactOrdinaryTiming(animations.getScript(com.openggf.game.CanonicalAnimation.HURT.ordinal()), 131070);
        assertExactOrdinaryTiming(animations.getScript(com.openggf.game.CanonicalAnimation.DEATH.ordinal()), 429);
        assertEquals(com.openggf.sprites.animation.SpriteAnimationEndAction.HOLD,
                animations.getScript(com.openggf.game.CanonicalAnimation.DEATH.ordinal()).endAction());
    }

    @Test
    void dynamicBankHonorsMultipleNoncontiguousDestinationOffsets() {
        com.openggf.level.Pattern first = new com.openggf.level.Pattern();
        com.openggf.level.Pattern second = new com.openggf.level.Pattern();
        first.setPixel(0, 0, (byte) 3);
        second.setPixel(0, 0, (byte) 7);
        var bank = new com.openggf.level.render.DynamicPatternBank(0, 5);

        bank.applyRequests(List.of(
                new com.openggf.level.render.TileLoadRequest(0, 1, 1),
                new com.openggf.level.render.TileLoadRequest(1, 1, 3)),
                new com.openggf.level.Pattern[]{first, second});

        assertEquals(0, bank.getPatterns()[0].getPixel(0, 0));
        assertEquals(3, bank.getPatterns()[1].getPixel(0, 0));
        assertEquals(0, bank.getPatterns()[2].getPixel(0, 0));
        assertEquals(7, bank.getPatterns()[3].getPixel(0, 0));
    }

    private static void assertExactOrdinaryTiming(
            com.openggf.sprites.animation.SpriteAnimationScript script, int duration) {
        assertTrue(script.delay() >= 0 && script.delay() < 0x80);
        assertEquals(duration, (script.delay() + 1) * script.frames().size());
    }

    private static byte[] base() throws Exception {
        return base(1);
    }

    private static byte[] base(int frames) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeBytes("GGFS"); out.writeShort(1); out.writeInt(1); out.write(new byte[32]);
            out.writeShort(frames);
            for (int i = 0; i < frames; i++) {
                out.writeShort(5); out.writeShort(0);
            }
            out.writeByte(1); out.writeByte(0);
            for (int i = 0; i < 16; i++) out.writeShort(i == 1 ? 0x0EEE : 0);
        }
        return bytes.toByteArray();
    }
}
