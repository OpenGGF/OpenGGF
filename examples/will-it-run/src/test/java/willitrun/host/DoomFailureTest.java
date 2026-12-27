// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import com.openggf.mods.scene.SceneContext;
import org.junit.jupiter.api.Test;
import willitrun.game.Runs;

class DoomFailureTest {

    @Test void gameFailureStopsPlaybackBeforeDroppingTheApp() throws Exception {
        var app = Runs.app(Runs.wad(), new Runs.MemoryStore());
        var stops = new java.util.concurrent.atomic.AtomicInteger();
        app.doom().sound = proxy(willitrun.api.Sound.class, name -> {
            if (name.equals("stopMusic")) stops.incrementAndGet();
            return null;
        });
        var scene = new DoomScene(null, null, null);
        var field = DoomScene.class.getDeclaredField("app");
        field.setAccessible(true);
        field.set(scene, app);
        var messages = proxy(com.openggf.mods.ModMessages.class, name -> "error");
        SceneContext context = proxy(SceneContext.class, name -> messages);
        var fail = DoomScene.class.getDeclaredMethod("fail", SceneContext.class,
                String.class, WadFinder.Found.class, Exception.class);
        fail.setAccessible(true);
        fail.invoke(scene, context, "failed.game", new WadFinder.Found(java.nio.file.Path.of("test.wad"), "Test"),
                new IllegalArgumentException("invalid map"));
        assertEquals(1, stops.get());
    }

    private static <T> T proxy(Class<T> type, java.util.function.Function<String, Object> handler) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, call, args) -> handler.apply(call.getName())));
    }
}
