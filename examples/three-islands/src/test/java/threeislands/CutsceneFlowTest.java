package threeislands;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.*;
import com.openggf.stageplay.StageplayCutscene;
import com.openggf.stageplay.StageplayCutscene.Outcome;
import com.openggf.stageplay.StageplayCutscene.Result;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import threeislands.core.Story;
import threeislands.screen.StoryScreen;

/** The story flow around Stageplay cutscenes, through the real {@link Game} without ROM art. */
class CutsceneFlowTest {
    private static final String SCENE = "aiz-clear";

    @Test
    void cutscenePlaysInsteadOfDialogueAndTheStoryResumesOnceWhenItEnds() throws Exception {
        Harness h = new Harness();
        List<String> after = new ArrayList<>();
        h.game.playStory(SCENE, null, () -> { after.add("then"); h.game.save(); });

        assertEquals(1, h.played.size(), "the cutscene is requested from the scene context");
        assertTrue(h.played.get(0).skippable());
        assertFalse(h.game.screen() instanceof StoryScreen, "no written dialogue while the cutscene plays");
        assertEquals(SCENE, h.game.cutscenePlaying());
        assertTrue(after.isEmpty(), "progression waits for the cutscene");
        assertFalse(h.storage.files.containsKey(Game.SAVE), "nothing is saved mid-cutscene");

        h.game.stageplayEnded(new Result("stageplay/knuckles-joins.stageplay", Outcome.COMPLETED, 898, ""));
        assertEquals(List.of("then"), after);
        assertNull(h.game.cutscenePlaying());
        assertTrue(h.storage.files.containsKey(Game.SAVE), "the continuation saves the checkpoint");
        assertTrue(h.game.progress.seen(SCENE));

        h.game.playStory(SCENE, null, () -> after.add("again"));
        assertEquals(1, h.played.size(), "a seen cutscene does not play again");
        assertEquals(List.of("then", "again"), after);
    }

    @Test
    void skippedCutsceneContinuesTheStory() throws Exception {
        Harness h = new Harness();
        List<String> after = new ArrayList<>();
        h.game.playStory(SCENE, null, () -> after.add("then"));
        h.game.stageplayEnded(new Result("stageplay/knuckles-joins.stageplay", Outcome.SKIPPED, 40, ""));
        assertEquals(List.of("then"), after);
    }

    @Test
    void cutsceneThatCannotStartPlaysTheWrittenSceneThenContinues() throws Exception {
        Harness h = new Harness();
        List<String> after = new ArrayList<>();
        h.game.playStory(SCENE, null, () -> after.add("then"));
        h.game.stageplayEnded(new Result("stageplay/knuckles-joins.stageplay", Outcome.FAILED, 0,
                "Supply the s3k ROM to play stageplay/knuckles-joins.stageplay"));

        assertInstanceOf(StoryScreen.class, h.game.screen(), "the written scene is the fallback");
        assertTrue(after.isEmpty(), "the story continues after the written scene, not before it");
    }

    @Test
    void playersInOtherLanguagesGetTheTranslatedWrittenScene() throws Exception {
        for (String scene : Cutscenes.scenes().keySet()) {
            Harness h = new Harness();
            h.language = "pt-BR";
            h.game.playStory(scene, null, () -> { });
            assertTrue(h.played.isEmpty(), scene + " would play in English");
            assertInstanceOf(StoryScreen.class, h.game.screen(), scene);
        }
    }

    @Test
    void cutscenesCannotOverlapOrEndUnrequested() throws Exception {
        Harness h = new Harness();
        assertThrows(IllegalStateException.class,
                () -> h.game.stageplayEnded(new Result("stageplay/x.stageplay", Outcome.COMPLETED, 1, "")));
        h.game.playStory(SCENE, null, () -> { });
        assertThrows(IllegalStateException.class, () -> h.game.playCutscene("dez-clear", null, () -> { }));
    }

    @Test
    void chainedCutsceneCanStartFromTheEndOfThePreviousOne() throws Exception {
        Harness h = new Harness();
        List<String> after = new ArrayList<>();
        // The Death Egg clear scene hands straight to the ending cutscene, as Game.zoneCleared does.
        h.game.playStory("dez-clear", null, () -> h.game.playStory("ending", null, () -> after.add("credits")));
        h.game.stageplayEnded(new Result("stageplay/death-egg-escape.stageplay", Outcome.COMPLETED, 1210, ""));
        assertEquals(2, h.played.size());
        assertEquals("ending", h.game.cutscenePlaying());
        h.game.stageplayEnded(new Result("stageplay/beach-reunion.stageplay", Outcome.COMPLETED, 1192, ""));
        assertEquals(List.of("credits"), after);
    }

    @Test
    void everyCutsceneShipsAndKeepsItsWrittenSceneAsTheFallback() throws Exception {
        Story story = new Story(resource("/text/story.txt"));
        for (var scene : Cutscenes.scenes().entrySet()) {
            assertTrue(story.has(scene.getKey()), scene.getKey() + " needs its written scene");
            assertNotNull(CutsceneFlowTest.class.getResource("/" + scene.getValue()), scene.getValue() + " ships");
        }
    }

    private record Played(StageplayCutscene cutscene, boolean skippable) { }

    private static byte[] resource(String name) throws Exception {
        try (var in = CutsceneFlowTest.class.getResourceAsStream(name)) {
            return Objects.requireNonNull(in, name).readAllBytes();
        }
    }

    /** A game whose scene context records cutscene requests; every cutscene handle is null (never played). */
    private static final class Harness {
        final Storage storage = new Storage();
        final List<Played> played = new ArrayList<>();
        final Game game;
        String language = "en";

        Harness() throws Exception {
            SceneArt art = (SceneArt) Proxy.newProxyInstance(SceneArt.class.getClassLoader(),
                    new Class<?>[] {SceneArt.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "availableGames" -> List.of();
                        case "rom" -> null;
                        default -> throw new AssertionError(method.getName());
                    });
            ModMessages messages = new ModMessages() {
                public String text(String id) { return id; }
                public String text(String id, Map<String, ?> args) { return id; }
                public String languageTag() { return language; }
            };
            SceneContext context = (SceneContext) Proxy.newProxyInstance(SceneContext.class.getClassLoader(),
                    new Class<?>[] {SceneContext.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "art" -> art;
                        case "storage" -> storage;
                        case "messages" -> messages;
                        case "mouse" -> SceneMouse.none();
                        case "input" -> LogicalInputSnapshot.neutral();
                        case "width" -> 400;
                        case "height" -> 224;
                        case "ownerModId" -> "three-islands";
                        case "keyPressed", "keyDown", "buttonPressed", "buttonDown", "buttonRepeated" -> false;
                        case "playStageplay" -> { played.add(new Played((StageplayCutscene) args[0], (Boolean) args[1])); yield null; }
                        default -> throw new AssertionError(method.getName());
                    });
            Map<String, StageplayCutscene> handles = new HashMap<>();
            for (String scene : Cutscenes.scenes().keySet()) handles.put(scene, null);
            game = new Game(context, resource("/text/font.txt"), resource("/text/story.txt"), new Cutscenes(handles));
        }
    }

    private static final class Storage implements SceneStorage {
        final Map<String, String> files = new HashMap<>();
        public Optional<String> read(String name) { return Optional.ofNullable(files.get(name)); }
        public boolean write(String name, String text) { files.put(name, text); return true; }
        public boolean delete(String name) { return files.remove(name) != null; }
        public List<String> list() { return files.keySet().stream().sorted().toList(); }
        public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
        public boolean writeBytes(String name, byte[] bytes) { throw new AssertionError(); }
    }
}
