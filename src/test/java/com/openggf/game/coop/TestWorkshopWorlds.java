package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.internal.MediaSceneArt;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.workshop.CharacterFile;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.game.workshop.CharacterRecipe.Slot;
import com.openggf.game.WorkshopParty;
import com.openggf.game.workshop.WorkshopParts;
import com.openggf.graphics.RgbaImage;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestWorkshopWorlds {
    @RegisterExtension static final CdTestDisc DISC = new CdTestDisc();
    private static final String OUTPUT = System.getProperty("openggf.workshop.worlds");

    @Test @RequiresRom(SonicGame.SONIC_1) void springYard() throws Exception { compare(GameId.S1); }
    @Test @RequiresRom(SonicGame.SONIC_2) void casinoNight() throws Exception { compare(GameId.S2); }
    @Test @RequiresRom(SonicGame.SONIC_3K) void carnivalNight() throws Exception { compare(GameId.S3K); }
    @Test void collisionChaos() throws Exception { compare(GameId.SCD); }

    @Test void discPeriodsKeepTheOrdinaryOutfitAndLeaveMiniJumpAlone() throws Exception {
        var art = new SonicCdGameModule().getGameService(MediaSceneArt.class);
        var disc = DISC.borrow();
        var design = character(0, Moves.SONIC);
        for (var stage : CdStagePayload.values()) {
            var provider = art.stage(disc, SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage)).players().get();
            var parts = WorkshopParts.fit(provider.loadPlayerSpriteArt("sonic"), design);
            assertNotNull(parts, stage.name());
            assertNotNull(parts.picture(51), stage.name() + " walk");
            assertNotNull(parts.picture(75), stage.name() + " run");
            assertNull(parts.picture(0x79), stage.name() + " mini jump");
        }
    }

    private static CharacterRecipe character(int slot, Moves moves) throws Exception {
        int[][] colours = {{10,37,118,247}, {264,451,469,502}, {272,432,498,508}, {16,42,183,311}};
        var recipe = CharacterRecipe.create("Player " + (slot + 1), moves)
                .wearing(Slot.HEAD, slot % 2 == 0 ? "lynx" : "rook")
                .wearing(Slot.BODY, "jacket").wearing(Slot.NECK, "scarf").wearing(Slot.SHOES, "comet");
        int[] ramp = moves == Moves.TAILS ? new int[]{11,15,14,10} : new int[]{2,3,4,5};
        for (int i = 0; i < ramp.length; i++) recipe = recipe.painted(ramp[i], colours[slot][i]);
        return CharacterFile.decode(CharacterFile.encode(recipe));
    }

    private static void compare(GameId id) throws Exception {
        var seats = List.of(character(0, Moves.SONIC),
                character(1, id == GameId.S3K ? Moves.KNUCKLES : Moves.SONIC), character(2, Moves.SONIC),
                character(3, id == GameId.S3K || id == GameId.S2 ? Moves.TAILS : Moves.SONIC));
        var dressed = new WorkshopParty(id, seats);
        var plain = new WorkshopParty(id, seats.stream().map(s -> CharacterRecipe.create(s.name(), s.moves())).toList());
        var custom = run(dressed, true, OUTPUT == null ? null : Path.of(OUTPUT, id.code()));
        var control = run(plain, false, null);
        var empty = run(plain, true, null);
        assertIterableEquals(control.ticks, empty.ticks);
        assertIterableEquals(control.ticks, custom.ticks);
        assertArrayEquals(control.image.pixels(), empty.image.pixels());
        assertVisible(control, custom);
        var single = new WorkshopParty(id, plain.seats().subList(0,1));
        var solo = run(single, false, null);
        var original = run(single, true, null);
        assertIterableEquals(solo.ticks, original.ticks);
        assertArrayEquals(solo.image.pixels(), original.image.pixels());
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void dressedEncounterCarryFromContactToJumpRelease() throws Exception {
        var riders = new WorkshopParty(GameId.S3K, List.of(character(0, Moves.SONIC), character(1, Moves.TAILS)));
        var unadorned = new WorkshopParty(GameId.S3K, riders.seats().stream().map(s ->
                s.wearing(Slot.HEAD, null).wearing(Slot.NECK, null).wearing(Slot.BODY, null).wearing(Slot.SHOES, null)).toList());
        var stock = carry(riders, false);
        var coloured = carry(unadorned, true);
        var dressed = carry(riders, true);
        assertEquals(stock.ticks, dressed.ticks);
        assertVisible(stock, dressed);
        assertVisible(coloured, dressed);
    }

    private static Run carry(WorkshopParty riders, boolean enabled) throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "tails", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(m -> riders.decorate(m, enabled));
            boot(session, GameId.S3K, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var players = roster.members();
            var rider = players.getFirst();
            var fox = players.getLast();
            for (int i = 0; i < 12; i++) TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            // Place the pair once inside the encounter's contact window. The native
            // owner performs attachment, flight, terrain follow and jump release.
            fox.setCentreX(rider.getCentreX());
            fox.setCentreY((short) (rider.getCentreY() - 64));
            rider.setCentreY((short) (fox.getCentreY() + 36));
            fox.setAir(true);
            rider.setAir(true);
            var carry = fox.getTailsCarryController();
            assertTrue(carry.tryEncounterCarry());
            int start = fox.getCentreX();
            var ticks = new ArrayList<String>();
            var sha = MessageDigest.getInstance("SHA-256");
            Run result = null;
            for (int i = 0; i < 32; i++) {
                TestCoopSharedScreen.step(session, new CoopInputFrame(i == 24 ? 16 : 0, 8, 0, 0));
                GameServices.graphics().runPendingRenderThreadTasks();
                assertEquals(i < 24, carry.isCarrying(rider), "Carried at tick " + i);
                if (i > 0 && i < 24) assertEquals(28, rider.getCentreY() - fox.getCentreY());
                ticks.add(HexFormat.of().formatHex(sha.digest(TestWorkshopGameplay.observation(session, roster, players))));
                var image = session.render();
                if (i == 18) {
                    var cam = GameServices.camera();
                    result = new Run(ticks, image, players.stream().map(p ->
                            new int[]{p.getRenderCentreX() - cam.getX(), p.getRenderCentreY() - cam.getY()}).toList());
                }
                if (OUTPUT != null && enabled) {
                    var folder = Files.createDirectories(Path.of(OUTPUT, "carry"));
                    PngCodec.writeFrame(folder.resolve("%04d.png".formatted(i)),
                            new PixelImage(image.width(), image.height(), image.pixels()));
                }
            }
            assertTrue(fox.getCentreX() > start);
            assertFalse(rider.isObjectControlled());
            return result;
        }
    }

    private static void assertVisible(Run control, Run custom) {
        for (var centre : custom.centres) {
            int changed = 0;
            for (int dx = -10; dx < 10; dx++) for (int dy = -16; dy <= 2; dy++) {
                int x = centre[0] + dx, y = centre[1] + dy;
                if (control.image.argb(x,y) != custom.image.argb(x,y)) changed++;
            }
            assertTrue(changed > 40, "Visible design at " + centre[0] + " changed " + changed);
        }
    }

    private record Run(List<String> ticks, RgbaImage image, List<int[]> centres) {}

    private static void boot(GameplayCaptureSession session, GameId id, GameplayCaptureSession.Settings settings)
            throws Exception {
        switch (id) {
            case SCD -> session.boot(DISC.borrow(), new SonicCdGameModule(),
                    SonicCdZoneRegistry.zoneIndex(CdStagePayload.R32A), SonicCdZoneRegistry.actIndex(CdStagePayload.R32A), settings);
            case S1 -> session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 2, 1, settings);
            case S2 -> session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 3, 0, settings);
            case S3K -> session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 1, settings);
            default -> throw new IllegalArgumentException();
        }
    }

    private static Run run(WorkshopParty launch, boolean enabled, Path folder) throws Exception {
        var id = launch.game();
        boolean party = launch.seats().size() > 1;
        String others = launch.seats().stream().skip(1).map(s -> s.moves().character().persisted())
                .collect(Collectors.joining(","));
        var settings = new GameplayCaptureSession.Settings(400, "sonic", others, "off", null, null, null);
        var ticks = new ArrayList<String>();
        var positions = new ArrayList<String>();
        var sha = MessageDigest.getInstance("SHA-256");
        if (folder != null) Files.createDirectories(folder);
        try (var session = new GameplayCaptureSession(settings)) {
            if (party) {
                var agreement = launch.selection(enabled);
                var json = new com.fasterxml.jackson.databind.ObjectMapper();
                var copy = json.readValue(json.writeValueAsBytes(agreement), CoopSession.class);
                assertEquals(agreement, copy);
                session.decorateModule(m -> com.openggf.game.workshop.WorkshopLaunch.present(copy, copy.decorate(m)));
            } else if (enabled) {
                var solo = launch.solo(true);
                var json = new com.fasterxml.jackson.databind.ObjectMapper();
                var copy = json.readValue(json.writeValueAsBytes(solo), com.openggf.game.workshop.WorkshopSolo.class);
                assertEquals(solo, copy);
                session.decorateModule(copy::decorate);
            }
            boot(session, id, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var players = party ? roster.members() : List.of(session.player());
            assertEquals(launch.seats().size(), players.size());
            assertTrue(session.usesNullAudioBackend());
            int wait = id == GameId.SCD ? 148 : 0;
            int sample = id == GameId.S1 ? 148 : 100;
            Run result = null;
            for (int i = -wait; i <= 210; i++) {
                int gap = id == GameId.S1 ? 7 : id == GameId.SCD ? 10 : 5;
                if (party) TestCoopSharedScreen.step(session,
                        new CoopInputFrame(8, i >= gap ? 8 : 0, i >= gap*2 ? 8 : 0, i >= gap*3 ? 8 : 0));
                else session.step(new Bk2FrameInput(i + wait, 8, 0, false, ""));
                GameServices.graphics().runPendingRenderThreadTasks();
                var state = TestWorkshopGameplay.observation(session, roster, players);
                ticks.add(HexFormat.of().formatHex(sha.digest(state)));
                if (i == sample || folder != null && i >= 0) {
                    var image = session.render();
                    var cam = GameServices.camera();
                    if (folder != null) {
                        PngCodec.writeFrame(folder.resolve("%04d.png".formatted(i)),
                                new PixelImage(image.width(), image.height(), image.pixels()));
                        positions.add(i + " " + players.stream().map(p -> p.getXSpeed() + " " +
                                (p.getCentreX() - cam.getX()) + " " + (p.getCentreY() - cam.getY())
                                + " " + p.getMappingFrame()).collect(Collectors.joining(" ")));
                    }
                    if (i == sample) result = new Run(ticks, image, players.stream().map(p ->
                            new int[]{p.getRenderCentreX() - cam.getX(), p.getRenderCentreY() - cam.getY()}).toList());
                }
            }
            if (folder != null) Files.write(folder.resolve("positions"), positions);
            return result;
        }
    }
}
