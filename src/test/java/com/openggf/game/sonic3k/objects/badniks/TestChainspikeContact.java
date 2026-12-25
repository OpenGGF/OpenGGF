package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.badniks.ChainspikeBadnikInstance.ChainspikeChild;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Real DEZ1 and DEZ2 Chainspike contacts from solo Sonic pad input. */
@RequiresRom(SonicGame.SONIC_3K)
class TestChainspikeContact {
    private static final Path MOVIE = Path.of("src/test/resources/traces/s3k/runs",
            "s3k-sonic-tails-complete-emeralds", "s3k-sonic-tails-complete-emeralds.bk2");
    private final EnumMap<SonicConfiguration, Object> saved = new EnumMap<>(SonicConfiguration.class);

    @BeforeEach
    void soloSonic() {
        var config = SonicConfigurationService.getInstance();
        for (var key : List.of(SonicConfiguration.MAIN_CHARACTER_CODE,
                SonicConfiguration.SIDEKICK_CHARACTER_CODE, SonicConfiguration.DISPLAY_ASPECT)) {
            saved.put(key, config.hasSessionOverride(key) ? config.getConfigValue(key) : null);
        }
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, WidescreenAspect.NATIVE_4_3.name());
        config.resolveDisplayAspect();
    }

    @AfterEach
    void restore() {
        var config = SonicConfigurationService.getInstance();
        saved.forEach((key, value) -> {
            if (value == null) config.clearSessionOverride(key);
            else config.setSessionOverride(key, value);
        });
        config.resolveDisplayAspect();
        SessionManager.clear();
    }

    @ParameterizedTest
    @CsvSource({"824, true", "831, false"})
    void onlyAnOutgoingHitRearmsForTheReturn(int crouchAt, boolean outgoing) throws Exception {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_DEZ, 0)
                .withFreshLevelStartLifecycle()
                .withRecording(MOVIE)
                .withRecordingStartFrame(468_982)
                .build();
        for (int i = 0; i < crouchAt; i++) fixture.stepFrameFromRecording();

        // Same spin dash in both cases. Starting seven polls earlier catches the outgoing spike.
        for (int i = 0; i < 16; i++) fixture.stepFrame(false, i < 14, false, false, i >= 11);
        fixture.stepIdleFrames(6);
        assertEquals(outgoing ? 8 : -2, spike(0).extendVelocityForTest());
        assertEquals(0x18, spike(0).getCollisionFlags());
        assertEquals(0xFF, spike(0).getCollisionProperty() & 0xFF);

        // The cartridge reverses all three speeds once on the first contact (Touch_Enemy,
        // sonic3k.asm:20945-20958). Only loc_91E40 can rearm it before it reaches home.
        fixture.stepIdleFrames(1);
        assertMotion(fixture, -1836, 755, -1992);
        var rewind = fixture.gameplayMode().getRewindRegistry();
        var hit = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) rewind.restore(hit);
            assertEquals(-2, spike(0).extendVelocityForTest());
            assertEquals(outgoing ? 0x18 : 0, spike(0).getCollisionFlags());
            assertEquals(0xFE, spike(0).getCollisionProperty() & 0xFF);
            assertEquals(outgoing ? 5 : 6, spike(0).mappingFrameForTest());

            fixture.stepIdleFrames(1);
            int direction = outgoing ? 1 : -1;
            assertMotion(fixture, direction * 1860, -direction * 764, direction * 2017);
            assertEquals(0, spike(0).getCollisionFlags());
            assertEquals(outgoing ? 0xFD : 0xFE, spike(0).getCollisionProperty() & 0xFF);
            fixture.stepIdleFrames(1);
            if (outgoing) assertMotion(fixture, 1846, -759, 2003);
            else assertMotion(fixture, -1883, 773, -2042);
        }
        // loc_91E22 restores the idle hurt box when the tip reaches its starting Y.
        fixture.stepIdleFrames(outgoing ? 17 : 25);
        assertEquals(0, spike(0).getCollisionFlags());
        fixture.stepIdleFrames(1);
        assertEquals(0, spike(0).extendOffsetForTest());
        assertEquals(0x98, spike(0).getCollisionFlags());
        assertEquals(2, spike(0).mappingFrameForTest());
    }

    @Test
    void upperSpikeRearmsWhileMovingUpAndClearsOnTheWayDown() {
        // DEZ2's flipped $A5 at ($0980,$03C0). Roll on the conveyor above it.
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_DEZ, 1)
                .startPosition((short) 0x0980, (short) 0x0343).startPositionIsCentre().build();
        for (int i = 0; i < 51; i++) fixture.stepFrame(false, i >= 42, false, i < 42, false);

        var upper = spike(1);
        assertEquals(2, upper.mappingFrameForTest());
        // sub_91EB0 (sonic3k.asm:199486-199511) includes the last pixel of
        // each 24-pixel band. Travel is eight pixels per step on the way out.
        for (int frame : new int[] {4, 4, 4, 5, 5, 5, 6, 6, 6, 7}) {
            fixture.stepFrame(false, true, false, false, false);
            assertEquals(frame, upper.mappingFrameForTest());
        }
        assertEquals(-80, upper.extendOffsetForTest());
        assertEquals(-8, upper.extendVelocityForTest());
        assertTrue(fixture.sprite().getXSpeed() > 0);

        fixture.stepFrame(false, true, false, false, false);
        assertTrue(fixture.sprite().getXSpeed() < 0);
        assertEquals(2, upper.extendVelocityForTest());
        assertEquals(0x18, upper.getCollisionFlags());

        fixture.stepFrame(false, true, false, false, false);
        assertTrue(fixture.sprite().getXSpeed() > 0);
        assertEquals(0, upper.getCollisionFlags());
        assertEquals(0xFD, upper.getCollisionProperty() & 0xFF);
    }

    private static ChainspikeChild spike(int index) {
        return GameServices.level().getObjectManager().activeObjectsOfType(ChainspikeChild.class).stream()
                .filter(child -> child.indexForTest() == index).findFirst().orElseThrow();
    }

    private static void assertMotion(HeadlessTestFixture fixture, int x, int y, int ground) {
        assertEquals(x, fixture.sprite().getXSpeed(), "X velocity");
        assertEquals(y, fixture.sprite().getYSpeed(), "Y velocity");
        assertEquals(ground, fixture.sprite().getGSpeed(), "ground speed");
    }
}
