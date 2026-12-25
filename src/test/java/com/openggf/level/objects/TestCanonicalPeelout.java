package com.openggf.level.objects;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.tools.modsdk.PlayableSheetWriter;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Sonic CD's top-speed run (SonAni_Peelout at |ground speed| >= $A00, scddisasm
 * src/Level/_Objects/Sonic/Main.asm:2772-2786) is an optional creator sheet key: authored, it takes
 * the host's high-speed tier; absent, or on a host without the tier, RUN stays.
 */
class TestCanonicalPeelout {
    @Test
    void sonicCdBindsAnAuthoredPeeloutToItsHighSpeedTier() throws Exception {
        var bound = bind(true, new SonicCdGameModule());
        var profile = (ScriptedVelocityAnimationProfile) bound.animationProfile();
        assertEquals(CdAnimationIds.PEELOUT, profile.getHighSpeedWalkRunAnimId());
        assertEquals(0xA00, profile.getHighSpeedWalkRunThreshold());
        assertEquals(2, profile.getHighSpeedSlopeFrameStride());
        var script = bound.animationSet().getScript(CdAnimationIds.PEELOUT);
        assertEquals(0xFF, script.delay() & 0xFF, "speed-driven like SonAni_Peelout");
        // The authored cycle, not RUN's, addresses its own contiguous slope banks.
        assertNotEquals(bound.animationSet().getScript(new SonicCdGameModule().getDonorCapabilities()
                .resolveNativeId(CanonicalAnimation.RUN)).frames(), script.frames());
    }

    @Test
    void aSheetWithoutPeeloutKeepsRunAtTopSpeed() throws Exception {
        var bound = bind(false, new SonicCdGameModule());
        assertEquals(-1, ((ScriptedVelocityAnimationProfile) bound.animationProfile()).getHighSpeedWalkRunAnimId());
    }

    @Test
    void cartridgeHostsHaveNoTopSpeedTier() throws Exception {
        var bound = bind(true, new Sonic2GameModule());
        assertEquals(-1, ((ScriptedVelocityAnimationProfile) bound.animationProfile()).getHighSpeedWalkRunAnimId());
        assertEquals(-1, new Sonic2GameModule().getDonorCapabilities().resolveNativeId(CanonicalAnimation.PEELOUT));
    }

    @Test
    void onlyLocomotionCyclesCarrySlopeSets() throws Exception {
        var invalid = sheet(Map.of("WAIT", fixed(0), "HURT", new PlayableSheetReader.Animation(cycle(4),
                true, SpriteAnimationEndAction.LOOP, "WAIT", slopes(4))));
        assertThrows(java.io.IOException.class, () -> PlayableSheetWriter.write(invalid));
    }

    private static com.openggf.sprites.art.SpriteArtSet bind(boolean peelout, com.openggf.game.GameModule host)
            throws Exception {
        var animations = new TreeMap<String, PlayableSheetReader.Animation>();
        animations.put("WAIT", fixed(0));
        animations.put("RUN", locomotion(4));
        if (peelout) animations.put("PEELOUT", locomotion(8));
        var art = PlayableSheetMaterializer.read(PlayableSheetWriter.write(sheet(animations))).art();
        if (peelout) assertEquals(4, art.animationSet().getScript(CanonicalAnimation.PEELOUT.ordinal()).frames().size());
        var nativeProfile = new ScriptedVelocityAnimationProfile()
                .setHighSpeedWalkRunAnimId(CdAnimationIds.PEELOUT).setHighSpeedWalkRunThreshold(0xA00)
                .setHighSpeedSlopeFrameStride(2);
        return PlayableSheetAnimationBinding.bind(art, host.getDonorCapabilities(), nativeProfile);
    }

    private static PlayableSheetReader.Animation fixed(int frame) {
        return new PlayableSheetReader.Animation(List.of(new PlayableSheetReader.AnimationStep(frame, 3, true)));
    }

    private static PlayableSheetReader.Animation locomotion(int first) {
        return new PlayableSheetReader.Animation(cycle(first), true, SpriteAnimationEndAction.LOOP, "WAIT", slopes(first));
    }

    private static List<PlayableSheetReader.AnimationStep> cycle(int first) {
        var steps = new ArrayList<PlayableSheetReader.AnimationStep>();
        for (int i = 0; i < 4; i++) steps.add(new PlayableSheetReader.AnimationStep(first + i, 1, false));
        return steps;
    }

    private static List<List<Integer>> slopes(int first) {
        var flat = List.of(first, first + 1, first + 2, first + 3);
        return List.of(flat, flat, flat, flat);
    }

    private static PlayableSheetReader.PlayableSheet sheet(Map<String, PlayableSheetReader.Animation> animations)
            throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeBytes("GGFS"); out.writeShort(1); out.writeInt(1); out.write(new byte[32]);
            out.writeShort(12);
            for (int f = 0; f < 12; f++) {
                out.writeShort(1); out.writeShort(1);
                out.writeShort(f); out.writeShort(0); out.writeByte(1); out.writeByte(1);
                out.writeInt(0); out.writeByte(0); out.writeByte(0);
            }
            out.writeByte(1); out.writeByte(0); out.write(new byte[32]);
        }
        var frames = new ArrayList<PlayableSheetReader.Frame>();
        for (int f = 0; f < 12; f++) frames.add(new PlayableSheetReader.Frame(0, 0, 1, 1,
                List.of(new PlayableSheetReader.DplcRun(0, 1, 0))));
        return new PlayableSheetReader.PlayableSheet(bytes.toByteArray(), new PlayableSheetReader.Meta(0, 1, 0),
                frames, new TreeMap<>(animations), Map.of());
    }
}
