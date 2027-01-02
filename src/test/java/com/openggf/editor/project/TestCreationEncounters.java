package com.openggf.editor.project;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.audio.GameMusic;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.*;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModLevelSettings.Rule;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance;
import com.openggf.level.*;
import com.openggf.level.objects.CreationProgress;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.*;
import com.openggf.level.objects.creation.CreationBehaviour.*;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Encounters a creator can build by accident, played from exported levels through the ordinary game loop. */
@Isolated
class TestCreationEncounters {
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
    /** The Course's isolated 16-pixel island, in block coordinates: x 48..63, top at y 64. */
    private static final int ISLAND = 2;

    @TempDir Path directory;
    private GameplayCaptureSession session;
    private LevelManager manager;
    /** Every request for music, in order. */
    private final List<Integer> music = new ArrayList<>();
    /** The effects that were asked for since the last look, in order and each once. */
    private final java.util.Set<Integer> effects = new java.util.LinkedHashSet<>();

    private interface Play { void run() throws Exception; }

    // ---- A boss fight always ends with an open screen ----

    @Test void bossesThatFightTogetherOpenTheScreenOnceTheLastIsBeaten() throws Exception {
        var act = act(GameId.S2, ModLevelSettings.DEFAULT,
                boss("left", Movement.STILL, 0, 0, Map.of()), boss("right", Movement.STILL, 0, 0, Map.of()));
        place(act, "left", 190, 150);
        place(act, "right", 260, 150);
        play(GameId.S2, () -> {
            var camera = GameServices.camera();
            int min = camera.getMinX(), max = camera.getMaxX();
            assertTrue(max > min, "the level scrolls before the fight");
            step(2);
            assertEquals(List.of(1, 1), bosses().stream().map(CreationInstance::hitsLeft).toList());
            assertEquals(camera.getMinX(), camera.getMaxX());
            assertEquals(List.of(boss()), music, "one fight, one start of its music");

            beat(bosses().getFirst());
            assertEquals(1, bosses().size());
            assertEquals(camera.getMinX(), camera.getMaxX(), "the other boss still holds the screen");
            assertEquals(List.of(boss()), music);

            beat(bosses().getFirst());
            assertEquals(min, camera.getMinX());
            assertEquals(max, camera.getMaxX());
            assertEquals(List.of(boss(), manager.getCurrentLevelMusicId()), music);
        }, act);
    }

