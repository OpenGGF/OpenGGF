package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kSuperStateController;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.objects.HyperSonicStarsObjectInstance;
import com.openggf.game.sonic3k.objects.SuperStarsObjectInstance;
import com.openggf.game.sonic3k.objects.SuperTailsFlickyFlockObjectInstance;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kFormTransitions {
    @Test
    void tailsAndKnucklesCanPowerUpWithJustThePaletteTables() throws Exception {
        for (String lead : new String[]{"tails", "knuckles"}) {
            var settings = new GameplayCaptureSession.Settings(320, lead, "", "off", null, null, null);
            try (var session = new GameplayCaptureSession(settings)) {
                session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 1, 0, settings);
                var player = session.player();
                var renderer = player.getSpriteRenderer();
                var scripts = player.getAnimationSet();
                assertNotNull(renderer);
                assertNotNull(scripts);
                // Stop at the end of the palette tables. Sonic's sheet, mappings
                // and scripts are all outside this view of the locked-on ROM.
                var reader = RomByteReader.fromRom(GameServices.rom().getRom());
                var controller = new Sonic3kSuperStateController(player);
                controller.loadRomData(reader.window(0,
                        Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_REVERT_ADDR
                                + Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_SIZE));
                player.setSuperStateController(controller);
                transform(session);
                assertTrue(controller.isSuper(), lead);
                assertSame(renderer, player.getSpriteRenderer(), lead);
                assertSame(scripts, player.getAnimationSet(), lead);
            }
        }
    }

    @Test
    void wrappedActKeepsTheSuperStarsSlotAndAdvancesTheFadeBeforeMovement() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(base -> new DelegatingGameModule(base, "test:wrapped") {});
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 1, settings);
            for (int i = 0; i < 120; i++) session.step(null);

            var player = session.player();
            player.addRings(50);
            var state = player.currentGameState();
            for (int i = 0; i < state.getChaosEmeraldCount(); i++) state.markEmeraldCollected(i);
            var form = player.getSuperStateController();
            assertTrue(form.activateFromAirAbility());

            var stars = GameServices.level().getObjectManager().activeObjectsOfType(SuperStarsObjectInstance.class);
            int timer = form.captureRewindState().paletteTimer();
            GameServices.module().getLevelEventProvider().updatePrePhysics();
            assertAll(
                    () -> assertTrue(stars.stream().anyMatch(star -> star.getSlotIndex() == 96), "Super stars slot"),
                    () -> assertEquals(timer - 1, form.captureRewindState().paletteTimer(), "Pre-movement fade"));
        }
    }

    @Test
    void angelIslandFireCarriesTheFlockIntoTheNewRewindHistory() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "tails", "", "off", null, 0x2FB8, 0x36B);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.LIVE_REWIND_TAPE_COAST_ENABLED, false);
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            transform(session);
            assertEquals(102, flock().getSlotIndex());
            checkReload(session, -0x2F00, -0x80);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindController();
            int root = rewind.earliestAvailableFrame();
            assertEquals(root, rewind.currentFrame());
            var start = positions(flock());
            for (int i = 0; i < 30; i++) session.step(null);
            var expected = positions(flock());
            assertTrue(rewind.currentFrame() > root);
            session.holdLiveRewind(true);
            for (int i = 0; i < 60 && rewind.currentFrame() > root; i++) session.step(null);
            session.holdLiveRewind(false);
            assertEquals(root, rewind.currentFrame());
            assertTrue(flock().isBoundTo(session.player()));
            assertArrayEquals(start, positions(flock()));
            for (int i = 0; i < 30; i++) session.step(null);
            assertArrayEquals(expected, positions(flock()));
        }
    }

    @Test
    void iceCapMovesAPartnersFlockAlongsideHyperSonic() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, 0x68D3, 0x2DE,
                null, false, false, null, null, true);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            // This positioned boot inherits the snowboard lock before applying the checkpoint.
            // Use original recording rules so the flock and stars can form before the reload.
            session.useOriginalRecordingForNextBoot();
            // Positioned checkpoint on the approach to ICZ1BGE_Normal's $6900
            // camera gate (sonic3k.asm:110304-110310). Let the game cross it.
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 5, 0, settings);
            transform(session);
            assertTrue(flock().isBoundTo(GameServices.sprites().getSidekicks().getFirst()));
            var objects = GameServices.level().getObjectManager();
            var stars = objects.activeObjectsOfType(HyperSonicStarsObjectInstance.class).getFirst();
            assertNotEquals(stars.getSlotIndex(), flock().getSlotIndex());
            checkReload(session, -0x6880, 0x100);
            assertSame(stars, GameServices.level().getObjectManager()
                    .activeObjectsOfType(HyperSonicStarsObjectInstance.class).getFirst());
            int angle = field(stars, "angle0");
            session.step(null);
            assertEquals((angle - 0x10) & 0xFF, field(stars, "angle0"));
            assertTrue(stars.isBoundTo(session.player()));
        }
    }

    private static void transform(GameplayCaptureSession session) throws Exception {
        for (int i = 0; i < 120; i++) session.step(null);
        var player = session.player();
        player.addRings(100);
        var state = player.currentGameState();
        for (int i = 0; i < state.getChaosEmeraldCount(); i++) state.markSuperEmeraldCollected(i);
        assertTrue(player.getSuperStateController().activateFromMonitor());
        for (int i = 0; i < 20; i++) session.step(null);
    }

    private static void checkReload(GameplayCaptureSession session, int dx, int dy) throws Exception {
        var birds = flock();
        assertEquals(0, GameServices.level().getCurrentAct());
        assertTrue(birds.participatesInRomWorldTransitionOffset());
        for (int i = 0; i < 900; i++) {
            int[] previous = positions(birds);
            session.step(null);
            if (GameServices.level().getCurrentAct() == 0) continue;
            assertEquals(1, GameServices.level().getCurrentAct());
            assertSame(birds, flock());
            // One Move pass and the position-word subtraction. Compare in 16.8
            // units so losing a fraction, even on the last bird, fails here.
            for (int n = 0; n < 4; n++) {
                previous[2 * n] += (dx << 8) + field(birds, "xv" + n);
                previous[2 * n + 1] += (dy << 8) + field(birds, "yv" + n);
            }
            assertArrayEquals(previous, positions(birds));
            return;
        }
        fail("Did not reach Act 2");
    }

    private static SuperTailsFlickyFlockObjectInstance flock() {
        return GameServices.level().getObjectManager()
                .activeObjectsOfType(SuperTailsFlickyFlockObjectInstance.class).getFirst();
    }

    private static int[] positions(SuperTailsFlickyFlockObjectInstance birds) throws ReflectiveOperationException {
        int[] result = new int[8];
        for (int n = 0; n < 4; n++) {
            result[2 * n] = field(birds, "x" + n);
            result[2 * n + 1] = field(birds, "y" + n);
        }
        return result;
    }

    private static int field(Object instance, String name) throws ReflectiveOperationException {
        var field = instance.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(instance);
    }
}
