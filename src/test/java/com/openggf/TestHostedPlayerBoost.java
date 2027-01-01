package com.openggf;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.save.SaveManager;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1BreakableWallObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1SpikeObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1SpikedPoleHelixObjectInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1MotobugBadnikInstance;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.SlidingSpikeObjectInstance;
import com.openggf.game.sonic2.objects.SpikeObjectInstance;
import com.openggf.game.sonic2.objects.SpikyBlockObjectInstance;
import com.openggf.game.sonic2.objects.SpikyBlockSpikeInstance;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kSpikeObjectInstance;
import com.openggf.game.soniccd.objects.common.CdBigRing;
import com.openggf.game.soniccd.objects.common.CdSpikes;
import com.openggf.game.soniccd.objects.common.CdTimePost;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.game.soniccd.timetravel.CdTimeWarp;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.HostedPlayerBoost;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Files;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Exercise the hosted command through each game's own solid and touch passes. */
class TestHostedPlayerBoost extends BossRushSceneFixture {
    private RunHandle handle;
    private boolean fire, hold, accepted;
    private int loads, hits, x, y, steps, impactStep;

    @Test void startingLeftKeepsTheTyresOnTheFloorAndAJumpKeepsItsArc() {
        var boost = new HostedPlayerBoost();
        var driver = new Sonic("sonic", (short) 240, (short) 128);
        driver.setAir(false);
        int floor = driver.getCentreY() + driver.getYRadius();
        assertTrue(boost.request(driver));
        assertFalse(HostedPlayerBoost.attacking(driver));
        boost.beginStep(AbstractPlayableSprite.INPUT_LEFT);
        assertEquals(-0xC00, driver.getGSpeed());
        assertEquals(floor, driver.getCentreY() + driver.getYRadius());
        assertTrue(HostedPlayerBoost.attacking(driver));
        boost.endStep();

        driver.setAir(true);
        driver.setYSpeed((short) -0x480);
        driver.setXSpeed((short) -0xF00);
        assertTrue(boost.request(driver));
        boost.beginStep(AbstractPlayableSprite.INPUT_RIGHT);
        assertEquals(-0xF00, driver.getXSpeed(), "carry a faster approach through the jump");
        assertEquals(-0x480, driver.getYSpeed());
        boost.clear();
        assertFalse(HostedPlayerBoost.attacking(driver));
        driver.setInWater(true);
        driver.setXSpeed((short) 0);
        assertTrue(boost.request(driver));
        boost.beginStep(AbstractPlayableSprite.INPUT_RIGHT);
        assertEquals(0x700, driver.getXSpeed());
        boost.endStep();
        driver.setRolling(false);
        assertFalse(boost.request(driver), "a free fall is not a rolling jump");
    }

    static List<AbstractObjectInstance> linkedSpikes() {
        return List.of(
                new Sonic1SpikedPoleHelixObjectInstance(new ObjectSpawn(
                        160, 96, Sonic1ObjectIds.SPIKED_POLE_HELIX, 6, 0, false, 96)),
                new SlidingSpikeObjectInstance(new ObjectSpawn(
                        160, 96, Sonic2ObjectIds.SLIDING_SPIKE, 6, 0, false, 96), "SlidingSpike"));
    }

    @ParameterizedTest @MethodSource("linkedSpikes")
    void rewindingABrokenSpikeRestoresItsSlotAndLinks(AbstractObjectInstance owner) {
        var objects = new StubObjectServices().withIsolatedObjectManager().objectManager();
        objects.addDynamicObject(owner);
        owner.update(1, null);
        var slots = objects.occupiedDynamicSlotIds();
        var rewind = objects.rewindSnapshottable();
        var intact = rewind.capture();
        var driver = new Sonic("sonic", (short) 160, (short) 96);
        driver.setAir(false);
        var boost = new HostedPlayerBoost();
        int ownerSlot = owner.getSlotIndex();
        for (int pass = 0; pass < 2; pass++) {
            var spike = objects.getActiveObjects().stream().map(AbstractObjectInstance.class::cast)
                    .filter(o -> o.getSlotIndex() != ownerSlot).findFirst().orElseThrow();
            int slot = spike.getSlotIndex();
            assertTrue(boost.request(driver));
            boost.beginStep(0);
            assertTrue(HostedPlayerBoost.breakSpikes(driver, spike));
            boost.endStep();
            assertTrue(spike.isDestroyed());
            objects.removeDynamicObject(spike);
            assertEquals(-1, objects.objectIdInSlot(slot));
            assertEquals(slots.size() - 1, objects.getActiveObjects().size());
            rewind.capture();
            rewind.restore(intact);
            assertEquals(slots, objects.occupiedDynamicSlotIds());
        }
    }

