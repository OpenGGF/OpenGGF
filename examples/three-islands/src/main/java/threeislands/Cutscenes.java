package threeislands;

import com.openggf.mods.code.ModContext;
import com.openggf.stageplay.StageplayCutscene;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The story scenes that are performed as Stageplay cutscenes instead of written dialogue. Each one is
 * keyed by the story scene it replaces, so {@link Game#playStory} keeps deciding when it plays and
 * what follows; the written scene in {@code story.txt} plays instead when a cutscene cannot start (for
 * example without the ROM its stage needs) and in every language but English, which is all they speak.
 */
public final class Cutscenes {
    private final Map<String, StageplayCutscene> byScene;

    /** Cutscenes by story scene id. Values may be null in tests that never reach the engine. */
    public Cutscenes(Map<String, StageplayCutscene> byScene) {
        this.byScene = new HashMap<>(byScene);
    }

    /** No cutscenes: every story scene plays as written dialogue. */
    public static Cutscenes none() {
        return new Cutscenes(Map.of());
    }

    /** Reads every cutscene in {@link #scenes()}. Call only from {@code GgfMod.register}. */
    public static Cutscenes load(ModContext context) {
        Map<String, StageplayCutscene> loaded = new HashMap<>();
        for (var scene : scenes().entrySet()) {
            try {
                loaded.put(scene.getKey(), StageplayCutscene.load(context, scene.getValue()));
            } catch (IOException e) {
                throw new IllegalStateException("Three Islands is missing its cutscene " + scene.getValue(), e);
            }
        }
        return new Cutscenes(loaded);
    }

    public boolean has(String scene) {
        return byScene.containsKey(scene);
    }

    public StageplayCutscene get(String scene) {
        if (!has(scene)) throw new IllegalArgumentException("No cutscene performs " + scene);
        return byScene.get(scene);
    }

    /** Story scene id to the compiled cutscene that performs it, in story order. */
    public static Map<String, String> scenes() {
        Map<String, String> scenes = new LinkedHashMap<>();
        scenes.put("west-arrive", "stageplay/tails-joins.stageplay");
        scenes.put("aiz-boss", "stageplay/knuckles-confront.stageplay");
        scenes.put("aiz-clear", "stageplay/knuckles-joins.stageplay");
        scenes.put("dez-boss", "stageplay/eggman-warning.stageplay");
        scenes.put("dez-clear", "stageplay/death-egg-escape.stageplay");
        scenes.put("ending", "stageplay/beach-reunion.stageplay");
        return java.util.Collections.unmodifiableMap(scenes);
    }
}
