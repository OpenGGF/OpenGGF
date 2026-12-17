package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.events.S3kFbzEventWriteSupport;
import com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance;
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
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Native event and object dispatch in ordinary levels, without a hosted route. */
@RequiresRom(SonicGame.SONIC_3K)
class TestOrdinaryBossCamera {
    @TempDir Path temp;
    private Camera camera;
    private ObjectManager objects;
    private HeadlessTestFixture fixture;

    private void start(int zone, int act, int x, int y, int width) {
        fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                .startPosition((short) x, (short) y).startPositionIsCentre().build();
        objects = GameServices.level().getObjectManager();
        camera = GameServices.camera();
        resize(width);
        camera.updatePosition(true);
    }

    private void resize(int width) {
        var config = SonicConfigurationService.createStandalone(temp);
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        camera.refreshViewportDimensions(config);
        assertEquals(width, camera.getWidth());
    }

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
