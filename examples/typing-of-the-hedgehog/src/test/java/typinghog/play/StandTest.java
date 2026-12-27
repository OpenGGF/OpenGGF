package typinghog.play;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import typinghog.save.LaunchIntent;
import static org.junit.jupiter.api.Assertions.*;

class StandTest {
    static void set(Object owner, String name, Object value) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    private static Course course(LaunchIntent.Mode mode) throws Exception {
        var lexicon = new typinghog.core.Lexicon().pool("common", "glide");
        var assets = new CourseAssets(lexicon, new typinghog.art.Plates(null), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        var course = new Course(null, assets, new Stagehand(),
                (com.openggf.mods.ModMessages) Proxy.newProxyInstance(Course.class.getClassLoader(),
                        new Class<?>[]{com.openggf.mods.ModMessages.class}, (proxy, method, args) -> args[0]));
        set(course, "picker", lexicon.new Picker(1, 0));
        set(course, "field", new typinghog.core.TypingField(false));
        var camera = new com.openggf.camera.Camera();
        var type = com.openggf.level.objects.ObjectServices.class;
        set(course, "activeServices", Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> camera));
        set(course, "intent", new LaunchIntent(mode, "s1", 0, 2, LaunchIntent.Difficulty.NORMAL,
                false, false, "standard", 1, 1, false, false));
        set(course, "random", new java.util.SplittableRandom(1));
        return course;
    }

