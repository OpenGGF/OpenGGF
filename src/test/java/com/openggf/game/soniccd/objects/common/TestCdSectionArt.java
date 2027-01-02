package com.openggf.game.soniccd.objects.common;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdPeriod;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.ppz.PpzObjectArt;
import com.openggf.game.soniccd.objects.projector.ProjectorArt;
import com.openggf.game.soniccd.objects.projector.ProjectorObjectCatalogue;
import com.openggf.game.soniccd.objects.projector.ProjectorVariant;
import com.openggf.game.soniccd.objects.shared.SharedObjectArt;
import com.openggf.game.soniccd.objects.shared.SharedObjectCatalogue;
import com.openggf.game.soniccd.zones.mmz.MmzStageSignals;
import com.openggf.level.objects.InvincibilityStarsObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.ShieldObjectInstance;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.physics.Direction;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The goal post, the robot generator and other objects that several zones place draw art that arrives after the
 * level-start lists: with PLC 2 at the title card's end (Level/_Objects/Title Card/Main.asm:145-148) or with the
 * list of the camera's section (Level/Section Art Load.asm:7-48). Every stage of the USA disc.
 */
class TestCdSectionArt {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    /** MapSpr_GoalSignpost frame of the goal post: move.b #5,oMapFrame(a0) (Level End/Main.asm:618). */
    private static final int GOAL_FRAME = 5;
    private static final int SPRING_ID = 0x0A;

    /** The disc holds one picture of each of these, so every stage that places the object must draw the same one. */
    @Test
    void everyPlacedObjectDrawsTheOnePictureTheDiscHasOfIt() throws Exception {
        var pictures = new TreeMap<String, Map<String, Set<String>>>();
        var disc = DISC.borrow();
        var loader = new CdStageLoader(disc);
        for (var payload : CdStagePayload.values()) {
            var image = loader.readStage(payload);
            var level = loader.load(payload, image, 0, false);
            var art = new CdObjectArtProvider(() -> level, () -> image);
            art.loadArtForZone(0);
            for (var spawn : level.getObjects()) placed(art, payload, spawn, level.subtype2(spawn), pictures);
        }
        var wrong = new ArrayList<String>();
        pictures.forEach((object, byPicture) -> {
            if (byPicture.size() != 1 || byPicture.keySet().iterator().next().isBlank()) wrong.add(object + " " + byPicture);
        });
        assertEquals(List.of(), wrong, "object {picture: stages}");
        assertEquals(List.of("diagonal spring", "floating block", "generator past", "generator present", "goal post",
                "horizontal door splash", "projector", "sideways spring", "spikes", "spring"), List.copyOf(pictures.keySet()), "the objects this disc places");
    }

