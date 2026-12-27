package typinghog.hub;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneStorage;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import typinghog.hub.model.Handoff;
import typinghog.hub.model.Profile;
import typinghog.hub.model.WordMenu;
import typinghog.play.CourseAssets;
import typinghog.rails.SectionPlan;
import typinghog.save.LaunchIntent;
import typinghog.save.ProfileStore;
import static org.junit.jupiter.api.Assertions.*;

class HubStorageTest {
    private final Map<String, String> files = new java.util.HashMap<>();
    private String reject = "";
    private byte[] rawProfile = {(byte) 0xff};
    private boolean launched;
    private String path;
    private com.openggf.mods.scene.SceneMouse mouse;
    private boolean acceptLaunch;
    private final SceneStorage storage = (SceneStorage) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SceneStorage.class}, (proxy, call, args) -> switch (call.getName()) {
                case "read" -> args[0].equals(Profile.FILE) && reject.equals("read")
                        ? Optional.empty() : Optional.ofNullable(files.get(args[0]));
                case "readBytes" -> Optional.ofNullable(rawProfile);
                case "list" -> List.copyOf(files.keySet());
                case "delete" -> !reject.equals(args[0]) && files.remove(args[0]) != null;
                case "write" -> {
                    if (reject.equals(args[0])) yield false;
                    files.put((String) args[0], (String) args[1]);
                    yield true;
                }
                default -> throw new AssertionError(call);
            });
    private final ModMessages messages = new ModMessages() {
        public String text(String id) { return id; }
        public String text(String id, Map<String, ?> arguments) { path = (String) arguments.get("path"); return id; }
        public String languageTag() { return "en"; }
    };
    private final SceneContext context = (SceneContext) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SceneContext.class}, (proxy, call, args) -> switch (call.getName()) {
                case "mouse" -> mouse;
                case "storage" -> storage;
                case "messages" -> messages;
                case "keyPressed", "keyboardLayoutAvailable" -> false;
                case "width" -> 320;
                case "height" -> 224;
                case "currentLaunch" -> null;
                case "art", "audio" -> Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{call.getReturnType()}, (ignored, method, params) ->
                                method.getName().equals("availableGames") ? List.of("s1") : null);
                case "input" -> com.openggf.control.LogicalInputSnapshot.neutral();
                case "startStockAct", "relaunch" -> { launched = true; yield acceptLaunch; }
                default -> throw new AssertionError(call);
            });
    private static void set(Object owner, String name, Object value) throws Exception {
        var f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(owner, value);
    }
    private HubScene hub() throws Exception {
        var plan = new SectionPlan("s1", 0, 0, SectionPlan.Mode.GROUND);
        HubScene hub = new HubScene(new CourseAssets(new typinghog.core.Lexicon(), null, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Map.of(plan.key(), plan)), new HubAssets("", "", "", "",
                "= A\n" + "#####\n".repeat(9), ""));
        set(hub, "ctx", context);
        hub.loadProfile(storage);
        hub.games = List.of("s1");
        hub.audio = new HubAudio(null, "s1", null);
        return hub;
    }

    @Test void unreadableProfileSurvivesASettingsChange() throws Exception {
        HubScene hub = hub();
        files.put(Profile.FILE, "unreadable");
        reject = "read";
        hub.loadProfile(storage);
        hub.profile.keyboardConfirmed(true);
        hub.save();
        assertEquals("unreadable", files.get(Profile.FILE));
    }

    @Test void unreadableProfileWithWaitingScoreAllowsAnotherActAfterRestart() throws Exception {
        files.put(Profile.FILE, "unreadable");
        reject = "read";
        acceptLaunch = true;
        var result = new typinghog.save.ActResult(LaunchIntent.Mode.STORY, "s1", 0, 0, true, 5000, 40.0,
                0.95, 12, 30, 1, 2, 9, "B", 1000, false, "a:100,b:100", "q:10");
        var intent = Handoff.intent(result.mode(), "s1", 0, 0, Profile.decode(null), 1, 123L);
        files.put(Handoff.LAUNCHED, intent.encode());

        for (int visit = 1; visit <= 2; visit++) {
            files.put(typinghog.save.ActResult.FILE, result.encode());
            var hub = hub();
            hub.enter(context);
            assertTrue(hub.play(LaunchIntent.Mode.STORY, "s1", 0, 0, 1));
            assertFalse(files.containsKey(typinghog.save.ActResult.FILE));
            assertEquals("unreadable", files.get(Profile.FILE));
            var saved = new ProfileStore(storage).profile();
            assertEquals(visit, saved.actsPlayed());
            var records = saved.records(Profile.actTable("s1", 0, 0, intent.difficulty()));
            assertEquals(visit, records.size());
            assertEquals(result.score(), records.getFirst().score());
        }
    }

    private static final String RECOVERY = "profile-recovered-1.txt";

    private Profile recovered() {
        var recovered = Profile.decode(null);
        recovered.countAct(true);
        recovered.file("one", new Profile.Entry(300, "B", 40));
        recovered.file("two", new Profile.Entry(400, "A", 50));
        recovered.clear("s1", 0, 0);
        recovered.markMerged(123);
        files.put(RECOVERY, recovered.encode());
        return recovered;
    }

    @Test void removedOriginalKeepsRecoveredProgress() throws Exception {
        recovered();
        var hub = hub();
        hub.enter(context);
        assertEquals(1, hub.profile.actsPlayed());
        hub.save();
        assertEquals(1, new ProfileStore(storage).profile().actsPlayed());
    }

    @Test void restoredOriginalGetsRecoveredScoresOnceEvenIfCleanupFails() throws Exception {
        recovered();
        var original = Profile.decode(null);
        original.countAct(false);
        original.file("one", new Profile.Entry(500, "A", 60));
        original.file("two", new Profile.Entry(200, "C", 30));
        original.difficulty(LaunchIntent.Difficulty.HARD);
        files.put(Profile.FILE, original.encode());
        files.put("profile-recovered-2.txt", "bad data");
        reject = Profile.FILE;
        var hub = hub();
        hub.enter(context);
        hub.save();
        assertEquals(original.encode(), files.get(Profile.FILE));
        assertTrue(files.containsKey(RECOVERY));
        reject = RECOVERY;
        hub.save();
        assertEquals(2, Profile.decode(files.get(Profile.FILE)).actsPlayed());
        assertTrue(files.containsKey(RECOVERY));
        reject = "";
        var next = hub();
        next.enter(context);
        next.save();
        assertFalse(files.containsKey(RECOVERY));
        assertEquals("bad data", files.get("profile-recovered-2.txt"));
        var saved = new ProfileStore(storage).profile();
        assertEquals(2, saved.actsPlayed());
        assertTrue(saved.isCleared("s1", 0, 0));
        assertEquals(500, saved.records("one").getFirst().score());
        assertEquals(400, saved.records("two").getFirst().score());
        assertEquals(LaunchIntent.Difficulty.HARD, saved.difficulty());
    }

    @Test void restoredOriginalDoesNotReplayAWaitingResultAlreadyInRecovery() {
        recovered();
        var result = new typinghog.save.ActResult(LaunchIntent.Mode.STORY, "s1", 0, 0, true, 5000, 40.0,
                0.95, 12, 30, 1, 2, 9, "B", 1000, false, "a:100,b:100", "q:10");
        reject = "waiting-result-1.txt";
        files.put(reject, result.encode() + "\n");
        var store = new ProfileStore(storage);
        assertTrue(store.save(store.profile()));
        assertEquals(2, store.profile().actsPlayed());
        assertTrue(files.containsKey(reject));

        reject = "";
        files.put(Profile.FILE, Profile.decode(null).encode());
        var restored = new ProfileStore(storage);
        assertEquals(2, restored.profile().actsPlayed());
        assertTrue(restored.save(restored.profile()));
        assertFalse(files.containsKey("waiting-result-1.txt"));
    }

    @Test void temporaryReadFailureKeepsResultUntilTheOriginalCanBeRead() throws Exception {
        var original = Profile.decode(null);
        original.countAct(false);
        files.put(Profile.FILE, original.encode());
        reject = "read";
        rawProfile = null;
        acceptLaunch = true;
        var result = new typinghog.save.ActResult(LaunchIntent.Mode.STORY, "s1", 0, 0, true, 5000, 40.0,
                0.95, 12, 30, 1, 2, 9, "B", 1000, false, "a:100,b:100", "q:10");
        var intent = Handoff.intent(result.mode(), "s1", 0, 0, original, 1, 123L);
        files.put(Handoff.LAUNCHED, intent.encode());
        files.put(typinghog.save.ActResult.FILE, result.encode());
        var hub = hub();
        hub.enter(context);
        assertEquals(result.encode(), files.get(typinghog.save.ActResult.FILE));
        assertTrue(hub.play(LaunchIntent.Mode.ARCADE, "s1", 0, 0, 1));
        assertFalse(files.containsKey(RECOVERY));
        assertEquals(original.encode(), files.get(Profile.FILE));
        reject = "";
        var next = hub();
        next.enter(context);
        next.save();
        var saved = new ProfileStore(storage).profile();
        assertEquals(2, saved.actsPlayed());
        assertEquals(5000, saved.bestForAct("s1", 0, 0).score());
    }

    @Test void validBytesAfterTextReadFailureDoNotStartARecovery() throws Exception {
        files.put(Profile.FILE, Profile.decode(null).encode());
        rawProfile = files.get(Profile.FILE).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        reject = "read";
        var hub = hub();
        hub.enter(context);
        hub.save();
        assertFalse(files.containsKey(RECOVERY));
    }

    @Test void textOverTheTextLimitCanRecoverWhenTheBytesAreAvailable() throws Exception {
        rawProfile = new byte[SceneStorage.MAX_TEXT_BYTES + 1];
        files.put(Profile.FILE, "oversized");
        reject = "read";
        var hub = hub();
        hub.enter(context);
        hub.profile.countAct(true);
        hub.save();
        assertEquals("oversized", files.get(Profile.FILE));
        assertEquals(1, new ProfileStore(storage).profile().actsPlayed());
    }

    @Test void changedRecoveryIsNotDeletedOrCommittedFromAStaleRead() {
        files.put(Profile.FILE, Profile.decode(null).encode());
        var first = recovered();
        var store = new ProfileStore(storage);
        first.countAct(false);
        files.put(RECOVERY, first.encode());
        assertFalse(store.save(store.profile()));
        assertEquals(first.encode(), files.get(RECOVERY));
        assertEquals(0, Profile.decode(files.get(Profile.FILE)).actsPlayed());
    }

    @Test void failedProfileWriteKeepsResultAndDifficultyUntilRetry() throws Exception {
        var hub = hub();
        var result = new typinghog.save.ActResult(LaunchIntent.Mode.STORY, "s1", 0, 0, true, 5000, 40.0,
                0.95, 12, 30, 1, 2, 9, "B", 1000, false, "a:100,b:100", "q:10");
        var intent = Handoff.intent(result.mode(), "s1", 0, 0, hub.profile, 1, 123L);
        files.put(typinghog.save.ActResult.FILE, result.encode());
        files.put(Handoff.LAUNCHED, intent.encode());
        reject = Profile.FILE;
        hub.enter(context);
        assertEquals(1, hub.profile.actsPlayed());
        assertEquals(result.encode(), files.get(typinghog.save.ActResult.FILE));
        assertEquals(intent.encode(), files.get(Handoff.LAUNCHED));
        assertFalse(hub.play(LaunchIntent.Mode.ARCADE, "s1", 0, 0, 1));
        assertFalse(launched);
        reject = "";
        hub.save();
        assertEquals(1, new ProfileStore(storage).profile().actsPlayed());
        assertFalse(files.containsKey(typinghog.save.ActResult.FILE));
        assertFalse(files.containsKey(Handoff.LAUNCHED));
        // Simulate a restart after committing the profile but before deleting the handoff.
        files.put(typinghog.save.ActResult.FILE, result.encode());
        files.put(Handoff.LAUNCHED, intent.encode());
        var reopened = hub();
        reopened.enter(context);
        assertEquals(1, reopened.profile.actsPlayed());
        assertFalse(files.containsKey(typinghog.save.ActResult.FILE));
    }

    @Test void missingLaunchDataStopsTheAct() throws Exception {
        HubScene hub = hub();
        for (String missing : List.of(Handoff.LAUNCHED, LaunchIntent.FILE, Handoff.PENDING)) {
            reject = missing;
            hub.game = missing.equals(Handoff.PENDING) ? "s2" : "s1";
            assertFalse(hub.play(LaunchIntent.Mode.ARCADE, "s1", 0, 0, 1));
            assertFalse(launched, missing);
        }
    }

    @Test void failedResultWriteStillReturnsTheLiveScoreOnce() {
        var slot = new typinghog.save.ActResult.ReturnSlot();
        var latest = new typinghog.save.ActResult(LaunchIntent.Mode.STORY, "s1", 0, 2, true, 5000, 40.0,
                0.95, 12, 30, 1, 2, 9, "B", 1000, false, "a:100,b:100", "q:10");
        slot.put(latest, (name, text) -> false);
        assertEquals(latest, slot.take(() -> null));
        assertNull(slot.take(() -> null));
    }

    @Test void firstLetterOfGoDoesNotMoveTheSelectedAct() throws Exception {
        HubScene hub = hub();
        var acts = new ActListScreen(LaunchIntent.Mode.ARCADE);
        var words = new WordMenu(List.of(WordMenu.Item.of("Green Hill", "green hill"),
                WordMenu.Item.of("Marble", "marble"), WordMenu.Item.of("GO", "go")));
        words.setCursor(1);
        set(acts, "cursor", 1);
        set(acts, "words", words);
        var row = Class.forName("typinghog.hub.ActListScreen$Row").getDeclaredConstructors()[0];
        row.setAccessible(true);
        set(acts, "rows", List.of(row.newInstance("s1", null), row.newInstance("s2", null)));
        set(hub.controls, "ctx", context);
        var cursor = ActListScreen.class.getDeclaredField("cursor");
        cursor.setAccessible(true);
        set(hub.controls, "typed", "g");
        acts.update(hub);
        assertEquals(1, cursor.getInt(acts));
        set(hub.controls, "typed", "r");
        acts.update(hub);
        assertEquals(0, cursor.getInt(acts));
    }

    @Test void slowMotionSelectsOnlyAtTheEndOfItsName() throws Exception {
        HubScene hub = hub();
        var options = new OptionsScreen();
        set(hub.controls, "ctx", context);
        set(hub.controls, "typed", "slow");
        options.update(hub);
        assertFalse(hub.profile.slowMotion());
        set(hub.controls, "typed", " motion");
        options.update(hub);
        assertTrue(hub.profile.slowMotion());
        set(hub.controls, "typed", "slow-mo");
        options.update(hub);
        assertTrue(hub.profile.slowMotion());
        set(hub.controls, "typed", "tion");
        options.update(hub);
        assertFalse(hub.profile.slowMotion());
    }

    @Test void wordListHintGivesTheExactPath() throws Exception {
        HubScene hub = hub();
        var options = new OptionsScreen();
        set(hub.controls, "ctx", context);
        set(hub.controls, "typed", "user");
        options.update(hub);
        assertEquals("saves/mods/typing-of-the-hedgehog/words.txt", path);
    }

    @Test void topPixelOfArcadeBelongsToArcade() throws Exception {
        HubScene hub = hub();
        var menu = new MenuScreen();
        set(hub.controls, "ctx", context);
        var ctor = com.openggf.mods.scene.SceneMouse.class.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        mouse = (com.openggf.mods.scene.SceneMouse) ctor.newInstance(200, 50, true, true,
                false, false, false, false, false, false, 0, true);
        menu.update(hub);
        var field = MenuScreen.class.getDeclaredField("menu");
        field.setAccessible(true);
        assertEquals(1, ((WordMenu) field.get(menu)).cursor());
    }

    @Test void englishPromptAndReflexKeysIgnoreTheSystemLocale() {
        var original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"));
            var drill = new typinghog.hub.model.DrillSession(typinghog.hub.model.Drill.REFLEX,
                    List.of(typinghog.hub.model.DrillSession.Item.letter("I")), 1);
            for (int i = 0; i < 240; i++) drill.tick();
            assertAll(() -> assertEquals(1, drill.misses().get('i')),
                    () -> assertEquals("iwamodoki", StoryScreen.enemyWord(ZoneCast.of("s3k", 9))));
        } finally {
            java.util.Locale.setDefault(original);
        }
    }
}
