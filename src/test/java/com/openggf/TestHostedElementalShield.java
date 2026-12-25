package com.openggf;

import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The current power-up keeps playing while two different world owners meet at the flat approach. */
class TestHostedElementalShield {
    @ParameterizedTest
    @EnumSource(value = ShieldType.class, names = {"FIRE", "BUBBLE", "LIGHTNING"})
    void newShieldContinuesTheLastOutgoingAnimationTick(ShieldType type) throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var spec = new RunSpec("s3k", AIZ.zone(), AIZ.act(), "sonic", policy, RunArea.entryAt(0x1100, 0x2FB));
        var target = new RunHandle.Destination("s3k", AIZ, 0);
        try (var session = new GameplayCaptureSession(settings)) {
            var handle = openSource(session, settings, rom, spec, GameId.S3K, rom, new java.util.ArrayList<>());
            var original = SessionManager.getCurrentGameplayMode();
            handle.startRunway(new RunHandle.Runway(0x1100, 128, 0xD00, 0x1500, 0x1250));
            assertTrue(handle.prepareEncounter(target));
            // The stop can supply the shield after the destination request.
            handle.setPlayerLoadout(7, type);
            var source = assertInstanceOf(CarriedShieldAnimation.class, session.player().getShieldObject());
            for (int i = 0; i < 480 && !handle.encounterReady(); i++) {
                step(session, INPUT_RIGHT);
                session.renderFrame();
                if (i == 3) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            }
            handle.setPlayerLoadout(50, type);
            assertSame(source, session.player().getShieldObject(), "ring floor preserves the live shield");
            assertTrue(handle.advanceEncounter(target), "repeatable shielded running stride");
            step(session, INPUT_RIGHT);
            assertNotSame(original, SessionManager.getCurrentGameplayMode());
            assertEquals(0, GameServices.level().getApparentAct());
            assertEquals(type, handle.playerShield());
            var incoming = assertInstanceOf(CarriedShieldAnimation.class, session.player().getShieldObject());
            assertNotSame(source, incoming);
            assertEquals(source.shieldCursor(), incoming.shieldCursor());
            var first = incoming.shieldCursor();
            session.renderFrame();
            for (int tick = 0; tick < 12 && first.equals(incoming.shieldCursor()); tick++) {
                step(session, INPUT_RIGHT);
                session.renderFrame();
            }
            assertNotEquals(first, incoming.shieldCursor());
            assertEquals(type, handle.playerShield());
            assertNotNull(incoming.shieldPose());
            var held = incoming.shieldCursor();
            var detached = incoming.detachedPlayback();
            var mappings = new java.util.HashSet<Integer>();
            for (int tick = 0; tick < 48; tick++) {
                var pose = detached.step(true);
                mappings.add(pose.mappingFrame());
                assertEquals(type == ShieldType.FIRE, pose.hFlip(), "directional fire follows the private runner");
                assertEquals(held, incoming.shieldCursor(), "the held animation is untouched");
            }
            assertTrue(mappings.size() > 1, "the private animation plays through the native script");
        }
    }
}
