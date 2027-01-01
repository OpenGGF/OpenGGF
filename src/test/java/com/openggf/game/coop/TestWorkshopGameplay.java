package com.openggf.game.coop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.control.CoopLocalInput;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.WorkshopVisits;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.game.workshop.CharacterRecipe.Slot;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.LevelSpritePresentation;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectDirectionAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.platform.StorageLocations;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.serialization.EngineMappers;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** A comparison of the same inputs, incl. a real seek to a non-keyframe and replay, within one JVM. */
@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestWorkshopGameplay {
    private static final ObjectMapper JSON = EngineMappers.json();
    private static final String OUTPUT = System.getProperty("openggf.workshop.pictures");
    private static final int FORWARD = OUTPUT == null ? 148 : 320;
    private static final int SEEK = 33;

    private record Picture(RgbaImage pixels, List<int[]> centres, List<Set<Integer>> colours) {}
    private record Run(List<String> ticks, Picture pose, Picture replay) {}

    @Test void duplicateBodiesThenSameFileSoloThenEditThenPlainPlay(@TempDir Path home) throws Exception {
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var sky = library.save(colours("Sky", 383, 62, 44, 26));
        var rose = library.save(colours("Rose", 493, 467, 330, 194));
        var workshop = new WorkshopVisits(home);
        var team = workshop.duo();
        assertEquals(List.of(sky.design(), rose.design()), team.seats());
        var plain = play("stock-team", team, false);
        var duo = play("team", team, true);
        sameGame(plain, duo);

        var single = workshop.solo();
        assertEquals(List.of(sky.design()), single.seats());
        var solo = play("solo", single, true);
        var changed = workshop.editAndSave(OUTPUT == null ? null : Path.of(OUTPUT, "editor"), 509, 496, 416, 264);
        assertEquals(List.of(colours("Sky", 509, 496, 416, 264)), changed.seats());
        assertTrue(library.list().entries().contains(new CharacterLibrary.Entry(sky.id(), changed.seats().getFirst())));
        var after = play("edited", changed, true);
        var stock = play("ordinary", changed, false);
        sameGame(stock, solo);
        sameGame(stock, after);
        sameGame(solo, after);
    }

    @Test void outfitsChangeBothPlayersAndLeaveEveryTickIntact(@TempDir Path home) throws Exception {
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var sky = library.save(colours("Sky", 10, 37, 118, 247));
        var rose = library.save(colours("Rose", 194, 330, 467, 493));
        var workshop = new WorkshopVisits(home);
        var plain = workshop.duo();
        var dressed = workshop.dressDuo(OUTPUT == null ? null : Path.of(OUTPUT, "outfit"));
        assertEquals(List.of(outfit(sky.design(), "lynx"), outfit(rose.design(), "rook")), dressed.seats());
        assertEquals(dressed, workshop.duo(), "Reopen the saved designs for both players");
        var zones = new ArrayList<>(List.of(Sonic2ZoneConstants.ZONE_CNZ, Sonic2ZoneConstants.ZONE_ARZ));
        if (OUTPUT != null) {
            zones.add(Sonic2ZoneConstants.ZONE_MCZ);
            zones.add(Sonic2ZoneConstants.ZONE_OOZ);
        }
        for (int zone : zones) {
            var before = play("plain-" + zone, plain, true, zone);
            var after = play("dressed-" + zone, dressed, true, zone);
            assertEquals(before.ticks, after.ticks, "A drawing changed gameplay");
            int[] changes = new int[2];
            int face = 0;
            var control = before.pose;
            var result = after.pose;
            for (int y = 0; y < control.pixels.height(); y++) {
                for (int x = 0; x < control.pixels.width(); x++) {
                    if (control.pixels.argb(x, y) == result.pixels.argb(x, y)) continue;
                    if (x >= 16 && x < 32 && y >= 200 && y < 216) { face++; continue; }
                    int nearest = -1, distance = Integer.MAX_VALUE;
                    for (int i = 0; i < changes.length; i++) {
                        var centre = result.centres.get(i);
                        int d = Math.max(Math.abs(x - centre[0]), Math.abs(y - centre[1]));
                        if (d < distance) { nearest = i; distance = d; }
                    }
                    assertTrue(distance <= 32, "Part drew outside a player");
                    changes[nearest]++;
                }
            }
            assertTrue(face > 20, "Expected the helmet on the life icon");
            for (int count : changes) assertTrue(count > 40, "Expected visible parts, got " + count + " pixels in " + zone);
        }
    }

    private static CharacterRecipe outfit(CharacterRecipe base, String helmet) {
        return base.wearing(Slot.HEAD, helmet).wearing(Slot.SHOES, "comet")
                .wearing(Slot.BODY, "jacket").wearing(Slot.NECK, "scarf");
    }

    @Test void mysticCavePostsOccludeDressedPixelsInBothDirections() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var outfit = new WorkshopLaunch(List.of(outfit(colours("Sky", 10, 37, 118, 247), "lynx")));
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(outfit::decorate);
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_MCZ, 0, settings);
            for (int i = 0; i < 61; i++) game.step(new Bk2FrameInput(i, 8, 0, false, ""));
            var actor = game.player();
            var camera = GameServices.camera();
            // Match the same serviced scroll, including lamps and rings behind the body.
            actor.setHidden(true);
            LevelSpritePresentation.publish(GameServices.level(), PlcLifecyclePhase.ORDINARY_LEVEL);
            var backgroundPicture = game.render();
            actor.setHidden(false);
            // Freeze the resident mapping so an outstanding walk cue cannot hold the old flips.
            actor.setMappingFrame(PlayerResidentBanks.displayedFrame(actor.getSpriteRenderer(), actor.getMappingFrame()));
            for (var direction : List.of(Direction.RIGHT, Direction.LEFT)) {
                actor.setDirection(direction);
                actor.setRenderFlips(direction == Direction.LEFT, false);
                int hidden = 0, clear = 0;
                // Move the same pose across a foreground post and the gaps on each side.
                for (int sx = 100; sx <= 180; sx += 8) {
                    actor.setCentreX((short) (camera.getX() + sx));
                    actor.setCentreY((short) (camera.getY() + 96));
                    actor.setHighPriority(false);
                    LevelSpritePresentation.publish(GameServices.level(), PlcLifecyclePhase.ORDINARY_LEVEL);
                    var low = game.render();
                    actor.setHighPriority(true);
                    LevelSpritePresentation.publish(GameServices.level(), PlcLifecyclePhase.ORDINARY_LEVEL);
                    var high = game.render();
                    for (int y = 76; y < 96; y++) for (int x = sx - 15; x < sx + 15; x++) {
                        int behind = low.argb(x, y), front = high.argb(x, y), background = backgroundPicture.argb(x, y);
                        if (front == background) continue;
                        if (behind == front) clear++;
                        else if (behind == background) hidden++;
                        else fail("Unexpected third colour at " + x + "," + y + " behind=" + behind
                                + " front=" + front + " background=" + background);
                    }
                }
                assertTrue(clear > 40, "No exposed head " + direction + " " + clear);
                assertTrue(hidden > 40, "No occlusion by foreground " + direction + " " + hidden);
            }
        }
    }

    @Test void aDrawCannotChangeTheDuckBoxOrSpringLaunch() throws Exception {
        var sky = colours("Sky", 10, 37, 118, 247);
        var control = launchFromSpring(sky);
        assertEquals(control, launchFromSpring(outfit(sky, "lynx")));
    }

    private List<TraceCharacterState> launchFromSpring(CharacterRecipe design) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var launch = new WorkshopLaunch(List.of(design));
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(launch::decorate);
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_EHZ, 0, settings);
            var actor = game.player();
            var objects = GameServices.level().getObjectManager();
            for (int i = 0; i < 20; i++) game.step(null);
            int standing = actor.getMappingFrame();
            for (int mapping : new int[]{standing, 0x4d, 0xc1, 0x5b, standing}) {
                actor.setMappingFrame(mapping);
                LevelSpritePresentation.publish(GameServices.level(), PlcLifecyclePhase.ORDINARY_LEVEL);
                game.renderFrame();
                objects.runTouchResponsesForPlayer(actor, GameServices.level().getFrameCounter());
                var hit = objects.getTouchResponseDebugState();
                assertEquals(mapping, actor.getMappingFrame());
                assertEquals(mapping == 0x4d, hit.isCrouching());
                assertEquals(mapping == 0x4d ? 20 : hit.getPlayerYRadius() * 2, hit.getPlayerHeight());
            }
            int x = actor.getCentreX(), y = actor.getCentreY();
            var spring = ObjectDirectionAccess.createNative(objects,
                    new ObjectSpawn(x, y + 10, 0x41, 0, 0, false, y + 10));
            assertNotNull(spring);
            actor.setCentreY((short) (y - 36));
            actor.setAir(true);
            var states = new ArrayList<TraceCharacterState>();
            boolean bounced = false;
            for (int i = 0; i < 44; i++) {
                game.step(null);
                game.renderFrame();
                states.add(TraceCharacterState.fromSprite(actor));
                bounced |= actor.getSpringing() && actor.getYSpeed() < 0;
            }
            assertTrue(bounced, "The native up spring must actually launch the player");
            return states;
        }
    }

    @Test void theSameDiverUnderwaterKeepsTheSamePhysicsAndWearsTheOutfit() throws Exception {
        var sky = colours("Sky", 10, 37, 118, 247);
        var plain = dive(sky);
        var fitted = dive(outfit(sky, "rook"));
        assertEquals(plain.state(), fitted.state());
        int changes = 0;
        for (int y = 0; y < 224; y++) for (int x = 0; x < 320; x++) {
            if (plain.frame().argb(x, y) == fitted.frame().argb(x, y)) continue;
            if (x >= 16 && x < 32 && y >= 200 && y < 216) continue;
            assertTrue(Math.abs(x - fitted.x()) <= 32 && Math.abs(y - fitted.y()) <= 32);
            changes++;
        }
        assertTrue(changes > 40, "The gear must show through the water palette");
    }

    private record Diver(List<TraceCharacterState> state, RgbaImage frame, int x, int y) {}

    private Diver dive(CharacterRecipe design) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x980, 0x460);
        var launch = new WorkshopLaunch(List.of(design));
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(launch::decorate);
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_ARZ, 0, settings);
            var actor = game.player();
            var states = new ArrayList<TraceCharacterState>();
            for (int i = 0; i < 15; i++) {
                game.step(new Bk2FrameInput(i, 8, 0, false, ""));
                states.add(TraceCharacterState.fromSprite(actor));
            }
            assertTrue(actor.isInWater());
            return new Diver(states, game.render(), actor.getCentreX() - GameServices.camera().getX(),
                    actor.getCentreY() - GameServices.camera().getY());
        }
    }

    @Test void fourIdenticalMoveSetsHaveIndependentBodyAndTailColours() throws Exception {
        var designs = List.of(57, 469, 313, 417).stream().map(colour -> {
            var recipe = CharacterRecipe.create("Player", CharacterRecipe.Moves.TAILS);
            for (int i = 1; i <= 15; i++) recipe = recipe.painted(i, colour);
            return recipe;
        }).toList();
        var launch = new WorkshopLaunch(designs);
        var settings = new GameplayCaptureSession.Settings(320, "tails", "tails,tails,tails", "off", null, null, null);
        var coop = new CoopLaunch(launch.team(), CoopLaunch.CameraRule.PACE);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(base -> launch.decorate(coop.decorate(base)));
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_CPZ, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            assertEquals(4, roster.members().size());
            for (int i = 0; i < 35; i++) stepParty(session, CoopInputFrame.NEUTRAL);
            var standing = session.render();
            for (var actor : roster.members()) {
                int ink = swatches(designs.get(roster.slotOf(actor))).iterator().next();
                assertTrue(matchingPixels(standing, actor, ink, -6, 6) > 60, "Wrong body colour for " + actor.getCode());
            }
            // The four counters and number tags can cover the centre during a jump. Sample below
            // the rolling body, where only the separate tail renderer can draw the player's colour.
            for (int i = 0; i < 13; i++) stepParty(session, new CoopInputFrame(0x10, 0x10, 0x10, 0x10));
            var airborne = session.render();
            for (var actor : roster.members()) {
                assertNotNull(actor.getTailsTailsController().presentation());
                int ink = swatches(designs.get(roster.slotOf(actor))).iterator().next();
                assertTrue(matchingPixels(airborne, actor, ink, 20, 36) > 20, "Wrong tail colour for " + actor.getCode());
            }
        }
    }

    private static void stepParty(GameplayCaptureSession game, CoopInputFrame pads) {
        CoopLocalInput.withFrame(game.loop().getInputHandler(), pads, game.loop()::step);
    }

    private static int matchingPixels(RgbaImage frame, AbstractPlayableSprite actor, int ink, int top, int bottom) {
        var camera = GameServices.camera();
        int x = actor.getRenderCentreX() - camera.getX(), y = actor.getRenderCentreY() - camera.getY();
        int match = 0;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = top; dy <= bottom; dy++) {
                if ((frame.argb(x + dx, y + dy) & 0xffffff) == ink) match++;
            }
        }
        return match;
    }

    private static CharacterRecipe colours(String name, int... entries) {
        var design = CharacterRecipe.create(name, CharacterRecipe.Moves.SONIC);
        for (int i = 0; i < entries.length; i++) design = design.painted(2 + i, entries[i]);
        return design;
    }

    private static Set<Integer> swatches(CharacterRecipe design) {
        return design.colors().stream().filter(c -> c != CharacterRecipe.BASE).map(c ->
                ((c >> 6) * 255 + 3) / 7 << 16 | (((c >> 3) & 7) * 255 + 3) / 7 << 8 | ((c & 7) * 255 + 3) / 7)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static void sameGame(Run first, Run second) {
        for (int i = 0; i < first.ticks.size(); i++) {
            assertEquals(first.ticks.get(i), second.ticks.get(i), "Gameplay diverged on service " + i);
        }
        changedOnlyBodies(first.pose, second.pose);
        changedOnlyBodies(first.replay, second.replay);
    }

    private static void changedOnlyBodies(Picture before, Picture after) {
        int[] changes = new int[before.centres.size()];
        int face = 0;
        for (int y = 0; y < before.pixels.height(); y++) {
            for (int x = 0; x < before.pixels.width(); x++) {
                if (before.pixels.argb(x, y) == after.pixels.argb(x, y)) continue;
                int rgb = after.pixels.argb(x, y) & 0xffffff;
                if (x >= 16 && x < 32 && y >= 200 && y < 216) {
                    assertTrue(after.colours.getFirst().contains(rgb), "The life icon uses player one's palette");
                    face++;
                    continue;
                }
                if (x >= 32 && x < 64 && y >= 200 && y < 208) continue; // name only, never digits
                int nearest = -1, distance = Integer.MAX_VALUE;
                for (int i = 0; i < before.centres.size(); i++) {
                    if (!after.colours.get(i).contains(rgb)) continue;
                    int[] centre = before.centres.get(i);
                    int d = Math.max(Math.abs(x - centre[0]), Math.abs(y - centre[1]));
                    if (d < distance) { nearest = i; distance = d; }
                }
                if (distance > 32) fail("Palette escaped the actor at " + x + ", " + y);
                changes[nearest]++;
            }
        }
        assertTrue(face > 20, "Missing life icon recolour: " + face);
        for (int i = 0; i < changes.length; i++) assertTrue(changes[i] > 20, "No visible recolour on seat " + i);
    }

    private Run play(String name, WorkshopLaunch choices, boolean enabled) throws Exception {
        return play(name, choices, enabled, Sonic2ZoneConstants.ZONE_CPZ);
    }

    private Run play(String name, WorkshopLaunch choices, boolean enabled, int zone) throws Exception {
        boolean team = choices.seats().size() > 1;
        var settings = new GameplayCaptureSession.Settings(320, "sonic", team ? "sonic" : "", "off", null, null, null);
        List<String> ticks = new ArrayList<>();
        var sha = MessageDigest.getInstance("SHA-256");
        try (var game = new GameplayCaptureSession(settings)) {
            if (team || enabled) game.decorateModule(module -> {
                if (team) module = new CoopLaunch(choices.team(), CoopLaunch.CameraRule.PACE).decorate(module);
                return enabled ? choices.decorate(module) : module;
            });
            game.enableLiveRewind();
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), zone, 0, settings);
            assertTrue(game.usesNullAudioBackend());
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            assertEquals(team, roster != null);
            var players = team ? roster.members() : List.of(game.player());
            assertEquals(choices.seats().size(), players.size());
            assertEquals(team ? 1 : 0, GameServices.sprites().getRegisteredSidekicks().size());
            var folder = OUTPUT == null ? null : Files.createDirectories(Path.of(OUTPUT, name));
            Picture pose = null, replay = null;
            RgbaImage lastLive = null;
            var assigned = choices.seats().stream().map(TestWorkshopGameplay::swatches).toList();
            // At tick 60 a foreground post hides almost all of player two in Mystic Cave.
            // Sample both outfits together after they leave the colonnade.
            int sample = zone == Sonic2ZoneConstants.ZONE_MCZ ? 140 : 60;
            int lastFrame = 0;
            var speeds = new ArrayList<String>();
            for (int service = 0; service < FORWARD + SEEK * 2; service++) {
                if (service == FORWARD) game.holdLiveRewind(true);
                if (service == FORWARD + SEEK) game.holdLiveRewind(false);
                boolean seeking = service >= FORWARD && service < FORWARD + SEEK;
                int input = service < FORWARD ? service : service - 2 * SEEK;
                int right = seeking ? 4 : 8;
                if (team) {
                    var pads = new CoopInputFrame(right, input < 6 ? 0 : right, 0, 0);
                    stepParty(game, pads);
                } else game.step(new Bk2FrameInput(service, right, 0, false, ""));
                GameServices.graphics().runPendingRenderThreadTasks();
                int frame = GameServices.level().getFrameCounter();
                if (service == FORWARD - 1) lastFrame = frame;
                if (service == FORWARD + SEEK - 1) assertEquals(lastFrame - SEEK, frame, "Rewind must really seek");
                if (service == FORWARD + 2 * SEEK - 1) assertEquals(lastFrame, frame, "Replay must recover the tick");
                var snapshot = service == sample || service == FORWARD - 1 || service == FORWARD + 2 * SEEK - 1;
                if (snapshot || folder != null) {
                    var picture = game.render();
                    if (folder != null) {
                        PngCodec.writeFrame(folder.resolve("%04d.png".formatted(service)),
                                new PixelImage(picture.width(), picture.height(), picture.pixels()));
                        speeds.add(service + " " + players.stream().map(p -> p.getXSpeed() + " " +
                                (p.getCentreX() - GameServices.camera().getX()) + " " +
                                (p.getCentreY() - GameServices.camera().getY()) + " " + p.getMappingFrame())
                                .collect(Collectors.joining(" ")));
                    }
                    if (snapshot) {
                        var camera = GameServices.camera();
                        var shot = new Picture(picture, players.stream().map(p -> new int[]{
                                p.getCentreX() - camera.getX(), p.getCentreY() - camera.getY()}).toList(), assigned);
                        if (service == sample) pose = shot;
                        else if (service == FORWARD - 1) lastLive = picture;
                        else replay = shot;
                    }
                }
                String digest = HexFormat.of().formatHex(sha.digest(observation(game, roster, players)));
                if (service >= FORWARD) {
                    int original = seeking ? FORWARD - 2 - (service - FORWARD) : input;
                    assertEquals(ticks.get(original), digest, "Rewind or replay diverged from tick " + original);
                }
                ticks.add(digest);
            }
            assertArrayEquals(lastLive.pixels(), replay.pixels.pixels(), "The final picture must survive replay");
            if (folder != null) {
                Files.write(folder.resolve("ticks.txt"), ticks);
                Files.write(folder.resolve("x-speeds.txt"), speeds);
            }
            return new Run(ticks, pose, replay);
        }
    }

    /** Only value observations participate. Render rows and object identities are process-local. */
    static byte[] observation(GameplayCaptureSession game, CoopRoster roster,
                                      List<AbstractPlayableSprite> players) throws IOException {
        var level = GameServices.level();
        var objects = level.getObjectManager();
        var hud = level.getLevelGamestate();
        var active = new ArrayList<String>();
        for (var o : objects.getActiveObjects()) {
            int slot = o instanceof AbstractObjectInstance body ? body.getSlotIndex() : -1;
            String pos = o.getSpawn() == null ? "-" : o.getX() + "/" + o.getY();
            active.add(slot + "/" + o.getClass().getName() + "/" + pos + "/" + o.isDestroyed()
                    + "/" + o.getPreUpdateCollisionFlags());
        }
        active.sort(null);
        var party = roster == null ? null : new CoopWorld.Snapshot(roster.seats(), roster.controls(),
                roster.captureRings(), roster.camera().capture(), roster.returns().capture(), roster.giftState());
        var bodies = players.stream().map(p -> List.of(p.getCode(), TraceCharacterState.fromSprite(p),
                p.getLogicalInputState(), p.getRingCount(), p.getInvulnerableFrames(), p.hasShield(),
                p.getDead(), p.isCpuControlled())).toList();
        return JSON.writeValueAsBytes(new Object[]{party, bodies, game.loop().getCurrentGameMode(),
                level.getCurrentZone(), level.getCurrentAct(), level.getFrameCounter(), objects.getFrameCounter(),
                objects.getVblaCounter(), GameServices.rng().getSeed(), GameServices.camera().capture(),
                GameServices.gameState().capture(), hud.getTimerFrames(), hud.isTimerPaused(), hud.getRings(),
                hud.getRingExtraLifeFlags(), level.getRingManager().capture(), active});
    }
}
