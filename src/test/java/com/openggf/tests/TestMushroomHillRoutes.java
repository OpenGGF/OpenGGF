package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.objects.MhzMinibossInstance;
import com.openggf.game.sonic3k.objects.MhzShipSequenceControllerInstance;
import com.openggf.game.sonic3k.objects.S3kIncLevelEndXGradualInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossPaletteFadeController;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossRobotnikHeadChild;
import com.openggf.tests.route.InputProgram;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_FBZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MHZ;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static org.junit.jupiter.api.Assertions.*;

/** Frozen P1 input from Mushroom Hill's native entrance. Frame numbers only select observations. */
@RequiresRom(SonicGame.SONIC_3K)
@Tag("exhaustive-audit")
class TestMushroomHillRoutes {
    private final EnumMap<SonicConfiguration, Object> saved = new EnumMap<>(SonicConfiguration.class);

    @AfterEach
    void reset() {
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        saved.forEach(config::setSessionOverride);
        config.resolveDisplayAspect();
        SessionManager.clear();
    }

    private HeadlessTestFixture start(String character, boolean pair, WidescreenAspect aspect, Bk2Movie movie) {
        var config = SonicConfigurationService.getInstance();
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) saved.put(key, config.getConfigValue(key));
        }
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, pair ? "tails" : "");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.resolveDisplayAspect();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_MHZ, 0)
                .withFreshLevelStartLifecycle().build();
        assertRoster(character, pair);
        if (!pair && character.equals("sonic")) {
            var carriers = GameServices.sprites().getSidekicks();
            assertEquals(1, carriers.size());
            assertTrue(nativeIntroCarrier(carriers.getFirst()));
        }
        assertEquals(aspect.pixelWidth(), fixture.camera().getWidth());
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
        fixture.runner().primeInputState(movie.getFrame(0));
        return fixture;
    }

    private static Bk2Movie movie(String name, int count) throws Exception {
        var movie = new Bk2MovieLoader().load(Path.of("src/test/resources/routes/s3k/" + name + ".bk2"));
        assertEquals(count, movie.getFrameCount());
        return movie;
    }

    @ParameterizedTest
    @CsvSource({
            "sonic, 320, mhz1-sonic-fresh-320, 15382",
            "tails, 320, mhz1-tails-cold-release-320, 21140",
            "team,  320, mhz1-team-cold-complete-320, 31375",
            "sonic, 800, mhz1-sonic-cold-release-800, 12681"
    })
    void actOneHandsControlBackInActTwo(String route, int width, String name, int inputs) throws Exception {
        var movie = movie(name, inputs);
        boolean pair = route.equals("team");
        boolean wide = width == 800;
        String character = pair ? "sonic" : route;
        var fixture = start(character, pair, wide ? WidescreenAspect.SUPER_32_9 : WidescreenAspect.NATIVE_4_3, movie);
        var checked = new HashSet<String>();
        // Compare the first uninterrupted cartridge window. Later releases and
        // other widths have separate traversal and restore assertions.
        var motion = wide ? null : switch (route) {
            case "sonic" -> new S3kMotionWindow("mhz", 0, 15382, false,
                    "e0abaa3bc5e6b6aee75c133f85bc722750e878318855d9966cdd274d7d77ab59");
            case "tails" -> new S3kMotionWindow("mhz1-tails-cold-release-320", 0, 20543, false,
                    "674469fd98f3261d236deb7152ee3bdb6e49baa63e49a8a1d3129cd7eb369ae6");
            case "team" -> new S3kMotionWindow("mhz1-team-cold-complete-320", 0, 31375, true,
                    "7ce3cb12eee1c906268595837e7060f9a3043e320810b40ce853abab6c1c8b62");
            default -> throw new IllegalArgumentException(route);
        };
        if (motion != null) motion.observe(0);
        int firstActTwoX = -1;
        for (int frame = 1; frame < movie.getFrameCount(); frame++) {
            step(fixture, movie.getFrame(frame));
            if (motion != null) motion.observe(frame);
            var player = fixture.sprite();
            var level = GameServices.level();
            assertFalse(player.getDead(), "death at input " + frame);
            assertRoster(character, pair);
            String spot = null;
            if (level.getCurrentAct() == 0) {
                spot = traversal(fixture, route, wide, frame);
                var boss = level.getObjectManager().activeObjectsOfType(MhzMinibossInstance.class)
                        .stream().findFirst().orElse(null);
                if (boss != null) {
                    int hits = boss.getState().hitCount;
                    if (wide && hits >= 0 && hits < 6) spot = "boss-hp-" + hits;
                    if (!wide && hits == 5) spot = "first-hit";
                    if (!wide && hits == 1) spot = "last-hit-approach";
                    if (boss.isDefeated()) spot = "defeat";
                }
            } else if (level.getCurrentAct() == 1) {
                if (firstActTwoX < 0) firstActTwoX = player.getCentreX();
                if (pair && frame == 31_170) {
                    assertFalse(player.isObjectControlled());
                    assertFalse(GameServices.gameState().isEndOfLevelFlag());
                    assertEquals(0x98, fixture.camera().getMaxX());
                    assertTrue(player.getCentreX() <= firstActTwoX);
                }
                if (wide && (fixture.camera().getMaxX() & 0xFFFF) == 0x98) {
                    assertTrue(com.openggf.game.internal.NativeArenaCameraFraming.current().centerNativeArenaCamera());
                    assertEquals(-88, fixture.camera().getX(), "centred incoming results");
                    if (frame == 11_686) spot = "incoming-results";
                }
                if (!player.isObjectControlled() && player.getCentreX() > 700) spot = "act-two-released";
            }
            if (spot != null && checked.add(spot)) replay(fixture, movie, frame, spot, movie.getFrameCount());
        }
        if (motion != null) motion.verify();
        var required = new HashSet<>(Set.of("defeat", "act-two-released"));
        if (wide) {
            required.addAll(Set.of("early-traversal", "spike-passage", "lower-loop", "sticky-vine", "upper-loop",
                    "before-pulley", "pulley-pull", "pulley-release", "arena-approach", "incoming-results"));
            for (int hp = 1; hp <= 5; hp++) required.add("boss-hp-" + hp);
        } else {
            required.addAll(Set.of("first-hit", "last-hit-approach"));
            if (pair) required.addAll(Set.of("early-traversal", "swing-bars", "upper-launch"));
            if (character.equals("sonic")) required.addAll(Set.of("pulley", "sticky-vine"));
            else required.addAll(Set.of("early-traversal", "lower-approach", "upper-flight"));
        }
        assertEquals(required, checked);
        assertEquals(ZONE_MHZ, GameServices.level().getCurrentZone());
        assertEquals(1, GameServices.level().getCurrentAct());
        assertTrue(fixture.sprite().getCentreX() > firstActTwoX + 300, "movement after the handoff");
    }

    private static String traversal(HeadlessTestFixture fixture, String route, boolean wide, int frame) {
        var player = fixture.sprite();
        if (wide) {
            if (frame == 7740 || frame == 9600 || frame == 9730) assertTrue(player.isObjectControlled());
            return switch (frame) {
                case 1500 -> "early-traversal";
                case 3070 -> "spike-passage";
                case 7640 -> "lower-loop";
                case 7740 -> "sticky-vine";
                case 7794 -> "upper-loop";
                case 9360 -> "before-pulley";
                case 9600 -> "pulley-pull";
                case 9730 -> "pulley-release";
                case 10395 -> "arena-approach";
                default -> null;
            };
        }
        if (route.equals("tails")) {
            return switch (frame) {
                case 1500 -> "early-traversal";
                case 16000 -> "lower-approach";
                case 17000 -> "upper-flight";
                default -> null;
            };
        }
        int x = player.getCentreX(), y = player.getCentreY();
        if (route.equals("team")) {
            if (frame == 1500) return "early-traversal";
            if (player.isObjectControlled() && x > 6400 && x < 6460 && y > 1500) return "swing-bars";
            if (player.isObjectControlled() && x > 6250 && x < 6350 && y < 1600) return "pulley";
            if (player.getAir() && x > 14030 && x < 14140 && y < 1320) return "upper-launch";
        } else if (player.isObjectControlled() && x > 6000 && x < 6400 && y < 1500) {
            return "pulley";
        }
        return player.getSpindash() && x > 9100 && x < 9300 ? "sticky-vine" : null;
    }

    @ParameterizedTest
    @CsvSource({"sonic,27692", "tails,31629", "team,44309"})
    void bothActsReachPlayableFlyingBattery(String route, int inputs) throws Exception {
        boolean pair = route.equals("team");
        String character = pair ? "sonic" : route;
        var movie = movie("mhz2-" + route + "-from-start-320", inputs);
        var fixture = start(character, pair, WidescreenAspect.NATIVE_4_3, movie);
        var checked = new HashSet<String>();
        // Compare the first uninterrupted cartridge window. Later releases and
        // other widths have separate traversal and restore assertions.
        var motion = switch (route) {
            case "sonic" -> new S3kMotionWindow("mhz2-sonic-from-start-320", 0, 26698, false,
                    "47f0e3b075a70cf632499c3d26a76ff712c6bbe6651295271a7dcdedc1fdb516");
            // Tails is inside the left pulley handle's grab window before the
            // Cluckoid's push, loc_8E1E2 (sonic3k.asm:194196-194210), so their
            // slot order cannot move the grab.
            case "tails" -> new S3kMotionWindow("mhz2-tails-from-start-320", 0, 29760, false,
                    "a8dc44d813a0c6aa0c58f4a53374f32bf187c63d2c08d1e55065de4ba5f80aa5");
            case "team" -> new S3kMotionWindow("mhz2-team-from-start-320", 0, 43520, true,
                    "28db31a71dba37be921bfd3a266bc2bb048f1624cdf12501d411de257e72ef86");
            default -> throw new IllegalArgumentException(route);
        };
        motion.observe(0);
        var health = new HashSet<Integer>();
        int releaseDispatch = -1;
        int[] entryRows = {0x190, 0x180, 0x90, 0xA0, 0xB0};
        int[] restoreRows = {0x190, 0x1A0, 0x290, 0x2A0, 0x2B0};
        int entry = -1, restore = -1;
        boolean sawHead = false;
        // Captures omit title-card presentation; the recording driver retains
        // the native title owner. Allow neutral input for that destination tail.
        int frameLimit = movie.getFrameCount() + 600;
        for (int frame = 1; frame < frameLimit; frame++) {
            boolean resultsActive = pair && GameServices.gameState().isEndOfLevelActive();
            step(fixture, inputAt(movie, frame));
            motion.observe(frame);
            assertFalse(GameServices.sprites().getMainPlayable().getDead(), "cold route death at " + frame);
            assertRoster(character, pair);
            var level = GameServices.level();
            var manager = level.getObjectManager();
            var boss = manager.activeObjectsOfType(MhzEndBossInstance.class).stream().findFirst().orElse(null);
            if (level.getCurrentZone() == ZONE_MHZ && level.getCurrentAct() == 1) {
                var arena = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getMhzEvents();
                int now = manager.getFrameCounter();
                // The freeze, the change of direction and the restoration handoff
                // each draw their first row before returning to the object walk.
                if (entry < 0 && arena.isEndBossArenaBackgroundActive()) entry = now;
                if (entry >= 0 && now - entry < entryRows.length) {
                    assertEquals(entryRows[now - entry], arena.getEndBossArenaDrawPosition(), "arena entry");
                    assertEquals(now - entry >= 2, arena.isEndBossArenaForegroundRefreshActive());
                    assertEquals(now - entry == 4, arena.isEndBossArenaHScrollCleared());
                }
                if (restore < 0 && arena.isEndBossArenaRestoreRequested()) restore = now;
                if (restore >= 0 && now - restore < restoreRows.length) {
                    assertEquals(restoreRows[now - restore], arena.getEndBossArenaDrawPosition(), "arena restore");
                    assertEquals(now - restore < 2, arena.isEndBossArenaForegroundRefreshActive());
                    assertEquals(now - restore < 4, arena.isEndBossArenaBackgroundActive());
                }
                // The chase already has a head. Wait for the new one after
                // the capsule results, when loc_76270 extends the right edge.
                if (!sawHead && checked.contains("capsule-results")
                        && (fixture.camera().getMaxXTarget() & 0xFFFF) == 0x5000) {
                    var heads = manager.activeObjectsOfType(MhzEndBossRobotnikHeadChild.class);
                    if (!heads.isEmpty()) {
                        var cameraWorkers = manager.activeObjectsOfType(S3kIncLevelEndXGradualInstance.class);
                        assertEquals(1, cameraWorkers.size());
                        assertTrue(heads.getFirst().getSlotIndex() < cameraWorkers.getFirst().getSlotIndex(),
                                "loc_76270 allocates the head before the camera worker");
                        sawHead = true;
                    }
                }
            }
            String spot = null;
            if (boss != null && boss.getCustomFlag(0x100) != 0) {
                health.add(boss.getState().hitCount);
                if (boss.isDefeated()) assertEquals(1, boss.getState().hitCount, "native terminal health");
                if (boss.getState().hitCount == 9) spot = "admission";
                if (boss.getState().hitCount == 5) spot = "chase-hit";
                if (boss.getState().hitCount == 1 && (boss.getCustomFlag(0x38) & 0x80) != 0) spot = "last-hit";
                if (boss.isDefeated()) spot = "defeat";
                if (boss.isDefeated() && GameServices.gameState().isEndOfLevelActive()) spot = "capsule-results";
                if (!manager.activeObjectsOfType(MhzShipSequenceControllerInstance.class).isEmpty()) spot = "ship";
                if (GameServices.sprites().getMainPlayable().isObjectControlled()
                        && spot != null && spot.equals("ship")) spot = "ship-carry";
            }
            if (!manager.activeObjectsOfType(MhzEndBossPaletteFadeController.class).isEmpty()) {
                spot = "weather-fade";
            }
            if (character.equals("tails") && level.getCurrentZone() == ZONE_MHZ && level.getCurrentAct() == 1) {
                if (frame == 25560) {
                    assertTrue(fixture.sprite().isObjectControlled(), "late pulley owns Tails");
                    spot = "pulley-climb";
                }
                if (frame == 26898) {
                    assertTrue(fixture.sprite().getAir(), "Tails is airborne over the final mushroom");
                    spot = "upper-flight";
                }
            }
            if (pair && level.getCurrentZone() == ZONE_MHZ && level.getCurrentAct() == 1) {
                // The monitor between Obj_LevelResults and Obj_EndSignControlAwaitStart
                // still sees both ending poses. It can push only on its next dispatch.
                if (releaseDispatch < 0 && resultsActive && !GameServices.gameState().isEndOfLevelActive()) {
                    releaseDispatch = manager.getFrameCounter();
                    spot = "results-release";
                    var follower = GameServices.sprites().getSidekicks().getFirst();
                    assertFalse(fixture.sprite().isObjectControlled(), spot);
                    assertFalse(follower.isObjectControlled(), spot);
                    assertFalse(fixture.sprite().getPushing(), "early Sonic monitor contact");
                    assertFalse(follower.getPushing(), "early Tails monitor contact");
                } else if (releaseDispatch >= 0 && manager.getFrameCounter() != releaseDispatch
                        && checked.add("monitor-push")) {
                    var follower = GameServices.sprites().getSidekicks().getFirst();
                    assertTrue(fixture.sprite().getPushing(), "Sonic monitor contact");
                    assertTrue(follower.getPushing(), "Tails monitor contact");
                    // loc_13E64 (sonic3k.asm:26792-26798) holds jump once and clears
                    // the flag on the ground. An early push would bypass this step.
                    var cpu = follower.getCpuController();
                    assertEquals(INPUT_JUMP, cpu.getDiagnosticGeneratedHeldInput());
                    assertEquals(0, cpu.getDiagnosticGeneratedPressedInput());
                    assertEquals(0, cpu.getDiagnosticJumpingFlag());
                }
                spot = switch (frame) {
                    case 32578 -> "opening-catapult";
                    case 33137 -> "first-pulley";
                    case 33200 -> "shared-first-pulley";
                    case 35028 -> "lower-loop";
                    case 36642 -> "swing-vine";
                    case 37921 -> "shared-pulley-pull";
                    case 38511 -> "shared-pulley-climb";
                    case 40633 -> "final-catapult";
                    default -> spot;
                };
                if (frame == 33137 || frame == 36642) {
                    assertTrue(fixture.sprite().isObjectControlled(), spot);
                }
                // Both riders line up on the first lift and twice on the last one.
                // On the vine the leader swings while the partner follows below.
                if (frame == 33200 || frame == 37921 || frame == 38511) {
                    var follower = GameServices.sprites().getSidekicks().getFirst();
                    assertTrue(fixture.sprite().isObjectControlled(), spot);
                    assertTrue(follower.isObjectControlled(), spot);
                    assertEquals(fixture.sprite().getCentreX(), follower.getCentreX(), spot);
                    assertEquals(fixture.sprite().getCentreY(), follower.getCentreY(), spot);
                }
            }
            // A playable destination must have run its first level step.
            if (level.getCurrentZone() == ZONE_FBZ && level.getCurrentAct() == 0
                    && !level.hasPendingFreshLevelTransitionBoundary()
                    && !SessionManager.getCurrentGameplayMode().getFadeManager().hasPendingCompletion()
                    && level.getFrameCounter() > 0) spot = "fbz-loaded";
            if (spot != null && checked.add(spot)) {
                replay(fixture, movie, frame, spot, frameLimit);
                if (spot.equals("fbz-loaded") && !pair) break;
            }
            if (pair && checked.contains("fbz-loaded") && frame >= movie.getFrameCount() - 1) break;
        }
        motion.verify();
        assertTrue(entry >= 0 && restore > entry && sawHead, "arena freeze, restore and escape");
        var required = new HashSet<>(Set.of("admission", "chase-hit", "last-hit", "defeat",
                "capsule-results", "ship", "ship-carry", "fbz-loaded", "weather-fade"));
        if (character.equals("tails")) required.addAll(Set.of("pulley-climb", "upper-flight"));
        if (pair) required.addAll(Set.of("results-release", "monitor-push", "opening-catapult",
                "first-pulley", "shared-first-pulley", "lower-loop",
                "swing-vine", "shared-pulley-pull", "shared-pulley-climb", "final-catapult"));
        assertEquals(required, checked);
        assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9), health,
                "loc_767F6 starts escape at one; no ninth hit to zero");
        assertEquals(ZONE_FBZ, GameServices.level().getCurrentZone());
        assertEquals(0, GameServices.level().getCurrentAct());
        assertFalse(GameServices.sprites().getMainPlayable().isObjectControlled());
        if (pair) assertTrue(fixture.sprite().getCentreX() > 128, "ordinary movement in playable FBZ");
    }

    private static void replay(HeadlessTestFixture fixture, Bk2Movie movie, int frame, String spot, int limit) throws Exception {
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var saved = registry.capture();
        // Cross the weather controller's deletion to exercise reconstruction of its target palette.
        int horizon = Math.min(spot.equals("weather-fade") ? 90 : 45, limit - frame - 1);
        assertTrue(horizon > 0, spot);
        for (int n = 1; n <= horizon; n++) step(fixture, inputAt(movie, frame + n));
        var expected = registry.capture();
        registry.restore(saved);
        same(saved, registry.capture(), spot + " restore at " + frame);
        fixture.runner().primeInputState(inputAt(movie, frame));
        for (int n = 1; n <= horizon; n++) step(fixture, inputAt(movie, frame + n));
        same(expected, registry.capture(), spot + " replay at " + frame);
        registry.restore(saved);
        fixture.runner().primeInputState(inputAt(movie, frame));
    }

    private static void assertRoster(String character, boolean pair) {
        assertEquals(com.openggf.game.CharacterKey.parsePersisted(character),
                GameServices.sprites().getMainPlayable().characterKey());
        var all = GameServices.sprites().getSidekicks();
        long carriers = all.stream().filter(s -> nativeIntroCarrier(s)).count();
        assertTrue(carriers <= (character.equals("sonic") && !pair ? 1 : 0),
                "only solo Sonic receives the native MHZ1 carry-in Tails");
        var followers = all.stream().filter(s -> !nativeIntroCarrier(s)).toList();
        assertEquals(pair ? 1 : 0, followers.size());
        if (pair) assertEquals(com.openggf.game.CharacterKey.TAILS, followers.getFirst().characterKey());
    }

    private static Bk2FrameInput inputAt(Bk2Movie movie, int frame) {
        return frame < movie.getFrameCount() ? movie.getFrame(frame)
                : new Bk2FrameInput(frame, 0, 0, false, "neutral destination tail");
    }

    private static void step(HeadlessTestFixture fixture, Bk2FrameInput input) {
        InputProgram.step(fixture, input.p1InputMask());
    }

    private static void same(CompositeSnapshot expected, CompositeSnapshot actual, String label) {
        assertEquals(expected.entries().keySet(), actual.entries().keySet(), label);
        for (String key : expected.entries().keySet()) {
            var differences = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(differences.isEmpty(), () -> label + " " + key + ": " + differences
                    + (expected.get(key) instanceof com.openggf.game.rewind.snapshot.ObjectManagerSnapshot objects
                    ? " dynamic classes=" + objects.dynamicObjects().stream()
                            .map(entry -> entry.objectId() + "=" + entry.className()).toList() : ""));
        }
    }

    /**
     * SpawnLevelMainSprites loc_68C2/loc_68D8 (sonic3k.asm:8212-8229): locked-on MHZ1
     * (SK_alone_flag clear) gives solo Sonic (Player_mode 1) a temporary Obj_Tails carrier
     * at Player_2, which flies off after the drop.
     */
    private static boolean nativeIntroCarrier(com.openggf.sprites.playable.AbstractPlayableSprite sprite) {
        return sprite.getCpuController() != null && sprite.getCpuController().isTransientCarrySidekick();
    }
}