    /** The games keep the music of their own bosses in the same places. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void theMusicOfAFightPlaysToItsEnd(GameId game) throws Exception {
        var act = act(game, ModLevelSettings.DEFAULT, boss("boss", Movement.STILL, 0, 0, Map.of()));
        place(act, "boss", 290, 150);
        int tune = game == GameId.S3K ? 0x05 : 0x83;
        var zone = new AuthoredObjectProperties.MusicZone(40, 288, MusicReference.stock(tune), true);
        var objects = act.level().getObjects();
        act.level().addObjectSpawn(new ObjectSpawn(200, 0, 0, 0, 0, false, 0, objects.size(), "openggf", zone.objectKey(), zone));
        act.level().addObjectSpawn(new ObjectSpawn(100, 150, game == GameId.S3K ? 0x01 : 0x26,
                switch (game) { case S1 -> 5; case S2 -> 7; default -> 8; }, 0, false, 150, act.level().getObjects().size()));
        play(game, () -> {
            step(2);
            var player = session.player();
            assertNotNull(progress().arena());
            NativePositionOps.writeXPosResetSubpixel(player, 100);
            for (int frame = 0; frame < 120 && player.getInvincibleFrames() == 0; frame++) {
                player.setRolling(true);
                step(1);
            }
            assertTrue(player.getInvincibleFrames() > 0, "the monitor makes Sonic invincible");
            player.setRolling(false);
            NativePositionOps.writeXPosResetSubpixel(player, 215);
            step(4);
            assertEquals(List.of(boss()), music, "invincibility and the music zone wait for the end of the fight");

            player.setInvincibleFrames(2);
            step(12);
            assertEquals(0, player.getInvincibleFrames());
            assertEquals(List.of(boss()), music, "the end of invincibility");

            var air = player.getDrowningController();
            while (air.getRemainingAir() > 11) air.update();
            int countdown = GameServices.audio().getAudioProfile().getDrowningMusicId();
            assertEquals(List.of(boss(), countdown), music, "a lack of air is heard, as at the games' own bosses");
            air.replenishAir();
            assertEquals(List.of(boss(), countdown, boss()), music, "new air brings back the fight");

            music.clear();
            beat(bosses().getFirst());
            step(2);
            assertEquals(List.of(manager.getCurrentLevelMusicId(), tune), music, "the zone Sonic stands in follows");
        }, act);
    }

    @Test void aBossThatDisappearsLeavesAnOpenScreenAndCameraZonesKeepTheirOwnLimits() throws Exception {
        var act = act(GameId.S2, ModLevelSettings.DEFAULT, boss("boss", Movement.STILL, 0, 0, Map.of()));
        var zone = new AuthoredObjectProperties.CameraZone(400, 500, 0, 440, 0, 288,
                AuthoredObjectProperties.ReleaseCondition.NONE, 0);
        act.level().addObjectSpawn(new ObjectSpawn(120, 0, 0, 0, 0, false, 0, act.level().getObjects().size(),
                "openggf", zone.objectKey(), zone));
        place(act, "boss", 260, 150);
        play(GameId.S2, () -> {
            var camera = GameServices.camera();
            int min = camera.getMinX(), max = camera.getMaxX();
            assertNotEquals(440, max);
            step(2);
            assertEquals(camera.getMinX(), camera.getMaxX());
            var player = session.player();
            NativePositionOps.writeXPosResetSubpixel(player, 60);
            step(2); // The player leaves the zone during the fight.
            assertEquals(camera.getMinX(), camera.getMaxX(), "a camera zone does not end the fight's lock");
            ObjectLifetimeOps.deleteNoRespawn(bosses().getFirst());
            step(3);
            assertNull(progress().arena());
            assertEquals(min, camera.getMinX());
            assertEquals(max, camera.getMaxX(), "both owners gave back what they borrowed");
        }, act);
    }

    @Test void aWanderingBossStaysInTheFightItStarted() throws Exception {
        for (int path : new int[]{0, 1, 2}) {
            var act = act(GameId.S2, ModLevelSettings.DEFAULT,
                    boss("boss", Movement.FLY, 0x800, 2048, path == 0 ? Map.of() : Map.of(PATH, path)));
            place(act, "boss", 200, 150);
            play(GameId.S2, () -> {
                step(2);
                var boss = bosses().getFirst();
                int left = GameServices.camera().getMinX();
                for (int frame = 0; frame < 900; frame++) {
                    step(1);
                    assertFalse(boss.isDestroyed());
                    assertSame(boss, bosses().getFirst());
                    assertTrue(boss.getX() >= left && boss.getX() < left + 320, path + " left the screen at " + boss.getX());
                }
                beat(boss);
                assertTrue(GameServices.camera().getMaxX() > GameServices.camera().getMinX());
            }, act);
        }
    }

    @Test void aBossThatFallsOutReturnsOnceAndThenCountsAsBeaten() throws Exception {
        var ledge = act(GameId.S2, ModLevelSettings.DEFAULT, boss("boss", Movement.WALK, 256, 200, Map.of()));
        ledge.level().setBlockInMap(0, 2, 1, ISLAND);
        place(ledge, "boss", 2 * 128 + 56, 128 + 55);
        var pit = act(GameId.S2, ModLevelSettings.DEFAULT, boss("boss", Movement.WALK, 256, 200,
                Map.of(EFFECT, 7, COLOR, 2)));
        place(pit, "boss", 2 * 128 + 56, 128 + 55);
        play(GameId.S2, () -> {
            step(2);
            var boss = bosses().getFirst();
            boss.onPlayerAttack(session.player(), null);
            int lowest = 0;
            for (int frame = 0; frame < 400; frame++) {
                step(1);
                lowest = Math.max(lowest, boss.getY());
            }
            assertTrue(lowest > 512, "it walked off its ledge");
            assertEquals(183, boss.getY(), 1);
            assertTrue(boss.getX() >= 2 * 128 + 40 && boss.getX() <= 2 * 128 + 72, "it stays on the ledge now");
            assertEquals(1, boss.hitsLeft(), "falling neither heals nor hurts it");
            assertEquals(0, progress().defeated());

            manager.loadZoneAndAct(manager.getCurrentZone(), 1, LevelLoadMode.PREVIEW_CAPTURE);
            settle();
            var camera = GameServices.camera();
            int max = camera.getMaxX();
            step(2);
            assertEquals(camera.getMinX(), camera.getMaxX());
            for (int frame = 0; frame < 600 && progress().defeated() == 0; frame++) step(1);
            assertEquals(1, progress().defeated(), "nothing holds this boss up, so the player has won");
            assertTrue(progress().on(2, manager.getObjectManager().getFrameCounter()), "with everything a win gives");
            step(2);
            assertEquals(max, camera.getMaxX());
        }, ledge, pit);
    }

    /** The missing rings are outside the locked screen, and so is a player who fell past the fight. */
    @Test void aFightThatCannotBeWonFromInsideLetsThePlayerOut() throws Exception {
        var finish = act(GameId.S2, ModLevelSettings.DEFAULT.withRule(Rule.START_RINGS, 20).withRule(Rule.FINISH_RINGS, 10),
                boss("boss", Movement.STILL, 0, 0, Map.of(EFFECT, 8)));
        place(finish, "boss", 230, 150);
        play(GameId.S2, () -> {
            var camera = GameServices.camera();
            int max = camera.getMaxX();
            step(2);
            var boss = bosses().getFirst();
            assertEquals(camera.getMinX(), camera.getMaxX());
            session.player().addRings(-15);
            boss.onPlayerAttack(session.player(), null);
            assertFalse(boss.isDestroyed());
            assertEquals(max, camera.getMaxX());
            step(30);
            assertEquals(max, camera.getMaxX(), "the fight waits for the rings");
            session.player().addRings(10);
            step(2);
            assertEquals(camera.getMinX(), camera.getMaxX(), "and starts again with them");

            for (int frame = 0; frame < 200; frame++) {
                NativePositionOps.writeYPosResetSubpixel(session.player(), 492);
                step(1);
            }
            assertEquals(max, camera.getMaxX(), "a player far below the boss is not held there");
        }, finish);
    }

    // ---- What a sprite leaves behind ----

