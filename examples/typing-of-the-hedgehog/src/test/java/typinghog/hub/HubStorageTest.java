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
import static org.junit.jupiter.api.Assertions.*;

class HubStorageTest {
    private final Map<String, String> files = new java.util.HashMap<>();
    private String reject = "";
    private boolean launched;
    private boolean acceptLaunch;
    private final SceneStorage storage = (SceneStorage) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SceneStorage.class}, (proxy, call, args) -> switch (call.getName()) {
                case "read" -> args[0].equals(Profile.FILE) && reject.equals("read")
                        ? Optional.empty() : Optional.ofNullable(files.get(args[0]));
                case "list" -> List.copyOf(files.keySet());
                case "delete" -> files.remove(args[0]) != null;
                case "write" -> {
                    if (reject.equals(args[0])) yield false;
                    files.put((String) args[0], (String) args[1]);
                    yield true;
                }
                default -> throw new AssertionError(call);
            });
    private final ModMessages messages = new ModMessages() {
        public String text(String id) { return id; }
        public String text(String id, Map<String, ?> arguments) { return id; }
        public String languageTag() { return "en"; }
    };
    private final SceneContext context = (SceneContext) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SceneContext.class}, (proxy, call, args) -> switch (call.getName()) {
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
        hub.profile = Profile.decode(null);
        hub.games = List.of("s1");
        hub.audio = new HubAudio(null, "s1", null);
        return hub;
    }

    @Test void unreadableProfileSurvivesASettingsChange() throws Exception {
        HubScene hub = hub();
        files.put(Profile.FILE, "unreadable");
        reject = "read";
        hub.profile = HubScene.readProfile(storage);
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
            var saved = HubScene.readProfile(storage);
            assertEquals(visit, saved.actsPlayed());
            var records = saved.records(Profile.actTable("s1", 0, 0, intent.difficulty()));
            assertEquals(visit, records.size());
            assertEquals(result.score(), records.getFirst().score());
        }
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
        assertEquals(1, HubScene.readProfile(storage).actsPlayed());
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
}