    @Test void retryKeepsAnEndlessStandOpenWhenTheLastEnemyIsGone() throws Exception {
        for (var mode : List.of(LaunchIntent.Mode.ARCADE, LaunchIntent.Mode.ENDLESS)) {
            Course course = course(mode);
            var stand = Encounter.stand(course, 1, List.of());
            assertEquals(mode == LaunchIntent.Mode.ARCADE, stand.finished());
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.Collection<Encounter.Arrival> schedule(Encounter stand) throws Exception {
        var arrivals = Encounter.class.getDeclaredField("arrivals");
        arrivals.setAccessible(true);
        return (java.util.Collection<Encounter.Arrival>) arrivals.get(stand);
    }

    private static Encounter.Arrival flyer(int row) {
        var diver = new Species("Diver", "flyer", new int[]{0}, 1, Species.Archetype.DIVER, true, 8, 8);
        return new Encounter.Arrival(row, diver, false, false, true);
    }

    @Test void completedArrivalsDoNotAccumulateAcrossWaves() throws Exception {
        Course course = course(LaunchIntent.Mode.ENDLESS);
        var stand = Encounter.stand(course, 1, List.of());
        var arrivals = schedule(stand);
        for (int row = 1; row <= 50; row++) {
            arrivals.add(flyer(row));
            stand.advance(course);
            assertEquals(1, stand.enemies().size());
            assertTrue(arrivals.isEmpty());
            stand.enemies().clear();
        }
    }

    @Test void attractModeSeesAnAnimalInWorldPixels() throws Exception {
        Course course = course(LaunchIntent.Mode.ARCADE);
        var camera = new com.openggf.camera.Camera();
        var type = com.openggf.level.objects.ObjectServices.class;
        set(course, "activeServices", Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> camera));
        var stand = Encounter.stand(course, 1, List.of());
        var animal = new Pickup(Pickup.Kind.RESCUE, typinghog.core.Prompt.of("hop", false, false), null, 1,
                camera.getX() + camera.getWidth() - 8, 100, 0x180);
        stand.pickups().add(animal);
        assertTrue(stand.onScreen(course, 1));
        animal.x += 256;
        assertFalse(stand.onScreen(course, 1));
    }

    @Test void endlessWaitsForRoomWithoutBankingWaves() throws Exception {
        Course course = course(LaunchIntent.Mode.ENDLESS);
        var stand = Encounter.stand(course, 1, List.of());
        var arrivals = schedule(stand);
        for (int i = 1; i <= 25; i++) arrivals.add(flyer(i));
        for (int i = 0; i < 40; i++) stand.advance(course);
        assertEquals(24, stand.enemies().size());
        stand.enemies().removeFirst();
        stand.advance(course);
        assertEquals(24, stand.enemies().size());
        assertTrue(arrivals.isEmpty());
    }

    @Test void retryCannotRestoreAnEarlierStandDuringTravel() throws Exception {
        Course course = course(LaunchIntent.Mode.ARCADE);
        var constructor = com.openggf.game.mode.CourseCheckpoint.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        set(course, "standCheckpoint", constructor.newInstance(course, null, 0, 0, "sonic", null, 0L));
        set(course, "phase", Course.Phase.RUN);
        course.retryStand();
        assertEquals(Course.Phase.RUN, course.phase());
        set(course, "phase", Course.Phase.STAND);
        course.retryStand();
        assertEquals(Course.Phase.DYING, course.phase());
    }

    @Test void cancellingFromADecoyHitDoesNotRepeatTheHit() {
        var homing = new Homing();
        homing.anchor(null, 100, 160);
        int[] hits = {0};
        homing.strike(() -> 150, () -> 160, () -> {
            hits[0]++;
            homing.cancel(null);
        });
        for (int row = 0; row < 60 && homing.busy(); row++) homing.advance(null);
        assertEquals(1, hits[0]);
        assertFalse(homing.busy());
    }

    @Test void arrowNavigationDiscardsTheOldPausePrefix() throws Exception {
        Course course = course(LaunchIntent.Mode.ARCADE);
        var hud = course.hud();
        var selection = Hud.class.getDeclaredField("pauseIndex");
        selection.setAccessible(true);
        hud.pauseInput(course, "R", false, false, false);
        hud.pauseInput(course, "", false, false, true);
        assertEquals(2, selection.getInt(hud));
        hud.pauseInput(course, "", false, true, false);
        hud.pauseInput(course, "QUIT", false, false, false);
        assertEquals(2, selection.getInt(hud));
    }

    @Test void onlyMonitorMusicRestoresOnExpiry() {
        var music = new Sounds.MonitorMusic();
        assertFalse(music.restoreOnExpiry(0));
        music.requested(Sounds.Cue.INVINCIBLE_MUSIC);
        music.requested(Sounds.Cue.EXTRA_LIFE_MUSIC);
        for (int remaining = 599; remaining > 0; remaining--) assertFalse(music.restoreOnExpiry(remaining));
        assertTrue(music.restoreOnExpiry(0));
        assertFalse(music.restoreOnExpiry(0));
        for (var cue : List.of(Sounds.Cue.BOSS_MUSIC, Sounds.Cue.ACT_CLEAR_MUSIC)) {
            music.requested(Sounds.Cue.INVINCIBLE_MUSIC);
            music.requested(cue);
            assertFalse(music.restoreOnExpiry(0));
        }
    }


    @Test void noThousandPointSpriteForFortyPoints() throws Exception {
        Course course = course(LaunchIntent.Mode.ARCADE);
        var effects = new Effects();
        effects.score(course, 0, 0, 40);
        assertTrue(course.stagehand().all().isEmpty());
        effects.score(course, 0, 0, 100);
        assertEquals(0, course.stagehand().all().getFirst().frame);
    }

    @Test void wrongPillarDoesNotBlockTheNextWindow() throws Exception {
        Course course = course(LaunchIntent.Mode.ARCADE);
        var ctor = Boss.class.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        Boss boss = (Boss) ctor.newInstance(Boss.Style.WEAK_POINT, null, BossMotion.Kind.FINAL_ZONE);
        var open = Boss.class.getDeclaredMethod("openWindow", Course.class);
        var close = Boss.class.getDeclaredMethod("closeWindow", Course.class);
        open.setAccessible(true);
        close.setAccessible(true);
        set(boss, "phase", Boss.Phase.OPEN);
        open.invoke(boss, course);
        boss.onComplete(course, null, boss.openTargets()[1]);
        close.invoke(boss, course);
        open.invoke(boss, course);
        boss.onComplete(course, null, boss.openTargets()[0]);
        assertEquals(0, boss.openTargets().length);
    }
}