    /** Every native edge: circling above the top, patrolling past the left, and large sprites at the far corners. */
    @Test void spritesMadePastTheEdgesOfTheWorldDoNotStopTheGame() throws Exception {
        var thrower = Map.of(ATTACK, 2, SECONDS, 1, LIMIT, 12);
        var circling = Map.of(ATTACK, 2, SECONDS, 1, LIMIT, 12, PATH, 1);
        var act = act(GameId.S2, ModLevelSettings.DEFAULT,
                enemy("top", 16, Movement.FLY, 256, 24, 1, new Actions(circling, "", "")),
                enemy("left", 32, Movement.FLY, 256, 24, 1, new Actions(thrower, "", "")),
                CreationDefinition.blank("wide", "Wide", 128, 128, 0, new Solid(true)),
                CreationDefinition.blank("maker", "Maker", 16, 16, 0,
                        new Scenery(false, new Actions(Map.of(DEVICE, 2, SECONDS, 1, AIM, 1), "wide", ""))),
                CreationDefinition.blank("gift", "Gift", 16, 16, 0,
                        new Pickup(Reward.RINGS, 1, new Actions(Map.of(EFFECT, 6), "", "wide"))));
        place(act, "top", 100, 8);
        place(act, "left", 16, 60);
        place(act, "maker", 60, 8);
        play(GameId.S2, () -> {
            NativePositionOps.writeXPosResetSubpixel(session.player(), 100);
            var thrown = new java.util.HashSet<String>();
            for (int frame = 0; frame < 400; frame++) {
                NativePositionOps.writeYPosResetSubpixel(session.player(), 100);
                step(1);
                for (var actor : actors()) if (actor.getSpawn().layoutIndex() < 0) {
                    thrown.add(((Creation) actor.getSpawn().authoredProperties()).creationId());
                    if (actor.getY() < 0) thrown.add("above");
                    if (actor.getX() < 0) thrown.add("before");
                }
            }
            assertTrue(thrown.containsAll(List.of("top", "left", "wide", "above", "before")), thrown.toString());

            var objects = manager.getObjectManager();
            for (int[] corner : new int[][]{{0xfff8, 300}, {300, 0xff8}}) {
                var gift = new CreationInstance(spawn("gift", 16, 16, corner[0], corner[1], -1));
                objects.addDynamicObject(gift);
                gift.onTouchResponse(session.player(), null, 0);
                var left = actors().stream().filter(actor -> actor.getSpawn().authoredProperties().width() == 128
                        && Math.abs(actor.getX() - corner[0]) <= 64 && Math.abs(actor.getY() - corner[1]) <= 64).toList();
                assertEquals(1, left.size());
                assertTrue(left.getFirst().getX() + 64 <= 0x10000 && left.getFirst().getY() + 64 <= 0x1000);
            }
        }, act);
    }

    @Test void aNewThrowerDoesNotInheritTheShotsOfTheSlotItTook() throws Exception {
        var shots = Map.of(ATTACK, 1, SECONDS, 1, LIMIT, 1);
        var act = act(GameId.S2, ModLevelSettings.DEFAULT,
                enemy("one", 16, Movement.STILL, 0, 0, 1, new Actions(shots, "", "")));
        play(GameId.S2, () -> {
            var objects = manager.getObjectManager();
            var player = session.player();
            NativePositionOps.writeYPosResetSubpixel(player, 100);
            var first = new CreationInstance(spawn("one", 16, 16, 150, 100, -1));
            objects.addDynamicObject(first);
            for (int tick = 0; tick < 200; tick++) first.update(tick, player);
            assertEquals(2, actors().size(), "its limit is one shot");
            int slot = first.getSlotIndex();
            objects.removeDynamicObject(first);
            var second = new CreationInstance(spawn("one", 16, 16, 150, 100, -1));
            objects.addDynamicObject(second);
            assertEquals(slot, second.getSlotIndex());
            for (int tick = 0; tick < 200; tick++) second.update(tick, player);
            assertEquals(3, actors().size());
        }, act);
    }

    /** The specification lets Math.sin, cos and atan2 differ by one unit in the last place between machines. */
    @Test void aimedShotsFollowTheReproducibleMathsAtEveryAngle() throws Exception {
        var act = act(GameId.S2, ModLevelSettings.DEFAULT, enemy("aim", 16, Movement.STILL, 0, 0, 1,
                new Actions(Map.of(ATTACK, 2, SECONDS, 1, LIMIT, 1), "", "")));
        play(GameId.S2, () -> {
            var objects = manager.getObjectManager();
            var player = session.player();
            for (int dx = -140; dx <= 140; dx += 35) for (int dy = -90; dy <= 90; dy += 15) {
                var thrower = new CreationInstance(spawn("aim", 16, 16, 160, 110, -1));
                objects.addDynamicObject(thrower);
                NativePositionOps.writeXPosResetSubpixel(player, 160 + dx);
                NativePositionOps.writeYPosResetSubpixel(player, 110 + dy);
                for (int tick = 0; tick < 70 && actors().size() == 1; tick++) thrower.update(tick, player);
                var shot = actors().getLast();
                assertNotSame(thrower, shot);
                double angle = StrictMath.atan2(dy, dx);
                int vx = (int) (StrictMath.cos(angle) * 0x280), vy = (int) (StrictMath.sin(angle) * 0x280);
                for (int tick = 1; tick <= 20 && !shot.isDestroyed(); tick++) {
                    shot.update(tick, player);
                    assertEquals((160 << 8) + tick * vx >> 8, shot.getX(), dx + "," + dy);
                    assertEquals((110 << 8) + tick * vy >> 8, shot.getY(), dx + "," + dy);
                }
                objects.removeDynamicObject(shot);
                objects.removeDynamicObject(thrower);
            }
        }, act);
    }

    private EditorProjectDocument swoopAct() {
        var actions = Actions.NONE.set(BOSS, 1).set(ATTACK, SwoopVolley.ATTACK_ID)
                .set(LIMIT, 2).set(SECONDS, 2).set(REVERSED_POSE, 1).set(LEFT_DROP, 2);
        var fly = new Enemy(Movement.FLY, 384, 84, false, 3, actions);
        var frames = new ArrayList<CreationDefinition.Frame>();
        for (int ink = 1; ink <= 2; ink++) {
            var pixels = new byte[32 * 32];
            java.util.Arrays.fill(pixels, (byte) ink);
            frames.add(new CreationDefinition.Frame(pixels));
        }
        var strip = new CreationDefinition.Animation(CreationDefinition.Role.IDLE, CreationDefinition.Loop.LOOP,
                List.of(new CreationDefinition.Step(0, 3), new CreationDefinition.Step(1, 3)));
        var sprite = new CreationDefinition("wing", "Wing", 32, 32, 5, frames, List.of(strip),
                new CreationDefinition.Hitbox(0, 0, 24, 32), fly);
        var colours = new CreationPalette("Wing", new int[16]).with(1, 0xe00).with(2, 0x00e);
        var act = act(GameId.S2, ModLevelSettings.DEFAULT);
        act.setCreations(new CreationLibrary(List.of(new CreationPalette("Other", new int[16]), colours), List.of(sprite)));
        place(act, "wing", 248, 108);
        return act;
    }

