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
    private String path;
    private com.openggf.mods.scene.SceneMouse mouse;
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
        public String text(String id, Map<String, ?> arguments) { path = (String) arguments.get("path"); return id; }
        public String languageTag() { return "en"; }
    };
    private final SceneContext context = (SceneContext) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SceneContext.class}, (proxy, call, args) -> switch (call.getName()) {
                case "mouse" -> mouse;
                case "width" -> 320;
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
        HubScene hub = new HubScene(new CourseAssets(new typinghog.core.Lexicon(), null, Map.of(), Map.of(), Map.of(), Map.of(),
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
