package com.openggf;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.LevelRingDisplay;
import com.openggf.game.ShieldType;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.events.Sonic3kLRZEvents;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesHpzInstance;
import com.openggf.game.sonic3k.objects.DdzEndBossObjectInstance;
import com.openggf.game.sonic3k.objects.Fbz2SubbossInstance;
import com.openggf.game.sonic3k.objects.FbzMinibossInstance;
import com.openggf.game.sonic3k.objects.FlyingBatteryTestContacts;
import com.openggf.game.sonic3k.objects.LateIslandContacts;
import com.openggf.game.sonic3k.objects.MhzMinibossInstance;
import com.openggf.game.sonic3k.objects.SozEndBossInstance;
import com.openggf.game.sonic3k.objects.SozMinibossInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossWeatherMachineChild;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.RunwayGroundCheck;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.boss.InstagibBossTarget;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.sprites.playable.SuperState;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** The host must cross each real arena edge and publish the next one with a single launch. */
class TestBossRushIsland extends BossRushClassicRoute {
    private List<String> installed = List.of("s3k");
    private boolean fromSetup;
    private String segment;
    private RgbaImage deathEggSky;
    private boolean captured;
    private int expectedLoads = 1;
    private boolean retry;
    private int initialRings = -1;
    private int flightRings = -1;
    private boolean flight;
    private boolean noFinalCarry;
    private Short controlledSpeed;
    private boolean postJump;
    private boolean lowerDeck;
    private boolean pursuing;

    @ParameterizedTest
    @ValueSource(strings = {"OOZ", "GHZ"})
    void arenaTriggerEndsTheRunwayPicture(String destination) throws Exception {
        installed = destination.equals("GHZ") ? List.of("s1", "s2") : List.of("s2");
        screenWidth = 800;
        withGame(true, () -> {
            open(BossRushTestDriver.cartridges("sonic", "EHZ", destination).withPitStops("OFF"));
            approach("EHZ");
            resolve("EHZ");
            // A headless advance alone never retains the outgoing terrain.
            var source = GameServices.level();
            input.handleKeyEvent(right, GLFW_PRESS);
            for (int i = 0; i < 1500 && GameServices.level() == source; i++) {
                tick();
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                loop.renderHostedRunOverlay();
            }
            assertNotSame(source, GameServices.level());
            assertNotNull(driver.handle.runwayJoin(), "the crossing still shows the old terrain");
            approach(destination);
            var picture = drawGameplay();
            int masked = RunwayBackgroundProbe.opaqueLeftColumns(screenWidth);
            if (destination.equals("OOZ")) {
                assertTrue(masked > 0, "Oil Ocean must cover the left margin");
                // The opaque mask is dark grain, well below Emerald Hill’s blue sky.
                for (int x = 0; x < masked; x++) {
                    assertTrue((picture.argb(x, HEIGHT / 2) & 255) < 64, "previous sky at column " + x);
                }
            }
            // Green Hill's join reaches into the playable picture, beyond the mask.
            assertNull(driver.handle.runwayJoin(), "the arena has taken over the whole picture");
        });
    }