    @Test void swoopChangesFormAndFiresTwoDistinctVolleysWithPrivateColours() throws Exception {
        var act = swoopAct();
        play(GameId.S2, () -> {
            step(1);
            var boss = bosses().getFirst();
            int first = centrePixel(boss);
            assertTrue((first & 255) > 170 && (first >> 16 & 255) < 30, "blue bird");
            for (int i = 0; i < 130 && shots() == 0; i++) step(1);
            assertEquals(1, shots());
            var shot = actors().stream().filter(actor -> actor != boss).findFirst().orElseThrow();
            assertTrue(boss.getX() < 160);
            assertEquals(124, boss.getY(), "the left perch is 16 pixels lower");
            assertEquals(boss.getX() + 4, boss.getCollisionX(), "the reversed pose also flips the touch area");
            assertEquals(6, shot.touchWidth(), "miniatures have small hitboxes");
            assertEquals(8, shot.getOnScreenHalfWidth());
            assertEquals(shot.getX() + 2, shot.getCollisionX());
            step(10);
            int second = centrePixel(boss);
            assertTrue((second >> 16 & 255) > 170 && (second & 255) < 30, "red fish");
            assertEquals(second, centrePixel(shot));
            boss.onPlayerAttack(session.player(), null);
            assertEquals(2, boss.hitsLeft());
            step(1); // present the impact through the next gameplay picture
            int white = centrePixel(boss);
            assertTrue((white & 255) > 170 && (white >> 8 & 255) > 170 && (white >> 16 & 255) > 170,
                    () -> "visible hit flash, got " + Integer.toHexString(white));
            assertEquals(second, centrePixel(shot), "the shared palette is still red");
            step(18);
            assertEquals(second, centrePixel(boss), "the fish keeps its form after a hit");
            assertTrue(shot.getY() > boss.getY() + 56);
            assertEquals(0, shot.getCollisionFlags(), "cannot hurt from under the ground");
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var save = registry.capture();
            step(36);
            assertTrue(shot.getY() < boss.getY() && shot.getCollisionFlags() == 0x81, "leaps above its perch");
            var airborne = state();
            registry.restore(save);
            step(36);
            assertEquals(airborne, state());
            for (int i = 0; i < 180 && (shots() == 0 || bosses().getFirst().getX() <= 190); i++) step(1);
            var right = bosses().getFirst();
            assertTrue(right.getX() > 190 && shots() > 0);
            assertEquals(108, right.getY(), "the other perch retains the placement height");
            var wing = actors().stream().filter(actor -> actor != right).findFirst().orElseThrow();
            step(12);
            assertEquals(first, centrePixel(right));
            assertEquals(first, centrePixel(wing));
            assertTrue(wing.getX() < right.getX());
            for (int i = 0; i < 42; i++) {
                assertEquals(0x81, wing.getCollisionFlags(), "the fly-across volley stays in the air");
                assertTrue(shots() <= 2);
                step(1);
            }
            right.onPlayerAttack(session.player(), null);
            assertEquals(1, right.hitsLeft());
            for (int i = 0; i < 200 && (right.getCollisionFlags() == 0 || right.getY() != 124); i++) step(1);
            assertEquals(124, right.getY(), "finish on the lower perch");
            assertNotEquals(0, right.getCollisionFlags());
            int lastX = right.getX();
            beat(right);
            assertNull(progress().arena());
            assertEquals(lastX, right.getX(), "release the arena without moving the final explosion");
            assertEquals(124, right.getY());
        }, act);
    }

    private int centrePixel(CreationInstance actor) {
        var scene = session.render();
        var camera = GameServices.camera();
        return scene.argb(actor.getX() - camera.getX(), actor.getY() - camera.getY()) & 0xffffff;
    }

    // ---- Rewind and act changes ----

    @Test void rewindingAFightWithShotsInTheAirReplaysItExactly() throws Exception {
        var act = act(GameId.S2, ModLevelSettings.DEFAULT,
                boss("boss", Movement.HOP, 300, 120, Map.of(ATTACK, 4, SECONDS, 1, LIMIT, 5, FASTER, 1)));
        for (int x = 0; x < 4; x++) act.level().setBlockInMap(0, x, 1, 1);
        place(act, "boss", 250, 140);
        play(GameId.S2, () -> {
            int max = GameServices.camera().getMaxX();
            for (int frame = 0; frame < 300 && shots() == 0; frame++) step(1);
            assertTrue(shots() > 0);
            bosses().getFirst().onPlayerAttack(session.player(), null);
            step(5);
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = registry.capture();
            var start = state();
            var first = new ArrayList<String>();
            for (int frame = 0; frame < 60; frame++) { step(1); first.add(state()); }
            assertNotEquals(start, first.getLast());
            registry.restore(snapshot);
            assertEquals(start, state());
            for (int frame = 0; frame < 60; frame++) { step(1); assertEquals(first.get(frame), state(), "frame " + frame); }

            // Win, then rewind to before the win: the screen is locked again, and winning again opens it again.
            beat(bosses().getFirst());
            assertEquals(max, GameServices.camera().getMaxX());
            registry.restore(snapshot);
            assertEquals(start, state());
            beat(bosses().getFirst());
            assertEquals(max, GameServices.camera().getMaxX());
            assertEquals(manager.getCurrentLevelMusicId(), music.getLast());
        }, act);
    }

