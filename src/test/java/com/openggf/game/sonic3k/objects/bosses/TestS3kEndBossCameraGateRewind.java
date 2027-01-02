package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.BossExplosionAnimationRom;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.Palette;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.GravityDebrisChild;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.OwnedMocks;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Obj_HCZEndBoss and Obj_ICZEndBoss hold sub_85D6A/loc_85CA4 progress
 * (approach side, per-axis lock, music wait) across many dispatches
 * (sonic3k.asm:180609-180664). A destructive restore recreates the boss, so
 * that progress must travel with the snapshot: a reset gate has no rectangle,
 * reports complete on its first dispatch, and lets the boss enter its main
 * routine early (HCZ: a second HCZEndBoss_Init child set; ICZ: the arena
 * without the lock or the boss music).
 */
class TestS3kEndBossCameraGateRewind {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final GameStateManager gameState = new GameStateManager();
    private final RewindRegistry rewind = new RewindRegistry();
    private final List<String> audio = new ArrayList<>();
    private final OwnedMocks mocks = new OwnedMocks();
    private ObjectRenderManager art;
    private final TestObjectServices services = new TestObjectServices() {
        @Override public ObjectRenderManager renderManager() { return art; }
        @Override public void playMusic(int musicId) { audio.add("music:" + musicId); }
        @Override public void fadeOutMusic() { audio.add("fade"); }
    };
    private ObjectManager objects;
    private Function<Integer, int[]> cameraScript;
    private Class<? extends AbstractObjectInstance> bossType;
    private int tick;

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        mocks.close();
    }

    @Test
    void hczBlacksOnlyTheNormalOutlineAtTheCameraGate() {
        var writes = new PaletteOwnershipRegistry();
        services.withPaletteOwnershipRegistry(writes);
        var normal = new Palette[]{new Palette(), new Palette()};
        var water = new Palette[]{new Palette(), new Palette()};
        normal[0].getColor(14).fromSegaFormat(0xEEE);
        normal[0].getColor(15).fromSegaFormat(0x222);
        water[0].getColor(15).fromSegaFormat(0x666);
        byte neighbour = normal[0].red(14);
        byte outline = normal[0].red(15);
        byte submerged = water[0].red(15);
        assertNotEquals(0, outline);
        setUpHcz();
        cameraScript = t -> new int[] {t == 1 ? 0x3EFF : 0x3F00, 0x700};

        // First tick outside the native rectangle, second at its left edge.
        for (int i = 1; i <= 3; i++) {
            writes.beginFrame();
            step();
            writes.resolveInto(normal, water, null, normal[0]);
            assertEquals(i == 2 ? S3kPaletteOwners.HCZ_END_BOSS : "none",
                    writes.ownerAt(PaletteSurface.NORMAL, 0, 15));
            assertEquals(i == 1 ? outline : 0, normal[0].red(15));
            assertEquals(i == 1 ? outline : 0, normal[0].green(15));
            assertEquals(i == 1 ? outline : 0, normal[0].blue(15));
            assertEquals(neighbour, normal[0].red(14));
            assertEquals(submerged, water[0].red(15));
        }
    }

    @Test
    void hczPartlyClosedGateSurvivesRecreatingRestore() {
        setUpHcz();
        stepTo(80);
        // Partly closed: Y locked to the rectangle, X still following, the
        // 120-pass music wait pending and HCZEndBoss_Init not yet reached.
        assertEquals(0x738, camera.getMinY());
        assertEquals(0x3F80, camera.getMinX() & 0xFFFF);
        assertFalse(audio.stream().anyMatch(a -> a.startsWith("music:")));
        assertEquals(0, count(HczEndBossRobotnikShip.class));
        assertBranchesMatch(260);
        stepTo(260);
        assertChildSet();
    }

    @Test
    void hczCompletedGateDoesNotRerunInitAfterRecreatingRestore() {
        setUpHcz();
        // Post-entry: HCZEndBoss_Init has allocated one child set.
        stepTo(160);
        assertChildSet();
        assertEquals(0x4000, camera.getMinX() & 0xFFFF);
        assertEquals(0x4050, camera.getMaxX() & 0xFFFF);
        assertBranchesMatch(260);
        stepTo(260);
        assertChildSet();
    }

    @Test
    void iczPartlyClosedGateSurvivesRecreatingRestore() {
        setUpIcz();
        stepTo(80);
        assertEquals(0x5F8, camera.getMinY());
        assertEquals(0x4350, camera.getMinX() & 0xFFFF);
        assertFalse(audio.stream().anyMatch(a -> a.startsWith("music:")));
        assertFalse(icz().isArenaGateCompleteForTesting());
        assertBranchesMatch(260);
    }

    @Test
    void iczCompletedGateSurvivesRecreatingRestore() {
        setUpIcz();
        stepTo(180);
        // Post-entry: loc_71C36 has run and the descent routine owns the boss.
        assertTrue(icz().isArenaGateCompleteForTesting());
        assertTrue(icz().getState().routine >= 2);
        assertEquals(0x4390, camera.getMinX() & 0xFFFF);
        assertEquals(0x4390, camera.getMaxX() & 0xFFFF);
        assertBranchesMatch(260);
    }

    @Test
    void iceCapRetractedPistonStaysBehindTheHullInBothRenderPaths() {
        descendIceCapBossTo(36);
        var graphics = mocks.mock(GraphicsManager.class);
        services.withGraphicsManager(graphics);
        var shell = readyArt(Sonic3kObjectArtKeys.ICZ_END_BOSS);
        var ship = readyArt(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        List<String> parts = new ArrayList<>();
        var mappings = List.of("hull", "middle", "bottom", "top");
        doAnswer(call -> parts.add(mappings.get(call.getArgument(0, Integer.class)))).when(shell)
                .drawFrameIndexWithPaletteBase(anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean(), anyInt());
        // Robotnik uses the same sheet as the ship. The rim of frame 9 covers his face.
        doAnswer(call -> parts.add(call.getArgument(0, Integer.class) == 9 ? "ship" : "pilot")).when(ship)
                .drawFrameIndex(anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean(), anyInt());

        // Retracted: the middle and bottom mappings overlap the body at the same priority.
        assertEquals(icz().getState().y + 0x2D, icz().getBottomChildYForTesting());
        icz().appendRenderCommands(List.of());
        assertEquals(List.of("pilot", "bottom", "middle", "ship", "hull"), parts,
                "direct draws paint the hull last");

        parts.clear();
        when(graphics.isSpriteSatCollectionActive()).thenReturn(true);
        icz().appendRenderCommands(List.of());
        assertEquals(List.of("hull", "ship", "middle", "bottom", "pilot"), parts,
                "first opaque sprite wins in the sprite table");

        parts.clear();
        icz().appendRenderCommands(List.of(), RenderPriority.fromS3kWord(0x200));
        assertEquals(List.of("top"), parts, "the top unit keeps its own priority");
    }

    @Test
    void iceCapPistonEntersOnItsOwnBounds() {
        // The middle centre is 11 pixels below the hull. At −13 only the bottom is visible.
        descendIceCapBossTo(-24);
        var shell = readyArt(Sonic3kObjectArtKeys.ICZ_END_BOSS);
        var state = icz().getState();
        icz().appendRenderCommands(List.of());
        verify(shell).drawFrameIndexWithPaletteBase(2, state.x, state.y + 0x2D, false, false, 1);
        verify(shell, never()).drawFrameIndexWithPaletteBase(eq(1), anyInt(), anyInt(),
                anyBoolean(), anyBoolean(), anyInt());

        stepTo(tick + 2); // Half a pixel per update, now exactly at the −12 boundary.
        icz().appendRenderCommands(List.of());
        verify(shell).drawFrameIndexWithPaletteBase(1, state.x, camera.getY() - 12, false, false, 1);
    }

    private void descendIceCapBossTo(int screenY) {
        // The recorded fight starts at (256, −64) relative to the locked camera.
        setUp(IczEndBossInstance.class, new ObjectSpawn(0x4490, 0x5B8, Sonic3kObjectIds.ICZ_END_BOSS, 0, 0, false, 0),
                t -> new int[] {0x4390, 0x5F8}, -1);
        do {
            step();
        } while (tick < 400 && icz().getState().y - camera.getY() < screenY);
        assertEquals(screenY, icz().getState().y - camera.getY());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void iceCapLatchesKnucklesAtHeadAdmissionAndResumesTheBlinkAfterRewind() {
        setUpIcz();
        camera.setFocusedSprite(new Knuckles("knuckles", (short) 0, (short) 0));
        var queue = services.kosinskiModuleQueue();
        while (queue.isIdle() && tick < 260) step();
        assertEquals(Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR, queue.queuedArchives().getFirst().archiveAddress());
        assertEquals(Sonic3kConstants.ART_TILE_ROBOTNIK_SHIP * 32, queue.activeDestinationVramBytes());

        var body = readyArt(Sonic3kObjectArtKeys.ICZ_END_BOSS);
        var ship = readyArt(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        var head = readyArt(Sonic3kObjectArtKeys.EGG_ROBO_HEAD);
        var saved = rewind.capture();
        int first = tick;
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(saved);
                tick = first;
                camera.setFocusedSprite(new Sonic("sonic", (short) 0, (short) 0));
            }
            for (int age = 0; age <= 17; age++) {
                if (age != 0) step();
                clearInvocations(body, head, ship);
                var state = icz().getState();
                icz().appendRenderCommands(List.of());
                boolean flip = (state.renderFlags & 1) != 0;
                int pose = age == 0 || age == 17 ? 0 : 1;
                verify(head).drawFrameIndex(pose, state.x, state.y - 0x1C, flip, false, 0);
                verify(ship).drawFrameIndex(9, state.x, state.y, flip, false, 0);
                verify(ship, never()).drawFrameIndex(anyInt(), anyInt(), eq(state.y - 0x1C),
                        anyBoolean(), anyBoolean(), anyInt());
            }
        }
        assertEquals(1, queue.queuedArchiveCount(), "restoring the pilot must not enqueue the head again");
    }

    private PatternSpriteRenderer readyArt(String key) {
        if (art == null) art = mocks.mock(ObjectRenderManager.class);
        var renderer = mocks.mock(PatternSpriteRenderer.class);
        when(art.getRenderer(key)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        return renderer;
    }

    @Test
    void iceCapShellGivesWayToThreeFlickeringFragmentsBeforeTheCapsule() {
        services.withRom(new BossExplosionAnimationRom());
        setUpIcz();
        services.withAudioManager(mocks.mock(AudioManager.class));
        stepTo(260);
        // Drive the last damage phase and the fatal hit in separate passes.
        for (int hits = 8; hits > 1; hits--) {
            icz().onPlayerAttack(null, null);
            stepTo(tick + 32);
            assertEquals(hits - 1, icz().getState().hitCount);
        }
        icz().onPlayerAttack(null, null);
        step();
        assertTrue(icz().getState().defeated);
        var explosions = objects.activeObjectsOfType(S3kBossExplosionChild.class);
        assertEquals(1, explosions.size());
        var firstExplosion = explosions.getFirst();
        assertEquals(1, firstExplosion.rawTimerForTest());
        var shell = readyArt(Sonic3kObjectArtKeys.ICZ_END_BOSS);
        int x = icz().getState().x, y = icz().getState().y;
        boolean flipped = (icz().getState().renderFlags & 1) != 0;
        int dir = flipped ? -1 : 1;
        stepTo(tick + 63);
        assertFalse(objects.activeObjectsOfType(S3kBossExplosionChild.class).contains(firstExplosion),
                "The first explosion must retire while the shell is still intact");
        icz().appendRenderCommands(List.of());
        verify(shell).drawFrameIndexWithPaletteBase(0, x, y, flipped, false, 1);

        // Wait_FadeToLevelMusic draws through zero. loc_71D80 creates the
        // fragments on the next update. Their first visible move is number two.
        step();
        var saved = rewind.capture();
        int split = tick;
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(saved);
                tick = split;
            }
            for (int age = 0; age <= 3; age++) {
                if (age != 0) step();
                clearInvocations(shell);
                icz().appendRenderCommands(List.of());
                verify(shell, never()).drawFrameIndexWithPaletteBase(eq(0), anyInt(), anyInt(),
                        anyBoolean(), anyBoolean(), anyInt());
                var pieces = objects.activeObjectsOfType(GravityDebrisChild.class);
                assertEquals(3, pieces.size());
                clearInvocations(shell);
                for (var piece : pieces) piece.appendRenderCommands(List.of());
                if (age == 2) {
                    verify(shell).drawFrameIndexWithPaletteBase(0x16, x - dir * 24, y, flipped, false, 1);
                    verify(shell).drawFrameIndexWithPaletteBase(0x17, x + dir * 16, y, flipped, false, 1);
                    verify(shell).drawFrameIndexWithPaletteBase(0x18, x, y + 26, flipped, false, 1);
                } else {
                    verifyNoInteractions(shell);
                }
            }
        }
        stepTo(split + 119);
        assertEquals(0, count(IczEndBossEggCapsuleInstance.class));
        assertTrue(objects.activeObjectsOfType(GravityDebrisChild.class).isEmpty());
        step();
        assertEquals(1, count(IczEndBossEggCapsuleInstance.class));
    }

    private void setUpHcz() {
        // Sonic/Tails rectangle (word_6AE96): Y 0x738, X 0x4000-0x4050. The
        // camera arrives from above-left, so loc_85CA4 ratchets min Y/X up to it.
        setUp(HczEndBossInstance.class, new ObjectSpawn(0x4028, 0x6A0, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 0),
                t -> new int[] {
                        t < 100 ? 0x3F80 : Math.min(0x3F80 + (t - 100) * 4, 0x4000),
                        Math.min(0x700 + t, 0x738)},
                0x780);
    }

    private void setUpIcz() {
        // ICZ rectangle collapses to X 0x4390 / Y 0x5F8; approach from above-left.
        setUp(IczEndBossInstance.class, new ObjectSpawn(0x4400, 0x580, Sonic3kObjectIds.ICZ_END_BOSS, 0, 0, false, 0),
                t -> new int[] {
                        t < 100 ? 0x4350 : Math.min(0x4350 + (t - 100) * 2, 0x4390),
                        Math.min(0x5C0 + t, 0x5F8)},
                -1);
    }

    private void setUp(Class<? extends AbstractObjectInstance> type, ObjectSpawn spawn,
                       Function<Integer, int[]> script, int waterY) {
        bossType = type;
        cameraScript = script;
        var config = SonicConfigurationService.createStandalone();
        services.withGameModule(new Sonic3kGameModule()).withGameState(gameState)
                .withCamera(camera).withConfiguration(config);
        if (waterY >= 0) {
            services.withWaterSystem(new WaterSystem() {
                @Override public boolean hasWater(int zoneId, int actId) { return true; }
                @Override public int getWaterLevelY(int zoneId, int actId) { return waterY; }
            });
        }
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        // Destructive restore: the boss is reconstructed, never patched in place.
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        applyCamera(0);
        objects.reset(camera.getX());
        rewind.register(objects.rewindSnapshottable());
        rewind.register(camera);
        rewind.register(services.rng());
        objects.createDynamicObjectAtSlot(() -> construct(type, spawn), 4);
    }

    private static AbstractObjectInstance construct(Class<? extends AbstractObjectInstance> type, ObjectSpawn spawn) {
        return type == HczEndBossInstance.class ? new HczEndBossInstance(spawn) : new IczEndBossInstance(spawn);
    }

    private void assertBranchesMatch(int endTick) {
        var boss = boss();
        var snapshot = rewind.capture();
        int startTick = tick;
        int audioMark = audio.size();
        List<String> normal = run(endTick);
        rewind.restore(snapshot);
        tick = startTick;
        audio.subList(audioMark, audio.size()).clear();
        assertNotSame(boss, boss(), "the restore must recreate the boss");
        List<String> restored = run(endTick);
        for (int i = 0; i < normal.size(); i++) {
            assertEquals(normal.get(i), restored.get(i), "first divergence after restore at tick " + (startTick + i + 1));
        }
        rewind.restore(snapshot);
        tick = startTick;
        audio.subList(audioMark, audio.size()).clear();
    }

    private List<String> run(int endTick) {
        List<String> frames = new ArrayList<>();
        while (tick < endTick) {
            int mark = audio.size();
            step();
            var boss = boss();
            frames.add(String.format("y=%d x=%d minX=%04X maxX=%04X minY=%04X maxY=%04X r=%d %s audio=%s %s",
                    boss.getY(), boss.getX(),
                    camera.getMinX() & 0xFFFF, camera.getMaxX() & 0xFFFF,
                    camera.getMinY() & 0xFFFF, camera.getMaxY() & 0xFFFF,
                    ((com.openggf.level.objects.boss.AbstractBossInstance) boss).getState().routine,
                    census(), audio.subList(mark, audio.size()), services.rng().getSeed()));
        }
        return frames;
    }

    private void assertChildSet() {
        assertEquals(1, count(HczEndBossInstance.class));
        assertEquals(1, count(HczEndBossRobotnikShip.class));
        assertEquals(3, count(HczEndBossBlade.class));
        assertEquals(1, count(HczEndBossLowerHousing.class));
        assertEquals(1, count(HczEndBossTurbine.class));
        assertEquals(1, count(HczEndBossRobotnikHead.class));
    }

    private IczEndBossInstance icz() {
        return (IczEndBossInstance) boss();
    }

    private String census() {
        Map<String, Integer> counts = new TreeMap<>();
        for (ObjectInstance object : objects.getActiveObjects()) {
            counts.merge(object.getClass().getSimpleName(), 1, Integer::sum);
        }
        return counts.toString();
    }

    private int count(Class<? extends AbstractObjectInstance> type) {
        return objects.activeObjectsOfType(type).size();
    }

    private AbstractObjectInstance boss() {
        var live = objects.activeObjectsOfType(bossType);
        assertEquals(1, live.size(), bossType.getSimpleName());
        return live.getFirst();
    }

    private void stepTo(int target) {
        while (tick < target) step();
    }

    private void applyCamera(int t) {
        int[] xy = cameraScript.apply(t);
        camera.setX((short) xy[0]);
        camera.setY((short) xy[1]);
    }

    private void step() {
        applyCamera(tick + 1);
        objects.update(camera.getX(), null, List.of(), ++tick, false);
    }
}
