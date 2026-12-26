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
        var course = new Course(null, assets, new Stagehand(), null);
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
}