    private String state() {
        var camera = GameServices.camera();
        var text = new StringBuilder(progress().toString()).append(camera.getMinX()).append(',').append(camera.getMaxX());
        for (var actor : actors()) text.append('|').append(actor.getSlotIndex()).append(':').append(actor.getX()).append(',')
                .append(actor.getY()).append(',').append(actor.hitsLeft()).append(',').append(actor.getCollisionFlags());
        return text.toString();
    }

    /** Sonic 3 &amp; Knuckles replaces the level state from its results screen, in place and without a level load. */
    @Test void aTimeLimitSurvivesTheActChange() throws Exception {
        var first = act(GameId.S3K, ModLevelSettings.DEFAULT.withRule(Rule.TIME, 90));
        var second = act(GameId.S3K, ModLevelSettings.DEFAULT.withRule(Rule.TIME, 45));
        play(GameId.S3K, () -> {
            assertLimit(90);
            var state = manager.getLevelGamestate();
            var objects = manager.getObjectManager();
            objects.addDynamicObject(ObjectConstructionContext.construct(objects.getObjectServices(),
                    () -> new S3kResultsScreenObjectInstance(PlayerCharacter.SONIC_ALONE, 0)));
            for (int frame = 0; frame < 1500 && manager.getLevelGamestate() == state; frame++) step(1);
            assertNotSame(state, manager.getLevelGamestate());
            assertEquals(1, manager.getCurrentAct(), "The results go on to the next level of the creator's own");
            assertLimit(45);
        }, first, second);
    }

    /** The editor opens over a running level by copying it, and play resumes on the copy. */
    @Test void anEditorCopyOfARunningLevelKeepsItsRules() {
        var level = new TestEditorProjects.Fixture(GameId.S2);
        var rules = ModLevelSettings.DEFAULT.withRule(Rule.FINISH_RINGS, 50).withRule(Rule.LOW_GRAVITY, 1).withRule(Rule.DARKNESS, 1);
        AuthoredRules.install(level, rules);
        var opened = MutableLevel.snapshot(level);
        assertEquals(rules, AuthoredRules.settings(opened));
        assertEquals(rules, AuthoredRules.settings(MutableLevel.snapshot(opened)));
    }

    private void assertLimit(int seconds) {
        var state = manager.getLevelGamestate();
        long now = state.getTimerFrames();
        state.setTimerFrames(seconds * 60 - 1);
        assertFalse(state.isTimeOver());
        state.setTimerFrames(seconds * 60);
        assertTrue(state.isTimeOver(), seconds + " seconds");
        state.setTimerFrames(now);
    }

    // ---- Limits ----

    /** 8192 tiles in the largest sprites, and a new look for everything the game can draw, over many loads. */
    @Test void theLargestAllowedLevelLoadsAgainAndAgain() throws Exception {
        var sprites = new ArrayList<CreationDefinition>();
        for (int n = 0; n < 32; n++) {
            var pixels = new byte[128 * 128];
            for (int tile = 0; tile < 256; tile++) for (int bit = 0; bit < 13; bit++)
                if ((n * 256 + tile + 1 >> bit & 1) != 0)
                    pixels[(tile / 16 * 8 + bit / 8) * 128 + tile % 16 * 8 + bit % 8] = 3;
            var blank = CreationDefinition.blank("big-" + n, "Big " + n, 128, 128, 0, new Scenery(false));
            sprites.add(new CreationDefinition(blank.id(), blank.name(), 128, 128, 0,
                    List.of(new CreationDefinition.Frame(pixels)), blank.animations(), blank.hitbox(), blank.behaviour()));
        }
        var act = act(GameId.S2, ModLevelSettings.DEFAULT, sprites.toArray(CreationDefinition[]::new));
        place(act, "big-31", 160, 100);
        act.setLooks(looks());
        assertEquals(64, act.looks().entries().size());
        play(GameId.S2, () -> {
            int zone = manager.getCurrentZone();
            int[] expected = session.render().pixels();
            for (int load = 0; load < 10; load++) {
                manager.loadZoneAndAct(zone, 0, LevelLoadMode.PREVIEW_CAPTURE);
                settle();
                assertArrayEquals(expected, session.render().pixels(), "load " + load);
            }
        }, act);
    }