    @Test
    void repeatedUnderwaterJumpsWithABubbleShieldLeaveTheRunway() throws Exception {
        withGame(false, () -> {
            open(BossRushTestDriver.cartridges("sonic", "HCZ1", "HCZ2").withPitStops("OFF"));
            approachIsland("HCZ1");
            resolve("HCZ1", 1);
            driver.handle.setPlayerLoadout(20, ShieldType.BUBBLE);
            var source = GameServices.level();
            var outgoing = player();
            buttons(INPUT_RIGHT);
            advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(source), 1000, "open the runway");
            for (int i = 0; i < 4; i++) stepProtected();
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertTrue(player().isInWater());
            for (int i = 0; i < 300 && GameServices.level() == source; i++) {
                buttons(INPUT_RIGHT | (i % 120 < 20 ? INPUT_JUMP : 0));
                stepProtected();
            }
            assertNotSame(source, GameServices.level());
            assertTrue(outgoing.getAir() && outgoing.isInWater(), "leave in mid-jump");
            assertTrue(player().getAir() && player().isInWater());
            assertEquals(outgoing.getXSpeed(), player().getXSpeed());
            assertEquals(outgoing.getYSpeed(), player().getYSpeed());
            assertEquals(ShieldType.BUBBLE, player().getShieldType());
            assertEquals("HCZ2", driver.currentEncounterId());
            buttons(INPUT_RIGHT);
            advanceUntil(driver::inFight, 600, "the next arena starts");
        });
    }

    @Test
    void spinDashJumpCarriesTheFasterStrideIntoMushroomHillTwo() throws Exception {
        withGame(false, () -> {
            open(BossRushTestDriver.cartridges("sonic", "MHZ1", "MHZ2").withPitStops("OFF"));
            var source = GameServices.level();
            buttons(INPUT_RIGHT);
            advanceUntil(driver::inFight, 1500, "Mushroom Hill miniboss");

            // Chase the woodcutter and jump on landing. Play through the fight with
            // ordinary input so the escape starts with the runner's own momentum.
            int jumpFrames = 0;
            for (int i = 0; i < 4800 && !driver.step.bossDefeated(); i++) {
                int target = source.getObjectManager().getActiveObjects().stream()
                        .filter(o -> o instanceof MhzMinibossInstance && !o.isDestroyed())
                        .mapToInt(ObjectInstance::getX).findFirst().orElse(GameServices.camera().getX() + 160);
                int ahead = player().getCentreX() + player().getXSpeed() / 64;
                int dx = target + 8 - ahead;
                int steer = dx > 10 ? INPUT_RIGHT : dx < -10 ? INPUT_LEFT : 0;
                if (!player().getAir() && jumpFrames < 0) jumpFrames = 40;
                buttons(steer | (jumpFrames-- > 0 ? INPUT_JUMP : 0));
                tick();
            }
            assertTrue(driver.step.bossDefeated());
            stopOnRunway(source);
            spinDashJump();
            verifyFastTransfer(source, "MHZ2");
        });
    }

    @Test
    void spinDashJumpCarriesTheFasterStrideOutOfChemicalPlant() throws Exception {
        installed = List.of("s2");
        withGame(false, () -> {
            open(BossRushTestDriver.cartridges("sonic", "CPZ", "ARZ").withPitStops("OFF"));
            approach("CPZ");
            resolve("CPZ");
            var source = GameServices.level();
            stopOnRunway(source);
            spinDashJump();
            verifyFastTransfer(source, "ARZ");
        });
    }

    @Test
    void coastAboveRunningSpeedOutOfSpringYard() throws Exception {
        installed = List.of("s1");
        withGame(false, () -> {
            open(BossRushTestDriver.cartridges("sonic", "SYZ", "SLZ").withPitStops("OFF"));
            approach("SYZ");
            resolve("SYZ");
            var source = GameServices.level();
            stopOnRunway(source);

            // Sonic 1 has no Spin Dash and pressing Right clamps speed.
            // Seed a fast ground speed once, then coast with normal friction.
            player().setGSpeed((short) 0xC00);
            player().setXSpeed((short) 0xC00);
            advanceUntil(() -> GameServices.level() != source, 180, "coast across the join");
            assertTrue(player().getGSpeed() > player().getMax());
            assertEquals("SLZ", driver.currentEncounterId());
            assertEquals(1, driver.loads);
        });
    }

    private void stopOnRunway(LevelManager source) throws Exception {
        buttons(INPUT_RIGHT);
        advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(source), 1000, "open the runway");
        buttons(0);
        advanceUntil(() -> !player().getAir() && player().getGSpeed() == 0, 300, "stop on the runway");
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
    }

    private void spinDashJump() throws Exception {
        buttons(INPUT_DOWN);
        tick();
        tick();
        for (int tap = 0; tap < 8; tap++) {
            buttons(INPUT_DOWN | INPUT_JUMP);
            tick();
            buttons(INPUT_DOWN);
            tick();
        }
        buttons(INPUT_RIGHT);
        for (int i = 0; i < 3; i++) tick();
        buttons(INPUT_RIGHT | INPUT_JUMP);
        tick();
        tick();
        buttons(INPUT_RIGHT);
        advanceUntil(() -> !player().getAir() && !player().getRolling(), 120, "land running");
    }

    private void verifyFastTransfer(LevelManager source, String next) throws Exception {
        int speed = player().getGSpeed();
        assertTrue(speed > player().getMax(), "the jump must leave Sonic above his running cap");
        advanceUntil(() -> GameServices.level() != source, 400, "transfer without braking");
        assertEquals(speed, player().getGSpeed());
        assertEquals(next, driver.currentEncounterId());
        advanceUntil(driver::inFight, 600, "the next arena starts");
        assertEquals(1, driver.loads);
    }

    @ParameterizedTest
    @CsvSource({"320,GHZ,run", "426,GHZ,run", "320,AIZ1,run", "426,AIZ1,run",
            "320,GHZ,roll", "426,GHZ,roll", "320,AIZ1,roll", "426,AIZ1,roll",
            "320,GHZ,left-left", "320,GHZ,left-right", "320,GHZ,right-left", "320,GHZ,right-right",
            "426,GHZ,left-left", "426,GHZ,left-right", "426,GHZ,right-left", "426,GHZ,right-right",
            "320,AIZ1,left-left", "320,AIZ1,left-right", "320,AIZ1,right-left", "320,AIZ1,right-right",
            "426,AIZ1,left-left", "426,AIZ1,left-right", "426,AIZ1,right-left", "426,AIZ1,right-right",
            // Full solids, taller decks and the shorter jump need a clear side too.
            "320,ICZ1K,right-right", "426,ICZ1K,left-right",
            "320,MHZ1,right-left", "426,MHZ1,left-right",
            "320,LRZ3,left-right", "426,LRZ3,right-right"})
    void floorLaneAndRaisedSupplies(int width, String first, String path) throws Exception {
        screenWidth = width;
        boolean island = !first.equals("GHZ");
        installed = List.of(island ? "s3k" : "s1");
        boolean render = path.equals("run") && PresentationOffscreenTestContext.requested();
        withGame(render, () -> crossSupplyRoom(first, path, island, render));
    }

    private void crossSupplyRoom(String first, String path, boolean island, boolean render) throws Exception {
        enterSupplyRoom(first, island);
        int rings = driver.handle.playerRings();
        int clock = loop.hostedRuns.hudTimeFrames();
        // Complete both the decode and the staged world preparation before
        // the test can release its source ROM and tear the session down.
        tick();
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertEquals(island ? 4 : 2, driver.monitors().size());
        if (path.contains("-")) {
            boolean left = path.startsWith("left");
            int side = path.endsWith("left") ? -1 : 1;
            var item = left ? (island && side > 0 ? MonitorContent.FIRE_SHIELD : MonitorContent.RINGS)
                    : !island ? MonitorContent.BASIC_SHIELD
                    : side < 0 ? MonitorContent.LIGHTNING_SHIELD : MonitorContent.BUBBLE_SHIELD;
            var steering = takeMonitor(item, side);
            if (!island) assertTrue(steering.maximumDip > 0,
                    "the standing player pushes down the native platform and its casing");
            assertEquals(switch (item) {
                case RINGS -> null;
                case BASIC_SHIELD -> ShieldType.BASIC;
                case FIRE_SHIELD -> ShieldType.FIRE;
                case LIGHTNING_SHIELD -> ShieldType.LIGHTNING;
                case BUBBLE_SHIELD -> ShieldType.BUBBLE;
                default -> throw new AssertionError();
            }, driver.handle.playerShield());
            assertEquals(rings + (item == MonitorContent.RINGS ? 10 : 0), driver.handle.playerRings(),
                    "the jump spends exactly one offer");
            assertEquals(clock, loop.hostedRuns.hudTimeFrames());
            if (island && item == MonitorContent.RINGS) {
                // The other casing is still solid. Step off the same side,
                // then pass underneath without collecting an extra item.
                assertEquals(96, driver.monitorX(MonitorContent.FIRE_SHIELD));
                steerStop(INPUT_LEFT);
                advanceUntil(() -> driver.stopView().runnerX() < 44 && driver.stopView().grounded(), 180,
                        "back down to the floor");
            }
            leaveStop();
            assertEquals(item == MonitorContent.RINGS, driver.handle.playerShield() == null);
            assertEquals(rings + (item == MonitorContent.RINGS ? 10 : 0), driver.handle.playerRings());
        } else {
            boolean roll = path.equals("roll");
            if (roll) {
                // A roll gets friction, not acceleration. Take a full run-up
                // even when the previous fight ended right beside the stop.
                buttons(INPUT_LEFT);
                advanceUntil(() -> driver.stopView().runnerX() <= -272, 280, "room to accelerate");
                buttons(INPUT_RIGHT);
            }
            advanceUntil(() -> driver.stopView().runnerX() >= -24, 400, "approach the clear lane");
            if (roll) {
                buttons(INPUT_DOWN);
                advanceUntil(() -> player().getRolling(), 4, "enter a ground roll");
            }
            boolean checkedSign = false;
            int rightmost = -1;
            for (int i = 0; i < 260 && driver.restStopVisible(); i++) {
                var view = driver.stopView();
                if (view.runnerX() > 0 && view.runnerX() < 320) {
                    assertEquals(roll, player().getRolling(), () -> "cross the room " + view);
                    assertFalse(player().getAir() || player().isOnObject() || player().getPushing());
                    assertTrue(player().getXSpeed() > 0, "no contact with either platform");
                    rightmost = view.runnerX();
                }
                if (render && !checkedSign && view.runnerX() >= 160) {
                    var frame = verifyStopPicture(first, false);
                    if (island) assertPlayClock(frame, clock);
                    // Check the face and the bottom sixteen pixels independently. The
                    // classic post is one mapping. Angel Island needs a separate stub.
                    assertSignPixels(frame, island ? Sonic3kObjectArtKeys.END_SIGN : ObjectArtKeys.SIGNPOST,
                            island ? 3 : 0, 32, false);
                    assertSignPixels(frame, island ? Sonic3kObjectArtKeys.SIGNPOST_STUB : ObjectArtKeys.SIGNPOST,
                            0, island ? 8 : 32, true);
                    checkedSign = true;
                }
                if (view.runnerX() >= 320 && roll) buttons(INPUT_RIGHT);
                assertNull(view.hit());
                assertEquals(clock, loop.hostedRuns.hudTimeFrames());
                tick();
            }
            if (render) assertTrue(checkedSign, "reached the sign while both supplies were intact");
            assertTrue(rightmost >= 280 && !driver.restStopVisible(),
                    () -> "pass the last box and exit " + driver.stopView());
            assertEquals(rings, driver.handle.playerRings());
            assertNull(driver.handle.playerShield());
        }
        assertFalse(player().isOnObject(), "the platform cannot carry the runner out");
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
    }

    private void assertPlayClock(RgbaImage frame, int frames) throws java.io.IOException {
        // ArtUnc_HUDDigits (sonic3k.asm:18241-18243). Compare with the
        // cartridge itself, including the two slices of the lower dot.
        var tiles = com.openggf.util.PatternDecompressor.fromBytes(GameServices.rom().getRom().readBytes(
                com.openggf.game.sonic3k.constants.Sonic3kConstants.ART_UNC_HUD_DIGITS_ADDR, 22 * 32));
        int[] palette = PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), 1);
        assertNotNull(palette);
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        int origin = com.openggf.level.objects.HudProfileAccess.nativeOriginX(GameServices.graphics(), width);
        int cell = origin + 56;
        String text = com.openggf.game.LevelTimer.displayTime(frames, true);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int first = c == ':' || c == '.' ? 20 : (c - '0') * 2;
            int opaque = 0, matches = 0;
            for (int y = 0; y < 16; y++) {
                if (c == '.' && (y < 7 || y > 9)) continue;
                for (int x = 0; x < 8; x++) {
                    int ink = tiles[first + y / 8].getPixel(x, y % 8);
                    if (ink == 0) continue;
                    opaque++;
                    int px = (2 * (cell + x) + 1) * frame.width() / (2 * width);
                    int rgb = palette[ink];
                    int py = 24 + y + (c == '.' ? 2 : 0);
                    if (((frame.argb(px, py) ^ rgb) & 0xFFFFFF) == 0) matches++;
                }
            }
            assertTrue(opaque > 0 && matches * 10 >= opaque * 9,
                    text + " cell " + i + " native pixels " + matches + "/" + opaque);
            cell += first == 20 ? 6 : 8;
        }
    }

    @ParameterizedTest
    @CsvSource({"320,FBZ2", "426,FBZ2", "320,AIZ1", "426,AIZ1"})
    void ringGrantUpdatesNativeHudAtTheIconApex(int width, String first) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(PresentationOffscreenTestContext.requested());
        screenWidth = width;
        withGame(true, () -> {
            boolean linked = first.equals("FBZ2");
            if (linked) {
                enterHeldRoom(first, "HANG", "sonic");
            } else {
                enterSupplyRoom(first, true);
                tick();
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
            }
            var level = GameServices.level();
            int frame = level.getFrameCounter();
            int clock = loop.hostedRuns.hudTimeFrames();
            int rings = driver.handle.playerRings();
            assertEquals(rings, LevelRingDisplay.value(level.getLevelGamestate()));
            var before = stopHudPixels(rings, clock);
            // takeMonitor continues to landing. Inspect the actual hit before any further input.
            var steering = new BossRushStopInput(-1);
            int box = driver.monitorX(MonitorContent.RINGS);
            for (int i = 0; i < 420 && driver.stopView().hit() == null; i++) {
                steerStop(steering.seek(driver.stopView(), box));
                tick();
            }
            assertEquals(MonitorContent.RINGS, driver.stopView().hit());
            assertEquals(rings, driver.handle.playerRings(), "no advance credit for a broken shell");
            assertTrue(driver.handle.runwayRewardPending());
            steerStop(0);
            for (int i = 1; i <= 32; i++) {
                assertEquals(rings, driver.handle.playerRings(), "icon rise " + i);
                assertEquals(clock, loop.hostedRuns.hudTimeFrames());
                tick();
            }
            assertFalse(driver.handle.runwayRewardPending());
            assertEquals(rings + 10, driver.handle.playerRings());
            assertEquals(clock, loop.hostedRuns.hudTimeFrames());
            assertEquals(linked, frame == level.getFrameCounter(), "only the linked stop holds the act");
            assertEquals(linked ? rings : rings + 10, LevelRingDisplay.value(level.getLevelGamestate()),
                    "the running act publishes the reward, the held act retains its old digits");
            assertNotEquals(before, stopHudPixels(rings + 10, clock), "visible RINGS tens changed at payoff");
        });
    }

    private java.util.BitSet stopHudPixels(int rings, int clock) throws java.io.IOException {
        var control = belowHud();
        var full = drawGameplay();
        assertPlayClock(full, clock);
        assertHudGlyph(control, full, true, 56, 3);
        assertHudGlyph(control, full, false, 80, rings % 10);
        return rings < 10 ? new java.util.BitSet() : assertHudGlyph(control, full, false, 72, rings / 10 % 10);
    }

    private void checkFlightRings(int rings, int[] palette) {
        var control = belowHud();
        var full = drawGameplay();
        assertHudGlyph(control, full, false, 80, rings % 10, palette);
        if (rings >= 10) assertHudGlyph(control, full, false, 72, rings / 10 % 10, palette);
    }

    private java.util.BitSet assertHudGlyph(RgbaImage control, RgbaImage full, boolean lives, int column, int digit) {
        return assertHudGlyph(control, full, lives, column, digit, displayedHudPalette());
    }

    private int[] displayedHudPalette() {
        // A running act can already have cycled a colour for the next upload.
        return PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), 1);
    }

    private java.util.BitSet assertHudGlyph(RgbaImage control, RgbaImage full, boolean lives, int column,
                                           int digit, int[] palette) {
        var art = GameServices.level().getObjectRenderManager().getArtProvider();
        assertNotNull(palette);
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        int origin = com.openggf.level.objects.HudProfileAccess.nativeOriginX(GameServices.graphics(), width);
        var units = new java.util.BitSet();
        // Compare each glyph with the same tick without the HUD, so
        // scrolling cannot fake a grant.
        var tiles = lives ? art.getHudLivesNumbers() : art.getHudDigitPatterns();
        int first = lives ? digit : 2 * digit;
        int opaque = 0, matched = 0, visible = 0;
        for (int y = 0; y < (lives ? 8 : 16); y++) for (int x = 0; x < 8; x++) {
            int px = (2 * (origin + column + x) + 1) * full.width() / (2 * width);
            int py = (lives ? 208 : 40) + y;
            int rgb = full.argb(px, py);
            boolean changed = ((rgb ^ control.argb(px, py)) & 0xFFFFFF) != 0;
            if (!lives && changed) units.set(y * 8 + x);
            int ink = tiles[first + y / 8].getPixel(x, y % 8);
            if (ink == 0) continue;
            opaque++;
            if (((rgb ^ palette[ink]) & 0xFFFFFF) != 0) continue;
            matched++;
            if (changed) visible++;
        }
        assertTrue(matched * 10 >= opaque * 9 && visible >= 8,
                (lives ? "lives " : "rings ") + digit + " native ink " + matched + "/" + opaque + ", visible " + visible);
        return units;
    }

    private void assertSignPixels(RgbaImage frame, String key, int mapping, int aboveFloor, boolean pole) {
        var level = GameServices.level();
        var sheet = level.getObjectRenderManager().getSheet(key);
        assertNotNull(sheet, key);
        int[] colours = new int[64];
        for (int i = 0; i < colours.length; i++) {
            colours[i] = PlaneRasterizer.argb(level.getCurrentLevel().getPalette(i / 16).getColor(i % 16));
        }
        var expected = SpriteMappingRasterizer.rasterize(sheet.getFrame(mapping), sheet.getPatterns(),
                colours, sheet.getPaletteIndex(), 0);
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        var view = driver.stopView();
        int left = view.left() + 288 - expected.originX();
        int top = view.floorY() - aboveFloor - expected.originY();
        assertTrue(left >= 0 && left + expected.width() <= width && top >= 0 && top + expected.height() <= screenHeight,
                key + " clipped in " + view);
        int opaque = 0, matches = 0;
        for (int y = 0; y < expected.height(); y++) {
            if (pole != (top + y >= view.floorY() - 16)) continue;
            for (int x = 0; x < expected.width(); x++) {
                int colour = expected.argb()[y * expected.width() + x];
                if (colour == 0) continue;
                opaque++;
                int px = (2 * (left + x) + 1) * frame.width() / (2 * width);
                if (((frame.argb(px, top + y) ^ colour) & 0xFFFFFF) == 0) matches++;
            }
        }
        assertTrue(opaque > 0 && matches * 10 >= opaque * 9,
                key + (pole ? " pole " : " face ") + matches + "/" + opaque + " native pixels in " + view);
    }

    @ParameterizedTest
    @CsvSource({"320,FBZ2,HANG,sonic,-1", "426,FBZ2,HANG,sonic,1",
            "320,LBZ2K,BIGARM,knuckles,1", "426,LBZ2K,BIGARM,knuckles,-1"})
    void nativePlatformsInHeldRoom(int width, String first, String second, String runner, int side) throws Exception {
        screenWidth = width;
        boot(false, installed);
        enterHeldRoom(first, second, runner);
        int clock = loop.hostedRuns.hudTimeFrames();
        int heldFrame = GameServices.level().getFrameCounter();
        int heldX = player().getCentreX();
        int rings = driver.handle.playerRings();
        takeMonitor(side < 0 ? MonitorContent.LIGHTNING_SHIELD : MonitorContent.BUBBLE_SHIELD, side);
        assertEquals(side < 0 ? ShieldType.LIGHTNING : ShieldType.BUBBLE, driver.handle.playerShield());
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(heldX, player().getCentreX(), "only the runner can ride the platform");
        assertEquals(heldFrame, GameServices.level().getFrameCounter());
        assertEquals(clock, loop.hostedRuns.hudTimeFrames());
        leaveStop();
        assertEquals(clock, loop.hostedRuns.hudTimeFrames());
    }

    @ParameterizedTest
    @CsvSource({"s1,GHZ,false", "s2,EHZ,false", "s2,EHZ,true", "s3k,AIZ1,false"})
    void jumpIntoTheUndersideOfTheRingMonitor(String game, String first, boolean graze) throws Exception {
        screenWidth = 426;
        installed = List.of(game);
        withGame(false, () -> {
            boolean island = game.equals("s3k");
            enterSupplyRoom(first, island);
            tick();
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            int rings = driver.handle.playerRings();
            var room = LevelFrameRuntimeAccess.runwayStop(GameServices.level());
            int x = driver.monitorX(MonitorContent.RINGS);
            // One box width leaves room for the rebound. Jumping half a
            // box earlier catches the corner later in Sonic's arc instead.
            int takeoff = x - (graze ? 48 : 32);
            buttons(INPUT_RIGHT);
            advanceUntil(() -> room.runnerX() >= takeoff, 300, "takeoff under the first monitor");
            assertTrue(room.grounded());
            int home = room.monitorY(x) - room.floorY();
            buttons(INPUT_RIGHT | INPUT_JUMP);
            tick();
            assertTrue(player().getYSpeed() < 0);
            for (int i = 0; i < 14 && player().getYSpeed() < 0 && room.hit() == null; i++) tick();
            assertEquals(rings, driver.handle.playerRings());
            if (island) {
                // Touch_Monitor (sonic3k.asm:20836-20910) breaks the upright box.
                assertEquals(MonitorContent.RINGS, room.hit());
                assertTrue(room.rewardPending());
                buttons(0);
                tick();
                assertNull(room.hit(), "the broken shell cannot report a second hit");
                advanceUntil(() -> !room.rewardPending(), 32, "S3K contents dispatch");
                assertEquals(rings + 10, driver.handle.playerRings());
            } else {
                // React_Monitor (_incObj/Sonic ReactToItem.asm:211-241) and
                // Touch_Monitor (s2.asm:85439-85476) pop the box and reverse Y.
                assertTrue(player().getYSpeed() > 0, "underside rebound");
                assertNull(room.hit());
                assertFalse(room.rewardPending());
                assertTrue(room.monitorY(x) - room.floorY() < home, "the intact casing rises");
                assertTrue(driver.restStopOffersRings());
                buttons(0);
                if (graze) {
                    // Touch_Monitor (s2.asm:85439-85476) tests velocity and
                    // animation again on the next overlap. The box can now
                    // break on the downward roll after the upward bump.
                    tick();
                    assertEquals(MonitorContent.RINGS, room.hit());
                    assertTrue(room.rewardPending());
                    assertEquals(rings, driver.handle.playerRings());
                    advanceUntil(() -> !room.rewardPending(), 32, "second contact pays at the apex");
                    assertEquals(rings + 10, driver.handle.playerRings());
                    return;
                }
                advanceUntil(() -> {
                    assertNull(room.hit(), "no second rolling contact during the fall");
                    return room.monitorY(x) - room.floorY() == home;
                }, 30, "return to the ledge");
                assertTrue(driver.restStopOffersRings());
                assertEquals(rings, driver.handle.playerRings());
            }
        });
    }

    private void enterSupplyRoom(String first, boolean island) throws Exception {
        var route = switch (first) {
            case "GHZ" -> BossRushTestDriver.cartridges("sonic", first, "MZ");
            case "EHZ" -> BossRushTestDriver.cartridges("sonic", first, "CPZ");
            case "ICZ1K" -> BossRushTestDriver.cartridges("knuckles", first, "ICZ2");
            case "MHZ1" -> BossRushTestDriver.cartridges("knuckles", first, "MHZ2");
            case "LRZ3" -> BossRushTestDriver.cartridges("sonic", first, "HPZ");
            default -> BossRushTestDriver.cartridges("sonic", first, "AIZ2");
        };
        open(route);
        segment = "supply-" + first;
        if (island) {
            approachIsland(first);
            resolve(first, 1);
        } else {
            approach(first);
            resolve(first);
        }
        buttons(INPUT_RIGHT);
        climbOffTheLava(first, () -> { });
        advanceUntil(driver::restStopVisible, 1000, "start of the supply track");
    }

    @ParameterizedTest
    @CsvSource({"s2,EHZ", "s3k,AIZ1"})
    void superKeyKeepsTheTransformationPoseOnTheGround(String game, String fight) throws Exception {
        installed = List.of(game);
        withGame(false, () -> {
            open(BossRushTestDriver.cartridges("sonic", fight));
            if (game.equals("s2")) approach(fight);
            else approachIsland(fight);
            buttons(0);
            advanceUntil(() -> !player().getAir() && player().getGSpeed() == 0, 180, "stand still");
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, true);
            int key = config.getInt(SonicConfiguration.SUPER_SONIC_DEBUG_KEY);
            input.handleKeyEvent(key, GLFW_PRESS);
            tick();
            input.handleKeyEvent(key, GLFW_RELEASE);
            var form = player().getSuperStateController();
            assertEquals(SuperState.TRANSFORMING, form.getState());
            for (int i = 0; i < 60 && form.getState() == SuperState.TRANSFORMING; i++) {
                assertEquals(0x1F, player().getAnimationId(), "transformation frame " + i);
                tick();
            }
            assertEquals(SuperState.SUPER, form.getState());
        });
    }

    @Test
    void linkedStopKeepsSuperColoursMoving() throws Exception {
        withGame(true, () -> {
            enterHeldRoom("FBZ2", "HANG", "sonic");
            var level = GameServices.level();
            int frame = level.getFrameCounter();
            var graphics = GameServices.graphics();
            int[] scenery = PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 2);
            int blue = PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0)[3];
            var form = player().getSuperStateController();
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, true);
            int key = config.getInt(SonicConfiguration.SUPER_SONIC_DEBUG_KEY);
            input.handleKeyEvent(key, GLFW_PRESS);
            tick();
            input.handleKeyEvent(key, GLFW_RELEASE);
            assertEquals(SuperState.TRANSFORMING, form.getState());
            int rings = player().getRingCount();
            int drain = form.captureRewindState().ringDrainCounter();
            for (int i = 1; i < 26; i++) tick();
            assertEquals(SuperState.SUPER, form.getState());
            int gold = PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0)[3];
            assertNotEquals(blue, gold, "the runner must show the completed transformation");

            buttons(INPUT_RIGHT);
            boolean cycled = false;
            // Hyper Sonic reloads 4 on expiry. Include the input that closes the room.
            for (int i = 0; driver.restStopVisible() && i < 500; i++) {
                int timer = form.captureRewindState().paletteTimer();
                tick();
                cycled |= gold != PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0)[3];
                assertEquals(timer == 0 ? 4 : timer - 1, form.captureRewindState().paletteTimer());
            }
            assertFalse(driver.restStopVisible());
            assertTrue(cycled, "the displayed colours keep changing");
            assertArrayEquals(scenery, PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 2));
            assertEquals(frame, level.getFrameCounter());
            assertEquals(rings, player().getRingCount());
            assertEquals(drain, form.captureRewindState().ringDrainCounter());
        });
    }

    private void enterHeldRoom(String first, String second, String runner) throws Exception {
        open(BossRushTestDriver.cartridges(runner, first, second));
        segment = "linked-" + first;
        approachIsland(first);
        resolve(first, 1);
        buttons(0);
        advanceUntil(driver::restStopVisible, 600, "open held room");
    }

    @ParameterizedTest
    @CsvSource({"320,GHZ,false", "426,GHZ,false", "320,LBZ2K,false", "426,LBZ2K,false",
            "320,GHZ,true", "426,GHZ,true"})
    void runnerInFrontOfSupplyDeck(int width, String first, boolean stand) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(PresentationOffscreenTestContext.requested());
        screenWidth = width;
        boolean linked = first.equals("LBZ2K");
        installed = List.of(linked ? "s3k" : "s1");
        withGame(true, () -> {
            if (linked) {
                enterHeldRoom(first, "BIGARM", "knuckles");
            } else {
                enterSupplyRoom(first, false);
                tick();
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
            }

            var room = LevelFrameRuntimeAccess.runwayStop(GameServices.level());
            int box = driver.monitorX(MonitorContent.RINGS);
            if (stand) {
                var climb = new BossRushStopInput(-1);
                for (int step = 0; step < 420; step++) {
                    steerStop(climb.seek(driver.stopView(), box));
                    tick();
                    var view = driver.stopView();
                    if (room.onPlatform() && view.grounded() && Math.abs(view.runnerX() - box) <= 26) {
                        assertNull(view.hit(), "stand against the intact box");
                        verifyRunnerInFront(first, room.monitorY(box) + 16);
                        saveDeckPicture(first + "-standing");
                        return;
                    }
                }
                fail("missed the left platform");
            }
            // Both native decks are top-solid. Run up as in the lane check,
            // then rise through the left deck instead of jumping round its side.
            buttons(INPUT_RIGHT);
            advanceUntil(() -> driver.stopView().runnerX() >= 36, 400, "takeoff under the left ledge");
            assertTrue(driver.stopView().grounded());
            buttons(INPUT_RIGHT | INPUT_JUMP);
            int overlap = 0;
            for (int i = 0; i < 20; i++) {
                tick();
                int top = room.monitorY(box) + 16;
                int offset = room.runnerScreenY() - top;
                if (offset <= 24 && offset >= -8) {
                    int ink = verifyRunnerInFront(first, top);
                    if (ink > 0 && overlap == 0) saveDeckPicture(first + "-rising");
                    overlap += ink;
                }
                if (offset < -8 || driver.stopView().hit() != null) break;
            }
            assertTrue(overlap > 0, first + " must show distinct overlapping runner and supply pixels");
        });
    }

    private void saveDeckPicture(String name) throws Exception {
        if (!Boolean.getBoolean("openggf.test.trackFrames")) return;
        var folder = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-island-" + screenWidth);
        Files.createDirectories(folder);
        loop.renderHostedRunOverlay();
        ScreenshotCapture.saveFramePNG(captureViewport(),
                folder.resolve(name + ".png"));
    }

    @ParameterizedTest
    @CsvSource({"320,sonic,AIZ1", "426,sonic,AIZ1", "426,knuckles,AIZ1K"})
    void finalHitStopsTheClockButLetsTheFireBreathExplode(int width, String runner, String fight) throws Exception {
        screenWidth = width;
        withGame(false, () -> {
            segment = "final-" + fight;
            // Test the exact 426x240 capture viewport as well as native 320.
            // The regular wide preset projects a 400x224 logical picture.
            GameServices.configuration().setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
            GameServices.configuration().setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS,
                    width == WIDTH ? HEIGHT : 240);
            open(BossRushTestDriver.cartridges(runner, fight));
            assertEquals(width, GameServices.camera().getWidth());
            approachIsland(fight);
            resolve(fight, 1);
            int origin = runner.equals("knuckles") ? 0x10C0 : 0x10E0;
            int hit = loop.hostedRuns.hudTimeFrames();
            // AIZMiniboss_StartDefeat (sonic3k.asm:137862-137873) counts down $3F
            // through underflow, then Wait_FadeToLevelMusic (sonic3k.asm:179747-179762)
            // retains the replacement while the detached explosions finish.
            for (int frame = 0; frame < 0x40 + 0x77; frame++) {
                assertTrue(driver.handle.bossDefeatPlaying(), "destruction frame " + frame);
                assertEquals(origin, GameServices.camera().getMinX());
                assertEquals(origin, GameServices.camera().getMaxX());
                assertEquals((width - 320) / 2, origin - GameServices.camera().getX());
                assertFalse(loop.resolveFadeManager().isActive());
                assertEquals(hit, loop.hostedRuns.hudTimeFrames());
                assertEquals(List.of(hit), driver.splitFrames());
                tick();
            }
            assertFalse(driver.handle.bossDefeatPlaying());
            awaitVictoriousExit("results after the native destruction");
        });
    }

    @ParameterizedTest
    @CsvSource({"sonic,MGZ1,0x2E00", "tails,LBZ2,0x39F0", "knuckles,MGZ2K,0x3D78"})
    void wideGateFinishesBeforeTheFirstHit(String runner, String fight, int origin) throws Exception {
        screenWidth = 426;
        withGame(false, () -> {
            segment = runner + "-" + fight;
            GameServices.configuration().setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 426);
            GameServices.configuration().setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 240);
            open(BossRushTestDriver.cartridges(runner, fight));
            approachIsland(fight);
            var camera = GameServices.camera();
            assertEquals(426, camera.getWidth());
            int settled = 0;
            int pan = 0;
            int previous = camera.getX();
            for (int frame = 0; frame < 1200 && settled < 30; frame++) {
                stepProtected();
                if (fight.equals("LBZ2") && camera.getMinX() == origin && previous > origin - 53) {
                    // The runner gives way to a scripted $30-pixel pan, two pixels per call.
                    int dx = previous - camera.getX();
                    assertTrue(dx == 0 || dx == 2, () -> status("scripted pan moved " + dx));
                    pan += dx;
                }
                if (camera.getMinX() == origin && camera.getMaxX() == origin && camera.getX() == origin - 53) {
                    assertArenaFramed(fight);
                    settled++;
                }
                previous = camera.getX();
            }
            assertEquals(30, settled, () -> status("wide lock"));
            if (fight.equals("LBZ2")) assertEquals(0x30, pan);
        });
    }

    @Test
    void wideApproachClearsTheBankBeforeTheIceCapDefeat() throws Exception {
        screenWidth = 426;
        withGame(false, () -> {
            GameServices.configuration().setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 426);
            GameServices.configuration().setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 240);
            // The last cell of the incoming bank used to survive until
            // loc_71420 (sonic3k.asm:149954-149962) started a palette
            // controller with no world position during the defeat.
            play("knuckles", BossRushTestDriver.cartridges("knuckles", "CNZ1", "CNZ2", "ICZ1K", "ICZ2")
                    .withPitStops("EVERY_BOSS"));
        });
    }

    @Test
    void carnivalNightJoinUsesVisibleCorridorAndBoundsApproach() throws Exception {
        installed = List.of("s1", "s3k");
        withViewport(426, 240, () -> {
            open(BossRushTestDriver.cartridges("sonic", "GHZ", "CNZ1").withPitStops("OFF"));
            approach("GHZ");
            resolve("GHZ");
            depart("GHZ");
            int stopped = loop.hostedRuns.hudTimeFrames();
            var level = GameServices.level();
            int floorRow = (player().getCentreY() + player().getStandYRadius() + 1) & ~15;
            for (int x = 0x3160; x < 0x3180; x += Pattern.PATTERN_WIDTH) {
                int drawn = level.getForegroundTileDescriptorFromTilemapAtWorld(x, floorRow);
                int patternIndex = drawn & 0x7FF;
                assertNotEquals(0, patternIndex, "CNZ1 drawn join floor tile is blank at 0x" + Integer.toHexString(x));
                var pattern = level.getCurrentLevel().getPattern(patternIndex);
                assertNotNull(pattern, "CNZ1 drawn join floor pattern at 0x" + Integer.toHexString(x));
                boolean opaque = false;
                for (int py = 0; py < Pattern.PATTERN_HEIGHT && !opaque; py++) {
                    for (int px = 0; px < Pattern.PATTERN_WIDTH; px++) {
                        if (pattern.getPixel(px, py) != 0) {
                            opaque = true;
                            break;
                        }
                    }
                }
                assertTrue(opaque, "CNZ1 drawn join floor has no visible pixels at 0x" + Integer.toHexString(x));
            }
            int startX = player().getCentreX();
            int frames = 0;
            input.handleKeyEvent(right, GLFW_PRESS);
            while (frames < 120 && !(driver.step != null && driver.step.bossArenaActive())) {
                assertEquals(stopped, loop.hostedRuns.hudTimeFrames(), "CNZ1 approach stays off the clock");
                stepProtected();
                frames++;
            }
            assertTrue(driver.step != null && driver.step.bossArenaActive(), "CNZ1 arena triggered");
            assertTrue(frames <= 95, "CNZ1 approach took too many frames: " + frames);
            assertTrue(player().getCentreX() - startX <= 550,
                    "CNZ1 approach distance too large: " + (player().getCentreX() - startX));
            assertTrue(0x3160 - GameServices.camera().getX() < -24,
                    "CNZ1 post cleared viewport before arena trigger: joinScreenX=" + (0x3160 - GameServices.camera().getX()));
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames(), "CNZ1 trigger stays off the clock");
            resolve("CNZ1", 2);
        });
    }

    @Test
    void skySanctuaryApproachKeepsRunnerInFrameAndUnmaskedUntilLock() throws Exception {
        installed = List.of("s1", "s3k");
        withViewport(426, 240, () -> {
            open(BossRushTestDriver.cartridges("sonic", "GHZ", "SSZG").withPitStops("OFF"));
            approach("GHZ");
            resolve("GHZ");
            depart("GHZ");
            int stopped = loop.hostedRuns.hudTimeFrames();
            var probe = new RunwayBackgroundProbe();
            var camera = GameServices.camera();
            assertTrue(player().getCentreX() < 0x160,
                    "SSZG runner did not teleport into room on initial approach: x=" + player().getCentreX());
            assertTrue(camera.getMinX() < 0,
                    "SSZG left bound stayed open across initial approach, got " + camera.getMinX());
            assertTrue(probe.arenaMask().left() <= 0, "no left static band past SSZG join on initial approach");
            int previousX = player().getCentreX();
            boolean locked = false;
            int frames = 0;
            input.handleKeyEvent(right, GLFW_PRESS);
            while (frames < 160 && !(driver.step != null && driver.step.bossArenaActive())) {
                assertEquals(stopped, loop.hostedRuns.hudTimeFrames(), "SSZG approach stays off the clock");
                if (!locked) {
                    int x = player().getCentreX();
                    int dx = x - previousX;
                    assertTrue(dx >= 0 && dx <= 8,
                            "SSZG runner teleported by " + dx + " px at frame " + frames);
                    assertTrue(player().getXSpeed() > 0, "SSZG runner kept forward speed at frame " + frames);
                    assertTrue(x >= camera.getX() && x < camera.getX() + camera.getWidth(),
                            "SSZG runner stayed inside frame at x=" + x + " cam=" + camera.getX());
                    if (camera.getMinX() == 0x160 && camera.getMaxX() == 0x160) {
                        locked = true;
                        int joinScreenX = 0x100 - camera.getX();
                        assertTrue(joinScreenX < -24,
                                "SSZG post cleared viewport before $160 lock: joinScreenX=" + joinScreenX);
                    } else {
                        assertTrue(camera.getMinX() < 0,
                                "SSZG left bound stayed open before $160 lock, got " + camera.getMinX());
                        assertTrue(probe.arenaMask().left() <= 0,
                                "no left static band past SSZG join at frame " + frames);
                    }
                    previousX = x;
                }
                stepProtected();
                frames++;
            }
            assertTrue(locked, "SSZG reached native $160 lock");
            assertTrue(driver.step != null && driver.step.bossArenaActive(), "SSZG arena triggered");
            assertTrue(frames <= 135, "SSZG approach took too many frames: " + frames);
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames(), "SSZG trigger stays off the clock");
            resolve("SSZG", 2);
        });
    }

    @Test
    void skySanctuaryApproachStartingPastLockStillClampsAndSpawnsBoss() throws Exception {
        installed = List.of("s1", "s3k");
        withViewport(426, 240, () -> {
            open(BossRushTestDriver.cartridges("sonic", "GHZ", "SSZG").withPitStops("OFF"));
            approach("GHZ");
            resolve("GHZ");
            depart("GHZ");
            assertTrue(LevelFrameRuntimeAccess.onRunwayApproach(GameServices.level()),
                    "SSZG runway approach must still be active");
            var camera = GameServices.camera();
            int focusExcess = Math.max(0, com.openggf.camera.DeadzoneGeometry.rightEdge(camera.getWidth())
                    - com.openggf.camera.DeadzoneGeometry.rightEdge(WIDTH));
            // Position the camera so the very first GHZ-band tick reads signedNativeX > $160.
            camera.setX((short) (0x164 - focusExcess));
            com.openggf.sprites.NativePositionOps.writeXPosResetSubpixel(player(), 0x204);
            player().setAir(false);
            buttons(0);
            stepProtected();
            assertEquals(0x160, camera.getMinX(), "SSZG must lock minX to $160 when arriving past $160");
            assertEquals(0x160, camera.getMaxX(), "SSZG must clamp maxX to $160 instead of opening to $19A0");
            int frames = 0;
            while (frames < 120 && !(driver.step != null && driver.step.bossArenaActive())) {
                assertEquals(0x160, camera.getMaxX(), "SSZG maxX stayed clamped at $160 until spawn");
                stepProtected();
                frames++;
            }
            assertTrue(driver.step != null && driver.step.bossArenaActive(),
                    "SSZG boss must still spawn when the approach camera reads just past $160");
            resolve("SSZG", 2);
        });
    }

    @Test
    void skySanctuaryAirborneCrossingKeepsMinXOpenUntilLockFires() throws Exception {
        installed = List.of("s1", "s3k");
        withViewport(426, 240, () -> {
            open(BossRushTestDriver.cartridges("sonic", "GHZ", "SSZG").withPitStops("OFF"));
            approach("GHZ");
            resolve("GHZ");
            depart("GHZ");
            assertTrue(LevelFrameRuntimeAccess.onRunwayApproach(GameServices.level()),
                    "SSZG runway approach must still be active");
            var camera = GameServices.camera();
            int focusExcess = Math.max(0, com.openggf.camera.DeadzoneGeometry.rightEdge(camera.getWidth())
                    - com.openggf.camera.DeadzoneGeometry.rightEdge(WIDTH));
            // Cross $160 while airborne: minX must remain open until the lock actually fires.
            camera.setX((short) (0x164 - focusExcess));
            com.openggf.sprites.NativePositionOps.writeXPosResetSubpixel(player(), 0x204);
            com.openggf.sprites.NativePositionOps.writeYPosResetSubpixel(player(), 0x820);
            player().setAir(true);
            player().setYSpeed((short) -0x200);
            buttons(0);
            stepProtected();
            assertTrue(player().getAir(), "runner should still be airborne on first past-$160 tick");
            assertTrue(camera.getMinX() < 0x160,
                    "SSZG minX must stay open while airborne past $160, got " + camera.getMinX());
            assertEquals(0x160, camera.getMaxX(), "SSZG maxX stays clamped at $160");
            int frames = 0;
            boolean locked = false;
            while (frames < 120 && !(driver.step != null && driver.step.bossArenaActive())) {
                if (player().getAir() && !locked) {
                    assertTrue(camera.getMinX() < 0x160,
                            "SSZG minX closed before landing at frame " + frames + ": " + camera.getMinX());
                }
                stepProtected();
                if (camera.getMinX() == 0x160 && camera.getMaxX() == 0x160) {
                    locked = true;
                }
                frames++;
            }
            assertTrue(locked, "SSZG lock must write minX and maxX together once grounded");
            assertTrue(driver.step != null && driver.step.bossArenaActive(),
                    "SSZG boss must spawn after landing");
            resolve("SSZG", 2);
        });
    }

    @Test
    void sszeApproachWithLowRunnerYKeepsMaxXOpen() throws Exception {
        installed = List.of("s1", "s3k");
        withViewport(426, 240, () -> {
            open(BossRushTestDriver.cartridges("sonic", "GHZ", "SSZE").withPitStops("OFF"));
            approach("GHZ");
            resolve("GHZ");
            depart("GHZ");
            assertTrue(LevelFrameRuntimeAccess.onRunwayApproach(GameServices.level()),
                    "SSZE runway approach must still be active");
            var camera = GameServices.camera();
            int initialCamX = camera.getX();
            assertTrue(initialCamX > 0x1000,
                    "SSZE approach should start near the Mecha Sonic room, got camX=0x"
                            + Integer.toHexString(initialCamX));
            // Drop runner into the GHZ lock Y range [$7C0, $880) while far east on SSZE.
            com.openggf.sprites.NativePositionOps.writeYPosResetSubpixel(player(), 0x800);
            buttons(0);
            stepProtected();
            assertTrue(camera.getMaxX() >= 0x19A0,
                    "SSZE approach with low runner Y must keep maxX open, got 0x"
                            + Integer.toHexString(camera.getMaxX()));
            assertTrue(camera.getX() > 0x1000,
                    "SSZE camera must not snap left to $160, got 0x"
                            + Integer.toHexString(camera.getX()));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonic", "tails", "knuckles"})
    void uninterrupted(String character) throws Exception {
        exercise(character, BossRushTestDriver.island(character).withPitStops("EVERY_BOSS"), false);
    }

    @ParameterizedTest
    @CsvSource({"sonic,MGZ2+SOZ1+LRZ3+SSZG", "knuckles,LRZ1+SSZK+SUPER"})
    void tallMarbleGardenRescueAndSkySanctuaryEntry(String runner, String ids) throws Exception {
        withViewport(426, 240, () -> {
            // The ordinary Sonic route also holds the two backgrounds
            // through 1,200 steps so we exercise the full-height readback.
            if (output != null) output = Files.createDirectories(output.resolve("tall"));
            play(runner, BossRushTestDriver.cartridges(runner, ids.split("[+]")).withPitStops("EVERY_BOSS"));
        });
    }

    @ParameterizedTest
    @CsvSource({"sonic,AIZ1+AIZ2", "knuckles,AIZ1K+AIZ2K", "tails,CNZ2+ICZ1",
            "sonic,LBZ1+LBZ2+BEAM", "knuckles,LBZ1K+LBZ2K+BIGARM", "sonic,FBZ1+FBZ2+HANG+AIZ1",
            "sonic,SKDEZ2+GIANT+CHASE", "knuckles,LRZ1+SSZK+SUPER", "tails,LRZ1+LRZ3", "tails,LRZ3+HPZ", "sonic,AIZ1+DDZ"})
    void retryWithRestStopShield(String character, String ids) throws Exception {
        exercise(character, BossRushTestDriver.cartridges(character, ids.split("[+]")).withPitStops("EVERY_BOSS"), true);
    }

    @ParameterizedTest
    @CsvSource({"knuckles,LRZ1,SSZK,SUPER", "tails,SKDEZ2,GIANT,CHASE"})
    void restrictTheWholeFinalPair(String character, String source, String first, String second) throws Exception {
        noFinalCarry = true;
        prefix = "none-";
        exercise(character, BossRushTestDriver.finale(character, "NONE", source, first, second)
                .withPitStops("EVERY_BOSS"), false);
    }

    @ParameterizedTest
    @CsvSource({"sonic,LBZ2,BEAM", "knuckles,LBZ2K,BIGARM"})
    void linkedDirectJoinMatchesEveryBossSplitStart(String character, String first, String second) throws Exception {
        int[] everyBoss = runLinkedPairAndMeasureSplitStart(character, first, second, "EVERY_BOSS");
        int[] off = runLinkedPairAndMeasureSplitStart(character, first, second, "OFF");
        assertArrayEquals(everyBoss, off, first + "->" + second
                + " [defeatFrame, secondFightStartFrame, firstSplit, secondSplit, total]: "
                + java.util.Arrays.toString(everyBoss) + " vs " + java.util.Arrays.toString(off));
    }

    private int[] runLinkedPairAndMeasureSplitStart(String character, String first, String second, String pitStops)
            throws Exception {
        int[] metrics = new int[5];
        try {
            withGame(false, () -> {
                open(BossRushTestDriver.cartridges(character, first, second).withPitStops(pitStops));
                segment = pitStops + "-" + character + "-" + first;
                approachIsland(first);
                resolve(first, 1);
                metrics[0] = GameServices.level().getFrameCounter();
                int clockAfterFirst = loop.hostedRuns.hudTimeFrames();
                leave(first, true, false);
                segment = pitStops + "-" + character + "-" + second;
                // Drive the linked approach using the live level frame counter so both
                // modes feed identical inputs on every world frame and observe the exact
                // frame BossRushRun transitions APPROACH -> FIGHT for the second boss.
                input.handleKeyEvent(right, GLFW_PRESS);
                for (int i = 0; i < 4500 && !driver.inFight(); i++) {
                    assertEquals(clockAfterFirst, loop.hostedRuns.hudTimeFrames(),
                            second + " clock must stay paused until arena trigger");
                    if (second.equals("BEAM")) {
                        int f = GameServices.level().getFrameCounter();
                        input.handleKeyEvent(jump, f % 83 >= 20 && f % 83 < 64 ? GLFW_PRESS : GLFW_RELEASE);
                    }
                    stepProtected();
                }
                assertTrue(driver.inFight(), second + " entered FIGHT phase");
                metrics[1] = GameServices.level().getFrameCounter();
                assertEquals(clockAfterFirst, loop.hostedRuns.hudTimeFrames(),
                        second + " trigger frame itself is untimed");
                input.handleKeyEvent(jump, GLFW_RELEASE);
                resolve(second, 2);
                awaitVictoriousExit("linked pair " + pitStops);
                assertTrue(driver.result().cleared());
                assertEquals(List.of(first, second), driver.splitIds());
                metrics[2] = driver.splitFrames().get(0);
                metrics[3] = driver.splitFrames().get(1);
                metrics[4] = driver.result().totalFrames();
                assertEquals(metrics[2] + metrics[3], metrics[4]);
            });
        } finally {
            close();
        }
        return metrics;
    }

    @ParameterizedTest
    @CsvSource({"0,false", "0,true", "-512,false"})
    void flightControllerOwnsTheWalkAfterPublication(short speed, boolean jumping) throws Exception {
        controlledSpeed = speed;
        postJump = jumping;
        prefix = "stride-" + speed + "-" + jumping + "-";
        exercise("sonic", BossRushTestDriver.cartridges("sonic", "AIZ1", "DDZ"), false);
    }

    @Test
    void deathEggGroundExit() throws Exception {
        lowerDeck = true;
        prefix = "low-";
        withGame(() -> {
            play("sonic", BossRushTestDriver.cartridges("sonic", "SKDEZ2", "GIANT"));
            if (output != null) captureTally();
        });
    }

    @ParameterizedTest
    @CsvSource({"3,ALL,50", "50,ALL,50", "80,RINGS,80", "80,NONE,50"})
    void doomsdayFloorAfterCarry(int held, String carry, int expected) throws Exception {
        prefix = "floor-" + held + "-" + carry + "-";
        initialRings = held;
        flightRings = expected;
        exercise("sonic", BossRushTestDriver.finale("sonic", carry, "AIZ1", "DDZ"), false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"s1", "s2", "s3k"})
    void lastLifeFromSetup(String game) throws Exception {
        installed = List.of(game);
        screenWidth = Integer.getInteger("openggf.test.trackWidth", screenWidth);
        screenHeight = Integer.getInteger("openggf.test.trackHeight", screenHeight);
        boolean render = PresentationOffscreenTestContext.requested();
        withGame(render, () -> {
            openSetup(BossRushTestDriver.menu(installed));
            // Wrap from Start through Games and Rings to Lives, then return to Start.
            for (int i = 0; i < 3; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            for (int i = 0; i < 3; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
            for (int i = 0; i < 3; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
            startMenuRun();
            assertEquals(game, driver.ready.spec().gameId());
            String first = driver.encounterIds().getFirst();
            segment = game + "-loss-" + first;
            if (game.equals("s3k")) approachIsland(first);
            else approach(first);
            buttons(0);
            killPlayer();
            advanceUntil(() -> driver.ended == RunEndReason.LEFT, 160, "zero lives returns to results");
            assertFalse(driver.result().cleared());
            assertEquals(1, driver.result().deaths());
            assertEquals(1, driver.loads);
            assertTrue(driver.splitFrames().isEmpty());
            if (render) captureTally();
        });
    }

    @Test
    void setupWithoutCartridgesCannotStartARun() throws Exception {
        boot(false, List.of());
        openSetup(BossRushTestDriver.menu(List.of()));
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertNull(driver.handle);
        assertNull(driver.ended);
        assertEquals(0, driver.loads);
    }

    @Test
    void setupChangesGamesAndStartsTheChosenCharacter() throws Exception {
        var games = List.of("s1", "s2", "s3k");
        boot(false, games);
        openSetup(BossRushTestDriver.menu(games));
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Sonic 3 & Knuckles alone
        for (int i = 0; i < 4; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Knuckles
        for (int i = 0; i < 4; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        startMenuRun();
        assertEquals("s3k", driver.ready.spec().gameId());
        assertEquals("knuckles", driver.ready.spec().character());
        assertEquals("s3k", driver.encounterGame(0));
        assertEquals("AIZ1K", driver.encounterIds().getFirst());
        segment = "setup-knuckles";
        approachIsland("AIZ1K");
        resolve("AIZ1K", 1);
    }

    @Test
    void customThreeBossCrossGameRouteFromMenu() throws Exception {
        installed = List.of("s1", "s2", "s3k");
        prefix = "custom-3boss-";
        withGame(() -> {
            openSetup(BossRushTestDriver.menu(installed));
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            captureMenu("setup");
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Open Custom Route picker
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Add GHZ (index 0)
            for (int i = 0; i < 7; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Add EHZ (index 7)
            for (int i = 0; i < 10; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Add AIZ1 (index 17)
            captureMenu("picker");

            // Switch to Route pane, test live grab/reorder on EHZ, then restore order and start.
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (cursor on AIZ1, index 2)
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);    // EHZ (index 1)
            pressPad(GLFW_GAMEPAD_BUTTON_X);          // Grab EHZ
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);    // Move EHZ to index 0
            captureMenu("picker-reorder");
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // Move EHZ back to index 1
            pressPad(GLFW_GAMEPAD_BUTTON_X);          // Place EHZ
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // AIZ1 (index 2)
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // Start run (index 3)
            startMenuRun();

            assertEquals(List.of("GHZ", "EHZ", "AIZ1"), driver.encounterIds());
            assertEquals("s1", driver.ready.spec().gameId());
            var original = driver.handle;

            approach("GHZ");
            resolve("GHZ");
            assertEquals(List.of("GHZ"), driver.splitIds());
            depart("GHZ");

            approach("EHZ");
            resolve("EHZ");
            assertEquals(List.of("GHZ", "EHZ"), driver.splitIds());
            depart("EHZ");

            segment = prefix + "AIZ1";
            approachIsland("AIZ1");
            resolve("AIZ1", 3);
            assertTrue(driver.handle.bossDefeatPlaying(), "final hit freezes clock while Fire Breath explodes");
            awaitVictoriousExit("custom 3-boss route returns to results");

            assertSame(original, driver.handle);
            assertEquals(1, driver.loads);
            assertTrue(driver.result().cleared());
            assertEquals(List.of("GHZ", "EHZ", "AIZ1"), driver.splitIds());
            int sum = driver.splitFrames().stream().mapToInt(Integer::intValue).sum();
            assertEquals(sum, driver.result().totalFrames());
            assertEquals(sum, driver.storedTotal(), "custom route saves its own record");
            assertEquals(-1, driver.storedFullGameTotal("s123"), "full-game ALL record stays isolated");
            assertEquals(-1, driver.storedFullGameTotal("s1"), "full-game S1 record stays isolated");
            buttons(0);
            tick();
            captureMenu("results");

            // Fresh Boss Rush setup visit loads the persisted custom route directly without reopening the picker.
            openSetup(BossRushTestDriver.menu(installed));
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);   // Start run
            startMenuRun();
            assertEquals(List.of("GHZ", "EHZ", "AIZ1"), driver.encounterIds());
            assertEquals(sum, driver.previousBestTotal(), "persisted custom route restores its PB");
        });
    }

    @Test
    void customAngelIslandToDoomsdayFromMenu() throws Exception {
        installed = List.of("s3k");
        prefix = "custom-aiz-ddz-";
        withGame(() -> {
            openSetup(BossRushTestDriver.menu(installed));
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // Games
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT);  // Custom
            pressPad(GLFW_GAMEPAD_BUTTON_X);          // Open Custom Route picker
            pressPad(GLFW_GAMEPAD_BUTTON_X);          // Add AIZ1 (index 0)
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);    // Wrap to DDZ (last in Sonic's S3K catalog)
            pressPad(GLFW_GAMEPAD_BUTTON_X);          // Add DDZ
            captureMenu("picker");
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (cursor on DDZ, index 1)
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // Start run (index 2)
            startMenuRun();

            assertEquals(List.of("AIZ1", "DDZ"), driver.encounterIds());
            assertEquals("s3k", driver.ready.spec().gameId());

            segment = prefix + "AIZ1";
            approachIsland("AIZ1");
            assertEquals(3, driver.handle.playerRings());
            resolve("AIZ1", 1);
            leave("AIZ1", false, true);

            segment = prefix + "DDZ";
            flight = true;
            approachIsland("DDZ");
            assertTrue(player().isSuperSonic(), "Doomsday starts in Super Sonic powered flight");
            assertEquals(50, driver.handle.playerRings(), "Doomsday enforces the 50-ring entry floor");
            save("entered");
            resolve("DDZ", 2);
            awaitVictoriousExit("AIZ1 -> DDZ returns to results");

            assertTrue(driver.result().cleared());
            assertEquals(1, driver.loads);
            assertEquals(List.of("AIZ1", "DDZ"), driver.splitIds());
            int sum = driver.splitFrames().stream().mapToInt(Integer::intValue).sum();
            assertEquals(sum, driver.result().totalFrames());
            assertEquals(sum, driver.storedTotal());
            assertEquals(-1, driver.storedFullGameTotal("s3k"), "custom AIZ1->DDZ stays separate from full S3K");
        });
    }

    @Test
    void customRevisitCartridgeRouteFromMenu() throws Exception {
        installed = List.of("s1", "s2");
        prefix = "custom-revisit-";
        withGame(() -> {
            openSetup(BossRushTestDriver.menu(installed));
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Open Custom Route picker
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Add GHZ (index 0)
            for (int i = 0; i < 7; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Add EHZ (index 7)
            for (int i = 0; i < 6; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
            pressPad(GLFW_GAMEPAD_BUTTON_X);         // Add MZ (index 1)
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (MZ, index 2)
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // Start run (index 3)
            startMenuRun();

            assertEquals(List.of("GHZ", "EHZ", "MZ"), driver.encounterIds());
            assertEquals("s1", driver.ready.spec().gameId());
            var original = driver.handle;

            approach("GHZ");
            resolve("GHZ");
            assertEquals(List.of("GHZ"), driver.splitIds());
            depart("GHZ");

            approach("EHZ");
            resolve("EHZ");
            assertEquals(List.of("GHZ", "EHZ"), driver.splitIds());
            depart("EHZ");

            approach("MZ");
            resolve("MZ");
            awaitVictoriousExit("s1 -> s2 -> s1 revisit returns to results");

            assertSame(original, driver.handle);
            assertEquals(1, driver.loads);
            assertTrue(driver.result().cleared());
            assertEquals(List.of("GHZ", "EHZ", "MZ"), driver.splitIds());
            int sum = driver.splitFrames().stream().mapToInt(Integer::intValue).sum();
            assertEquals(sum, driver.result().totalFrames());
            assertEquals(sum, driver.storedTotal());
            assertEquals(-1, driver.storedFullGameTotal("s12"), "custom revisit route stays separate from S1+S2");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void skipSecondCartridgeAndDieInAngelIsland(boolean restart) throws Exception {
        installed = List.of("s3k", "s1");
        prefix = restart ? "restart-" : "direct-";
        withGame(() -> dieAfterCrossing(restart));
    }

    private void dieAfterCrossing(boolean restart) throws Exception {
        openSetup(BossRushTestDriver.menu(installed));
        if (restart) {
            for (int i = 0; i < 5; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Life loss
            for (int i = 0; i < 5; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        }
        captureMenu("setup");
        startMenuRun();
        assertEquals("s1", driver.ready.spec().gameId());
        var original = driver.handle;
        for (String id : List.of("GHZ", "MZ", "SYZ", "LZ", "SLZ", "SBZ", "FZ")) {
            approach(id);
            resolve(id);
            depart(id);
        }
        assertSame(original, driver.handle);
        assertEquals(1, driver.loads);
        segment = prefix + "AIZ1";
        approachIsland("AIZ1");
        killPlayer();
        int failed = loop.hostedRuns.hudTimeFrames();
        advanceUntil(() -> driver.loads == 2, 750, "death after the direct crossing");
        assertEquals(restart ? 0 : 7, driver.splitFrames().size());
        assertEquals(failed, loop.hostedRuns.hudTimeFrames());
        assertEquals(restart ? "s1" : "s3k", driver.ready.spec().gameId());
        expectedLoads = 2;
        if (restart) {
            approach("GHZ");
            resolve("GHZ");
        } else {
            approachIsland("AIZ1");
            resolve("AIZ1", 8);
        }
    }

    private void openSetup(BossRushTestDriver menu) throws Exception {
        driver = menu;
        launch(driver, () -> driver.entered);
        advanceUntil(() -> !loop.resolveFadeManager().isActive(), 150, "visible setup");
        tick();
    }

    private void startMenuRun() throws Exception {
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        advanceUntil(() -> driver.loads == 1, 180, "Start run");
    }

    @Test
    void allCartridgesFromSetup() throws Exception {
        installed = List.of("s1", "s2", "s3k");
        fromSetup = true;
        prefix = "all-";
        var menu = BossRushTestDriver.menu(installed);
        assertEquals(49, menu.encounterIds().size());
        exercise("sonic", menu, false);
    }

    @Test
    void lastTwoCartridgesFromSetup() throws Exception {
        installed = List.of("s3k", "s2");
        fromSetup = true;
        prefix = "pair-";
        var menu = BossRushTestDriver.menu(installed, "tails");
        assertEquals(41, menu.encounterIds().size());
        exercise("tails", menu, false);
    }

    @FunctionalInterface
    private interface RouteCheck { void play() throws Exception; }

    private void withGame(RouteCheck check) throws Exception {
        withViewport(Integer.getInteger("openggf.test.trackWidth", WIDTH),
                Integer.getInteger("openggf.test.trackHeight", HEIGHT), check);
    }

    private void withViewport(int width, int height, RouteCheck check) throws Exception {
        screenWidth = width;
        screenHeight = height;
        boolean render = PresentationOffscreenTestContext.requested();
        withGame(render, () -> {
            if (render) {
                output = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-island-" + screenWidth);
                Files.createDirectories(output);
            }
            check.play();
        });
    }

    private void withGame(boolean render, RouteCheck check) throws Exception {
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(screenWidth, screenHeight,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE) : null) {
            try {
                boot(render, installed);
                check.play();
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    private void exercise(String character, BossRushTestDriver run, boolean retry) throws Exception {
        this.retry = retry;
        if (retry) prefix = "retry-";
        withGame(() -> play(character, run));
    }

    private void play(String character, BossRushTestDriver run) throws Exception {
        if (fromSetup) {
            openSetup(run);
            if (character.equals("tails")) {
                for (int i = 0; i < 4; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
                pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
                for (int i = 0; i < 4; i++) pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            }
            captureMenu("setup");
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            captureMenu("games");
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
            startMenuRun();
            assertEquals("EVERY_3RD", driver.pitStops());
            assertEquals(character, driver.ready.spec().character());
        } else {
            open(run);
        }
        if (screenHeight != HEIGHT) {
            assertEquals(screenHeight, GameServices.camera().getHeight());
            assertEquals(screenWidth, GameServices.camera().getWidth());
        }
        var route = run.encounterIds();
        var original = driver.handle;
        if (initialRings >= 0) driver.handle.setPlayerLoadout(initialRings, null);
        for (int index = 0; index < route.size(); index++) {
            String id = route.get(index);
            segment = prefix + character + "-" + id;
            flight = id.equals("DDZ");
            if (!run.encounterGame(index).equals("s3k")) {
                approach(id);
                resolve(id);
                assertEquals(index + 1, driver.splitFrames().size());
                if (index + 1 < route.size()) depart(id);
                continue;
            }
            deathEggSky = null;
            if (output != null && id.equals("LRZ3")) {
                // Record the mountain strip before Obj_LRZEndBoss takes
                // the display palette. A post-fight plane read alone can
                // agree with the shader while both show the wrong colours.
                var map = GameServices.level().getCurrentLevel();
                int height = PlaneRasterizer.BackgroundWrap.layout(map).height();
                deathEggSky = new RgbaImage(512, height, PlaneRasterizer.rasterize(map,
                        (layer, tile, x) -> map.getPattern(tile), PlaneRasterizer.BACKGROUND,
                        0, 0, 512, height, PlaneRasterizer.argb(map.getBackdropColor())));
            }
            approachIsland(id);
            if (noFinalCarry) {
                if (index == 0) {
                    driver.handle.setPlayerLoadout(23, ShieldType.BUBBLE);
                } else {
                    assertEquals(0, driver.handle.playerRings(), id + " no carry into either fight");
                    assertNull(driver.handle.playerShield());
                }
            }
            if (flight) {
                assertTrue(player().isSuperSonic(), "control returns in powered flight");
                if (flightRings >= 0) assertEquals(flightRings, driver.handle.playerRings());
                if (retry) assertEquals(50, driver.handle.playerRings(), "restore the flight floor");
            }
            save("entered");
            if (retry && expectedLoads == 1 && (run.linkedEncounter(index) || route.size() == 2 && index == 1)) {
                assertEquals(ShieldType.BUBBLE, driver.handle.playerShield(), "the supplied shield arrived");
                buttons(0);
                if (flight) {
                    // A powered leader ignores ordinary damage. Let the ring
                    // drain and loc_8179E (sonic3k.asm:173495-173507) end the attempt.
                    advanceUntil(() -> driver.step.playerDead(), 4500, "out of rings");
                } else {
                    killPlayer();
                }
                int failed = loop.hostedRuns.hudTimeFrames();
                advanceUntil(() -> driver.loads == 2, 750, id + " retry");
                expectedLoads++;
                assertEquals(ShieldType.BUBBLE, driver.handle.playerShield(), "reload the arrival loadout");
                assertEquals(failed, loop.hostedRuns.hudTimeFrames());
                assertEquals(1, driver.splitFrames().size(), "linked retries restart the pair");
                index = 0;
                continue;
            }
            resolve(id, index + 1);
            if (index + 1 < route.size()) {
                leave(id, run.linkedEncounter(index + 1), route.get(index + 1).equals("DDZ"));
            }
        }
        awaitVictoriousExit("return to results");
        assertTrue(driver.result().cleared());
        assertEquals(retry ? 2 : 1, driver.loads);
        assertEquals(retry ? 1 : 0, driver.result().retries());
        assertEquals(route.size(), driver.splitFrames().size());
        assertTrue(driver.splitFrames().stream().allMatch(t -> t > 0));
        int splits = driver.splitFrames().stream().mapToInt(Integer::intValue).sum();
        if (retry) assertTrue(splits < driver.result().totalFrames(), "keep failed attempt time");
        else assertEquals(splits, driver.result().totalFrames());
        if (fromSetup) {
            assertSame(original, driver.handle);
            assertEquals(splits, driver.storedTotal());
            buttons(0);
            tick();
            captureMenu("first-page");
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
            captureMenu("last-page");
        }
    }

    private void captureMenu(String page) throws Exception {
        if (output == null) return;
        var frame = drawMenu();
        ScreenshotCapture.saveFramePNG(frame, output.resolve(prefix + page + ".png"));
    }

    private void approachIsland(String id) throws Exception {
        input.handleKeyEvent(right, GLFW_PRESS);
        int start = loop.hostedRuns.hudTimeFrames();
        LavaReefApproach lava = id.equals("LRZ3") ? new LavaReefApproach() : null;
        FlyingBatteryApproach battery = id.equals("HANG") ? new FlyingBatteryApproach() : null;
        var secondRoom = id.equals("SUPER") ? new RunwayBackgroundProbe() : null;
        int panX = -1;
        for (int i = 0; i < 4500; i++) {
            if (secondRoom != null) {
                // loc_7C9E8 through loc_7CA12 (sonic3k.asm:166223-166242).
                // The pan child must survive the previous arena opening.
                var camera = GameServices.camera();
                if (camera.getFrozen() && camera.getMaxX() > camera.getMinX()) {
                    if (camera.getMaxX() - camera.getMinX() + WIDTH >= camera.getWidth()) {
                        var mask = secondRoom.arenaMask();
                        int overhang = Math.max(0, camera.getMinX() - camera.getXWithShake());
                        assertEquals(overhang, mask.left(), "the first wall recedes with the pan");
                        assertEquals(camera.getWidth(), mask.right(), "the second room is open");
                        assertEquals(0f, mask.opacityAt(camera.getWidth() - 1), "no lingering right wing");
                        if (overhang == 0) assertFalse(mask.visible(camera.getWidth()), "the whole view fits");
                    }
                    int nativeX = com.openggf.camera.NativeViewportFraming.nativeX(camera);
                    if (panX >= 0) {
                        assertEquals(Math.min(panX + 6, camera.getMaxX()), nativeX,
                                "Mecha camera step while the player is held");
                    }
                    panX = nativeX;
                }
            }
            if (driver.step != null && driver.step.bossArenaActive() && !driver.step.bossDefeated()) {
                buttons(INPUT_RIGHT);
                trace(id + " entrance " + i);
                if (secondRoom != null) {
                    assertEquals(GameServices.camera().getMaxX(), panX, "the pan precedes control release");
                    assertArenaFramed(id);
                }
                if (id.equals("AIZ2K") || id.equals("AIZ2")) {
                    assertTrue(player().isHighPriority(), id + " runner draws in front of the waterfall");
                    for (var partner : GameServices.sprites().getSidekicks()) {
                        assertTrue(partner.isHighPriority(), id + " partner draws in front of the waterfall");
                    }
                }
                if (id.equals("SOZ1")) assertTrue(player().isHighPriority(), "the runner draws over the pyramid door");
                assertEquals(start, loop.hostedRuns.hudTimeFrames(), "entrance is off the clock");
                save(id + "-trigger");
                return;
            }
            if (lava != null) buttons(lava.next(player(), GameServices.camera()));
            if (id.equals("SSZK")) {
                boolean lift = player().getCentreX() >= 0xF0 && i % 80 >= 8 && i % 80 < 58;
                buttons(INPUT_RIGHT | (lift ? INPUT_JUMP : 0));
            }
            if (id.equals("BEAM") || id.equals("HANG")) {
                if (i % 120 == 119) {
                    trace(id + " corridor " + i);
                    if (i == 119 || i == 479 || i == 1199) save(id + "-corridor-" + i);
                }
                if (battery != null) buttons(battery.next(player()));
                else input.handleKeyEvent(jump, i % 83 >= 20 && i % 83 < 64 ? GLFW_PRESS : GLFW_RELEASE);
            }
            assertEquals(start, loop.hostedRuns.hudTimeFrames(), "approach is off the clock");
            if (flight && i == 21) save("launch");
            if (id.equals("GIANT") && i == 35) save("walk");
            stepProtected();
        }
        fail(status(id + " never triggered"));
    }

    private void buttons(int mask) {
        var config = GameServices.configuration();
        input.handleKeyEvent(right, (mask & INPUT_RIGHT) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(jump, (mask & INPUT_JUMP) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(config.getInt(SonicConfiguration.LEFT), (mask & INPUT_LEFT) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(config.getInt(SonicConfiguration.UP), (mask & INPUT_UP) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(config.getInt(SonicConfiguration.DOWN), (mask & INPUT_DOWN) != 0 ? GLFW_PRESS : GLFW_RELEASE);
    }

    private void resolve(String id, int expected) throws Exception {
        captured = false;
        pursuing = false;
        int topMargin = switch (id) {
            case "CNZ1" -> 12;
            // The first replica finishes the $68-pixel fall from -$40.
            // The second descends past this to deploy its orbs.
            case "SSZG" -> 40;
            case "SSZM" -> 72;
            default -> 32;
        };
        int flightGrant = flight && output != null && driver.handle.runwayJoin() != null
                ? driver.handle.playerRings() : -1;
        boolean braking = id.equals("CNZ1") || id.equals("CNZ2") || id.startsWith("LBZ1") || lowerDeck && id.equals("SKDEZ2");
        for (int i = 0; i < 6000; i++) {
            if (flightGrant >= 0) {
                drawGameplay();
                var join = driver.handle.runwayJoin();
                if (join == null || join.x() <= 56) {
                    checkFlightRings(flightGrant, displayedHudPalette());
                    save("flight-grant");
                    flightGrant = -1;
                }
            }
            if (driver.step.bossDefeated()) {
                assertEquals(-1, flightGrant, "the flight HUD crossed the barrier");
                trace(id + " resolved " + i);
                switch (id) {
                    case "AIZ1", "AIZ1K", "AIZ2", "AIZ2K", "HCZ1", "HCZ2", "HCZ2K", "MGZ2", "MGZ2K",
                            "CNZ1", "CNZ2", "ICZ1", "ICZ1K", "ICZ2", "LBZ1", "LBZ1K", "LBZ2K", "BEAM",
                            "BIGARM", "FBZ1", "HANG", "SOZ1", "HPZ", "SKDEZ1" -> assertArenaFramed(id);
                }
                if (id.equals("CNZ1") || id.startsWith("HCZ2") || id.equals("HANG") || id.equals("BIGARM")) {
                    assertFalse(driver.step.bossArenaActive(), id + " releases its hosted arena on defeat");
                }
                if (flight) assertTrue(pursuing, "closed the gap to the carrier in powered flight");
                assertEquals(expected, driver.splitFrames().size());
                return;
            }
            if (braking && !player().getAir()
                    && !(lowerDeck && id.equals("SKDEZ2") && GameServices.camera().getMinX() < 0x3400)) {
                // Stay in the room. The machines can follow the player all
                // the way to the wall and hide the body outside the mask.
                braking = player().getGSpeed() > 0
                        || player().getCentreX() - NativeViewportFraming.nativeX(GameServices.camera()) > 225;
                buttons(braking ? INPUT_LEFT : 0);
            }
            if (id.equals("LRZ1") && GameServices.camera().getMinX() == 0x2C00)
                buttons(player().getCentreX() > 0x2CA0 ? INPUT_LEFT : INPUT_RIGHT);
            if (id.equals("MHZ2")) buttons(INPUT_RIGHT | (i % 80 > 40 ? INPUT_JUMP : 0));
            if (id.equals("MGZ2") && output != null) {
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                if (i % 120 == 119) trace(id + " drill " + i);
            }
            for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
                if (object instanceof DdzEndBossObjectInstance robot) {
                    steerFlight(robot, i);
                    break;
                } else if (object instanceof MhzEndBossWeatherMachineChild machine
                        && machine.getCollisionFlags() != 0 && machine.getX() < GameServices.camera().getX() + WIDTH) {
                    duringObjectPass(() -> machine.onPlayerAttack(player(), null));
                    break;
                }
                if (object instanceof SozMinibossInstance golem) {
                    int dx = player().getCentreX() - golem.getX();
                    buttons(dx > 65 ? INPUT_LEFT : dx < 40 ? INPUT_RIGHT : 0);
                }
                if (object instanceof SozEndBossInstance machine
                        && !machine.isDestroyed() && machine.getCollisionFlags() == 0 && i > 90
                        && machine.getX() > GameServices.camera().getX() + 30
                        && machine.getX() < GameServices.camera().getX() + WIDTH - 10) {
                    duringObjectPass(() -> LateIslandContacts.open(machine, player()));
                }
                if (object instanceof CutsceneKnucklesHpzInstance opponent) {
                    if (i == 240) save("duel");
                    player().setInvincibleFrames(2);
                    int dx = opponent.getX() - player().getCentreX();
                    buttons((dx > 8 ? INPUT_RIGHT : dx < -8 ? INPUT_LEFT : 0)
                            | (i % 55 < 28 ? INPUT_JUMP : 0));
                } else if (LateIslandContacts.available(object, GameServices.camera())) {
                    if (!captured) {
                        save(id + "-contact");
                        trace(id + " contact " + i);
                        captured = true;
                    }
                    duringObjectPass(() -> LateIslandContacts.drive(object, player()));
                    break;
                } else if (object instanceof FbzMinibossInstance cage) {
                    // loc_6F010 (sonic3k.asm:146969-146987) checks P1's
                    // standing bit, independently of the camera lock. Keep
                    // the jump held until the player clears the plunger.
                    boolean climbing = player().getCentreX() >= 0x2E90
                            && (cage.phaseName().equals("CAMERA_APPROACH") || cage.phaseName().equals("WAIT_PLUNGER"));
                    input.handleKeyEvent(jump, climbing ? GLFW_PRESS : GLFW_RELEASE);
                    if (!cage.isDefeated()) duringObjectPass(() -> FlyingBatteryTestContacts.driveCage(cage));
                } else if (object instanceof InstagibBossTarget target && object instanceof TouchResponseProvider touch
                        && object instanceof TouchResponseAttackable hit && touch.getCollisionFlags() != 0
                        && (touch.getCollisionFlags() & 0xC0) != 0x80 && touch.getCollisionProperty() > 0
                        // Give the sprite list time to publish the vulnerable
                        // machine, with its body inside the native arena.
                        && i >= 3 && (!id.equals("SSZK") || !player().isObjectControlled())
                        && (!id.equals("SSZG") || object.getX() <= GameServices.camera().getMinX() + 0xA0)
                        && (!id.equals("SSZE") || object.getX() <= GameServices.camera().getMinX() + 0x100)
                        && (!id.equals("MHZ2") || GameServices.camera().getMinX() == GameServices.camera().getMaxX())
                        && object.getX() >= GameServices.camera().getX() + 24
                        && object.getX() < GameServices.camera().getX() + GameServices.camera().getWidth() - (id.equals("LRZ1") ? 18 : 40)
                        && object.getY() >= GameServices.camera().getY() + topMargin
                        && object.getY() < GameServices.camera().getY() + screenHeight - 48
                        && player().getCentreY() < GameServices.camera().getY() + screenHeight) {
                    if (!captured) {
                        save(id + "-contact");
                        if (id.equals("SOZ2") || id.equals("SUPER")) assertArenaFramed(id);
                        var join = driver.handle.runwayJoin();
                        // The 40-pixel foot starts 16 pixels before the pole.
                        // It can leave by crossing the viewport or the opaque edge.
                        assertTrue(join == null || join.x() < 0 && join.x() + 24 <=
                                        RunwayBackgroundProbe.opaqueLeftColumns(
                                                com.openggf.camera.CameraPresentationAccess.width(GameServices.camera())),
                                () -> status("outgoing scene still in arena " + join));
                        trace(id + " contact " + i);
                        captured = true;
                    }
                    duringObjectPass(() -> {
                        if (!id.equals("MHZ2")) target.collapseToFinalHit();
                        hit.onPlayerAttack(player(), null);
                    });
                    break;
                }
            }
            if (id.equals("GIANT") && i == 1199) save("core");
            if (i % 500 == 499 || i == 30 || i == 240) trace(id + " fight " + i);
            stepProtected();
        }
        fail(status(id + " no resolution"));
    }

    private void steerFlight(DdzEndBossObjectInstance robot, int tick) throws Exception {
        if (LateIslandContacts.firing(robot)) {
            if (!captured) {
                save("DDZ-contact");
                captured = true;
            }
            duringObjectPass(() -> {
                for (var part : GameServices.level().getObjectManager().getActiveObjects()) {
                    if (LateIslandContacts.missileHit(part)) break;
                }
            });
        } else if (LateIslandContacts.chasing(robot)) {
            // word_82E92 (sonic3k.asm:175674-175675) targets the
            // centre $40 down and right from the carrier origin.
            int dy = robot.getY() + 0x40 - player().getCentreY();
            buttons(INPUT_RIGHT | (dy < -6 ? INPUT_UP : dy > 6 ? INPUT_DOWN : 0)
                    | (Math.abs(dy) <= 6 && tick % 2 == 0 ? INPUT_JUMP : 0));
            int distance = robot.getX() + 0x40 - player().getCentreX();
            if (!pursuing && distance > 40 && distance <= 96 && Math.abs(dy) <= 16) {
                save("pursuit");
                pursuing = true;
            }
        }
    }

    /** The crystal corridor starts one step above the cooled lava, and the step is the level's own wall. */
    private void climbOffTheLava(String id, RouteCheck each) throws Exception {
        if (!id.equals("LRZ3")) return;
        int blocked = 0, jump = 0, x = 0;
        for (int i = 0; i < 900 && (player().getCentreX() < 0xD20 || player().getAir()); i++) {
            blocked = !player().getAir() && player().getCentreX() == x ? blocked + 1 : 0;
            x = player().getCentreX();
            if (blocked == 8) jump = 20;
            buttons(INPUT_RIGHT | (jump-- > 0 ? INPUT_JUMP : 0));
            stepProtected();
            each.play();
        }
        assertTrue(player().getCentreX() >= 0xD20, () -> status("still below the corridor"));
        buttons(INPUT_RIGHT);
    }

    private void leave(String id, boolean linked, boolean launchesFlight) throws Exception {
        buttons(INPUT_RIGHT);
        int stopped = loop.hostedRuns.hudTimeFrames();
        var source = GameServices.level();
        int oldCamera = GameServices.camera().getX();
        boolean expectedStop = driver.pitStopDueAfter(driver.splitFrames().size() - 1);
        // Exercise real worker back-pressure for the two underwater exits
        // and the rooms where an arena plane ends inside a moving viewport.
        boolean delay = id.equals("LRZ3") || switch (segment) {
            case "sonic-HCZ2", "knuckles-HCZ2K", "sonic-MHZ2", "sonic-SOZ1", "sonic-SSZE" -> true;
            default -> false;
        };
        try (var hold = delay ? PreparedLevelWorkerTestSync.holdWorker() : null) {
            climbOffTheLava(id, () -> { });
            if (expectedStop) {
                visitStop(source, stopped, linked, delay);
            } else {
                passDirectRunway(id, source, stopped, linked, delay);
            }
            if (segment.endsWith("CHASE")) {
                var camera = GameServices.camera();
                assertTrue(oldCamera > camera.getMaxX(), "the moving arena has outrun the finite exit");
                assertTrue(camera.getX() >= camera.getMinX() && camera.getX() <= camera.getMaxX());
                assertTrue(player().getCentreX() >= camera.getX()
                        && player().getCentreX() < camera.getX() + camera.getWidth(), "runner still in view");
            }
            if (linked) {
                assertSame(source, GameServices.level());
                return;
            }
            if (delay) extendRunway(source, stopped);
        }
        if (delay) PreparedLevelWorkerTestSync.awaitSubmittedWork();
        crossJoin(source, stopped, launchesFlight);
    }

    private void passDirectRunway(String id, LevelManager source, int stopped, boolean linked, boolean delay) throws Exception {
        if (segment.endsWith("-SOZ2") && GameServices.camera().getWidth() > WIDTH) {
            var camera = GameServices.camera();
            for (int i = 0; i < 32; i++) {
                int previous = camera.getX();
                stepProtected();
                assertFalse(driver.restStopVisible(), () -> status("unexpected pit stop"));
                assertTrue(Math.abs(camera.getX() - previous) <= camera.getFastScrollCap());
            }
            assertArenaFramed("SOZ2 defeat");
        }
        for (int t = 0; t <= 1200; t++) {
            assertFalse(driver.restStopVisible(), () -> status("unexpected pit stop after " + id));
            assertNull(driver.stopView(), () -> status("unexpected stop view after " + id));
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            if (linked && !driver.currentEncounterId().equals(id)) {
                assertSame(source, GameServices.level());
                return;
            }
            if (!linked && (source != GameServices.level() || LevelFrameRuntimeAccess.onRunwayStrip(source))) {
                if (source == GameServices.level()) {
                    if (!segment.endsWith("CHASE")) assertFalse(player().isOnObject(), () -> status("retired mount"));
                    RunwayGroundCheck.departure(segment);
                    if (segment.endsWith("SKDEZ2")) {
                        assertFalse(GameServices.gameState().isReverseGravityActive());
                        assertEquals(lowerDeck, player().getCentreY() >= 0x270, "exercise both sides of the gravity room");
                    }
                    if (!delay) {
                        for (int s = 0; s < 4 && source == GameServices.level(); s++) {
                            stepProtected();
                            assertFalse(driver.restStopVisible(), () -> status("unexpected pit stop after " + id));
                            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
                        }
                        if (source == GameServices.level()) PreparedLevelWorkerTestSync.awaitSubmittedWork();
                    }
                }
                return;
            }
            stepProtected();
        }
        fail(status("direct runway did not open after " + id));
    }

    private void visitStop(LevelManager source, int stopped, boolean linked, boolean delay) throws Exception {
        // loc_78230 (sonic3k.asm:159941-159955) closes the rear wall on
        // the hit, then waits $3F frames. Let the view settle while the
        // explosions are still running, checking each step of the turn.
        if (segment.endsWith("-SOZ2") && GameServices.camera().getWidth() > WIDTH) {
            var camera = GameServices.camera();
            for (int i = 0; i < 32; i++) {
                int previous = camera.getX();
                stepProtected();
                assertTrue(Math.abs(camera.getX() - previous) <= camera.getFastScrollCap());
            }
            assertArenaFramed("SOZ2 defeat");
        }
        for (int t = 0; t <= 1200 && !driver.restStopVisible(); t++) stepProtected();
        assertTrue(driver.restStopVisible(), () -> status("no rest"));
        if (!linked && !segment.endsWith("CHASE")) assertFalse(player().isOnObject(), () -> status("retired mount"));
        trace("rest");
        if (!linked) RunwayGroundCheck.departure(segment);
        if (noFinalCarry) {
            assertEquals(0, driver.handle.playerRings(), "filter before the first fight in the final pair");
            assertNull(driver.handle.playerShield());
            assertFalse(driver.restStopOffersRings());
            assertFalse(driver.restStopOffersShield());
        }
        if (segment.endsWith("SKDEZ2")) {
            assertFalse(GameServices.gameState().isReverseGravityActive());
            assertEquals(lowerDeck, player().getCentreY() >= 0x270, "exercise both sides of the gravity room");
        }
        if (linked) {
            assertLinkedEntrance();
            buttons(0);
        }
        int frame = source.getFrameCounter();
        int centre = player().getCentreX();
        for (int i = 0; i < (linked ? 360 : 30); i++) {
            if (!delay && !linked && i == 4) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            // The retained copy advances on draws. Give it real gameplay
            // frames before comparing it with the rendered runway below.
            if (!linked && !delay && output != null && i >= 4 && i < 25) {
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
            }
            if (i == 25) {
                trace("stop");
                save(linked ? "linked" : delay ? "waiting" : "runway");
            }
            stepProtected();
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            assertSame(source, GameServices.level());
        }
        if (linked) {
            assertEquals(frame, source.getFrameCounter(), "the linked script waits while the local runner is in the stop");
            assertEquals(centre, player().getCentreX());
        } else if (retry && driver.splitFrames().size() == 1) {
            takeMonitor(com.openggf.game.mutators.MonitorContent.BUBBLE_SHIELD);
            save("bubble");
            assertEquals(ShieldType.BUBBLE, driver.handle.playerShield());
        }
        buttons(INPUT_RIGHT);
        boolean drawn = false;
        boolean scrolling = false;
        for (int t = 0; t < 500 && driver.restStopVisible(); t++) {
            if (output != null) verifyMovingSupplies(segment);
            var before = driver.stopView();
            int position = before.runnerX();
            if (linked && !scrolling && output != null && before.left() < screenWidth / 2) {
                save("walk-in");
                RunwayGroundCheck.verifyStopDeck(segment, drawGameplay(LevelManager.LevelRenderOptions.tilesOnly()));
                scrolling = true;
            }
            if (!drawn && output != null && driver.stopView().runnerX() >= 160) {
                save("stop");
                verifyStopPicture(segment, linked);
                drawn = true;
            }
            stepProtected();
            if (linked) {
                assertEquals(frame, source.getFrameCounter(), "the act stays held through the return");
                assertEquals(centre, player().getCentreX());
                if (!driver.restStopVisible()) {
                    assertTrue(before.left() <= -304, () -> "supply room has passed " + before);
                    assertNearHeldRunner(before);
                }
            }
            if (driver.restStopVisible() && !linked && player().getXSpeed() > 0) {
                assertTrue(driver.stopView().runnerX() >= position,
                        () -> status("a second arena wrap moved the stop away from a running player"));
            }
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
        }
        if (output != null) assertTrue(drawn, () -> status("did not enter stop " + driver.stopView()));
        assertFalse(driver.restStopVisible(), () -> status("stop exit " + driver.stopView()));
    }

    private void extendRunway(LevelManager source, int stopped) throws Exception {
        var view = new RunwayBackgroundProbe();
        if (output != null) view.register(screenWidth);
        int air = player().getDrowningController().getRemainingAir();
        boolean submerged = segment.endsWith("HCZ2") || segment.endsWith("HCZ2K");
        if (submerged) assertTrue(player().isInWater(), segment);
        for (int step = 1; step <= 1200; step++) {
            stepProtected();
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            assertSame(source, GameServices.level());
            if (submerged) assertEquals(air, player().getDrowningController().getRemainingAir(), segment);
            if (output != null && (step == 200 || step == 600 || step == 1200)) {
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                var frame = captureViewport();
                ScreenshotCapture.saveFramePNG(frame, output.resolve(segment + "-step" + step + ".png"));
                assertRunwayPixels(view.last(), frame);
            }
        }
        view.finishReadback();
    }

    /** The lava wall and the cloud room scroll away, and the zone's own view comes in behind the new floor. */
    @ParameterizedTest
    @ValueSource(strings = {"LRZ3", "FBZ2+HANG"})
    void theViewPastTheOldRoomIsNeverEmpty(String route) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(PresentationOffscreenTestContext.requested());
        screenWidth = 400;
        withGame(true, () -> {
            var ids = route.split("[+]");
            var fights = java.util.stream.Stream.concat(java.util.Arrays.stream(ids), java.util.stream.Stream.of("AIZ1"));
            open(BossRushTestDriver.cartridges("sonic", fights.toArray(String[]::new)).withPitStops("OFF"));
            for (int i = 0; i < ids.length; i++) {
                segment = "sonic-" + ids[i];
                approachIsland(ids[i]);
                resolve(ids[i], i + 1);
                if (i + 1 < ids.length) leave(ids[i], true, false);
            }
            buttons(INPUT_RIGHT);
            var level = GameServices.level();
            try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
                climbOffTheLava(ids[ids.length - 1], () -> { });
                advanceUntil(() -> com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(level), 900, "the floor repeats");
                for (int i = 0; i < 24; i++) stepProtected();
                assertFalse(com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(level));
                var both = drawGameplay(LevelManager.LevelRenderOptions.tilesOnly());
                var beyond = colours(both, 320, 400);
                assertTrue(beyond.size() > 4, () -> "behind the new floor: " + beyond);
                assertNotEquals(beyond, colours(both, 0, 80), "the old room is still beside it");
                advanceUntil(() -> com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(level), 200, "the room has gone");
                var alone = colours(drawGameplay(LevelManager.LevelRenderOptions.tilesOnly()), 320, 400);
                // Lava Reef's own corridor has more crystals than the piece of it that repeats.
                assertTrue(alone.size() > 4 && beyond.containsAll(alone), () -> "the same view stays when the room has gone: " + alone);
            }
            // The next act also waits for its pictures of this floor and view, which are taken as they are drawn.
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            for (int i = 0; i < 900 && GameServices.level() == level; i++) {
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                stepProtected();
            }
            assertNotSame(level, GameServices.level(), "the next act takes over");
            var carried = colours(drawGameplay(LevelManager.LevelRenderOptions.gameplay()), 240, 320);
            assertTrue(carried.size() > 4, () -> "behind the floor once the next act has taken over: " + carried);
        });
    }

    private static java.util.Set<Integer> colours(RgbaImage picture, int left, int right) {
        var colours = new java.util.TreeSet<Integer>();
        for (int y = 0; y < 90; y++) for (int x = left; x < right; x++) colours.add(picture.argb(x, y));
        return colours;
    }

    /**
     * loc_799E0 (sonic3k.asm:161847-161876) and loc_56CAA (sonic3k.asm:115393-115420) lead out of the two lava
     * rooms over ground of their own. A hosted exit keeps every column of it, and only then repeats the last.
     */
    @ParameterizedTest
    @CsvSource({"LRZ1,LRZ3,400,EDGE,OFF", "LRZ3,HPZ,400,EDGE,OFF", "LRZ1,AIZ1,800,EDGE,OFF", "LRZ3,SSZG,320,EDGE,OFF",
            "LRZ3,HPZ,800,NATIVE,OFF", "LRZ3,HPZ,800,NATIVE,EVERY_BOSS"})
    void aLavaRoomLeadsOnThroughTheLevelsOwnGround(String id, String next, int width, String mode, String stops) throws Exception {
        screenWidth = width;
        boolean rewinds = width != 400 && mode.equals("EDGE");
        withGame(false, () -> {
            segment = "Lava Reef exit";
            GameServices.configuration().setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, mode);
            open(BossRushTestDriver.cartridges("sonic", id, next).withPitStops(stops));
            approachIsland(id);
            resolve(id, 1);
            var manager = GameServices.level();
            var map = manager.getCurrentLevel().getMap();
            boolean drill = id.equals("LRZ1");
            int start = drill ? 0x2C00 : 0xD00, row = drill ? 0x780 : 0x600;
            var ground = new java.util.ArrayList<Integer>();
            // Act 2's first row (Levels/LRZ/Layout/2.bin): rocks, their end, lava, and the crystal cave.
            if (drill) ground.addAll(List.of(2, 2, 2, 2, 2, 0xC8, 0x10, 0x10, 0x10));
            for (int i = 0; drill && width == 800 && i < 3; i++) ground.add(0x10);
            for (int i = 0; drill && i < 2; i++) ground.add(0xF);
            for (int x = start; !drill && x <= 0xE00; x += 0x80) ground.add(map.getValue(0, x >> 7, row >> 7) & 0xFF);
            var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var camera = GameServices.camera();
            buttons(INPUT_RIGHT);
            // What is drawn. A wide Native picture meets the end of the map before the camera does.
            int[] last = {seenLeft()};
            RouteCheck look = () -> {
                int seen = seenLeft();
                assertTrue(Math.abs(seen - last[0]) <= 16, () -> status("the picture jumps from " + last[0]));
                last[0] = seen;
            };
            climbOffTheLava(id, look);
            for (int i = 0; i < 600 && !com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(manager); i++) {
                stepProtected();
                look.play();
            }
            com.openggf.game.rewind.CompositeSnapshot[] middle = {null};
            var played = new java.util.ArrayList<String>();
            int columns = 0;
            for (int i = 0; i < 1800 && GameServices.level() == manager; i++) {
                int travel = com.openggf.level.LevelFrameRuntimeAccess.runwayTravel(manager);
                int x = player().getCentreX(), column = Math.min((x + travel - start) / 0x80, ground.size() - 1);
                for (int y = row - 0x80; y < row + 0x80; y += 0x10) {
                    var shown = manager.getChunkDescAt((byte) 0, x, y);
                    if (y >= row) assertEquals(manager.getCurrentLevel().getBlock(ground.get(column))
                            .getChunkDesc(x % 0x80 / 0x10, (y - row) / 0x10).get(), shown.get(), () -> status("ground"));
                    else assertNotEquals(0, shown.getChunkIndex(), () -> status("nothing is cut off above the ground"));
                }
                columns = Math.max(columns, column);
                if (rewinds && i == 0) middle[0] = registry.capture();
                if (rewinds && i < 90) played.add(player().getCentreX() + "," + player().getCentreY() + "," + camera.getX()
                        + "," + camera.getY() + "," + travel);
                if (rewinds && i == 90) {
                    registry.restore(middle[0]);
                    for (var step : played) {
                        assertEquals(step, player().getCentreX() + "," + player().getCentreY() + "," + camera.getX() + ","
                                + camera.getY() + "," + com.openggf.level.LevelFrameRuntimeAccess.runwayTravel(manager));
                        stepProtected();
                    }
                }
                if (rewinds && i == 400) break;
                if (i % 60 == 4) PreparedLevelWorkerTestSync.awaitSubmittedWork();
                stepProtected();
                if (GameServices.level() == manager) look.play();
            }
            assertEquals(ground.size() - 1, columns, "the runner crosses every column");
            // A restore drops the act that was being prepared, as in every exit.
            if (!rewinds) assertNotSame(manager, GameServices.level(), () -> status("the next act takes over"));
        });
    }

    /** Every runway wraps before a wide Native picture meets the end of the map, and a slide still under way goes on. */
    @ParameterizedTest
    @CsvSource({"ARZ,CNZ", "OOZ,MTZ"})
    void aWideNativePictureScrollsSteadilyAlongARunway(String id, String next) throws Exception {
        screenWidth = 800;
        installed = List.of("s2");
        withGame(false, () -> {
            segment = "Native runway";
            GameServices.configuration().setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
            open(BossRushTestDriver.cartridges("sonic", id, next).withPitStops("OFF"));
            approach(id);
            resolve(id);
            var level = GameServices.level();
            buttons(INPUT_RIGHT);
            int left = seenLeft();
            for (int i = 0; i < 1800; i++) {
                if (i % 60 == 4) PreparedLevelWorkerTestSync.awaitSubmittedWork();
                stepProtected();
                if (GameServices.level() != level) break;
                int from = left;
                left = seenLeft();
                assertTrue(Math.abs(left - from) <= 16, () -> status("the picture jumps from " + from));
            }
            assertNotSame(level, GameServices.level(), () -> status("the next act takes over"));
        });
    }

    private static int seenLeft() {
        return com.openggf.camera.CameraPresentationAccess.leftWithShake(GameServices.camera())
                + com.openggf.level.LevelFrameRuntimeAccess.runwayTravel(GameServices.level());
    }

    /** loc_78B08 (sonic3k.asm:160612-160628) recolours the cave and shuts the way back. A hosted exit leaves it open. */
    @ParameterizedTest
    @CsvSource({"320,EDGE", "800,NATIVE"})
    void theRocksKeepTheirColoursWhenTheRunnerTurnsBack(int width, String mode) throws Exception {
        screenWidth = width;
        withGame(false, () -> {
            segment = "Lava Reef turn back";
            GameServices.configuration().setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, mode);
            open(BossRushTestDriver.cartridges("sonic", "LRZ1", "LRZ3").withPitStops("OFF"));
            approachIsland("LRZ1");
            resolve("LRZ1", 1);
            var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
            int rocksEnd = 0x2C00 + 0x2B2;
            buttons(INPUT_RIGHT);
            for (int i = 0; i < 900 && seenLeft() < rocksEnd - 0x40; i++) stepProtected();
            var rocks = lavaReefColours();
            for (int turn : new int[] {INPUT_RIGHT, com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT, INPUT_RIGHT}) {
                boolean out = turn == INPUT_RIGHT;
                buttons(turn);
                var before = registry.capture();
                var played = new java.util.ArrayList<List<Integer>>();
                for (int i = 0; i < 400 && (out ? seenLeft() < rocksEnd + 0x40 : seenLeft() > rocksEnd - 0x80); i++) {
                    stepProtected();
                    var shown = lavaReefColours();
                    played.add(shown);
                    if (seenLeft() < rocksEnd) assertEquals(rocks, shown, () -> status("the rocks' own colours"));
                }
                assertEquals(out, !rocks.equals(lavaReefColours()), () -> status("the cave has colours of its own"));
                registry.restore(before);
                for (var shown : played) {
                    stepProtected();
                    assertEquals(shown, lavaReefColours(), "the same colours after a rewind");
                }
            }
        });
    }

    /** Lines 2 to 4, without the colours AnPal_LRZ1 and AnPal_LRZ2 (sonic3k.asm:3569-3686) keep moving. */
    private static List<Integer> lavaReefColours() {
        return java.util.stream.IntStream.range(16, 64).filter(i -> i != 43 && (i < 59 || i > 62))
                .mapToObj(i -> paletteRow(i >> 4)[i & 15]).toList();
    }

    /** No capsule starts word_78EAA (sonic3k.asm:160963-160969) in a hosted room, so the win does. */
    @ParameterizedTest
    @CsvSource({"LRZ1,LRZ3", "LRZ3,HPZ"})
    void theLavaCoolsOnceWithTheWinAndStaysCoolUntilTheNextAct(String id, String next) throws Exception {
        withGame(false, () -> {
            segment = "Lava Reef cooling";
            open(BossRushTestDriver.cartridges("sonic", id, next).withPitStops("OFF"));
            var level = GameServices.level();
            var rom = GameServices.rom().getRom();
            var cooled = java.util.stream.IntStream.range(0, 5)
                    .mapToObj(i -> { try { return rom.read16BitAddr(0x78EB4 + 4 + 12 * 12 + 2 * i); }
                        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); } }).toList();
            int[] fire = paletteRow(1);
            approachIsland(id);
            resolve(id, 1);
            int[] runner = paletteRow(0);
            assertNotEquals(cooled, shownLava());
            var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
            for (int i = 0; i < 20; i++) stepProtected();
            var middle = registry.capture();
            var played = new java.util.ArrayList<List<Integer>>();
            for (int i = 0; i < 52; i++) {
                stepProtected();
                played.add(shownLava());
            }
            assertEquals(cooled, played.getLast());
            registry.restore(middle);
            for (var colours : played) {
                stepProtected();
                assertEquals(colours, shownLava(), "the same cooling after a rewind");
            }
            if (id.equals("LRZ3")) {
                // loc_5A0AC (sonic3k.asm:120000-120008): an opened capsule also ends the burn.
                player().setCentreX((short) 0xAA0);
                player().setCentreY((short) 0x5F0);
                player().setInvulnerableFrames(0);
                int rings = player().getRingCount();
                for (int i = 0; i < 40; i++) tick();
                assertFalse(player().isHurt() || player().getDead());
                assertEquals(rings, player().getRingCount());
            }
            buttons(INPUT_RIGHT);
            climbOffTheLava(id, () -> assertEquals(cooled, shownLava()));
            for (int i = 0; i < 1800; i++) {
                stepProtected();
                if (GameServices.level() != level) break;
                assertEquals(cooled, shownLava(), "one cooling, and no later lava cycle");
                assertArrayEquals(runner, paletteRow(0));
                if (id.equals("LRZ3") && com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(level))
                    assertArrayEquals(fire, paletteRow(1));
            }
            assertNotSame(level, GameServices.level(), "the next act takes over");
            assertNotEquals(cooled, shownLava(), "with a palette of its own");
        });
    }

    private static List<Integer> shownLava() {
        var level = GameServices.level().getCurrentLevel();
        PaletteWriteSupport.resolvePendingFrameWrites(GameServices.paletteOwnershipRegistryOrNull(),
                level, null, GameServices.graphics());
        return java.util.stream.IntStream.rangeClosed(1, 5)
                .mapToObj(i -> PaletteWriteSupport.segaWordFromColor(level.getPalette(2).getColor(i))).toList();
    }

    @Test
    void lavaReefCanRestoreTheDisplayedLineWithoutATargetRegistry() throws Exception {
        withGame(false, () -> {
            open(BossRushTestDriver.cartridges("sonic", "LRZ3", "HPZ"));
            int[] fire = paletteRow(1);
            var events = new Sonic3kLRZEvents() {
                @Override protected PaletteOwnershipRegistry paletteRegistryOrNull() { return null; }
            };
            S3kPaletteWriteSupport.applyLine(null, GameServices.level().getCurrentLevel(), GameServices.graphics(),
                    "test", 0, 1, GameServices.rom().getRom().readBytes(0x7A1EE, 32));
            assertFalse(java.util.Arrays.equals(fire, paletteRow(1)));
            events.restoreMountainPalette();
            assertArrayEquals(fire, paletteRow(1));
        });
    }

    private static int[] paletteRow(int line) {
        var palette = GameServices.level().getCurrentLevel().getPalette(line);
        return java.util.stream.IntStream.range(0, 16).map(i -> PlaneRasterizer.argb(palette.getColor(i))).toArray();
    }

    private void verifyDeathEggSky(RgbaImage sky) {
        var scroll = com.openggf.level.LevelSpritePresentation.backgroundScrollForDraw(GameServices.level());
        int[] offsets = scroll.horizontal();
        int width = GameServices.camera().getWidth();
        assertEquals(deathEggSky.width(), scroll.period());
        // The Death Egg is in the top 64 lines. The crystal corridor fills the picture in front of it by now.
        for (int y = 0; y < 64; y++) {
            int row = (2 * y + 1) * offsets.length / (2 * sky.height());
            int sourceY = Math.floorMod(row + Math.round(scroll.y()), deathEggSky.height());
            for (int x = 0; x < sky.width(); x++) {
                int sourceX = (2 * x + 1) * width / (2 * sky.width()) - (short) offsets[row];
                int expected = deathEggSky.argb(Math.floorMod(sourceX, scroll.period()), sourceY);
                if (expected != sky.argb(x, y)) {
                    assertEquals(expected, sky.argb(x, y), "Death Egg background at " + x + ", " + y);
                }
            }
        }
    }

    private void assertRunwayPixels(RgbaImage sky, RgbaImage frame) {
        assertEquals(frame.width(), sky.width(), "read the whole background");
        assertEquals(frame.height(), sky.height(), "align the top and bottom of both passes");
        // Compare row placement to the loaded tiles across the entire wrap.
        // This tests the readback transform independently of the palette.
        if (segment.equals("sonic-LRZ3")) assertLavaReefMountains(sky, 103);
        // Each row crosses the complete, opaque native forest, desert or sanctuary band.
        int row = switch (segment) {
            case "sonic-MHZ2" -> 31;
            case "sonic-SOZ1" -> 68;
            case "sonic-SSZE" -> 76;
            default -> -1;
        };
        if (row >= 0) {
            for (int x = 0; x < screenWidth; x++) {
                assertNotEquals(0, sky.argb(x, row) & 0xffffff, segment + " at " + x + ", " + row);
            }
        }
        // A valid floor alone misses priority tiles that cover the runner.
        var camera = GameServices.camera();
        int centre = (player().getCentreX() - com.openggf.camera.CameraPresentationAccess.leftWithShake(camera))
                * screenWidth / camera.getWidth();
        int top = player().getCentreY() - camera.getYWithShake() - 8;
        int body = 0;
        for (int y = top; y < top + 16; y++) {
            for (int x = centre - 12; x < centre + 12; x++) {
                if (sky.argb(x, y) != frame.argb(x, y)) body++;
            }
        }
        assertTrue(body > 80, () -> status("runner occluded by the arena"));
        if (deathEggSky != null) verifyDeathEggSky(sky);
    }

    private void assertLavaReefMountains(RgbaImage sky, int row) {
        // sub_59D82 (sonic3k.asm:119649-119659) supplies the distant mountain
        // scroll. Read the displayed phase and resolve the layout independently.
        var level = GameServices.level().getCurrentLevel();
        // The live scroll can already describe the next tick.
        var scroll = com.openggf.level.LevelSpritePresentation.backgroundScrollForDraw(GameServices.level());
        // BackgroundRenderer supplies hScrollBuffer.lineCount() as LogicalHeight.
        // shader_parallax_bg.glsl uses gameY for the scroll index and fboY.
        // Output row 103 of 240 therefore samples logical row 96 in both.
        int[] horizontal = scroll.horizontal();
        int line = (2 * row + 1) * horizontal.length / (2 * sky.height());
        int phase = -(short) horizontal[line];
        int y = line + Math.round(scroll.y());
        int period = scroll.period();
        int[] mountains = PlaneRasterizer.rasterize(level, (layer, tile, x) -> level.getPattern(tile),
                PlaneRasterizer.BACKGROUND, 0, y, period, 1, PlaneRasterizer.argb(level.getBackdropColor()));
        int width = GameServices.camera().getWidth();
        for (int x = 0; x < sky.width(); x++) {
            int source = (2 * x + 1) * width / (2 * sky.width());
            int column = Math.floorMod(phase + source, period);
            assertEquals(mountains[column], sky.argb(x, row), "Lava Reef background at " + x + ", " + row
                    + " from " + column + ", " + y);
        }
    }

    private void crossJoin(LevelManager source, int stopped, boolean launchesFlight) throws Exception {
        int outgoingRings = LevelRingDisplay.value(source.getLevelGamestate());
        int[] outgoingPalette = null;
        RgbaImage previous = null;
        for (int i = 0; i < 1400; i++) {
            stepProtected();
            if (output != null && GameServices.level() == source) {
                if (i == 35) RunwayBackgroundProbe.verifyRunwayFloor(belowHud(), segment);
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                if (launchesFlight) outgoingPalette = displayedHudPalette();
                assertFalse(loop.resolveFadeManager().isActive());
                loop.renderHostedRunOverlay();
                previous = captureViewport();
            }
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            if (source != GameServices.level()) {
                if (launchesFlight) {
                    int expected = flightRings >= 0 ? flightRings : driver.handle.playerRings();
                    assertEquals(expected, LevelRingDisplay.value(GameServices.level().getLevelGamestate()),
                            "publish the flight loadout before the first destination draw");
                }
                assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()));
                trace("publish " + i);
                RunwayGroundCheck.approach(segment);
                assertFalse(driver.step.bossArenaActive());
                assertTrue(LevelFrameRuntimeAccess.runwayHoldsClock(GameServices.level()));
                if (output != null) {
                    assertFalse(loop.resolveFadeManager().isActive());
                    assertNotNull(previous);
                    ScreenshotCapture.saveFramePNG(previous, output.resolve(segment + "-before.png"));
                    save("publish");
                    var first = captureViewport();
                    assertFalse(java.util.Arrays.equals(previous.pixels(), first.pixels()), segment + " repeated a frame");
                    assertTrue(driver.handle.runwayJoin().x() >= GameServices.camera().getWidth());
                    if (launchesFlight) {
                        // The outgoing digits still belong to the last published
                        // source picture. The new inventory is already live.
                        checkFlightRings(outgoingRings, outgoingPalette);
                    }
                }
                flight = launchesFlight;
                if (flight && controlledSpeed != null) {
                    // The public scheduler normally reserves a running stride.
                    // Exercise the controller's own contract after publication.
                    int startX = player().getCentreX();
                    player().setGSpeed(controlledSpeed);
                    player().setXSpeed(controlledSpeed);
                    player().setAir(postJump);
                    player().setJumping(postJump);
                    player().setYSpeed((short) (postJump ? -0x300 : 0));
                    buttons(0);
                    stepProtected();
                    assertTrue(player().getCentreX() > startX, "controlled approach advances without player speed");
                }
                if (lowerDeck) verifyApproachScreenEvents();
                for (int f = 1; f <= 23 && !driver.step.bossArenaActive(); f++) {
                    stepProtected();
                }
                save("join");
                return;
            }
        }
        fail(status("no transfer"));
    }

    private void verifyApproachScreenEvents() throws Exception {
        var arena = (com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState) GameServices.zoneRuntimeState();
        assertTrue(LevelFrameRuntimeAccess.onRunwayApproach(GameServices.level()));
        int window = arena.windowBase();
        arena.windowBase(window + 16);
        arena.screenShake().writeFlag(1);
        stepProtected();
        assertEquals(window + 16, arena.displayedWindowBase(), "publish the live window during the walk");
        assertEquals(0, arena.screenShake().flag(), "advance the shake clock during the walk");
        arena.windowBase(window);
    }

    private void stepProtected() throws Exception {
        // sub_82772 locks steering while the character is invulnerable.
        if (!flight) player().setInvulnerableFrames(180);
        tick();
        assertNull(driver.ended, () -> status("unexpected exit " + driver.ended));
        assertEquals(expectedLoads, driver.loads, () -> status("unexpected restart"));
        assertFalse(player().getDead(), () -> status("death"));
    }

    private void assertFlightBody() throws Exception {
        // loc_596BC (sonic3k.asm:119013-119022) scrolls a separate layout
        // window for the body. The flight camera is far outside that map.
        var flight = (com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState) GameServices.zoneRuntimeState();
        var level = GameServices.level().getCurrentLevel();
        int size = 0x80;
        int[] body = com.openggf.level.render.PlaneRasterizer.rasterize(level,
                (ignored, index, x) -> level.getPattern(index), 0, flight.foregroundWindowBase(),
                0x100, size, size, 0);
        int left = flight.foregroundWindowBase() - flight.displayedForegroundX();
        int top = 0x100 - flight.displayedForegroundY();
        var frame = captureViewport();
        int matching = 0;
        for (int y = 0; y < size && top + y < screenHeight; y++) {
            if (top + y < 0) continue;
            for (int x = 0; x < screenWidth; x++) {
                int dx = (2 * x + 1) * GameServices.camera().getWidth() / (2 * screenWidth) - left;
                if (dx < 0 || dx >= size) continue;
                int rgb = body[y * size + dx];
                if (rgb != 0 && frame.argb(x, top + y) == rgb) matching++;
            }
        }
        // Moving arms, flames and the player cover part of the layout.
        assertTrue(matching >= 1000, "visible robot body pixels " + matching);
    }

    /** The lives icon overlaps the floor and TIME can overlap the sky behind the crane.
     * Verify the complete terrain picture, then capture the ordinary draw on the same tick. */
    private RgbaImage belowHud() {
        return drawGameplay(new LevelManager.LevelRenderOptions(true, true, true, false, true, true, true));
    }

    private void save(String suffix) throws Exception {
        if (output == null) return;
        if (suffix.equals("runway")) RunwayBackgroundProbe.verifyRunwayFloor(belowHud(), segment);
        var sanctuary = suffix.equals("SSZK-contact") || suffix.equals("SSZG-contact") ? belowHud() : null;
        if (suffix.equals("SSZK-contact")) {
            // sub_58D3E (sonic3k.asm:118057-118099) still reads sky from
            // the approach columns even after the floor has panned away.
            var sky = GameServices.level().getCurrentLevel().getPalette(3).getColor(6);
            int expected = com.openggf.level.render.PlaneRasterizer.argb(sky);
            for (int y = 28; y < 40; y++) {
                for (int x = screenWidth / 2 - 48; x < screenWidth / 2 - 32; x++) {
                    assertEquals(expected, sanctuary.argb(x, y), "sky behind the crane");
                }
            }
        }
        renderGameplay(LevelManager.LevelRenderOptions.gameplay());
        if (suffix.equals("pursuit")) assertFlightBody();
        if (suffix.equals("launch")) {
            // All shades of the ocean in this band have full blue. A camera
            // lock treated as a wall darkens the entire leading edge at 426.
            var picture = captureViewport();
            for (int y = 184; y < 200; y++) {
                for (int x = screenWidth - 40; x < screenWidth; x++) {
                    assertEquals(255, picture.argb(x, y) & 0xff, "flight lane beyond moving camera bounds");
                }
            }
        }
        loop.renderHostedRunOverlay();
        var picture = captureViewport();
        if (sanctuary != null) {
            assertNull(driver.handle.runwayJoin(), "the fight has replaced the runway picture");
            // A moving camera can already be on a different tick from the
            // published columns. Compare only the fully opaque margin.
            int inset = RunwayBackgroundProbe.opaqueLeftColumns(screenWidth);
            if (screenWidth == 426 && screenHeight == 240 && suffix.equals("SSZG-contact")) {
                assertTrue(inset > 0, "the tall sanctuary control must exercise a masked margin");
            }
            for (int y = 0; y < picture.height(); y++) {
                for (int x = 0; x < inset; x++) {
                    assertEquals(sanctuary.argb(x, y), picture.argb(x, y), "clear left arena margin");
                }
            }
        }
        ScreenshotCapture.saveFramePNG(picture, output.resolve(segment + "-" + suffix + ".png"));
    }

    private void trace(String phase) {
        if (Boolean.getBoolean("openggf.test.trackFrames")) System.out.println(status(phase));
    }

    private String status(String phase) {
        if (GameServices.cameraOrNull() == null || GameServices.camera().getFocusedSprite() == null) return segment + " " + phase;
        var camera = GameServices.camera();
        return "Island %s %s p=%04X/%03X cam=%04X/%03X bounds=%04X-%04X/%03X-%03X %s".formatted(
                segment, phase, player().getCentreX(), player().getCentreY(), camera.getX(), camera.getY(), camera.getMinX(),
                camera.getMaxX(), camera.getMinY(), camera.getMaxY(), GameServices.level().getObjectManager().getActiveObjects()
                        .stream().filter(o -> o instanceof InstagibBossTarget || o instanceof TouchResponseProvider
                                || o instanceof DdzEndBossObjectInstance || o instanceof CutsceneKnucklesHpzInstance
                                || o instanceof FbzMinibossInstance)
                        .limit(5).map(TestBossRushIsland::describe).toList())
                + " v=%d/%d/%d air=%s ctrl=%s/%s cpu=%s".formatted(player().getGSpeed(), player().getXSpeed(),
                        player().getYSpeed(), player().getAir(), player().isControlLocked(), player().isObjectControlled(),
                        GameServices.sprites().getSidekicks().stream().map(s -> "%04x/%03x".formatted(s.getCentreX(),s.getCentreY())).toList());
    }

    private static String describe(ObjectInstance obj) {
        var s = obj.getClass().getSimpleName() + "@%04X/%03X".formatted(obj.getX(), obj.getY());
        if (obj instanceof Fbz2SubbossInstance laser) s += "-" + laser.phaseName();
        if (obj instanceof FbzMinibossInstance cage) s += "-" + cage.phaseName();
        if (obj instanceof TouchResponseProvider body) s += " #%02X/%d".formatted(body.getCollisionFlags(), body.getCollisionProperty());
        return s;
    }
}
