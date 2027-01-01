package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.badniks.Sonic1BuzzBomberBadnikInstance;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.badniks.BuzzerBadnikInstance;
import com.openggf.game.sonic3k.objects.HyperSonicStarsObjectInstance;
import com.openggf.game.sonic3k.objects.SuperTailsFlickyFlockObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Exercise the host object manager, touch scan, rewind registry and renderer together. */
@Isolated
class TestBorrowedS3kFormEffects {
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void borrowedSonicKeepsHisBasicShieldSeparateFromTheInstaShieldOnRewind() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "s3k", donorRom().toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            advance(session, 120);
            var sonic = session.player();
            sonic.addRings(10);
            sonic.giveShield(ShieldType.BASIC);
            advance(session, 2);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var withShield = rewind.capture();
            sonic.removeShield();
            advance(session, 2);
            rewind.restore(withShield);
            assertNotNull(sonic.getInstaShieldObject());
            assertNotSame(sonic.getInstaShieldObject(), sonic.getShieldObject());
            assertTrue(sonic.getShieldObject().isShieldFor(sonic, ShieldType.BASIC));
            int rings = sonic.getRingCount();
            sonic.applyHurtIgnoringIFrames(sonic.getCentreX() - 32, false);
            assertFalse(sonic.hasShield());
            assertFalse(sonic.getDead());
            assertEquals(rings, sonic.getRingCount());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void rewindingANativeHeroesTransformationRestoresKnucklesColours() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "knuckles", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 2, 0, settings);
            var mode = SessionManager.getCurrentGameplayMode();
            var sonic = session.player();
            var knuckles = mode.getHeroesMode().team().getLast();
            advance(session, 120);
            sonic.addRings(100);
            sonic.currentGameState().restoreS3kEmeraldProgress(java.util.Collections.nCopies(7, 1), false);
            var row = knuckles.getSpriteRenderer().getRenderContext().getPalette(0);
            var normal = row.deepCopy();
            var before = mode.getRewindRegistry().capture();
            assertTrue(sonic.getSuperStateController().activateFromAirAbility());
            advance(session, 59);
            assertFalse(normal.dataEquals(row), "Partner should have Super colours");
            mode.getRewindRegistry().restore(before);
            assertTrue(normal.dataEquals(knuckles.getSpriteRenderer().getRenderContext().getPalette(0)),
                    "Rewinding the transformation should restore Knuckles' colours");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHill() throws Exception {
        checkFlock(RomTestUtils.ensureSonic1RomAvailable(), Sonic1ObjectIds.BUZZ_BOMBER);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void emeraldHill() throws Exception {
        checkFlock(RomTestUtils.ensureSonic2RomAvailable(), Sonic2ObjectIds.BUZZER);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void earlierTailsSheetKeepsItsGreysAndTheFlickiesUseTheirOwnColours() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "tails", "", "custom", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.SONIC_3K_ROM, donorRom().getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, "s2+moves=s3k");
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var body = GameServices.level().getCurrentLevel().getPalette(0);
            var normal = body.deepCopy();
            transform(session);
            for (int i = 0; i < 40 && body.dataEquals(normal); i++) session.step(null);
            assertNotEquals(normal.blue(14), body.blue(14), "orange fur brightens");
            var unchanged = body.deepCopy();
            for (int slot : new int[] {14, 15, 11}) unchanged.setColor(slot, normal.getColor(slot));
            assertTrue(unchanged.dataEquals(normal), "only the fur shades change");

            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = registry.capture();
            advance(session, 2);
            var with = session.render().pixels();
            registry.restore(snapshot);
            flock(GameServices.level().getObjectManager()).setVisible(false);
            advance(session, 2);
            var without = session.render().pixels();
            var colours = new java.util.HashSet<Integer>();
            for (int i = 0; i < with.length; i++) {
                if (with[i] != without[i]) colours.add(with[i] & 0xFFFFFF);
            }
            assertTrue(colours.contains(0xFFFFFF), "white faces");
            assertFalse(colours.contains(0), "Sonic 2's black must not replace white");
            assertTrue(colours.stream().anyMatch(rgb -> (rgb >> 16) == (rgb >> 8 & 255)
                    && (rgb >> 16) > (rgb & 255)), "yellow feathers");
            session.player().getSuperStateController().debugDeactivate();
            advance(session, 40);
            assertTrue(normal.dataEquals(body));
        }
    }

    private static File donorRom() {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required");
        return donor;
    }

    private static void advance(GameplayCaptureSession session, int frames) throws Exception {
        for (int i = 0; i < frames; i++) session.step(null);
    }

    private static void transform(GameplayCaptureSession session) throws Exception {
        advance(session, 120);
        var player = session.player();
        player.addRings(100);
        var state = player.currentGameState();
        for (int i = 0; i < state.getChaosEmeraldCount(); i++) state.markSuperEmeraldCollected(i);
        assertTrue(player.getSuperStateController().activateFromAirAbility());
        advance(session, 150);
    }

    private static SuperTailsFlickyFlockObjectInstance flock(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(SuperTailsFlickyFlockObjectInstance.class::isInstance)
                .map(SuperTailsFlickyFlockObjectInstance.class::cast).findFirst().orElseThrow();
    }

    private static void checkFlock(File host, int enemyId) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "tails", "", "s3k", donorRom().toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(host.toPath(), 0, 0, settings);
            transform(session);
            var player = session.player();
            var form = player.getSuperStateController();
            assertTrue(form.isSuperTailsFormActive());
            var objects = GameServices.level().getObjectManager();
            var original = flock(objects);
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = registry.capture();
            advance(session, 2);
            var visible = session.render();
            form.debugDeactivate();
            advance(session, 120);
            assertTrue(original.isDestroyed());

            // Replay identical inputs with and without the flock. Only compare the birds'
            // pixels so unrelated host palette animation cannot satisfy the assertion.
            registry.restore(snapshot);
            advance(session, 2);
            var restored = session.render();
            registry.restore(snapshot);
            var replayed = flock(objects);
            replayed.setVisible(false);
            advance(session, 2);
            var hidden = session.render();
            int changed = 0;
            for (int i = 0; i < hidden.pixels().length; i++) {
                if (restored.pixels()[i] == hidden.pixels()[i]) continue;
                assertEquals(visible.pixels()[i], restored.pixels()[i]);
                changed++;
            }
            assertTrue(changed >= 4 * 8 * 8, "Expected at least one tile of visible pixels per Flicky");
            replayed.setVisible(true);

            // Place a real host enemy out of the stationary player's reach.
            var spawn = new ObjectSpawn(player.getCentreX() + 72, player.getCentreY() - 52, enemyId, 0, 0, false, 0);
            var enemy = objects.createDynamicObject(() -> enemyId == Sonic1ObjectIds.BUZZ_BOMBER
                    ? new Sonic1BuzzBomberBadnikInstance(spawn) : new BuzzerBadnikInstance(spawn));
            var state = player.currentGameState();
            int before = state.getScore();
            for (int i = 0; i < 80 && state.getScore() == before; i++) session.step(null);
            assertTrue(enemy.isDestroyed());
            assertTrue(state.getScore() > before);
            assertTrue(player.applyPitDeath());
            advance(session, 60);
            assertFalse(form.isSuper());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void heroesShareDonorArtInGreenHill() throws Exception {
        checkTeam(RomTestUtils.ensureSonic1RomAvailable());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void heroesShareDonorArtInEmeraldHill() throws Exception {
        checkTeam(RomTestUtils.ensureSonic2RomAvailable());
    }

    private static void checkTeam(File host) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,knuckles", "custom", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.SONIC_3K_ROM, donorRom().getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, "s3k,s3k,s3k");
            config.setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            session.boot(host.toPath(), 0, 0, settings);
            var player = session.player();
            var heroes = SessionManager.getCurrentGameplayMode().getHeroesMode();
            advance(session, 120);
            player.getInstaShieldObject().triggerAttack();
            advance(session, 35);
            for (var type : List.of(ShieldType.FIRE, ShieldType.LIGHTNING, ShieldType.BUBBLE)) {
                player.giveShield(type);
                advance(session, 10);
                var carried = assertInstanceOf(CarriedShieldAnimation.class, player.getShieldObject());
                assertNotNull(carried.detachedPlayback());
                assertNotNull(carried.shieldPose());
                player.removeShield();
            }
            transform(session);
            assertEquals(3, heroes.team().size());
            for (var member : heroes.team()) assertTrue(member.isSuperSonic());
            var objects = GameServices.level().getObjectManager();
            assertTrue(flock(objects).isBoundTo(heroes.team().get(1)));
            player.getSuperStateController().triggerPoweredAirDashEffects(objects);
            advance(session, 5);
            assertTrue(objects.getActiveObjects().stream().anyMatch(HyperSonicStarsObjectInstance.class::isInstance));
            session.render();
            heroes.requestSwitch(1);
            advance(session, 45);
            session.render();
            assertTrue(flock(objects).isBoundTo(session.player()));
        }
    }

    private static GameplayCaptureSession hyperSonic(String donations, Integer x, Integer y) throws Exception {
        var sonic2 = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(sonic2 != null, "S2 donor ROM required");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "custom", null, x, y);
        var session = new GameplayCaptureSession(settings);
        try {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.SONIC_2_ROM, sonic2.getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.SONIC_3K_ROM, donorRom().getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, donations);
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            transform(session);
            assertTrue(session.player().getSuperStateController().isHyperFormActive());
            return session;
        } catch (Exception | Error failure) {
            session.close();
            throw failure;
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void hyperStarsStayWhiteOnAnEarlierSonicSheet() throws Exception {
        try (var session = hyperSonic("s2+moves=s3k+charge=s2+shield=s2", null, null)) {
            var stars = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(HyperSonicStarsObjectInstance.class::isInstance).findFirst().orElseThrow();
            var with = session.render().pixels();
            for (int child = 0; child < 4; child++) {
                // A star that is still waiting to start is not drawn.
                var delay = HyperSonicStarsObjectInstance.class.getDeclaredField("delay" + child);
                delay.setAccessible(true);
                delay.setInt(stars, 1);
            }
            var without = session.render().pixels();
            int drawn = 0;
            for (int i = 0; i < with.length; i++) {
                if (with[i] == without[i]) continue;
                // Colours 1, 12 and 13 are $EEE, $ECC and $CAA.
                assertTrue((with[i] >> 8 & 0xFF) > 0x90, "dark star pixel " + Integer.toHexString(with[i]));
                drawn++;
            }
            assertTrue(drawn > 64, "stars drawn");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void hyperSonicKeepsHisRingsOnSonic1Spikes() throws Exception {
        try (var session = hyperSonic("s3k", 0xD10, 0x336)) {
            var player = session.player();
            int rings = player.getRingCount();
            player.setCentreX((short) 0xD58);
            player.setCentreY((short) 0x316);
            player.setAir(true);
            boolean stood = false;
            for (int i = 0; i < 60; i++) {
                session.step(null);
                stood |= player.isOnObject();
            }
            assertTrue(stood, "landed on the spikes");
            assertTrue(player.isSuperSonic());
            assertTrue(player.getRingCount() >= rings - 2, "only the form's own drain");
        }
    }
}
