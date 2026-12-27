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
    private final SceneStorage storage = (SceneStorage) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SceneStorage.class}, (proxy, call, args) -> switch (call.getName()) {
                case "read" -> Optional.empty();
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
                case "keyPressed" -> false;
                case "input" -> com.openggf.control.LogicalInputSnapshot.neutral();
                case "startStockAct", "relaunch" -> { launched = true; yield false; }
                default -> throw new AssertionError(call);
            });
    private static void set(Object owner, String name, Object value) throws Exception {
        var f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(owner, value);
    }
    private HubScene hub() throws Exception {
        var plan = new SectionPlan("s1", 0, 0, SectionPlan.Mode.GROUND);
        HubScene hub = new HubScene(new CourseAssets(null, null, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Map.of(plan.key(), plan)), null);
        set(hub, "ctx", context);
        hub.profile = Profile.decode(null);
        hub.games = List.of("s1");
        hub.audio = new HubAudio(null, "s1", null);
        return hub;
    }

    @Test void unreadableProfileSurvivesASettingsChange() throws Exception {
        HubScene hub = hub();
        files.put(Profile.FILE, "unreadable");
        hub.profile = HubScene.readProfile(storage);
        hub.profile.keyboardConfirmed(true);
        hub.save();
        assertEquals("unreadable", files.get(Profile.FILE));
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