    private static LookSet looks() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(rom != null, "Configured host ROM required");
        var looks = LookSet.EMPTY;
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            var module = GameServices.module();
            var provider = module.getObjectArtProvider();
            var keys = new ArrayList<>(List.of("playable:sonic", "playable:tails", "playable:knuckles"));
            for (var key : provider.getRendererKeys())
                if (keys.size() < 64 && key.matches("[a-zA-Z0-9_-]{1,80}")) keys.add(key);
            for (var key : keys) {
                var catalogue = LookArt.catalogue(module, SessionManager.getCurrentWorldSession().getDataSource(),
                        key, key.startsWith("playable:") ? null : provider.getSheet(key));
                var poses = new java.util.TreeMap<Integer, LookSet.Pose>();
                for (int i = 0; catalogue != null && i < catalogue.frames().size() && poses.size() < 8; i++) {
                    var frame = catalogue.frames().get(i);
                    if (frame.mapping().pieces().isEmpty()) continue;
                    var raster = frame.raster();
                    int width = Math.ceilDiv(raster.width(), 8) * 8, height = Math.ceilDiv(raster.height(), 8) * 8;
                    if (width == 0 || height == 0 || width > 128 || height > 128) continue;
                    var before = LookArt.canvas(raster, -raster.originX(), -raster.originY(), width, height);
                    poses.put(i, new LookSet.Pose(-raster.originX(), -raster.originY(), width, height,
                            LookArt.hash(raster), List.of(before[0] == 5 ? 6 : 5)));
                }
                int[] colors = new int[16];
                java.util.Arrays.fill(colors, 1, 16, 0x0e0);
                looks = looks.with(key, new LookSet.Look(poses, new CreationPalette("Look", colors)));
            }
        }
        // Names of sheets the game does not have still count, and are left alone.
        for (int n = looks.entries().size(); n < 64; n++) {
            int[] colors = new int[16];
            looks = looks.with("absent-" + n, new LookSet.Look(Map.of(), new CreationPalette("Look", colors)));
        }
        return looks;
    }

    // ---- What sprites sound like ----

    /** The same file of sprites, played from a shared level in each game, with the usual sounds and with the creator's own. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void spritesSoundAsTheirCreatorChose(GameId game) throws Exception {
        for (boolean own : new boolean[]{false, true}) {
            var sprites = List.of(
                    sounding("spring", new Spring(Direction.UP, 0x900), own ? CreationSound.BUMPER : CreationSound.USUAL),
                    sounding("coin", new Pickup(Reward.RINGS, 5), own ? CreationSound.MAGIC : CreationSound.USUAL),
                    sounding("heart", new Pickup(Reward.EXTRA_LIFE, 1), own ? CreationSound.CHIME : CreationSound.USUAL),
                    sounding("friend", new Talker("Hello", false), own ? CreationSound.BUBBLE : CreationSound.USUAL),
                    sounding("button", new Scenery(false, Actions.NONE.set(DEVICE, 1).set(TRIGGER, 1)), own ? CreationSound.NONE : CreationSound.USUAL),
                    beaten("snail", Actions.NONE, own ? CreationSound.CASH : CreationSound.USUAL),
                    beaten("king", Actions.NONE.set(BOSS, 1), own ? CreationSound.JUMP : CreationSound.USUAL));
            var library = CreationLibraryJson.parse(CreationLibraryJson.toJson(new CreationLibrary(List.of(), sprites)));
            var act = act(game, ModLevelSettings.DEFAULT, library.creations().toArray(CreationDefinition[]::new));
            for (int i = 0; i < sprites.size(); i++) if (i != 5) place(act, sprites.get(i).id(), 200 + 72 * i, 150);
            place(act, "snail", 40, 150);
            play(game, () -> {
                var sounds = manager.getGameModule().getGameService(CreationSounds.class);
                assertEquals(own ? List.of(sounds.id(CreationSound.CASH)) : List.of(sounds.id(CreationSound.POP)),
                        heardWhile(() -> named("snail").onPlayerAttack(session.player(), null)));
                assertEquals(List.of(sounds.id(own ? CreationSound.BUMPER : CreationSound.SPRING)), heardAt("spring"));
                assertEquals(List.of(sounds.id(own ? CreationSound.MAGIC : CreationSound.RING)), heardAt("coin"));
                int rings = session.player().getRingCount(), lives = GameServices.gameState().getLives();
                assertEquals(5, rings);
                music.clear();
                assertEquals(own ? List.of(sounds.id(CreationSound.CHIME)) : List.of(), heardAt("heart"));
                assertEquals(lives + 1, GameServices.gameState().getLives());
                assertEquals(own ? 0 : 1, music.size(), "a sound of its own takes the place of the jingle");
                assertEquals(own ? List.of(sounds.id(CreationSound.BUBBLE)) : List.of(), heardAt("friend"));
                assertEquals(own ? List.of() : List.of(sounds.id(CreationSound.CLICK)), heardAt("button"));
                assertEquals(List.of(sounds.id(own ? CreationSound.JUMP : CreationSound.BOOM)), heardWhile(() -> {
                    stand("king", -70);
                    step(4);
                    beat(named("king"));
                }).stream().filter(id -> own || id != sounds.id(CreationSound.POP)).toList());
            }, act);
        }
    }

    @Test
    void exportedPlayerBadnikAndBossRecordingsPlayOnlyForTheirEvents() throws Exception {
        var act = act(GameId.S2, ModLevelSettings.DEFAULT,
                enemy("aim", 16, Movement.STILL, 0, 0, 1,
                        new Actions(Map.of(ATTACK, 2, SECONDS, 1, LIMIT, 1), "", "")),
                enemy("king", 16, Movement.STILL, 0, 0, 2, Actions.NONE.set(BOSS, 1)),
                enemy("snail", 16, Movement.STILL, 0, 0, 1, Actions.NONE));
        place(act, "king", 220, 150);
        place(act, "snail", 40, 150);
        act.setMedia(EditorProjectMedia.EMPTY.withSoundEffect("sprite/king/hit", "hit.wav")
                .withSoundEffect("sprite/king/defeat", "end.wav").withSoundEffect("jump", "hit.wav")
                .withSoundEffect("ring", "end.wav").withSoundEffect("sprite/aim/action", "hit.wav"));
        playWithRecordings(act, packed -> {
            var audio = GameServices.audio();
            var sounds = manager.getGameModule().getGameService(CreationSounds.class);
            assertEquals(List.of(sounds.id(CreationSound.POP)),
                    heardWhile(() -> named("snail").onPlayerAttack(session.player(), null)));
            stand("king", -70);
            step(4);
            int before = audio.commandTimeline().entries().size();
            com.openggf.sprites.playable.PlayerAbilityAudio.play(session.player(), com.openggf.audio.GameSound.JUMP);
            audio.playSecondarySfx(com.openggf.audio.GameSound.RING);
            var thrower = new CreationInstance(spawn("aim", 16, 16, 160, 110, -1));
            manager.getObjectManager().addDynamicObject(thrower);
            for (int tick = 0; tick < 70; tick++) thrower.update(tick, session.player());
            manager.getObjectManager().removeDynamicObject(thrower);
            var heard = heardWhile(() -> beat(named("king")));
            assertFalse(heard.contains(sounds.id(CreationSound.HIT)), "no second hit sound");
            assertFalse(heard.contains(sounds.id(CreationSound.BOOM)), "no repeating explosion over the recording");
            var names = recordedAfter(before);
            var bindings = packed.manifest().sfxOverrides();
            assertEquals(List.of("jump", "ring", "sprite/aim/action", "sprite/king/hit", "sprite/king/defeat")
                    .stream().map(cue -> bindings.get(new com.openggf.game.SfxTarget(1, cue))).toList(), names);
        });
    }

    @Test void aSharedSwoopingBossPlaysItsOwnShotHitAndDefeatSounds() throws Exception {
        var act = swoopAct();
        act.setMedia(EditorProjectMedia.EMPTY.withSoundEffect("sprite/wing/action", "shot.wav")
                .withSoundEffect("sprite/wing/hit", "hit.wav").withSoundEffect("sprite/wing/defeat", "end.wav"));
        playWithRecordings(act, packed -> {
            var bindings = packed.manifest().sfxOverrides();
            var shot = bindings.get(new com.openggf.game.SfxTarget(1, "sprite/wing/action"));
            var hit = bindings.get(new com.openggf.game.SfxTarget(1, "sprite/wing/hit"));
            var end = bindings.get(new com.openggf.game.SfxTarget(1, "sprite/wing/defeat"));
            int before = GameServices.audio().commandTimeline().entries().size();
            for (int i = 0; i < 130 && shots() == 0; i++) step(1);
            assertEquals(1, shots());
            var boss = bosses().getFirst();
            assertTrue(boss.getX() < 160);
            assertEquals(List.of(shot), recordedAfter(before));
            boss.onPlayerAttack(session.player(), null);
            assertEquals(2, boss.hitsLeft());
            assertEquals(List.of(shot, hit), recordedAfter(before));
            for (int i = 0; i < 240 && (boss.getX() <= 190 || shots() == 0); i++) step(1);
            assertTrue(boss.getX() > 190 && shots() > 0);
            assertEquals(shot, recordedAfter(before).getLast());
            beat(boss);
            var heard = recordedAfter(before);
            assertEquals(2, java.util.Collections.frequency(heard, hit));
            assertEquals(1, java.util.Collections.frequency(heard, end));
            assertEquals(end, heard.getLast());
        });
    }

    private List<String> recordedAfter(int before) {
        return GameServices.audio().commandTimeline().entries().stream().skip(before)
                .map(entry -> entry.command())
                .filter(com.openggf.audio.rewind.AudioCommand.PlayNamespacedSfx.class::isInstance)
                .map(com.openggf.audio.rewind.AudioCommand.PlayNamespacedSfx.class::cast)
                .map(command -> command.sfx().name()).toList();
    }

    private void playWithRecordings(EditorProjectDocument act,
                                    java.util.function.Consumer<com.openggf.mods.ModDescriptor> check) throws Exception {
        var folder = directory.resolve("recordings");
        java.nio.file.Files.createDirectories(folder);
        for (String name : List.of("hit", "end", "shot")) {
            byte[] impulse = {(byte) (name.equals("hit") ? 64 : name.equals("end") ? 96 : 32), 32, 0, 0};
            var format = new javax.sound.sampled.AudioFormat(22050, 16, 1, true, false);
            try (var sound = new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(impulse), format, 2)) {
                javax.sound.sampled.AudioSystem.write(sound, javax.sound.sampled.AudioFileFormat.Type.WAVE,
                        folder.resolve(name + ".wav").toFile());
            }
        }
        playIn(folder, GameId.S2, () -> {
            // The capture harness installs the level separately. Install its real packed audio as the launcher does.
            var limits = com.openggf.io.ModInputLimits.production();
            var catalog = new com.openggf.mods.ModCatalogValidator(folder, limits, com.openggf.StockMusicDomains::containsSupported)
                    .validate(new com.openggf.mods.DefaultModRepositoryScanner().scan(folder));
            var packed = assertInstanceOf(com.openggf.mods.ModDescriptor.class, catalog.entries().getFirst());
            assertFalse(packed.hasErrors(), () -> packed.findings().toString());
            var audio = GameServices.audio();
            var factory = com.openggf.ModSubsystem.preparedAudioFactory(new com.openggf.mods.ModAudioPreparer(folder,
                    limits, new com.openggf.mods.ModRuntimeFindingStore(), failed -> fail(failed.toString())),
                    new com.openggf.mods.EffectiveModCatalog(List.of(packed)), catalog.registry(), catalog.sfxRegistry());
            var view = factory.prepare(audio.outputSampleRate(), "s2");
            audio.installStreamedMusicPort(view.streamedMusicPort());
            try {
                check.accept(packed);
            } finally {
                audio.resetStreamedMusicPort();
            }
        }, act);
    }

    private static CreationDefinition sounding(String id, CreationBehaviour behaviour, CreationSound sound) {
        return CreationDefinition.blank(id, id, 16, 16, 0, behaviour.withActions(behaviour.actions().set(SOUND, sound.ordinal())));
    }
    private static CreationDefinition beaten(String id, Actions actions, CreationSound sound) {
        return enemy(id, 16, Movement.STILL, 0, 0, 1, actions.set(BEATEN_SOUND, sound.ordinal()));
    }
    private CreationInstance named(String id) {
        return actors().stream().filter(actor -> ((Creation) actor.getSpawn().authoredProperties()).creationId().equals(id)).findFirst().orElseThrow();
    }
    private void stand(String id, int beside) {
        int x = manager.getObjectManager().getAllSpawns().stream().filter(spawn -> spawn.authoredProperties() instanceof Creation c && c.creationId().equals(id))
                .findFirst().orElseThrow().x();
        NativePositionOps.writeXPosResetSubpixel(session.player(), x + beside);
        NativePositionOps.writeYPosResetSubpixel(session.player(), 150);
    }
    private List<Integer> heardAt(String id) {
        return heardWhile(() -> { stand(id, 0); step(4); });
    }
    private List<Integer> heardWhile(Runnable happens) {
        effects.clear();
        happens.run();
        step(1);
        return List.copyOf(effects);
    }

    // ---- Harness ----

    private void play(GameId game, Play body, EditorProjectDocument... acts) throws Exception {
        playIn(java.nio.file.Files.createTempDirectory(directory, "act"), game, body, acts);
    }

    private void playIn(Path folder, GameId game, Play body, EditorProjectDocument... acts) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> RomTestUtils.ensureSonic2RomAvailable();
        };
        assumeTrue(rom != null, "Configured host ROM required");
        var files = new ArrayList<Path>();
        for (var act : acts) {
            files.add(folder.resolve("act-" + files.size() + ".ogfproject"));
            new EditorProjectStore().save(files.getLast(), act);
        }
        var jar = folder.resolve("fight.jar");
        new EditorCampaignExportService().export(files, new EditorCampaignExportService.Request(
                jar, "fight-test", "Fight", "1.0.0", "Test", "fight"), GameModuleRegistry.createStockModule(game));
        try (var running = new GameplayCaptureSession(SETTINGS)) {
            session = running;
            running.applyMod(jar);
            running.boot(rom.toPath(), game == GameId.S3K ? 2 : 0, 0, SETTINGS);
            running.renderFrame();
            manager = GameServices.level();
            int zone = manager.getGameModule().getZoneRegistry().resolveZoneKey(ZoneKey.mod("fight-test", "fight")).orElseThrow();
            manager.loadZoneAndAct(zone, 0, LevelLoadMode.PREVIEW_CAPTURE);
            // The stock level the session booted with may still wait to start its music.
            manager.getGameModule().getLevelInitProfile().cancelPendingLevelLoadWork();
            settle();
            GameServices.audio().setRequestObserver((kind, id) -> {
                if (kind == AudioRequestObserver.RequestClass.MUSIC) music.add(id);
                else effects.add(id);
            });
            try { body.run(); }
            finally { GameServices.audio().setRequestObserver(AudioRequestObserver.NONE); }
        }
    }

    /** Stands the player where the boss sees them. The camera follows before the fight can lock it. */
    private void settle() {
        var player = session.player();
        NativePositionOps.writeXPosResetSubpixel(player, 170);
        NativePositionOps.writeYPosResetSubpixel(player, 157);
    }

    /** The player waits in mid-air: these levels have no floor under them. */
    private void step(int frames) {
        for (int i = 0; i < frames; i++) {
            var player = session.player();
            player.setYSpeed((short) 0);
            player.setXSpeed((short) 0);
            player.setInvulnerableFrames(4);
            session.step(IDLE);
        }
    }

    private void beat(CreationInstance boss) {
        for (int hit = 0; hit < 8 && boss.hitsLeft() > 0; hit++) {
            for (int frame = 0; frame < 60 && boss.getCollisionFlags() == 0; frame++) step(1);
            boss.onPlayerAttack(session.player(), null);
        }
        for (int frame = 0; frame < 120 && !boss.isDestroyed(); frame++) step(1);
        assertTrue(boss.isDestroyed());
        step(1);
    }

    private List<CreationInstance> actors() {
        return manager.getObjectManager().activeObjectsOfType(CreationInstance.class).stream()
                .filter(actor -> !actor.isDestroyed())
                .sorted(java.util.Comparator.comparingInt(CreationInstance::getSlotIndex)).toList();
    }
    private List<CreationInstance> bosses() {
        return actors().stream().filter(actor -> actor.getSpawn().layoutIndex() >= 0)
                .sorted(java.util.Comparator.comparingInt(actor -> actor.getSpawn().x())).toList();
    }
    private long shots() { return actors().stream().filter(actor -> actor.getSpawn().layoutIndex() < 0).count(); }
    private CreationProgress progress() { return CreationProgress.get(manager.getObjectManager()); }

    private static int boss() { return GameServices.audio().getAudioProfile().getMusicMap().get(GameMusic.BOSS); }

    private static EditorProjectDocument act(GameId game, ModLevelSettings rules, CreationDefinition... sprites) {
        AbstractLevel source = game == GameId.S2 ? new TestCreationRuntime.Course() : new TestEditorProjects.Fixture(game);
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00); // Exports take native colours only.
        if (game == GameId.S1) source.getChunk(1).restoreState(new int[]{0, 0, 0, 0, 0, 0}); // One collision path.
        var document = EditorProjectDocument.blank(TestEditorProjects.metadata(game, source).withStart(40, 120)
                .withSettings(rules), source, 6, 4);
        document.setCreations(new CreationLibrary(List.of(), List.of(sprites)));
        return document;
    }

    private static CreationDefinition boss(String id, Movement movement, int speed, int range, Map<Option, Integer> more) {
        var values = new java.util.EnumMap<Option, Integer>(Option.class);
        values.putAll(more);
        values.put(BOSS, 1);
        return enemy(id, 16, movement, speed, range, movement == Movement.STILL ? 1 : 2, new Actions(values, "", ""));
    }

    private static CreationDefinition enemy(String id, int width, Movement movement, int speed, int range, int hits, Actions actions) {
        return CreationDefinition.blank(id, id, width, 16, 0, new Enemy(movement, speed, range, false, hits, actions));
    }

    private static ObjectSpawn spawn(String id, int width, int height, int x, int y, int index) {
        return new ObjectSpawn(x, y, 0, 0, 0, false, y, index, "openggf", "openggf:creation", new Creation(width, height, id));
    }

    private static void place(EditorProjectDocument document, String id, int x, int y) {
        var sprite = document.creations().find(id);
        document.level().addObjectSpawn(spawn(id, sprite.width(), sprite.height(), x, y, document.level().getObjects().size()));
    }
}
