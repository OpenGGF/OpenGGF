package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.WorkshopParty;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.TailsCarryController;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.game.coop.TestCoopSharedScreen.step;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopCarry {
    @Test @RequiresRom(SonicGame.SONIC_3K)
    void twoPairsInCarnivalNight() throws Exception { fly(GameId.S3K, false); }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void nativeEmeraldHill() throws Exception { fly(GameId.S2, false); }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void donatedEmeraldHill() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(RomTestUtils.ensureSonic3kRomAvailable() != null);
        fly(GameId.S2, true);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void passengerChoiceControlAndRegrabBelongToOnePair() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "tails", "tails,knuckles,sonic", "off", null, null, null);
        var party = new WorkshopParty(GameId.S3K, List.of(CharacterRecipe.create("Sun", Moves.TAILS),
                CharacterRecipe.create("Mint", Moves.TAILS), CharacterRecipe.create("Red", Moves.KNUCKLES),
                CharacterRecipe.create("Sky", Moves.SONIC)));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(party::decorate);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 1, settings);
            for (int i = 0; i < 40; i++) step(session, CoopInputFrame.NEUTRAL);
            var level = GameServices.level();
            var roster = CoopRoster.from(level.getWorldSession());
            var team = roster.members();
            var fox = team.get(0);
            var other = team.get(1);
            var knuckles = team.get(2);
            var carry = fox.getTailsCarryController();
            var pairs = roster.carries();
            Runnable advance = () -> pairs.advance(level, GameServices.camera());
            fox.setAir(true);
            fox.setCentreY((short) (fox.getCentreY() - 96));
            interruptions(roster);
            // Both neighbours qualify. The lower seat wins.
            contact(fox, other, 0, -36);
            contact(other, knuckles, 0, 36);
            other.getTailsFlightController().activate();
            advance.run();
            assertTrue(other.getTailsCarryController().isCarrying(fox));
            assertFalse(fox.getTailsCarryController().isCarryingMainCharacter());
            pairs.reset();
            other.getTailsFlightController().clear();
            fox.getTailsFlightController().activate();
            for (var script : List.of(TailsCarryController.CarryContext.CNZ, TailsCarryController.CarryContext.MGZ_BOSS)) {
                other.getTailsCarryController().forceScriptedCarry(script);
                assertFalse(other.getTailsCarryController().isCarryingMainCharacter());
                assertFalse(fox.isObjectControlled());
            }
            contact(fox, other, 16, 32);
            contact(fox, knuckles, 0, 48);
            advance.run();
            assertFalse(carry.isCarryingMainCharacter(), "the far edges are exclusive");
            // Both are in reach. The closer seat wins even if the other body is centred.
            contact(fox, other, -16, 32);
            contact(fox, knuckles, 0, 47);
            advance.run();
            assertTrue(carry.isCarrying(other));
            contact(other, knuckles, 0, 36);
            advance.run();
            assertFalse(other.getTailsCarryController().isCarryingMainCharacter());
            roster.admit(new CoopInputFrame(0, 16, 0, 0), roster.controls().held());
            advance.run();
            assertFalse(other.isObjectControlled());
            assertEquals(-0x380, other.getYSpeed());
            assertTrue(fox.getTailsFlightController().isActive());
            roster.admit(CoopInputFrame.NEUTRAL, roster.controls().held());
            contact(fox, other, 0, 36);
            contact(fox, knuckles, 0, 36);
            advance.run();
            assertTrue(carry.isCarrying(knuckles), "the other passenger is eligible immediately");
            advance.run();
            roster.admit(new CoopInputFrame(0, 0, 18, 0), roster.controls().held());
            advance.run();
            assertEquals(-0x380, knuckles.getYSpeed());
            assertFalse(knuckles.isObjectControlled());
            roster.admit(CoopInputFrame.NEUTRAL, roster.controls().held());
            contact(fox, knuckles, 0, 36);
            for (int i = 4; i < 18; i++) {
                advance.run();
                assertFalse(carry.isCarryingMainCharacter());
            }
            advance.run();
            assertTrue(carry.isCarrying(other));
            ObjectControlState.nativeBit7FullControl().applyTo(other);
            advance.run();
            assertTrue(other.isTouchResponseSuppressedByObjectControl(), "preserve the new owner");
            assertFalse(carry.isCarryingMainCharacter());
            for (int i = 17; i < 60; i++) {
                advance.run();
                assertFalse(carry.isCarryingMainCharacter());
            }
            advance.run();
            assertTrue(carry.isCarrying(knuckles));
            roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, 0));
            assertFalse(knuckles.isObjectControlled());
            assertFalse(carry.isCarryingMainCharacter());
        }
    }

    private static void interruptions(CoopRoster roster) {
        var fox = roster.members().getFirst();
        var rider = roster.members().getLast();
        var carry = fox.getTailsCarryController();
        var game = fox.currentGameState();
        var camera = GameServices.camera();
        checkDrop(roster, () -> rider.setDead(true));
        rider.setDead(false);
        checkDrop(roster, () -> fox.setDead(true));
        fox.setDead(false);
        checkDrop(roster, () -> rider.setHurt(true));
        rider.setHurt(false);
        checkDrop(roster, () -> fox.setHurt(true));
        fox.setHurt(false);
        checkDrop(roster, () -> rider.setInWater(true));
        rider.setInWater(false);
        checkDrop(roster, () -> fox.setInWater(true));
        fox.setInWater(false);
        checkDrop(roster, () -> game.setReverseGravityActive(true));
        game.setReverseGravityActive(false);
        checkDrop(roster, () -> camera.setFrozen(true));
        camera.setFrozen(false);
        checkDrop(roster, () -> game.setEndOfLevelActive(true));
        game.setEndOfLevelActive(false);
        checkDrop(roster, () -> game.setCurrentBossId(1));
        game.setCurrentBossId(0);
        game.setScreenLocked(false);
        checkDrop(roster, () -> ObjectControlState.nativeBit7FullControl().applyTo(fox));
        ObjectControlState.none().applyTo(fox);
        checkDrop(roster, () -> camera.requestForcedScroll(fox.getCentreX(), fox.getCentreY()));
        camera.updatePosition(true);
        // A departing passenger is retired under a new control grant.
        roster.carries().reset();
        contact(fox, rider, 0, 36);
        roster.carries().advance(GameServices.level(), camera);
        assertTrue(carry.isCarrying(rider));
        roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, 3));
        assertTrue(roster.returning(rider));
        assertFalse(carry.isCarryingMainCharacter());
    }

    private static void checkDrop(CoopRoster roster, Runnable interrupt) {
        var fox = roster.members().getFirst();
        var rider = roster.members().getLast();
        var pairs = roster.carries();
        pairs.reset();
        fox.setAir(true);
        fox.getTailsFlightController().activate();
        contact(fox, rider, 0, 36);
        pairs.advance(GameServices.level(), GameServices.camera());
        assertTrue(fox.getTailsCarryController().isCarrying(rider));
        interrupt.run();
        pairs.advance(GameServices.level(), GameServices.camera());
        assertFalse(fox.getTailsCarryController().isCarryingMainCharacter());
        assertFalse(rider.isObjectControlled());
    }

    private static void contact(AbstractPlayableSprite fox, AbstractPlayableSprite rider, int x, int y) {
        rider.setCentreX((short) (fox.getCentreX() + x));
        rider.setCentreY((short) (fox.getCentreY() + y));
        rider.setAir(true);
    }

    private static void fly(GameId game, boolean donor) throws Exception {
        boolean nativeFlight = game == GameId.S3K;
        var settings = new GameplayCaptureSession.Settings(400, "tails", "sonic,tails,sonic", donor ? "s3k" : "off",
                donor ? RomTestUtils.ensureSonic3kRomAvailable().toPath() : null, null, null);
        var party = new WorkshopParty(game, List.of(CharacterRecipe.create("Sun", Moves.TAILS),
                CharacterRecipe.create("Sky", Moves.SONIC),
                CharacterRecipe.create("Mint", Moves.TAILS).painted(11, 16).painted(15, 42).painted(14, 183).painted(10, 311),
                CharacterRecipe.create("Rose", Moves.SONIC).painted(2, 264).painted(3, 451).painted(4, 469).painted(5, 502)));
        var selection = CoopSession.campaign(game, party.selection(nativeFlight).seats(), CoopSession.CameraRule.P1);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(m -> com.openggf.game.workshop.WorkshopLaunch.present(selection, selection.decorate(m)));
            session.enableLiveRewind();
            if (nativeFlight) session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 1, settings);
            else session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            for (int i = 0; i < 40; i++) step(session, CoopInputFrame.NEUTRAL);
            for (int i = 0; i < 120; i++)
                step(session, new CoopInputFrame(0, 0, i < 51 ? 8 : 0, i < 51 ? 8 : 0));
            var members = roster.members();
            var first = members.get(0).getTailsCarryController();
            var second = members.get(2).getTailsCarryController();
            boolean canFly = nativeFlight || donor;
            int release = donor ? 212 : 128;
            int end = release + 48;
            int seek = 68;
            var ticks = new java.util.ArrayList<byte[]>();
            String folder = System.getProperty("openggf.carry.film");
            Path out = folder != null && canFly ? Files.createDirectories(Path.of(folder, game.code())) : null;
            for (int service = 0; service < end + 2 * seek; service++) {
                if (service == end) session.holdLiveRewind(true);
                if (service == end + seek) session.holdLiveRewind(false);
                boolean seeking = service >= end && service < end + seek;
                int i = service < end ? service : seeking ? 2 * end - 2 - service : service - 2 * seek;
                step(session, seeking ? CoopInputFrame.NEUTRAL : pads(i, release, donor));
                GameServices.graphics().runPendingRenderThreadTasks();
                var tick = TestWorkshopGameplay.observation(session, roster, members);
                if (service < end) ticks.add(tick);
                else assertArrayEquals(ticks.get(i), tick, "Rewind or replay tick " + i);
                if (!canFly) {
                    assertFalse(first.isCarryingMainCharacter() || second.isCarryingMainCharacter());
                    assertFalse(members.getFirst().getTailsFlightController().isActive());
                } else if (i >= 48 && i <= release + 12) {
                    assertEquals(i < release, first.isCarrying(members.get(1)), "P2 at " + i);
                    assertEquals(i < release + 10, second.isCarrying(members.get(3)), "P4 at " + i);
                    assertEquals(i < release, members.get(1).isObjectControlled());
                    assertEquals(i < release + 10, members.get(3).isObjectControlled());
                    assertTrue(members.getFirst().getTailsFlightController().isActive());
                    assertSame(members.getFirst(), roster.camera().subject());
                }
                if (out != null && service < end) {
                    var image = session.render();
                    PngCodec.writeFrame(out.resolve("%04d.png".formatted(i)),
                            new PixelImage(image.width(), image.height(), image.pixels()));
                }
            }
        }
    }

    private static CoopInputFrame pads(int tick, int release, boolean donor) {
        int jump = tick == 15 || tick == 29 || tick == 57 || tick == 111 || tick == 165 ? 16 : 0;
        int fly = (tick >= 32 && (donor || tick < 48) ? 8 : 0) | jump;
        return new CoopInputFrame(fly, tick < 21 ? 8 : tick == release ? (donor ? 20 : 16) : 0,
                fly, tick < 21 ? 8 : tick == release + 10 ? 18 : 0);
    }
}