    /**
     * Stardust Speedway act 1 present loads the generator and the goal post to the same tiles, $75C0, in sections 0
     * and 1 (r7/gfx_lists_1a.asm:60, 76). The live objects draw their own picture in both directions across the change
     * and after a rewind across it. The main loop chooses the section (common/main.asm:450), so a camera that moves
     * without a game step, as an interpolated picture's does, changes no art.
     */
    @Test
    void theLevelLoopChoosesTheSectionAndRewindRestoresIt() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R71A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            var sonic = (com.openggf.sprites.playable.AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && ((CdLevel) GameServices.level().getCurrentLevel()).flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();

            String generator = drawnNear(runner, sonic, "robotGeneratorId");
            assertEquals(picture(stageArt(disc, CdStagePayload.R61A).getSheet(CommonObjectArt.ROBOT_GENERATOR), 2), generator,
                    "the generator as Wacky Workbench draws it, which has no sections");
            var atGenerator = rewind.capture();
            String goal = drawnNear(runner, sonic, "goalPostId");
            var atGoal = rewind.capture();
            assertEquals(picture(stageArt(disc, CdStagePayload.R61A).getSheet(CommonObjectArt.GOAL_POST), GOAL_FRAME), goal,
                    "the goal post as Wacky Workbench draws it");

            GameServices.camera().setX((short) 0);
            assertEquals(goal, drawn("goalPostId"), "the camera moved, but the level loop has not run");
            assertEquals(generator, drawnNear(runner, sonic, "robotGeneratorId"), "back across the boundary");

            rewind.restore(atGoal);
            assertEquals(goal, drawn("goalPostId"), "rewound to the goal post's section");
            rewind.restore(atGenerator);
            assertEquals(generator, drawn("robotGeneratorId"), "rewound to the generator's section");
            assertEquals(goal, drawnNear(runner, sonic, "goalPostId"), "forward again after the rewind");
        }
    }

    /**
     * The zones' own objects draw the section the main loop chose: a camera that moves without a game step changes no
     * sheet, and the next choice does. Each stage here places an object of the zone's own whose art differs between
     * sections. Stardust Speedway has no such stage, so its goal post stands for the zone.
     */
    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R31A", "R42B", "R52B", "R71A", "R81A"})
    void aCameraMoveAloneChangesNoZoneObjectsArt(CdStagePayload payload) throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = (com.openggf.sprites.playable.AbstractPlayableSprite) camera.getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            var columns = new TreeMap<Integer, ObjectSpawn>();
            for (var spawn : GameServices.level().getCurrentLevel().getObjects()) columns.putIfAbsent(spawn.x() / 512, spawn);

            // The whole stage, one screen of objects at a time, against the sections at both of its ends.
            var differing = new TreeSet<String>();
            for (var spawn : columns.values()) {
                moveNear(runner, sonic, spawn);
                var sheets = drawnSheets();
                int chosen = art().section();
                for (int cameraX : new int[] {0, camera.getMaxX()}) {
                    camera.setX((short) cameraX);
                    assertEquals(sheets, drawnSheets(), "objects near " + spawn.x() + " with the camera at " + cameraX
                            + ", but the level loop has not run");
                    art().chooseSection(cameraX);
                    var other = drawnSheets();
                    for (int i = 0; i < sheets.size(); i++) if (!sheets.get(i).equals(other.get(i))) differing.add(sheets.get(i));
                    level.flags().artSection = chosen;
                }
            }
            String own = switch (payload.stage().zone()) {
                case COLLISION_CHAOS -> "cd.ccz.";
                case TIDAL_TEMPEST -> "cd.ttz.";
                case QUARTZ_QUADRANT -> "cd.qqz.";
                case METALLIC_MADNESS -> "cd.mmz.";
                default -> CommonObjectArt.GOAL_POST;
            };
            assertTrue(differing.stream().anyMatch(key -> key.startsWith(own)), own + " sheets that differ between sections: " + differing);
        }
    }

    /**
     * Palmtree Panic act 2 Past places swings in sections 2 and 4. PLC_Section4 does not list the swing's art, so the
     * later ones draw what the earlier section loaded (Level/Palmtree Panic/Graphics Lists (Act 2 Past).asm:116-189).
     */
    @Test
    void aSectionKeepsTheArtItsOwnListLeavesOut() throws Exception {
        var disc = DISC.borrow();
        var art = stageArt(disc, CdStagePayload.R12B);
        var pictures = new TreeSet<String>();
        for (int x : new int[] {6808, 7688, 7928}) {
            String key = PpzObjectArt.key(art, PpzObjectArt.PPZ_SWING, art.objectTileId(PpzObjectArt.TILE_ID_SWING, 0), x - 0xA0);
            pictures.add(picture(art.getSheet(key), 0));
        }
        assertEquals(1, pictures.size(), "one swing picture in every section");
        assertFalse(pictures.getFirst().isEmpty(), "the swing is visible");
    }

    private static List<SpriteFrameCaptureInternalAccess.FrameCall> draw(ObjectInstance effect) {
        var draw = SpriteFrameCaptureInternalAccess.capture(() -> effect.appendRenderCommands(List.of()));
        return draw.calls().stream().map(SpriteFrameCaptureInternalAccess.FrameCall.class::cast).toList();
    }

    @Test
    void metallicMadnessPowerUpsFollowTheStageLayer() throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R81A;
            boot.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            var sonic = GameServices.camera().getFocusedSprite();
            var signals = MmzStageSignals.of(sonic.currentGameModule(), (CdLevel) GameServices.level().getCurrentLevel());
            sonic.giveShield();
            var shield = (ShieldObjectInstance) sonic.getShieldObject();
            sonic.giveInvincibility();
            var stars = (InvincibilityStarsObjectInstance) sonic.getInvincibilityObject();
            for (boolean high : List.of(true, false)) {
                sonic.setHighPriority(!high);
                assertEquals(high, shield.isHighPriority());
                assertEquals(high, stars.isHighPriority());
                signals.flipStageLayer();
            }
        }
    }

    @Test
    void shieldAndStarsLatchBothFlipsWhenEachPictureLoads() throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(DISC.borrow(), new SonicCdGameModule(), 0, 0);
            var sonic = GameServices.camera().getFocusedSprite();
            sonic.giveShield();
            var shield = (ShieldObjectInstance) sonic.getShieldObject();
            shield.update(0, sonic);
            sonic.setAir(true);
            sonic.setDirection(Direction.LEFT);
            shield.update(1, sonic);
            sonic.setAir(false);
            sonic.setDirection(Direction.RIGHT);
            shield.update(2, sonic);
            var held = draw(shield).getFirst();
            assertTrue(held.hFlip() && held.vFlip());
            sonic.giveInvincibility();
            var stars = (InvincibilityStarsObjectInstance) sonic.getInvincibilityObject();
            stars.update(0, sonic);
            stars.update(1, sonic);
            sonic.setAir(true);
            sonic.setDirection(Direction.LEFT);
            stars.update(2, sonic);
            var calls = draw(stars);
            assertFalse(calls.getFirst().hFlip() || calls.getFirst().vFlip());
            assertTrue(calls.get(1).hFlip() && calls.get(1).vFlip());
        }
    }

    /** Ani_Powerup entry zero, byte_23ED86 (Level/_Objects/Powerup/Data/Animations.asm:11). */
    @Test
    void shieldDrawsTwoTicksPerPictureIncludingTheBlankFrames() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R11A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            var sonic = GameServices.camera().getFocusedSprite();
            sonic.giveShield();
            var shield = (ShieldObjectInstance) sonic.getShieldObject();
            assertTrue(draw(shield).isEmpty(), "grant");
            shield.update(0, sonic);
            assertTrue(draw(shield).isEmpty(), "ObjPowerup_Init");
            var frames = new ArrayList<Integer>();
            for (int tick = 0; tick < 13; tick++) {
                shield.update(tick + 1, sonic);
                frames.add(draw(shield).getFirst().frameIndex());
            }
            assertEquals(List.of(1, 1, 0, 0, 2, 2, 0, 0, 3, 3, 0, 0, 1), frames);
        }
    }

    /** ObjPowerup_ShowStars (Level/_Objects/Powerup/Main.asm:95-133), Ani_Powerup entries 1–4. */
    @Test
    void invincibilityTrailsUseTheStarPicturesAndLeaveGapsInTheOlderLayers() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R11A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            var sonic = GameServices.camera().getFocusedSprite();
            sonic.giveInvincibility();
            var stars = (InvincibilityStarsObjectInstance) sonic.getInvincibilityObject();
            stars.update(0, sonic); // ObjPowerup_Init
            for (int tick = 0; tick < 24; tick++) {
                stars.update(tick + 1, sonic);
                int frame = 4 + tick / 6;
                int phase = tick % 6;
                assertEquals(List.of(frame, phase % 3 < 2 ? frame : 0, phase < 2 || phase == 3 ? frame : 0,
                                phase % 3 == 0 ? frame : 0),
                        draw(stars).stream().map(SpriteFrameCaptureInternalAccess.FrameCall::frameIndex).toList(),
                        "trail tick " + tick);
            }
        }
    }

    @Test
    void monitorShowsItsItemInTheMarginBeforeItsFirstAnimationTick() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null,
                null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            var payload = CdStagePayload.R11A;
            session.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload), settings);
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            var shoes = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x19 && o.subtype() == 4).findFirst().orElseThrow();
            sonic.setCentreX((short) (shoes.x() - 180));
            sonic.setCentreY((short) shoes.y());
            camera.updatePosition(true);
            var objects = GameServices.level().getObjectManager();
            objects.reset(camera.getX());
            runner.stepIdleFrames(3);
            var monitor = objects.activeObjectsOfType(CdMonitor.class).stream()
                    .filter(m -> m.getX() == shoes.x()).findFirst().orElseThrow();
            assertFalse(monitor.isOnScreenForTouch());
            assertEquals(List.of(4), drawnFrames(monitor));
            assertEquals(0, monitor.mapFrame(), "the display must not advance the stored animation");
        }
    }

    @Test
    void floatingBlockSkipsDrawOnRelease() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R11A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            var sonic = GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && ((CdLevel) GameServices.level().getCurrentLevel()).flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            var objects = GameServices.level().getObjectManager();
            sonic.setCentreX((short) 0xEF0);
            sonic.setCentreY((short) (0xF8 - 0xC - sonic.getYRadius() - 8));
            sonic.setAir(true);
            sonic.setYSpeed((short) 0x100);
            GameServices.camera().updatePosition(true);
            objects.reset(GameServices.camera().getX());
            runner.stepIdleFrames(40);
            var block = objects.activeObjectsOfType(CdFloatBlock.class).stream()
                    .filter(b -> b.getX() == 0xEF0 && b.getY() == 0xF8).findFirst().orElseThrow();
            assertEquals(List.of(5), drawnFrames(block));
            sonic.setCentreX((short) 0xF18);
            runner.stepIdleFrames(1);
            assertEquals(List.of(), drawnFrames(block));
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var release = rewind.capture();
            runner.stepIdleFrames(1);
            assertEquals(List.of(1), drawnFrames(block));
            rewind.restore(release);
            var restored = objects.activeObjectsOfType(CdFloatBlock.class).stream()
                    .filter(b -> b.getX() == 0xEF0 && b.getY() == 0xF8).findFirst().orElseThrow();
            assertEquals(List.of(), drawnFrames(restored));
            runner.stepIdleFrames(1);
            assertEquals(List.of(1), drawnFrames(restored));
        }
    }

    private static List<Integer> drawnFrames(ObjectInstance object) {
        return SpriteFrameCaptureInternalAccess.capture(() -> object.appendRenderCommands(new ArrayList<>())).calls()
                .stream().filter(SpriteFrameCaptureInternalAccess.FrameCall.class::isInstance)
                .map(SpriteFrameCaptureInternalAccess.FrameCall.class::cast)
                .map(SpriteFrameCaptureInternalAccess.FrameCall::frameIndex).toList();
    }

    private static CdObjectArtProvider stageArt(CdDiscDataSource disc, CdStagePayload payload) throws Exception {
        var loader = new CdStageLoader(disc);
        var image = loader.readStage(payload);
        var level = loader.load(payload, image, 0, false);
        var art = new CdObjectArtProvider(() -> level, () -> image);
        art.loadArtForZone(0);
        return art;
    }

    private static String drawnNear(HeadlessTestRunner runner, com.openggf.sprites.playable.AbstractPlayableSprite sonic, String idColumn) {
        var spawn = GameServices.level().getCurrentLevel().getObjects().stream()
                .filter(s -> s.objectId() == art().entry().offset(idColumn)).findFirst().orElseThrow();
        moveNear(runner, sonic, spawn);
        return drawn(idColumn);
    }

    private static void moveNear(HeadlessTestRunner runner, com.openggf.sprites.playable.AbstractPlayableSprite sonic, ObjectSpawn spawn) {
        sonic.setCentreX((short) (spawn.x() - 0x60));
        sonic.setCentreY((short) (spawn.y() - 0x30));
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        GameServices.camera().updatePosition(true);
        GameServices.level().getObjectManager().reset(GameServices.camera().getX());
        runner.stepIdleFrames(2);
    }

    /** The sheet of every sprite the live objects ask for, in drawing order. */
    private static List<String> drawnSheets() {
        var art = art();
        var sheets = new ArrayList<String>();
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (object.isDestroyed()) continue;
            var captured = SpriteFrameCaptureInternalAccess.capture(() -> object.appendRenderCommands(new ArrayList<>()));
            for (var call : captured.calls()) {
                if (!(call instanceof SpriteFrameCaptureInternalAccess.FrameCall frame)) continue;
                // Rings, placed or dropped, ask the ring manager to draw them. It uses its own renderer and has no sections.
                boolean ring = object instanceof CdRing || object instanceof LostRingObjectInstance;
                sheets.add(ring ? "ring manager" : sheetKey(art, frame, object));
            }
        }
        return sheets;
    }

    private static String sheetKey(CdObjectArtProvider art, SpriteFrameCaptureInternalAccess.FrameCall frame, ObjectInstance object) {
        return art.getRendererKeys().stream().filter(k -> art.getRenderer(k) == frame.renderer()).findFirst()
                .orElseThrow(() -> new AssertionError(object.getClass().getName() + " at " + object.getX() + "," + object.getY()
                        + " draws frame " + frame.frameIndex() + " with a renderer that the stage's object art does not hold"));
    }

    /** The picture the live object asks the renderer for, from the object's own drawing call. */
    private static String drawn(String idColumn) {
        var art = art();
        var pictures = new TreeSet<String>();
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (object.isDestroyed() || object.getSpawn() == null || object.getSpawn().objectId() != art.entry().offset(idColumn)) continue;
            var captured = SpriteFrameCaptureInternalAccess.capture(() -> object.appendRenderCommands(new ArrayList<>()));
            for (var call : captured.calls()) {
                if (!(call instanceof SpriteFrameCaptureInternalAccess.FrameCall frame)) continue;
                pictures.add(picture(art.getSheet(sheetKey(art, frame, object)), frame.frameIndex()));
            }
        }
        assertEquals(1, pictures.size(), idColumn + " pictures");
        assertFalse(pictures.getFirst().isEmpty(), idColumn + " draws visible pixels");
        return pictures.getFirst();
    }

    @Test
    void gameOverWaitsOneTurnBeforeSliding() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R11A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
            com.openggf.game.NativeGameStateOps.restoreLives(GameServices.gameState(), 0);
            var card = CdGameOver.afterDeath(480, true);
            card.setServices(GameServices.level().getObjectManager().getObjectServices());
            var requests = new ArrayList<Integer>();
            GameServices.audio().setRequestObserver((kind, id) -> requests.add(id));
            try {
                card.update(1, GameServices.camera().getFocusedSprite());
                assertEquals(List.of(0x82, 0x6E), requests);
                assertEquals(128, card.screenX());
                assertEquals(List.of(), SpriteFrameCaptureInternalAccess.capture(
                        () -> card.appendRenderCommands(new ArrayList<>())).calls());
                card.update(2, GameServices.camera().getFocusedSprite());
                assertEquals(136, card.screenX());
            } finally {
                GameServices.audio().setRequestObserver(null);
            }
        }
    }

    private static CdObjectArtProvider art() {
        return GameServices.module().getGameService(CdObjectArtProvider.class);
    }

    private static void placed(CdObjectArtProvider art, CdStagePayload payload, ObjectSpawn spawn, int subtype2,
                               Map<String, Map<String, Set<String>>> pictures) {
        var entry = art.entry();
        int id = spawn.objectId();
        boolean past = payload.stage().period() == CdPeriod.PAST;
        String object, key;
        int frame = 0;
        if (id == entry.offset("goalPostId") && payload.stage().actNumber() < 3) {        // act 3 draws none
            object = "goal post";
            key = CommonObjectArt.GOAL_POST;
            frame = GOAL_FRAME;
        } else if (id == entry.offset("robotGeneratorId")) {
            object = past ? "generator past" : "generator present";
            key = CommonObjectArt.ROBOT_GENERATOR;
            frame = past ? 3 : 2;                                                          // Robot Generator/Main.asm:69-79
        } else if (id == entry.offset("spikesId") && entry.hasSpikes()) {
            object = "spikes";
            key = CdObjectArtProvider.spikesKey(art.objectTileId(CdObjectArtProvider.TILE_ID_SPIKES, subtype2));
        } else if (id == entry.offset("floatBlockId") && entry.offset("floatBlockMappings") >= 0) {
            object = "floating block";
            key = CommonObjectArt.floatBlockKey(art.objectTileId(CommonObjectArt.TILE_ID_FLOAT_BLOCK, subtype2));
            frame = 5;                                                                     // Floating Block/Main.asm:48
        } else if (id == SPRING_ID && (spawn.subtype() & 4) != 0) {                         // Spring/Main.asm:190-200
            object = "sideways spring";
            key = CdObjectArtProvider.SPRING_SIDE;
        } else if (id == SPRING_ID && (spawn.subtype() & 8) != 0) {
            object = "diagonal spring";
            key = CdObjectArtProvider.diagonalSpringKey(art.objectTileId(CdObjectArtProvider.TILE_ID_DIAGONAL_SPRING, subtype2));
        } else if (id == SPRING_ID) {
            object = "spring";
            key = CdObjectArtProvider.SPRING_UP;
        } else if (id == SharedObjectCatalogue.constant(payload, "hDoorId") && spawn.subtype() == 0) {
            object = "horizontal door splash";                                              // objects/r1/h_door.asm:29-36
            key = SharedObjectArt.H_DOOR_SPLASH + art.objectTileId(0xD, subtype2);
        } else if (ProjectorObjectCatalogue.indexedIn(payload)
                && id == ProjectorVariant.of(payload.stage().zone()).parentId()) {
            object = "projector";
            key = ProjectorArt.PROJECTOR;
        } else {
            return;
        }
        for (int cameraX = Math.max(0, spawn.x() - 320); cameraX <= spawn.x(); cameraX += 32) {
            art.chooseSection(cameraX);
            pictures.computeIfAbsent(object, o -> new LinkedHashMap<>())
                    .computeIfAbsent(picture(art.getSheet(art.sectionKey(key)), frame), p -> new TreeSet<>())
                    .add(payload.name());
        }
    }

    /** The colour indices a frame draws, piece by piece, and nothing for a frame with no visible pixel. */
    private static String picture(ObjectSpriteSheet sheet, int frame) {
        if (sheet == null) return "no sheet";
        var bytes = new java.io.ByteArrayOutputStream();
        boolean visible = false;
        for (var piece : sheet.getFrame(frame).pieces()) {
            for (int t = 0; t < piece.widthTiles() * piece.heightTiles(); t++) {
                var pattern = sheet.getPatterns()[piece.tileIndex() + t];
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                    int color = pattern.getPixel(x, y) & 15;
                    visible |= color != 0;
                    bytes.write(color);
                }
            }
        }
        return visible ? Integer.toHexString(Arrays.hashCode(bytes.toByteArray())) : "";
    }
}
