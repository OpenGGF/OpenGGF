package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeArenaCameraFraming;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.events.S3kFbzEventWriteSupport;
import com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Native event and object dispatch in ordinary levels, without a hosted route. */
@RequiresRom(SonicGame.SONIC_3K)
class TestOrdinaryBossCamera {
    @TempDir Path temp;
    private Camera camera;
    private ObjectManager objects;
    private HeadlessTestFixture fixture;

    private void start(int zone, int act, int x, int y, int width) { start(zone, act, x, y, width, "EDGE"); }

    private void start(int zone, int act, int x, int y, int width, String drawMode) {
        fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                .startPosition((short) x, (short) y).startPositionIsCentre().build();
        objects = GameServices.level().getObjectManager();
        camera = GameServices.camera();
        resize(width, drawMode);
        camera.updatePosition(true);
    }

    private void resize(int width) { resize(width, "EDGE"); }

    private void resize(int width, String drawMode) {
        var config = SonicConfigurationService.createStandalone(temp);
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, drawMode);
        camera.refreshViewportDimensions(config);
        assertEquals(width, CameraPresentationAccess.width(camera));
    }

    private void restartFromPost(int x, int y) {
        ((CheckpointState) GameServices.level().getCheckpointState()).saveCheckpoint(1, x, y, false);
        GameServices.level().respawnPlayer();
    }

    private int pictureLeft() { return camera.getX() - CameraPresentationAccess.inset(camera); }

    @AfterEach void restoreViewport() {
        if (camera != null) camera.refreshViewportDimensions(GameServices.configuration());
    }

    @Test void sandopolisEscapeDoesNotPushAPlayerWalkingLeft() {
        start(8, 1, 0x5010, 0x72C, 424);
        var player = fixture.sprite();
        SozEndBossInstance boss = null;
        for (int tick = 0; tick < 240; tick++) {
            fixture.stepFrame(false, false, false, true, false);
            for (var obj : objects.getActiveObjects()) {
                if (obj instanceof SozEndBossInstance machine) boss = machine;
            }
            if (boss != null && player.getCentreX() >= 0x5190) break;
        }
        assertNotNull(boss);
        assertEquals(0x5140, camera.getMaxX());
        boss.collapseToFinalHit();
        LateIslandContacts.open(boss, player);
        boss.onPlayerAttack(player, null);
        int leftTicks = 0;
        for (int tick = 0; tick < 360; tick++) {
            // The gate opens with the end of the wall redraw. A real change
            // of viewport drops the old framing while the escape keeps running.
            if (camera.getMaxX() == 0x52C0 && camera.getWidth() == 424) resize(426);
            int before = camera.getX();
            int x = player.getCentreX();
            fixture.stepFrame(false, false, true, false, false);
            if (camera.getWidth() == 426) {
                assertTrue(camera.getX() <= before, "escape advanced from " + before + " to " + camera.getX());
                assertTrue(player.getCentreX() <= x, "the moving wall pushed the player");
                if (++leftTicks == 12) break;
            }
        }
        assertFalse(player.getDead());
        assertTrue(boss.ownsPostResultsTransition());
        assertEquals(12, leftTicks, "escape opened the level with the player able to walk left");
    }

    @ParameterizedTest
    @CsvSource({"400, false", "528, false", "800, false", "800, true"})
    void deathEggScrollsIntoItsBossRoomAtThePlayersPace(int width, boolean recording) {
        start(11, 1, 0x326C, 0x4AC, width);
        if (recording) GameplayRunRouting.beginUserRecording(SessionManager.getCurrentGameplayMode().getWorldSession());
        // The widest picture shows the whole room. Narrower ones stop at its left end, then follow.
        int room = width == 800 ? NativeViewportFraming.visibleLeft(0x3470, width) : 0x3400;
        int fastest = 0;
        for (int tick = 0; tick < 300 && camera.getX() < room; tick++) {
            int before = camera.getX();
            fixture.stepFrame(false, false, false, true, false);
            fastest = Math.max(fastest, camera.getX() - before);
        }
        assertTrue(camera.getX() >= room);
        if (recording) assertTrue(fastest > 100, "a recording keeps the camera it ran with");
        else assertTrue(fastest <= 16, "the picture jumped " + fastest + " pixels");
    }

    /** Obj_DEZEndBoss (sonic3k.asm:169639-169658) lets the original picture travel $E0 pixels inside the room. */
    @ParameterizedTest @ValueSource(ints = {320, 400, 528, 800})
    void turningBackInsideDeathEggsBossRoomStaysInThePicture(int width) {
        start(11, 1, 0x326C, 0x4AC, width);
        var player = fixture.sprite();
        for (int tick = 0; tick < 300 && camera.getMinX() != 0x3400; tick++) {
            fixture.stepFrame(false, false, false, true, false);
        }
        assertEquals(0x3400, camera.getMinX());
        for (int tick = 0; tick < 200; tick++) {
            fixture.stepFrame(false, false, true, false, false);
            assertTrue(player.getCentreX() - 8 >= camera.getX(), "out of the picture at " + player.getCentreX());
        }
        assertEquals(0x3410, player.getCentreX(), "the original room's left wall");
    }

    @ParameterizedTest
    @CsvSource({"DEZ, 400", "DEZ, 528", "DEZ, 800", "SSZ, 400", "SSZ, 800", "LRZ, 800"})
    void restartingFromAPostForgetsTheRoomThatHeldThePicture(String room, int width) {
        boolean deathEgg = room.equals("DEZ"), sanctuary = room.equals("SSZ");
        int x = deathEgg ? 0x326C : sanctuary ? 0x1900 : 0x100, y = deathEgg ? 0x4A8 : sanctuary ? 0xC20 : 0x400;
        start(deathEgg ? 11 : sanctuary ? 10 : 22, deathEgg ? 1 : 0, x, y, width);
        restartFromPost(x, y);
        int first = camera.getX();
        if (deathEgg) {
            for (int tick = 0; tick < 300 && camera.getMinX() != 0x3400; tick++) {
                fixture.stepFrame(false, false, false, true, false);
            }
        } else if (sanctuary) {
            ((SszZoneRuntimeState) GameServices.zoneRuntimeState()).setEventsBgByte(6, 1);
        } else {
            ((LrzZoneRuntimeState) GameServices.zoneRuntimeState()).setCenterNativeArenaCamera(true);
        }
        var held = NativeArenaCameraFraming.current();
        assertTrue(held.centerNativeArenaCamera());
        GameServices.level().respawnPlayer();
        assertEquals(x, camera.getFocusedSprite().getCentreX());
        assertEquals(first, camera.getX(), "the picture starts where a first entry does");
        assertFalse(held.centerNativeArenaCamera());
    }

    /** A locking gate rewrites the limits a wider picture is fitted to. */
    @ParameterizedTest
    @CsvSource({"DEZ, 400, false", "DEZ, 800, false", "SSZ, 400, false", "SSZ, 800, false", "DEZ, 800, true", "SSZ, 800, true"})
    void nativePictureSlidesIntoALockedRoom(String room, int width, boolean recording) {
        boolean deathEgg = room.equals("DEZ");
        start(deathEgg ? 11 : 10, deathEgg ? 1 : 0, deathEgg ? 0x326C : 0x19C0, deathEgg ? 0x4AC : 0x66C, width, "NATIVE");
        if (!deathEgg) restartFromPost(0x19C0, 0x66C);
        if (recording) GameplayRunRouting.beginUserRecording(SessionManager.getCurrentGameplayMode().getWorldSession());
        int worst = 0, settled = deathEgg ? width == 800 ? 0x3380 : 0x3490 : NativeViewportFraming.visibleLeft(0x19A0, width);
        for (int tick = 0; tick < 420; tick++) {
            int left = pictureLeft(), view = camera.getX();
            fixture.stepFrame(false, false, false, tick < 300, false);
            int moved = Math.abs(pictureLeft() - left);
            worst = Math.max(worst, moved - Math.max(2, Math.abs(camera.getX() - view)));
            assertTrue(pictureLeft() <= camera.getX() && pictureLeft() + width >= camera.getX() + 320);
        }
        assertEquals(settled, pictureLeft());
        if (recording) assertTrue(worst > 100, "a recording keeps the picture it ran with");
        else assertEquals(0, worst, "the picture jumped");
    }

    @Test void launchBasePansTwoNativePixelsPerTickEvenFromAnOffset() {
        start(6, 1, 0x3AC0, 0x620, 426);
        camera.setMinX((short) 0x3900);
        camera.setMaxX((short) 0x3B20);
        camera.setX((short) (0x3A20 - 53));
        camera.setY((short) 0x5A0);
        var boss = objects.createDynamicObject(() -> new LbzEndBossInstance(
                new ObjectSpawn(0x3AA0, 0x660, Sonic3kObjectIds.LBZ_END_BOSS, 0, 0, false, 0)));
        assertNotNull(boss);
        for (int tick = 0; tick < 300 && !boss.isScrollLockActiveForTests(); tick++) {
            boss.update(tick, fixture.sprite());
            for (var child : List.copyOf(boss.getOwnedChildrenForTests())) {
                if (!child.isDestroyed()) child.update(tick, fixture.sprite());
            }
            if (boss.hasRunnerForTests() && camera.getMinX() == 0x3A20) {
                fitRightEdge(0x3A20);
            }
        }
        assertTrue(boss.isScrollLockActiveForTests());
        assertEquals(0x39F0, camera.getMinX());
        assertEquals(0x3A20, NativeViewportFraming.nativeX(camera));
        assertTrue(camera.getX() + 53 < 0x3A20);
        // loc_73984 / loc_7399E (sonic3k.asm:153477-153501).
        for (int i = 1; i <= 24; i++) {
            boss.update(300 + i, fixture.sprite());
            assertEquals(0x3A20 - 2 * i, NativeViewportFraming.nativeX(camera), "pan step " + i);
            assertEquals(i < 24, boss.isScrollLockActiveForTests());
        }
    }

    // Obj_LBZEndBoss runs Check_CameraInRange before loc_73906
    // (sonic3k.asm:153420-153456, 180524-180554). Outside the camera window it
    // only applies Delete_Sprite_If_Not_In_Range's coarse X test (37341-37356).
    @Test void launchBaseStaysDormantUntilItsCameraWindowAdmitsIt() {
        start(6, 1, 0x3000, 0x4A0, 320);
        camera.setMinX((short) 0);
        camera.setMaxX((short) 0x6000);
        camera.setX((short) 0x3900);
        camera.setY((short) 0x40C);
        var palette = GameServices.paletteOwnershipRegistry();
        palette.beginFrame();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        objects.reset(camera.getX());
        var boss = launchBase();
        int slot = boss.getSlotIndex();
        assertTrue(slot >= 0);
        S3kPaletteWriteSupport.resolvePendingWritesNow(
                palette, GameServices.level().getCurrentLevel(), GameServices.graphics());
        assertEquals("none", palette.ownerAt(PaletteSurface.NORMAL, 1, 0), "palette at placement");
        int tick = 0;
        for (; tick < 8; tick++) {
            assertEquals("none", dispatchLaunchBase(tick), "palette before admission");
        }
        assertDormantLaunchBase(boss);
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var dormant = rewind.capture();

        // A later valid entry from the same X window initializes loc_73906 once.
        camera.setY((short) 0x5A0);
        assertEquals("s3k.lbz.endBoss", dispatchLaunchBase(tick++));
        assertAdmittedLaunchBase(boss);
        for (int i = 0; i < 30; i++) dispatchLaunchBase(tick++);
        assertAdmittedLaunchBase(boss);
        var admitted = rewind.capture();

        rewind.restore(dormant);
        var restored = launchBase();
        assertNotSame(boss, restored);
        assertEquals(slot, restored.getSlotIndex());
        assertDormantLaunchBase(restored);
        rewind.restore(admitted);
        var active = launchBase();
        assertNotSame(restored, active);
        assertEquals(slot, active.getSlotIndex());
        assertAdmittedLaunchBase(active);
        rewind.restore(dormant);
        restored = launchBase();
        camera.setY((short) 0x5A0);
        dispatchLaunchBase(tick++);
        assertAdmittedLaunchBase(restored);

        // A dormant launcher goes away once its X leaves the coarse window.
        rewind.restore(dormant);
        restored = launchBase();
        camera.setY((short) 0x40C);
        camera.setX((short) 0x3000);
        dispatchLaunchBase(tick);
        assertTrue(restored.isDestroyed());
    }

    // Obj_LBZEndBoss enters loc_7395A -> loc_85CA4 after loc_73906 / sub_85D6A
    // (sonic3k.asm:153440-153468, 180575-180664). Destructive rewind restore in
    // ROUTINE_GATE must keep S3kSharedBossCameraGate bounds, axis locks, and the
    // 120-tick music wait instead of completing on the first resumed dispatch.
    @Test void launchBaseResumesCameraGateAndWaitAfterRewindRestore() {
        start(6, 1, 0x3000, 0x4A0, 320);
        camera.setMinX((short) 0);
        camera.setMaxX((short) 0x6000);
        camera.setMinY((short) 0);
        camera.setMaxYTarget((short) 0x0800);
        camera.setMaxY((short) 0x0800);
        camera.setX((short) 0x3960);
        camera.setY((short) 0x040C);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        objects.reset(camera.getX());
        var boss = launchBase();
        int slot = boss.getSlotIndex();
        assertTrue(slot >= 0);
        assertDormantLaunchBase(boss);

        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        GateTick[] expected = new GateTick[126];
        camera.setY((short) 0x0580);
        expected[0] = stepAndRecordGateTick(0);
        var afterAdmission = rewind.capture();
        for (int tick = 1; tick <= 10; tick++) {
            expected[tick] = stepAndRecordGateTick(tick);
        }
        var partialGate = rewind.capture();
        for (int tick = 11; tick <= 121; tick++) {
            expected[tick] = stepAndRecordGateTick(tick);
        }
        var completedGate = rewind.capture();
        for (int tick = 122; tick < expected.length; tick++) {
            expected[tick] = stepAndRecordGateTick(tick);
        }

        for (int tick = 0; tick < 121; tick++) {
            assertFalse(expected[tick].runner(), "early loc_73960 at tick " + tick);
        }
        assertEquals(new GateTick(0, 0x6000, 0, 0x0800, false, false, 0, 2, 1, 1, 0), expected[0]);
        assertEquals(new GateTick(0x39B0, 0x6000, 0x05A0, 0x05A0, false, false, 0, 2, 1, 1, 0), expected[10]);
        assertEquals(new GateTick(0x3A20, 0x3A20, 0x05A0, 0x05A0, false, false, 0, 2, 1, 1, 0), expected[40]);
        assertEquals(new GateTick(0x3A20, 0x3A20, 0x05A0, 0x05A0, false, false, 0, 2, 1, 1, 0), expected[120]);
        assertEquals(new GateTick(0x3A20, 0x3A20, 0x05A0, 0x05A0, true, true, 4, 7, 1, 1, 4), expected[121]);

        // Check admission, a partial lock and the completed introduction.
        // Restore back to admission again before rebuilding the completed fight.
        var snapshots = Map.of(0, afterAdmission, 10, partialGate, 121, completedGate);
        for (int from : List.of(0, 10, 121)) {
            if (from == 121) {
                rewind.restore(afterAdmission);
            }
            var previous = launchBase();
            rewind.restore(snapshots.get(from));
            var restored = launchBase();
            assertNotSame(previous, restored);
            assertEquals(slot, restored.getSlotIndex());
            if (from < 121) {
                assertAdmittedLaunchBase(restored);
            }
            assertEquals(expected[from], recordGateTick());
            for (int tick = from + 1; tick < expected.length; tick++) {
                assertEquals(expected[tick], stepAndRecordGateTick(tick),
                        "restore at tick " + from + ", replay at " + tick);
            }
        }
    }

    private record GateTick(int minX, int maxX, int minY, int maxYTarget,
                            boolean persistent, boolean runner, int platforms, int owned,
                            long liveCockpits, long liveTowers, long livePlatforms) {}

    private void applyLaunchBaseApproachCamera(int tick) {
        if (tick == 10) {
            camera.setX((short) 0x39B0);
            camera.setY((short) 0x05A0);
        } else if (tick == 40) {
            camera.setX((short) 0x3A20);
        }
    }

    private GateTick stepAndRecordGateTick(int tick) {
        applyLaunchBaseApproachCamera(tick);
        dispatchLaunchBase(tick);
        return recordGateTick();
    }

    private GateTick recordGateTick() {
        var current = launchBase();
        var owned = current.getOwnedChildrenForTests();
        assertTrue(objects.getActiveObjects().containsAll(owned), "owned children must be active");
        return new GateTick(
                camera.getMinX() & 0xFFFF,
                camera.getMaxX() & 0xFFFF,
                camera.getMinY() & 0xFFFF,
                camera.getMaxYTarget() & 0xFFFF,
                current.isPersistent(),
                current.hasRunnerForTests(),
                current.getPlatformChildrenForTests().size(),
                owned.size(),
                liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossCockpitChild.class),
                liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossTowerChild.class),
                liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossPlatformChild.class));
    }

    private String dispatchLaunchBase(int tick) {
        var palette = GameServices.paletteOwnershipRegistry();
        palette.beginFrame();
        objects.update(camera.getX(), fixture.sprite(), List.of(), tick, false);
        S3kPaletteWriteSupport.resolvePendingWritesNow(
                palette, GameServices.level().getCurrentLevel(), GameServices.graphics());
        return palette.ownerAt(PaletteSurface.NORMAL, 1, 0);
    }

    private LbzEndBossInstance launchBase() {
        var bosses = objects.getActiveObjects().stream()
                .filter(LbzEndBossInstance.class::isInstance).map(LbzEndBossInstance.class::cast).toList();
        assertEquals(1, bosses.size());
        return bosses.get(0);
    }

    private long liveLaunchBaseParts(Class<?> type) {
        return objects.getActiveObjects().stream().filter(type::isInstance).count();
    }

    private void assertDormantLaunchBase(LbzEndBossInstance boss) {
        assertFalse(boss.isDestroyed(), "dormant launcher keeps its slot");
        assertEquals(0, boss.getCollisionFlags());
        assertTrue(boss.getOwnedChildrenForTests().isEmpty());
        assertEquals(0, liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossCockpitChild.class));
        assertEquals(0, liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossTowerChild.class));
        assertEquals(-1, boss.getRequestedPlcIdForTests());
        assertFalse(boss.isLbzEndBossPaletteLine1RequestedForTests());
        List<GLCommand> commands = new ArrayList<>();
        boss.appendRenderCommands(commands);
        assertTrue(commands.isEmpty());
    }

    private void assertAdmittedLaunchBase(LbzEndBossInstance boss) {
        assertFalse(boss.isDestroyed());
        assertEquals(0x18, boss.getCollisionFlags());
        assertEquals(0x77, boss.getRequestedPlcIdForTests());
        assertTrue(boss.isLbzEndBossPaletteLine1RequestedForTests());
        assertEquals(1, liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossCockpitChild.class));
        assertEquals(1, liveLaunchBaseParts(LbzEndBossInstance.LbzEndBossTowerChild.class));
        var owned = boss.getOwnedChildrenForTests();
        assertEquals(2, owned.size());
        assertTrue(objects.getActiveObjects().containsAll(owned));
    }

    // A 336px room has eight pixels of native travel on either side
    // of its midpoint. Fit it with the real presentation owner.
    private void fitRightEdge(int right) {
        camera.setMinX((short) (right - 16));
        camera.setMaxX((short) right);
        for (int i = 0; i < 4; i++) NativeViewportFraming.panArena(camera, right);
        assertEquals(right - 8, camera.getX() + 53);
    }

    @Test void launchBaseFollowsTheShipToTheNativeReleaseWord() {
        start(6, 1, 0x442E, 0x640, 426);
        var manager = (Sonic3kLevelEventManager) objects.getObjectServices().levelEventProvider();
        var events = manager.getLbzEvents();
        camera.setX((short) (0x4380 - 53));
        camera.setY((short) 0x580);
        fitRightEdge(0x4380);
        // LBZ2_DeathEggMoveScreen (sonic3k.asm:112111-112142).
        events.requestLaunchStart();
        events.update(1, 1);
        assertTrue(events.isLaunchActive());
        assertEquals(0x438E, NativeViewportFraming.nativeX(camera));
        assertTrue(camera.getFrozen());
        NativePositionOps.writeXPosResetSubpixel(fixture.sprite(), 0x4430);
        events.update(1, 2);
        assertEquals(0x4390, NativeViewportFraming.nativeX(camera));
        assertFalse(camera.getFrozen());
    }

    @Test void marbleGardenScrollAdvancesOneWordUntilItsTarget() {
        start(2, 0, 0x2E90, 0x480, 426);
        camera.setX((short) (0x2DF8 - 53));
        fitRightEdge(0x2DF8);
        var scroll = objects.createDynamicObject(() -> new MgzMinibossInstance.MgzBossCameraScrollHelper(0x2E00));
        assertNotNull(scroll);
        for (int i = 1; i <= 8; i++) {
            int previous = camera.getX();
            scroll.update(i, fixture.sprite());
            assertTrue(Math.abs(camera.getX() - previous) <= 1, "visible step " + i);
            assertEquals(0x2DF8 + i, NativeViewportFraming.nativeX(camera));
            assertEquals(0x2DF8 + i, camera.getMinX());
            assertEquals(0x2DF8, camera.getMaxX());
            assertEquals(i == 8, scroll.isDestroyed());
        }
    }

    @ParameterizedTest @ValueSource(ints = {426, 640})
    void flyingBatteryLocksAt640BeforeBossAllocation(int initialWidth) {
        start(4, 1, 0x32B8 + 0x128, 0x80, initialWidth);
        var control = objects.createDynamicObject(FbzEndBossEventControlInstance::new);
        assertNotNull(control);
        camera.setX((short) (0x32B8 - 0x200));
        camera.setY((short) 0x3C);
        var services = objects.getObjectServices();
        for (int tick = 0; tick < 2500 && S3kFbzEventWriteSupport.getAct2ForegroundStage(services) != 8; tick++) {
            if (tick == 100 && initialWidth != 640) resize(640);
            control.update(tick, fixture.sprite());
            camera.updatePosition();
        }
        assertEquals(0x32B8, camera.getMinX());
        assertEquals(camera.getMaxX(), camera.getMinX());
        assertEquals(8, S3kFbzEventWriteSupport.getAct2ForegroundStage(services));
    }

    @Test void flyingBatteryWaitsForThePlayerWallWhenTheViewStopsShort() {
        // Player_LevelBound (sonic3k.asm:23207-23221) allows $128 after the last camera word.
        start(4, 1, 0x32B8 + 0x127, 0x80, 640);
        var control = objects.createDynamicObject(FbzEndBossEventControlInstance::new);
        assertNotNull(control);
        int shortOfGate = 0x32B8 - 160 - 1;
        camera.setX((short) shortOfGate);
        camera.setViewportMaxX((short) shortOfGate);
        try {
            control.update(1, fixture.sprite());
            camera.updatePosition();
            assertEquals(0x32B7, camera.getMinX());
            NativePositionOps.writeXPosResetSubpixel(fixture.sprite(), 0x32B8 + 0x128);
            control.update(2, fixture.sprite());
            assertEquals(0x32B8, camera.getMinX());
        } finally {
            camera.setViewportMaxX(Short.MAX_VALUE);
        }
    }

    @ParameterizedTest @ValueSource(ints = {320, 426})
    void parkedMarbleGardenShipKeepsItsAdmissionAcrossResizeAndRewind(int width) {
        start(2, 1, 0x3EA0, 0x380, width);
        var ship = objects.createDynamicObject(() -> new MgzEndBossInstance(
                new ObjectSpawn(0x3E80, 0x380, Sonic3kObjectIds.MGZ_END_BOSS, 0, 0, false, 0)));
        assertNotNull(ship);
        ship.update(1, fixture.sprite());
        assertEquals(width > 320, ship.isPersistent());
        var rewind = objects.rewindSnapshottable();
        var before = rewind.capture();
        resize(width == 320 ? 426 : 320);
        assertEquals(width > 320, ship.isPersistent());
        rewind.restore(before);
        var restored = objects.getActiveObjects().stream().filter(MgzEndBossInstance.class::isInstance)
                .findFirst().orElseThrow();
        assertEquals(width > 320, restored.isPersistent());
    }
}
