package com.openggf.game.soniccd.objects.qqz;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.Sonic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Destructive rewind of Kumo Kumo's web (object $23 subtype $FF, R51A/B), made at runtime by the spider. A spawn-only
 * rebuild through the stage registry would make a second Kumo Kumo, losing the catch: the restored web must keep
 * holding the player in place and still release on the captured timer.
 */
class TestQqzKumoWebRewind {

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void caughtPlayerStaysTrappedAndIsReleasedOnTimeAfterRepeatedRewind() {
        Harness h = createHarness(List.of());
        Sonic player = new Sonic("sonic", (short) 0x320, (short) 0x180);
        h.camera.setFocusedSprite(player);
        h.camera.setX((short) 0x280);
        h.camera.setY((short) 0x100);
        h.objects.reset(h.camera.getX());
        h.objects.addDynamicObject(new ObjKumoWeb(0x300, 0x180, 0, 0x2345, 0x30000));
        h.step(1, player);
        ObjKumoWeb web = activeSingle(h.objects, ObjKumoWeb.class);
        assertEquals(0x303, web.getX(), "a free web flies at $30000");
        web.onTouchResponse(player, null, 0);
        h.step(2, player);
        h.step(3, player);

        var saved = h.rewind.capture();
        List<String> expected = runCatch(h, player);
        assertEquals("released", expected.getLast());
        assertEquals(0x76, expected.size(), "$75 more held frames after the capture, then release: " + expected.size());

        for (int round = 0; round < 3; round++) {
            h.rewind.restore(saved);
            ObjKumoWeb restored = activeSingle(h.objects, ObjKumoWeb.class);
            assertNotSame(web, restored);
            assertEquals(web.getSlotIndex(), restored.getSlotIndex());
            assertEquals(0, active(h.objects, ObjKumoKumo.class).size(), "rewind must not rebuild the web as a spider");
            assertEquals(expected, runCatch(h, player), "round " + round);
        }
    }

    /** Each frame the player tries to run off; the web pins it to its own position and zeroes its speeds. */
    private static List<String> runCatch(Harness h, Sonic player) {
        List<String> out = new ArrayList<>();
        int px = 0x320;
        for (int f = 0; f < 0x100; f++) {
            px += 1;
            player.setCentreX((short) px);
            player.setCentreY((short) 0x180);
            player.setXSpeed((short) 0x400);
            player.setGSpeed((short) 0x400);
            h.step(10 + f, player);
            List<ObjKumoWeb> webs = active(h.objects, ObjKumoWeb.class);
            if (webs.isEmpty()) {
                assertEquals(0x400, player.getXSpeed(), "a released player keeps its speed");
                out.add("released");
                return out;
            }
            ObjKumoWeb w = webs.getFirst();
            out.add(Integer.toHexString(w.getX()) + "," + Integer.toHexString(w.getY())
                    + ":x" + player.getXSpeed() + ":g" + player.getGSpeed());
            assertEquals(px, w.getX(), "the web holds the player's position");
            assertEquals(0, player.getXSpeed());
            assertEquals(0, player.getGSpeed());
        }
        fail("the web never released the player");
        return out;
    }

    private static <T extends AbstractObjectInstance> T activeSingle(ObjectManager objects, Class<T> cls) {
        List<T> found = active(objects, cls);
        assertEquals(1, found.size(), () -> "expected 1 " + cls.getSimpleName() + ", active=" + objects.getActiveObjects());
        return found.getFirst();
    }

    private static <T extends AbstractObjectInstance> List<T> active(ObjectManager objects, Class<T> cls) {
        return objects.getActiveObjects().stream()
                .filter(cls::isInstance)
                .map(cls::cast)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .toList();
    }

    private record Harness(Camera camera, ObjectManager objects, RewindRegistry rewind) {
        void step(int frameCounter, PlayableEntity player) {
            objects.update(camera.getX(), player, List.of(), frameCounter, false);
            for (ObjectInstance obj : objects.getActiveObjects()) {
                if (obj instanceof AbstractObjectInstance live && !live.isDestroyed()) {
                    live.refreshPostCameraRenderState();
                }
            }
        }
    }

    /** The stage registry's view of $23: Kumo Kumo itself. */
    private static ObjectInstance stageRegistry(ObjectSpawn spawn) {
        return spawn.objectId() == 0x23 ? new ObjKumoKumo(spawn) : null;
    }

    private static Harness createHarness(List<ObjectSpawn> spawns) {
        Function<ObjectSpawn, ObjectInstance> factory = TestQqzKumoWebRewind::stageRegistry;
        Camera camera = new Camera(SonicConfigurationService.createStandalone());
        SonicCdGameModule module = new SonicCdGameModule();
        DefaultSolidExecutionRegistry solid = new DefaultSolidExecutionRegistry();
        AtomicReference<ObjectManager> objectsRef = new AtomicReference<>();
        ObjectServices services = (ObjectServices) Proxy.newProxyInstance(
                ObjectServices.class.getClassLoader(),
                new Class<?>[]{ObjectServices.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "objectManager" -> objectsRef.get();
                    case "camera" -> camera;
                    case "gameModule" -> module;
                    case "solidExecution" -> solid.currentObject();
                    case "solidExecutionRegistry" -> solid;
                    case "sidekicks" -> List.of();
                    case "toString" -> "QqzKumoWebRewindTestServices";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> defaultReturn(method.getReturnType());
                });
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn spawn) { return factory.apply(spawn); }
            @Override public void reportCoverage(List<ObjectSpawn> all) { }
            @Override public String getPrimaryName(int objectId) { return Integer.toHexString(objectId); }
        };
        ObjectManager objects = new ObjectManager(spawns, registry, 0, null, null, null, camera, services);
        objectsRef.set(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        RewindRegistry rewind = new RewindRegistry();
        rewind.register(objects.rewindSnapshottable());
        return new Harness(camera, objects, rewind);
    }

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == char.class) return '\0';
        return null;
    }
}
