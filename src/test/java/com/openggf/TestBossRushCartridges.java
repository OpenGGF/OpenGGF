package com.openggf;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.bosses.FZPlasmaBall;
import com.openggf.game.sonic1.objects.bosses.S1EggmanVisualComponent;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance.FalseFloorBlock;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic2.objects.BumperObjectInstance;
import com.openggf.game.sonic2.objects.FlipperObjectInstance;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.objects.AizEndBossFlameColumnChild;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.boss.AbstractBossChild;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Runs the real bundled host against stock level events, bosses, rest inputs and retries. */
class TestBossRushCartridges extends BossRushClassicRoute {
    @ParameterizedTest
    @CsvSource({"ARZ,CNZ", "MTZ,WFZ"})
    void runInKeepsTheLeftSideOfTheArena(String from, String to) throws Exception {
        boot();
        open(new BossRushTestDriver(from, to).withPitStops("OFF"));
        approach(from);
        resolve(from);
        depart(from);
        approach(to);

        assertEquals(1, driver.loads, "seamless arrival");
        var objects = GameServices.level().getObjectManager().getActiveObjects();
        if (to.equals("CNZ")) {
            assertAll(
                    () -> assertTrue(objects.stream().anyMatch(o -> o instanceof BumperObjectInstance
                            && o.getX() == 0x2900 && o.getY() == 0x5A0), "left round bumper"),
                    () -> assertTrue(objects.stream().anyMatch(o -> o instanceof FlipperObjectInstance
                            && o.getX() == 0x28C8 && o.getY() == 0x6A8), "outer flipper"));
        } else {
            // ObjC5_CaseStart creates a solid laser wall at either side of the case.
            assertTrue(objects.stream().anyMatch(o -> o instanceof SolidObjectProvider
                    && o.getX() == 0x2AF8 && o.getY() == 0x4B0), "left laser wall");
        }
    }