    @Test void aFastCoastCanOpenTheCameraBoundaryButCannotShatterSpikes() {
        var boost = new HostedPlayerBoost();
        var driver = new Sonic("sonic", (short) 240, (short) 128);
        var camera = new Camera();
        camera.setFocusedSprite(driver);
        camera.setY((short) 100);
        camera.setMaxY((short) 100);
        camera.setMaxYTarget((short) 200);
        driver.setAir(false);
        assertTrue(boost.request(driver));
        boost.beginStep(AbstractPlayableSprite.INPUT_RIGHT);
        boost.endStep();
        boost.beginStep(0);
        assertFalse(HostedPlayerBoost.attacking(driver));
        camera.updateBoundaryEasing();
        assertEquals(108, camera.getMaxY(), "use the camera's faster easing while coasting");
        boost.endStep();

        driver.setRolling(false);
        boost.beginStep(0);
        boost.endStep();
        driver.setRolling(true);
        boost.beginStep(0);
        camera.updateBoundaryEasing();
        assertEquals(110, camera.getMaxY(), "an unrelated roll uses ordinary easing");
        boost.endStep();
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void heldBoostLandsAtTheFootOfAWall() throws Exception {
        start("s2", 3);
        // Casino Night 1, falling in a ball against the right wall above the platform.
        var driver = player();
        driver.setAir(true);
        driver.setRolling(true);
        driver.setCentreX((short) 0xAF5);
        driver.setCentreY((short) 0x3C0);
        driver.setYSpeed((short) 0x300);
        GameServices.camera().setX((short) (driver.getCentreX() - WIDTH / 2));
        GameServices.camera().setY((short) (driver.getCentreY() - HEIGHT / 2));
        input.handleKeyEvent(right, GLFW_PRESS);
        fire = true;
        for (int i = 0; i < 10 && driver.getAir(); i++) {
            tick();
            assertTrue(accepted);
        }
        assertFalse(driver.getAir());
        assertEquals(0x3E0, driver.getCentreY() + driver.getYRadius() + 1, "first solid pixel");
    }

    private void start(String code) throws Exception {
        start(code, 0);
    }

    private void start(String code, int zone) throws Exception {
        boot(false, List.of(code));
        launch(new ModScene() {
            @Override public void enter(SceneContext ctx) {
                var spec = new RunSpec(code, zone, 0, "sonic",
                        GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros());
                handle = ctx.gameplay().launchBehind(spec, new RunHost() {
                    @Override public void onLevelReady(RunLevelStart start) { loads++; }
                    @Override public boolean admitStep(RunInput input) {
                        accepted = fire && handle.boostPlayer();
                        return !hold;
                    }
                    @Override public void onSpikeBreak(int centreX, int centreY) {
                        hits++;
                        x = centreX;
                        y = centreY;
                        impactStep = steps;
                    }
                    @Override public void afterStep(RunStep step) { steps++; }
                });
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
            @Override public void update(SceneContext ctx) { }
        }, () -> loads == 1);
        advanceUntil(() -> loop.getCurrentGameMode() == GameMode.LEVEL, 300, "title card");
        for (int i = 0; i < 60; i++) tick();
        assertFalse(player().getAir());
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void greenHill() throws Exception {
        start("s1");
        crossRow(Sonic1ObjectIds.SPIKES, Sonic1SpikeObjectInstance::new);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void emeraldHill() throws Exception {
        start("s2");
        crossRow(Sonic2ObjectIds.SPIKES, s -> new SpikeObjectInstance(s, "Spikes"));
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void angelIsland() throws Exception {
        start("s3k");
        crossRow(Sonic3kObjectIds.SPIKES, Sonic3kSpikeObjectInstance::new);
    }

    @Test void palmtreePanic() throws Exception {
        start("scd");
        assertTrue(player().isControlLocked(), "the CD title card owns input even in Level mode");
        fire = true;
        tick();
        assertFalse(accepted);
        fire = false;
        advanceUntil(() -> !player().isControlLocked(), 240, "CD title card releases input");
        crossRow(0x26, CdSpikes::new);
    }

    @Test void cdBoostLeavesPeelOutAndSpinDashCharging() throws Exception {
        start("scd");
        advanceUntil(() -> !player().isControlLocked(), 240, "title card releases input");
        for (var direction : List.of(SonicConfiguration.UP, SonicConfiguration.DOWN)) {
            // Let the double-tap look timer expire between the two directions.
            for (int i = 0; i < 16; i++) tick();
            int key = GameServices.configuration().getInt(direction);
            input.handleKeyEvent(key, GLFW_PRESS);
            tick();
            input.handleKeyEvent(jump, GLFW_PRESS);
            tick();
            input.handleKeyEvent(jump, GLFW_RELEASE);
            assertTrue(CdTimeWarp.charging(player()), "native charge started with " + direction);
            boolean rolling = direction == SonicConfiguration.DOWN;
            assertEquals(rolling, player().getRolling());
            fire = true;
            tick();
            assertFalse(accepted, "boost must leave the charge to " + direction);
            assertTrue(CdTimeWarp.charging(player()));
            assertEquals(rolling, player().getRolling());
            fire = false;
            input.handleKeyEvent(key, GLFW_RELEASE);
            tick();
            assertFalse(CdTimeWarp.charging(player()), "early release cancels the charge");
            assertFalse(player().getRolling());
        }
    }

    @Test void isolatedCdActKeepsItsPeriodAndLeavesTheCampaignAlone() throws Exception {
        start("scd");
        advanceUntil(() -> !player().isControlLocked(), 240, "title card releases input");
        var module = player().currentGameModule();
        var time = CdTimeTravel.of(module);
        var objects = GameServices.level().getObjectManager();
        var post = new CdTimePost(new ObjectSpawn(player().getCentreX() + 48, player().getCentreY(),
                0x19, CdTimePost.PAST_SUBTYPE, 0, false, player().getCentreY()));
        objects.addDynamicObject(post);
        fire = true;
        advanceUntil(() -> player().getCentreX() > post.getX() + 32, 30, "pass the post under power");
        int direction = time.warpDirection();
        handle.setPlayerLoadout(60, null);
        var ring = new CdBigRing(spawn(0x14, 0, 0));
        objects.addDynamicObject(ring);
        tick();
        // Opening IPX initialises backup RAM, even when there is no campaign route to return to.
        assertNotNull(module.getGameService(CdSceneCoordinator.class).flow().backupRam());
        var saveRoot = temp.resolve("saves");
        new SaveManager(saveRoot).flushPendingWrites();
        assertAll(
                () -> assertEquals(0, direction, "a fixed-period act cannot arm a time warp"),
                () -> assertTrue(ring.isDestroyed(), "no special-stage entrance in an isolated run"),
                () -> assertFalse(Files.exists(saveRoot.resolve("soniccd/slot0.json")),
                        "session backup RAM must not create a campaign save"));
    }

    private void crossRow(int id, Function<ObjectSpawn, AbstractObjectInstance> create) throws Exception {
        int start = player().getCentreX();
        var row = create.apply(spawn(id, 96, 5));
        var overhead = create.apply(spawn(id, 96, -80));
        var objects = GameServices.level().getObjectManager();
        objects.addDynamicObject(row);
        objects.addDynamicObject(overhead);
        handle.setPlayerLoadout(12, ShieldType.BASIC);
        for (int i = 0; i < 3; i++) tick();

        // A held step may be declined even after the host has requested a boost.
        assertThrows(IllegalStateException.class, handle::boostPlayer);
        fire = hold = true;
        int ordinal = steps;
        tick();
        assertTrue(accepted);
        assertEquals(ordinal, steps);
        fire = hold = false;
        tick();
        assertEquals(start, player().getCentreX());
        assertFalse(player().getRolling(), "no request carried over from the held step");

        // A single tap gets us rolling at speed. Release before hitting the spikes.
        fire = true;
        tick();
        assertTrue(accepted);
        assertTrue(player().getRolling());
        assertTrue(player().getGSpeed() >= 0xA00);
        fire = false;
        for (int i = 0; i < 10; i++) tick();
        assertFalse(row.isDestroyed(), "coasting in a shielded roll cannot break spikes");
        assertTrue(player().getCentreX() > start + 24 && player().getCentreX() < row.getX(),
                "ordinary rolling stopped at the rack");
        assertEquals(0, hits);

        fire = true;
        advanceUntil(row::isDestroyed, 8, "boosting through the same rack");
        assertEquals(row.getX(), x);
        assertEquals(row.getY(), y);
        assertEquals(steps - 1, impactStep, "report the contact just before afterStep");
        assertFalse(HostedPlayerBoost.attacking(player()), "contact window closed before returning to the caller");
        for (int i = 0; i < 6; i++) tick();
        assertTrue(player().getCentreX() > row.getX());
        assertFalse(overhead.isDestroyed(), "a near miss stays intact");
        assertFalse(player().isHurt());
        assertEquals(ShieldType.BASIC, handle.playerShield());
        assertEquals(1, hits);
        assertFalse(objects.getActiveObjects().contains(row));
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void aRollingTractorStillTakesTheHitAfterRelease() throws Exception {
        start("s1");
        int x = player().getCentreX() + 80, y = player().getCentreY() + 4;
        var spears = new Sonic1SpikeObjectInstance(new ObjectSpawn(
                x, y, Sonic1ObjectIds.SPIKES, 0x10, 0, false, y));
        GameServices.level().getObjectManager().addDynamicObject(spears);
        handle.setPlayerLoadout(10, null);
        fire = true;
        tick();
        fire = false;
        advanceUntil(() -> player().isHurt(), 12, "an unpowered roll into the points");
        assertEquals(0, handle.playerRings());
        assertFalse(spears.isDestroyed());
        assertEquals(0, hits);
        fire = true;
        tick();
        assertFalse(accepted, "boost cannot cancel a hit");
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void shatteringATouchOnlySpikeLeavesItsSolidBlock() throws Exception {
        start("s2");
        var level = GameServices.level();
        // Start the block's native cycle with its spike extending to the left.
        advanceUntil(() -> (level.getFrameCounter() & 127) < 12, 130, "extension phase");
        int x = player().getCentreX() + 116, y = player().getCentreY() + 5;
        int subtype = (3 - (level.getFrameCounter() >> 7)) & 3;
        var block = new SpikyBlockObjectInstance(new ObjectSpawn(
                x, y, Sonic2ObjectIds.SPIKY_BLOCK, subtype, 0, false, y), "SpikyBlock");
        var objects = level.getObjectManager();
        objects.addDynamicObject(block);
        for (int i = 0; i < 6; i++) tick();
        var tip = objects.getActiveObjects().stream().filter(SpikyBlockSpikeInstance.class::isInstance)
                .findFirst().orElseThrow();
        assertTrue(tip.getX() < block.getX());
        fire = true;
        advanceUntil(tip::isDestroyed, 12, "break the tip");
        for (int i = 0; i < 10; i++) tick();
        assertFalse(block.isDestroyed());
        assertTrue(player().getCentreX() < x, "the block is still solid");
        assertEquals(1, hits);
        assertFalse(player().getDead() || player().isHurt());
    }

    private ObjectSpawn spawn(int type, int dx, int dy) {
        int y = player().getCentreY() + dy;
        return new ObjectSpawn(player().getCentreX() + dx, y, type, 0, 0, false, y);
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void boostRollSmashesTheNativeWallAndBadnikInStride() throws Exception {
        start("s1");
        var wall = new Sonic1BreakableWallObjectInstance(spawn(Sonic1ObjectIds.BREAKABLE_WALL, 68, -5));
        var bug = new Sonic1MotobugBadnikInstance(spawn(Sonic1ObjectIds.MOTOBUG, 142, 0));
        var objects = GameServices.level().getObjectManager();
        objects.addDynamicObject(wall);
        objects.addDynamicObject(bug);
        for (int i = 0; i < 10; i++) tick();
        assertFalse(wall.isDestroyed() || bug.isDestroyed());
        fire = true;
        advanceUntil(wall::isDestroyed, 12, "rolling attack on a breakable wall");
        advanceUntil(bug::isDestroyed, 12, "rolling attack on a badnik");
        assertFalse(player().getAir(), "no bounce");
        assertFalse(player().getDead() || player().isHurt());
        assertTrue(player().getGSpeed() > 0x800);
        assertEquals(0, hits);
    }
}