    /** Issue #1980: the act behind an entrance was open, with the clock waiting at zero. */
    @ParameterizedTest
    @CsvSource({"s1,sonic,GHZ,320,EDGE", "s1,sonic,SBZ,400,EDGE", "s2,sonic,EHZ,400,EDGE", "s3k,sonic,MHZ1,400,NATIVE", "s3k,knuckles,AIZ1K,800,EDGE"})
    void entranceStopsTheRunnerLikeALevelsLeftLimit(String game, String runner, String id, int width,
                                                     String drawMode) throws Exception {
        screenWidth = width;
        boot(false, List.of(game));
        GameServices.configuration().setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, drawMode);
        open(BossRushTestDriver.cartridges(runner, id).withPitStops("OFF"));
        for (int load = 1; load <= 2; load++) {
            walkBackToTheEntrance();
            player().setInvulnerableFrames(300);
            input.handleKeyEvent(right, GLFW_PRESS);
            advanceUntil(driver::inFight, 400, id + " still starts after walking back");
            input.handleKeyEvent(right, GLFW_RELEASE);
            if (load == 1) retryAfterDeath();
        }
    }

    /** The joined ground stays walkable, and a retry after it has the entrance shut again. */
    @Test
    void entranceStaysShutAfterAnArrivalAndARetry() throws Exception {
        boot(false, List.of("s2", "s1"));
        open(BossRushTestDriver.cartridges("sonic", "EHZ", "GHZ").withPitStops("OFF"));
        approach("EHZ");
        resolve("EHZ");
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(() -> LevelFrameRuntimeAccess.approachLeft(GameServices.level()).isPresent(), 2500, "Green Hill joins on");
        input.handleKeyEvent(right, GLFW_RELEASE);
        int joined = LevelFrameRuntimeAccess.approachLeft(GameServices.level()).getAsInt();
        walkBackToTheEntrance();
        assertEquals(joined, GameServices.camera().getX(), "the whole joined ground is still there");
        retryAfterDeath();
        walkBackToTheEntrance();
        assertTrue(GameServices.camera().getX() > joined);
    }

    /** These two arenas write no left wall of their own, so the entrance must not become one. */
    @ParameterizedTest
    @CsvSource({"s1,LZ", "s3k,SOZ2"})
    void aFightWithoutALeftWallOpensTheEntrance(String game, String id) throws Exception {
        boot(false, List.of(game));
        open(BossRushTestDriver.cartridges("sonic", id).withPitStops("OFF"));
        int entrance = GameServices.camera().getMinX();
        player().setInvulnerableFrames(600);
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::inFight, 400, id + " starts");
        input.handleKeyEvent(right, GLFW_RELEASE);
        int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        input.handleKeyEvent(left, GLFW_PRESS);
        advanceUntil(() -> player().getCentreX() < entrance, 300, id + " is open to the left");
        input.handleKeyEvent(left, GLFW_RELEASE);
    }

    /** The only way back up from these drops lies outside the entrance. */
    @ParameterizedTest
    @CsvSource({"sonic,AIZ1", "knuckles,MGZ2K", "sonic,SSZM", "tails,SSZM"})
    void aFallBelowTheEntranceStartsTheApproachAgain(String runner, String id) throws Exception {
        boot(false, List.of("s3k"));
        open(BossRushTestDriver.cartridges(runner, id).withPitStops("OFF"));
        int x = player().getCentreX(), y = player().getCentreY(), lives = loop.hostedRuns.hudLives();
        player().setInvulnerableFrames(600);
        int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        input.handleKeyEvent(left, GLFW_PRESS);
        advanceUntil(() -> player().getCentreY() > y + 0x80, 260, "drop below the entrance");
        input.handleKeyEvent(left, GLFW_RELEASE);
        advanceUntil(() -> driver.loads == 2, 300, "back at the entrance");
        assertEquals(List.of(x, y, lives, 0), List.of((int) player().getCentreX(), (int) player().getCentreY(),
                loop.hostedRuns.hudLives(), loop.hostedRuns.hudTimeFrames()), "nothing lost");
    }

    /** The entrance wall must not pin the border beyond the room's right edge in a wide picture. */
    @Test
    void walkingBackScrollsTheActsRightEdgeOutOfAWidePicture() throws Exception {
        screenWidth = 800;
        boot(false, List.of("s3k"));
        open(BossRushTestDriver.cartridges("sonic", "SSZM").withPitStops("OFF"));
        int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        var camera = GameServices.camera();
        input.handleKeyEvent(left, GLFW_PRESS);
        advanceUntil(() -> player().getCentreX() <= camera.getMinX() + 16, 120, "back at the entrance");
        input.handleKeyEvent(left, GLFW_RELEASE);
        assertEquals(0x1660 + 320, camera.getMaxX() + 320, "the room still ends here");
        assertEquals(camera.getMaxX() + 320, camera.getX() + 800);

        // The bridge drops into a band where the act opens its right edge.
        int picture = camera.getX();
        input.handleKeyEvent(left, GLFW_PRESS);
        for (int i = 0; i < 200 && camera.getMaxX() == 0x1660; i++) tick();
        assertTrue(camera.getMaxX() > 0x1660, "the act opens below the bridge");
        for (int i = 0; i < 300 && driver.loads == 1; i++) {
            assertEquals(picture, camera.getX(), "the picture must not jump during the fall");
            tick();
        }
        assertEquals(2, driver.loads);
    }

    /** RunArea promises every other mod that the level owns its bounds without a fence. */
    @Test
    void anotherModsUnfencedAreaStaysOpen() throws Exception {
        sceneOwner = "other-mod";
        boot(false, List.of("s1"));
        var loads = new int[1];
        launch(new ModScene() {
            @Override public void enter(SceneContext context) { }
            @Override public void draw(SceneContext context, SceneCanvas canvas) { }
            @Override public void update(SceneContext context) {
                if (loop.hostedRuns.isActive()) return;
                context.gameplay().launch(new RunSpec("s1", 0, 2, "sonic", GameplayRunPolicy.isolatedAct(),
                        new RunArea(0x29F0, 0x3AC, 0x2950, 0x2950, 0, 0, false)), new RunHost() {
                            @Override public void onLevelReady(RunLevelStart start) { loads[0]++; }
                        });
            }
        }, () -> loads[0] == 1);
        int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        input.handleKeyEvent(left, GLFW_PRESS);
        advanceUntil(() -> player().getCentreX() < 0x2800, 180, "the act behind the spawn is open");
        input.handleKeyEvent(left, GLFW_RELEASE);
    }

    private void walkBackToTheEntrance() throws Exception {
        int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        int clock = loop.hostedRuns.hudTimeFrames(), rings = player().getRingCount();
        player().setInvulnerableFrames(300);
        input.handleKeyEvent(left, GLFW_PRESS);
        for (int i = 0; i < 200; i++) tick();
        input.handleKeyEvent(left, GLFW_RELEASE);
        assertFalse(driver.inFight());
        assertEquals(clock, loop.hostedRuns.hudTimeFrames(), "the clock waits for the fight");
        assertEquals(rings, player().getRingCount(), "no rings from behind the entrance");
        int wall = GameServices.camera().getMinX() + 16;
        assertTrue(wall > 16 && player().getCentreX() >= wall && player().getCentreX() <= wall + 8,
                () -> "%x is not at the entrance %x".formatted((int) player().getCentreX(), wall));
    }

    private void retryAfterDeath() throws Exception {
        int loads = driver.loads;
        player().setInvulnerableFrames(0);
        assertTrue(player().applyCrushDeath());
        advanceUntil(() -> driver.loads == loads + 1 && !player().getDead(), 900, "death retry");
    }

    static Stream<Arguments> bossPartPalettes() {
        return Stream.of(
                Arguments.of("s1", "SLZ", ObjectArtKeys.BOSS_WEAPONS, Map.of(3, 1)),
                Arguments.of("s1", "MZ", ObjectArtKeys.BOSS_WEAPONS, Map.of(4, 1)),
                Arguments.of("s1", "SYZ", ObjectArtKeys.BOSS_WEAPONS, Map.of(5, 1)),
                Arguments.of("s1", "FZ", ObjectArtKeys.FZ_PLASMA, Map.of(0, 1)),
                Arguments.of("s3k", "AIZ2", Sonic3kObjectArtKeys.AIZ_END_BOSS, Map.of(0x21, 0)),
                // Spin-up, column, spray, blade splash, chute and waterline.
                Arguments.of("s3k", "HCZ2", Sonic3kObjectArtKeys.HCZ_END_BOSS,
                        Map.of(0x17, 0, 0x15, 0, 0x0D, 0, 0x18, 0, 8, 0, 0x1A, 0)),
                Arguments.of("s3k", "LBZ2", Sonic3kObjectArtKeys.LBZ_END_BOSS, Map.of(0x0E, 2, 7, 0)));
    }

    @ParameterizedTest
    @MethodSource("bossPartPalettes")
    void bossPartsUseTheirOwnPaletteLines(String game, String fight, String key,
                                          Map<Integer, Integer> linesByFrame) throws Exception {
        boot(false, List.of(game));
        open(BossRushTestDriver.cartridges("sonic", fight));
        if (game.equals("s1")) {
            approach(fight);
        } else {
            input.handleKeyEvent(right, GLFW_PRESS);
            tick();
            advanceUntil(() -> driver.step != null && driver.step.bossArenaActive(), 1100, fight);
            if (!fight.equals("HCZ2")) input.handleKeyEvent(right, GLFW_RELEASE);
        }
        var sheet = GameServices.module().getObjectArtProvider().getSheet(key);
        var pending = new HashMap<>(linesByFrame);
        player().setInvulnerableFrames(3000);
        for (int i = 0; i < 1600 && !pending.isEmpty(); i++) {
            tick();
            for (var part : GameServices.level().getObjectManager().getActiveObjects()) {
                if (!(part instanceof AbstractBossChild || part instanceof S1EggmanVisualComponent
                        || part instanceof FZPlasmaBall || part instanceof AizEndBossFlameColumnChild)) continue;
                var draw = SpriteFrameCaptureInternalAccess.capture(() -> part.appendRenderCommands(List.of()));
                for (var call : draw.calls()) {
                    if (!(call instanceof SpriteFrameCaptureInternalAccess.FrameCall frame) || frame.sheet() != sheet) continue;
                    Integer expected = pending.remove(frame.frameIndex());
                    if (expected == null) continue;
                    int base = frame.paletteOverride() < 0 ? sheet.getPaletteIndex() : frame.paletteOverride();
                    var pieces = sheet.getFrame(frame.frameIndex()).pieces();
                    assertFalse(pieces.isEmpty());
                    for (var piece : pieces) {
                        assertEquals(expected.intValue(), (base + piece.paletteIndex()) & 3,
                                () -> fight + " frame " + frame.frameIndex());
                    }
                }
            }
        }
        assertTrue(pending.isEmpty(), () -> fight + " missing frames " + pending.keySet());
    }

    @Test
    void marbleHitFlashesWhiteFirstAndReplaysFromMidFlash() throws Exception {
        boot(false, List.of("s1"));
        open(new BossRushTestDriver("MZ"));
        approach("MZ");
        player().setInvulnerableFrames(600);
        advanceUntil(() -> vulnerableBoss() != null && vulnerableBoss().getState().routineSecondary == 2,
                300, "Marble ship finishes its entrance");
        var ship = vulnerableBoss();
        hitDuringObjectPass(ship, false);
        advanceUntil(() -> ship.getState().invulnerabilityTimer == 39, 4, "first flash write");
        assertEquals(0xEEE, marbleFlashColour());
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var white = registry.capture();
        for (int frame = 1; frame < 40; frame++) {
            tick();
            assertEquals(frame % 2 == 0 ? 0xEEE : 0, marbleFlashColour(), "flash " + frame);
        }
        assertNotNull(vulnerableBoss());

        registry.restore(white);
        assertEquals(0xEEE, marbleFlashColour());
        tick(); // no presentation on this tick
        tick();
        assertEquals(0xEEE, marbleFlashColour(), "skipped pictures must not shift the flash phase");
        tick();
        assertEquals(0, marbleFlashColour());
    }

    private static int marbleFlashColour() {
        // Headless ticks leave palette writes pending until the presentation pass.
        var level = GameServices.level().getCurrentLevel();
        PaletteWriteSupport.resolvePendingFrameWrites(GameServices.paletteOwnershipRegistryOrNull(),
                level, null, GameServices.graphics());
        return PaletteWriteSupport.segaWordFromColor(level.getPalette(1).getColor(1));
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 400, 800})
    void marbleKeepsTheGrassUnderTheRunnerWhenTheShipLeaves(int width) throws Exception {
        screenWidth = width;
        boot(false, List.of("s1"));
        open(new BossRushTestDriver("MZ", "SYZ").withPitStops("OFF"));
        approach("MZ");
        resolve("MZ");
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::startsRunway, 900, "Marble escape");
        var level = GameServices.level();
        var camera = GameServices.camera();
        assertEquals(width, camera.getWidth());
        int y = player().getCentreY();
        int x = player().getCentreX();
        int left = camera.getX();
        // The grassy slope behind Sonic is still visible when the ship retires.
        int grass = level.getChunkDescAt((byte) 0, 0x1A10, 0x2B0).get();
        tick();
        assertEquals(grass, level.getChunkDescAt((byte) 0, 0x1A10, 0x2B0).get());
        assertTrue(Math.abs(player().getCentreY() - y) <= 2, "the bank must not drop out from under Sonic");
        assertTrue(player().getCentreX() >= x && camera.getX() >= left, "the runway must not push Sonic back");
        // The widest picture reaches the end of the map with the slope
        // still in view. Follow that same column through each camera wrap.
        int column = 0x1A10;
        for (int i = 0; column >= camera.getX() && i < 120; i++) {
            assertSame(level, GameServices.level());
            assertEquals(grass, level.getChunkDescAt((byte) 0, column, 0x2B0).get());
            left = camera.getX();
            tick();
            if (camera.getX() < left) column -= 256;
        }
        assertTrue(column < camera.getX(), "scroll past the bank");
        com.openggf.level.PreparedLevelWorkerTestSync.awaitSubmittedWork();
        advanceUntil(() -> GameServices.level() != level, 1200, "run through to Spring Yard");
        approach("SYZ");
    }

    /** Eggman's machine, its pillars and the wall behind them leave by scrolling, never in view. */
    @Test
    void finalZoneStaysInThePictureUntilTheRunnerLeavesItBehind() throws Exception {
        screenWidth = 400;
        try (var context = PresentationOffscreenTestContext.openConfigured(screenWidth, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                boot(true, List.of("s1"));
                open(new BossRushTestDriver("FZ", "GHZ").withPitStops("OFF"));
                approach("FZ");
                resolve("FZ");
                input.handleKeyEvent(right, GLFW_PRESS);
                advanceUntil(driver::startsRunway, 900, "Final Zone escape");
                var level = GameServices.level();
                var camera = GameServices.camera();
                drawGameplay();
                var before = drawGameplay();
                int left = camera.getX();
                tick();
                double kept = sharedPicture(before, drawGameplay(), camera.getX() - left);
                assertTrue(kept > 0.8, "the room must not change when the floor starts to repeat: " + kept);
                assertTrue(level.getObjectManager().getActiveObjects().stream()
                        .noneMatch(AbstractBossInstance.class::isInstance), "what is left is only a picture");

                var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
                var inRoom = registry.capture();
                for (int i = 0; i < 20; i++) tick();
                var first = drawGameplay();
                registry.restore(inRoom);
                for (int i = 0; i < 20; i++) tick();
                assertEquals(1, sharedPicture(first, drawGameplay(), 0), "the room comes back with a rewind");

                advanceUntil(() -> com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(level), 200,
                        "nothing of the room is kept once it has scrolled away");
                assertFalse(player().getDead());
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    /** Two rings stand on the Wing Fortress deck when its exit starts to repeat. */
    @Test
    void ringsLeftInTheRoomCannotBeCollected() throws Exception {
        boot(false, List.of("s2"));
        open(new BossRushTestDriver("WFZ", "EHZ").withPitStops("OFF"));
        approach("WFZ");
        resolve("WFZ");
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::startsRunway, 900, "Wing Fortress escape");
        tick();
        var level = GameServices.level();
        var rings = level.getRingManager();
        var ring = rings.getActiveSpawns().stream()
                .filter(r -> !rings.isCollected(r) && Math.abs(r.y() - player().getCentreY()) < 8).findFirst().orElseThrow();
        int held = player().getRingCount();
        input.handleKeyEvent(right, GLFW_RELEASE);
        player().setXSpeed((short) 0);
        player().setGSpeed((short) 0);
        com.openggf.sprites.NativePositionOps.writeXPosPreserveSubpixel(player(), ring.x());
        tick();
        assertTrue(Math.abs(player().getCentreX() - ring.x()) < 8, "the runner must touch the ring");
        assertTrue(com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(level));
        assertFalse(rings.isCollected(ring), "a ring in the kept room is only scenery");
        assertEquals(held, player().getRingCount());
    }

    /** How much of the picture clear of the HUD is the same once the camera's step is taken out. */
    private static double sharedPicture(com.openggf.graphics.RgbaImage before, com.openggf.graphics.RgbaImage after,
            int scroll) {
        int same = 0, all = 0;
        for (int y = 60; y < 200; y++) {
            for (int x = 110; x < before.width() - 30; x++, all++) {
                if (before.argb(x + scroll, y) == after.argb(x, y)) same++;
            }
        }
        return same / (double) all;
    }

    @ParameterizedTest
    @CsvSource({"320, EDGE", "400, EDGE", "800, EDGE", "800, NATIVE"})
    void scrapBrainReachesTheFinalZoneThroughTheSupplyStop(int width, String mode) throws Exception {
        screenWidth = width;
        boot(false, List.of("s1"));
        GameServices.configuration().setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, mode);
        open(new BossRushTestDriver("SBZ", "FZ").withPitStops("EVERY_3RD"));
        approach("SBZ");
        assertFalse(GameServices.gameState().isActCompletionSignalActive());
        if (mode.equals("NATIVE")) {
            assertTrue(new com.openggf.level.RunwayBackgroundProbe().arenaMask().left() > 0,
                    "Hosted corridor entry keeps the left wall because the runner skipped the sign");
        }
        assertFalse(player().getDead());
        assertEquals(1, driver.loads);
        advanceUntil(() -> driver.loads != 1 || driver.startsRunway(), 900, "reach the switch");
        assertEquals(1, driver.loads, "the false floor must be in place before the runner crosses it");
        tick();
        assertEquals(8, GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(FalseFloorBlock.class::isInstance).count(), "the bridge stays in view after the switch");
        depart("SBZ");
        approach("FZ");
        assertEquals(1, driver.loads);
    }

    @ParameterizedTest
    @CsvSource({"s1,GHZ", "s1,MZ", "s1,SYZ", "s1,LZ", "s1,SLZ", "s1,SBZ", "s1,FZ", "s2,WFZ", "s2,DEZ1"})
    void retry(String game, String id) throws Exception {
        boot(false, List.of(game));
        open(new BossRushTestDriver(id));
        approach(id);
        killPlayer();
        int failed = loop.hostedRuns.hudTimeFrames();
        advanceUntil(() -> driver.loads == 2, 750, id + " native death retry");
        assertEquals(3, driver.handle.playerRings());
        assertEquals(failed, loop.hostedRuns.hudTimeFrames());
        approach(id);
        resolve(id);
        awaitVictoriousExit("return to results");
        assertEquals(1, driver.result().retries());
        assertTrue(driver.result().cleared());
        assertEquals(failed + driver.splitFrames().getFirst(), driver.result().totalFrames());
    }

    @ParameterizedTest
    @CsvSource({"GHZ,MZ", "MZ,SYZ", "SYZ,LZ", "LZ,SLZ", "SLZ,SBZ", "SBZ,FZ", "FZ,EHZ",
            "MTZ,WFZ", "WFZ,DEZ1", "DEZ1,DEZ2"})
    void cross(String first, String second) throws Exception {
        screenWidth = Integer.getInteger("openggf.test.trackWidth", WIDTH);
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(screenWidth, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE) : null) {
            try {
                // Capture each cartridge's own results without a second art source.
                boolean standalone = second.equals("MZ") || second.equals("DEZ2");
                boot(render, standalone ? List.of(second.equals("MZ") ? "s1" : "s2") : List.of("s1", "s2"));
                if (render) {
                    output = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-classics-" + screenWidth);
                    Files.createDirectories(output);
                }
                open(new BossRushTestDriver(first, second));
                var handle = driver.handle;
                approach(first);
                resolve(first);
                depart(first);
                assertSame(handle, driver.handle);
                assertEquals(1, driver.loads);
                arrivalFrom = first;
                approach(second);
                saveClassic(first + "-arena");
                resolve(second);
                awaitVictoriousExit("return to results");
                assertTrue(driver.result().cleared());
                assertEquals(2, driver.splitFrames().size());
                if (render && standalone) captureTally();
                assertEquals(driver.splitFrames().stream().mapToInt(Integer::intValue).sum(), driver.result().totalFrames());
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"SKDEZ2,s3k,400,EDGE,0x3400", "SKDEZ2,s3k,800,EDGE,0x3380", "SKDEZ2,s3k,800,NATIVE,0x3380",
            "EHZ,s2,800,NATIVE,0x27B0"})
    void fightOpensWithItsRoomAlreadyInPlace(String id, String game, int width, String drawMode, String left) throws Exception {
        screenWidth = width;
        boot(false, List.of(game));
        GameServices.configuration().setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, drawMode);
        open(BossRushTestDriver.cartridges("sonic", id).withPitStops("OFF"));
        for (int i = 0; i < 200; i++) {
            var camera = GameServices.camera();
            assertEquals(Integer.decode(left), camera.getX() - CameraPresentationAccess.inset(camera), "frame " + i);
            tick();
        }
    }

    /** Star Light has the shortest exit. The widest picture and one repeat of its floor must both fit. */
    @Test
    void starLightExitFitsTheWidestPicture() throws Exception {
        screenWidth = 800;
        boot(false, List.of("s1"));
        open(new BossRushTestDriver("SLZ", "FZ").withPitStops("OFF"));
        approach("SLZ");
        resolve("SLZ");
        input.handleKeyEvent(right, GLFW_PRESS);
        var level = GameServices.level();
        advanceUntil(() -> com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(level), 1_200, "the floor repeats");
    }

    @ParameterizedTest
    @CsvSource({"320,GHZ,EHZ", "426,GHZ,EHZ", "320,EHZ,GHZ", "426,EHZ,GHZ"})
    void holdingRightFromTheHitKeepsTheEscapeOnScreen(int width, String first, String next) throws Exception {
        screenWidth = width;
        boot(false, List.of("s1", "s2"));
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
        config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, width == WIDTH ? HEIGHT : 240);
        open(new BossRushTestDriver(first, next));
        approach(first);
        var view = GameServices.camera();
        assertEquals(width, view.getWidth());
        int left = first.equals("GHZ") ? 0x2960 : 0x28F0;
        int rightWall = first.equals("GHZ") ? 0x2960 : 0x2940;
        assertEquals(left, view.getMinX());
        assertEquals(rightWall, view.getMaxX());
        if (width > WIDTH) {
            // DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-198) fixes one
            // window. LevEvents_EHZ2_Routine2 (s2.asm:20428-20445) allows
            // $50 pixels of travel. Centre the whole accessible room.
            int inset = (width - WIDTH - (rightWall - left)) / 2;
            advanceUntil(() -> view.getX() == left - inset, 24, "the wide view settles on the whole room");
            assertEquals(inset, view.getX() + width - (rightWall + WIDTH));
        }
        resolve(first);
        var objects = GameServices.level().getObjectManager();
        var ship = objects.getActiveObjects().stream().filter(AbstractBossInstance.class::isInstance)
                .map(AbstractBossInstance.class::cast).filter(AbstractBossInstance::playingDefeat)
                .findFirst().orElseThrow();
        var camera = GameServices.camera();
        int clock = loop.hostedRuns.hudTimeFrames();
        int lastX = 0;
        input.handleKeyEvent(right, GLFW_PRESS);
        for (int i = 0; i < 1000 && !driver.restStopVisible(); i++) {
            if (driver.handle.bossDefeatPlaying()) {
                assertTrue(objects.getActiveObjects().contains(ship), "keep the native escape owner");
                lastX = ship.getX() - CameraPresentationAccess.leftWithShake(camera);
            }
            int previous = camera.getX();
            tick();
            assertFalse(driver.step.playerDead());
            assertFalse(loop.resolveFadeManager().isActive());
            assertEquals(clock, loop.hostedRuns.hudTimeFrames());
            assertEquals(List.of(clock), driver.splitFrames());
            boolean shipScrolling = width > WIDTH && first.equals("EHZ") && camera.getMinX() >= rightWall;
            if (driver.restStopVisible() || shipScrolling) {
                assertTrue(camera.getMinX() <= camera.getMaxX(), "do not ratchet beyond the arena");
                // When the fully visible room starts following the ship,
                // loc_2F460 (s2.asm:63712-63716) opens the wall by two.
                assertTrue(Math.abs(camera.getX() - previous) <= 2,
                        "continue the two-pixel arena release, delta " + (camera.getX() - previous));
            }
        }
        assertTrue(driver.restStopVisible());
        assertFalse(driver.handle.bossDefeatPlaying());
        assertTrue(lastX >= camera.getWidth() + 0x20, "ship retired inside view at " + lastX);
    }

    @ParameterizedTest
    @CsvSource({"ALL,23,true", "RINGS,23,false", "SHIELD,0,true", "NONE,0,false"})
    void carryOnlyIntoLastFight(String carry, int rings, boolean shield) throws Exception {
        boot(false, List.of("s2"));
        open(BossRushTestDriver.finale("sonic", carry, "EHZ", "DEZ1", "DEZ2").withPitStops("EVERY_BOSS"));
        approach("EHZ");
        driver.handle.setPlayerLoadout(23, com.openggf.game.ShieldType.BASIC);
        resolve("EHZ");
        depart("EHZ");
        approach("DEZ1");
        var carried = shield ? com.openggf.game.ShieldType.BASIC : null;
        assertEquals(rings, driver.handle.playerRings(), "apply carry before the corridor pair");
        assertEquals(carried, driver.handle.playerShield());
        resolve("DEZ1");
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::restStopVisible, 1250, "final stop");
        leaveStop();
        approach("DEZ2");
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(carried, driver.handle.playerShield());
        killPlayer();
        advanceUntil(() -> driver.loads == 2, 750, "retry at the filtered entry to Silver Sonic");
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(carried, driver.handle.playerShield());
        assertEquals(0x170, player().getCentreX());
        assertEquals(1, driver.splitFrames().size());
        approach("DEZ1");
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(carried, driver.handle.playerShield());
    }

    @Test
    void linkedDeathEggStopKeepsTheBossTrackUntilTheRobotTakesOver() throws Exception {
        boot(false, List.of("s2"));
        open(new BossRushTestDriver("DEZ1", "DEZ2").withPitStops("EVERY_BOSS"));
        var music = new ArrayList<Integer>();
        GameServices.audio().setRequestObserver((kind, id) -> {
            if (kind == AudioRequestObserver.RequestClass.MUSIC) music.add(id);
        });
        try {
            approach("DEZ1");
            resolve("DEZ1");
            advanceUntil(driver::startsRunway, 400, "Mecha Sonic releases the arena");
            assertEquals(List.of(Sonic2Music.DEATH_EGG.id, Sonic2Music.BOSS.id), music);
            depart("DEZ1");
            assertEquals(List.of(Sonic2Music.DEATH_EGG.id, Sonic2Music.BOSS.id), music);
            approach("DEZ2");
            assertTrue(GameServices.level().getObjectManager().getActiveObjects().stream()
                    .noneMatch(object -> object.getSpawn() != null
                            && object.getSpawn().objectId() == Sonic2ObjectIds.MECHA_SONIC), "first arena cleared");
            advanceUntil(() -> vulnerableBoss() != null, 900, "robot takes over");
            assertEquals(List.of(Sonic2Music.DEATH_EGG.id, Sonic2Music.BOSS.id, Sonic2Music.FINAL_BOSS.id), music);
        } finally {
            GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
        }
    }

    @ParameterizedTest
    @CsvSource({"800,s1,sonic,SYZ", "800,s3k,sonic,AIZ2", "800,s3k,sonic,FBZ2", "800,s3k,sonic,HCZ2",
            "528,s3k,knuckles,HCZ2K"})
    void runningStraightAtTheFirstBossStartsTheFightInAWidePicture(int width, String game, String runner, String fight)
            throws Exception {
        screenWidth = width;
        boot(false, List.of(game));
        open(BossRushTestDriver.cartridges(runner, fight).withPitStops("OFF"));
        input.handleKeyEvent(right, GLFW_PRESS);
        for (int i = 0; i < 200 && !driver.inFight(); i++) {
            tick();
            assertFalse(player().getDead(), fight + " dropped the runner");
        }
        assertTrue(driver.inFight(), fight + " never started");
    }

    @ParameterizedTest
    @CsvSource({"320,false", "426,true"})
    void linkedRetry(int width, boolean afterWingFortress) throws Exception {
        screenWidth = width;
        boot(false, List.of("s1", "s2"));
        var route = afterWingFortress ? new String[]{"WFZ", "DEZ1", "DEZ2", "GHZ"}
                : new String[]{"DEZ1", "DEZ2", "GHZ"};
        open(new BossRushTestDriver(route).withPitStops("EVERY_BOSS"));
        if (afterWingFortress) {
            approach("WFZ");
            resolve("WFZ");
            depart("WFZ");
        }
        int rings = driver.handle.playerRings();
        approach("DEZ1");
        resolve("DEZ1");
        depart("DEZ1");
        approach("DEZ2");
        killPlayer();
        int failed = loop.hostedRuns.hudTimeFrames();
        advanceUntil(() -> driver.loads == 2, 750, "linked retry");
        assertEquals(rings, driver.handle.playerRings());
        assertNull(driver.handle.playerShield(), "restore supplies from before the pair");
        assertEquals(0x170, player().getCentreX());
        assertEquals(afterWingFortress ? 1 : 0, driver.splitFrames().size());
        assertEquals(failed, loop.hostedRuns.hudTimeFrames());
        approach("DEZ1");
        resolve("DEZ1");
        depart("DEZ1");
        approach("DEZ2");
        resolve("DEZ2");
        depart("DEZ2");
        approach("GHZ");
        resolve("GHZ");
        awaitVictoriousExit("return to results");
        assertEquals(1, driver.result().retries());
        assertTrue(driver.result().cleared());
        assertEquals(route.length, driver.splitFrames().size());
        assertTrue(driver.result().totalFrames() > driver.splitFrames().stream().mapToInt(Integer::intValue).sum());
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 426})
    void hillTopKeepsTheRealBankWhileTheRunnerIsBelowIt(int width) throws Exception {
        screenWidth = width;
        boot(false, List.of("s2"));
        open(new BossRushTestDriver(true, "CNZ", "HTZ", "MCZ").withPitStops("EVERY_BOSS"));
        approach("CNZ");
        resolve("CNZ");
        depart("CNZ");
        approach("HTZ");
        resolve("HTZ");
        advanceUntil(() -> GameServices.camera().getMaxX() > ARENA_MAX[4], 850, "exit unlocked");
        player().setInvulnerableFrames(300);
        input.handleKeyEvent(right, GLFW_PRESS);
        // Intentionally miss the jump off the middle island.
        advanceUntil(() -> player().getCentreY() > 0x520, 160, "below the grass bank");
        advanceUntil(() -> player().getCentreX() >= 0x3090, 80, "under the lip of the exit");
        assertTrue(player().getCentreY() > 0x504);
        advanceUntil(() -> driver.restStopVisible() || driver.step.playerDead(), 100, "missed the bank");
        assertFalse(driver.restStopVisible(), "the exit cannot cover the player with a new floor");
        input.handleKeyEvent(right, GLFW_RELEASE);
        advanceUntil(() -> driver.loads == 2, 750, "retry on the near bank");
        assertEquals(1, driver.splitFrames().size(), "retain the split before Hill Top");
        approach("HTZ");
        resolve("HTZ");
        // The retry starts from rest. The first jump reaches the lower
        // step at the left of the island. Hop up before crossing the pit.
        input.handleKeyEvent(right, GLFW_PRESS);
        input.handleKeyEvent(jump, GLFW_PRESS);
        advanceUntil(() -> player().getCentreX() >= 0x2FC8, 60, "clear the step");
        input.handleKeyEvent(right, GLFW_RELEASE);
        input.handleKeyEvent(jump, GLFW_RELEASE);
        advanceUntil(() -> !player().getAir(), 60, "land on the grass");
        depart("HTZ");
        approach("MCZ");
    }

    @ParameterizedTest
    @CsvSource({"426,false", "320,true"})
    void classicChain(int width, boolean tails) throws Exception {
        screenWidth = width;
        boot(false, tails ? List.of("s2") : List.of("s1", "s2"));
        String[] ids = {"GHZ", "MZ", "SYZ", "LZ", "SLZ", "SBZ", "FZ", "EHZ", "CPZ", "ARZ",
                "CNZ", "HTZ", "MCZ", "OOZ", "MTZ", "WFZ", "DEZ1", "DEZ2"};
        if (tails) ids = java.util.Arrays.copyOfRange(ids, 7, ids.length);
        open(new BossRushTestDriver(tails, ids).withPitStops("EVERY_BOSS"));
        var handle = driver.handle;
        for (String id : ids) {
            approach(id);
            resolve(id);
            if (!id.equals("DEZ2")) depart(id);
        }
        awaitVictoriousExit("results after cross-game run");
        assertSame(handle, driver.handle);
        assertEquals(1, driver.loads);
        assertEquals(ids.length, driver.splitFrames().size());
        assertEquals(driver.splitFrames().stream().mapToInt(Integer::intValue).sum(), driver.result().totalFrames());
    }

    @ParameterizedTest
    @CsvSource({"EVERY_3RD,GHZ+EHZ+CPZ", "OFF,GHZ+EHZ+CPZ", "OFF,DEZ1+DEZ2"})
    void directJoinWithoutPitStopPreservesSeamlessRunwayAndSplitIdentity(String mode, String route) throws Exception {
        String[] ids = route.split("[+]");
        boolean linkedOnly = ids[0].equals("DEZ1");
        boot(false, linkedOnly ? List.of("s2") : List.of("s1", "s2"));
        open(new BossRushTestDriver(ids).withPitStops(mode));
        var handle = driver.handle;
        for (int i = 0; i < ids.length; i++) {
            String id = ids[i];
            approach(id);
            resolve(id);
            assertEquals(List.of(ids).subList(0, i + 1), driver.splitIds());
            if (i + 1 < ids.length) depart(id);
        }
        awaitVictoriousExit("direct-join run finishes cleanly");
        assertSame(handle, driver.handle);
        assertEquals(1, driver.loads);
        assertTrue(driver.result().cleared());
        assertEquals(List.of(ids), driver.splitIds());
        assertEquals(driver.splitFrames().stream().mapToInt(Integer::intValue).sum(), driver.result().totalFrames());
    }
}
