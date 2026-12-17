package com.openggf.game.soniccd.objects.ttz;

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
 * Destructive rewind of Tidal Tempest's runtime-made hazards and prizes: the shooter's missile (R42A), the
 * Amenbo's bullet (R41A) and the prize switch's ring and points sprites. Each is the parent's object ID with a
 * runtime subtype, so a spawn-only rebuild through the stage registry would make a second cannon or Amenbo
 * (or nothing, for the unregistered prize IDs) instead of the moving hazard or payout.
 */
class TestTtzHazardAndPrizeRewind {

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void shooterMissileKeepsPushingThePlayerAfterRepeatedRewind() {
        Harness h = createHarness(List.of(new ObjectSpawn(0x300, 0x180, 0x42, 0, 0, false, 0x180)));
        Sonic player = new Sonic("sonic", (short) 0x200, (short) 0x180);
        h.camera.setFocusedSprite(player);
        h.camera.setX((short) 0x280);
        h.camera.setY((short) 0x100);
        h.objects.reset(h.camera.getX());
        h.step(1, player);
        h.step(2, player);
        ObjShooterMissile missile = activeSingle(h.objects, ObjShooterMissile.class);

        var saved = h.rewind.capture();
        List<String> expected = runMissileIntoPlayer(h, player, 3);
        assertTrue(expected.stream().allMatch(s -> s.endsWith("g-768")),
                "the missile sets ground speed to its velocity >> 8 (-$300): " + expected);

        for (int round = 0; round < 3; round++) {
            h.rewind.restore(saved);
            ObjShooterMissile restored = activeSingle(h.objects, ObjShooterMissile.class);
            assertNotSame(missile, restored);
            assertEquals(missile.getSlotIndex(), restored.getSlotIndex());
            assertEquals(1, active(h.objects, ObjShooter.class).size(), "rewind must not rebuild the missile as a cannon");
            assertEquals(expected, runMissileIntoPlayer(h, player, 3), "round " + round);
        }
    }

    @Test
    void amenboBulletKeepsFlightAndHarmAfterRepeatedRewind() {
        Harness h = createHarness(List.of());
        Sonic player = new Sonic("sonic", (short) 0x200, (short) 0x180);
        h.camera.setFocusedSprite(player);
        h.camera.setX((short) 0x280);
        h.camera.setY((short) 0x100);
        h.objects.reset(h.camera.getX());
        h.objects.addDynamicObject(new ObjAmenboBullet(0x300, 0x180, 0x20000, 1, 4, 0x2345, TtzObjectArt.AMENBO2));
        h.step(1, player);

        var saved = h.rewind.capture();
        List<String> expected = runBullet(h, player, 4);
        assertEquals(List.of("304,180,b2", "306,180,b2", "308,180,b2", "30a,180,b2"),
                expected.stream().map(s -> s.substring(s.indexOf(':') + 1)).toList());

        for (int round = 0; round < 3; round++) {
            h.rewind.restore(saved);
            assertEquals(0, active(h.objects, ObjAmenbo.class).size(), "rewind must not rebuild the bullet as an Amenbo");
            assertEquals(expected, runBullet(h, player, 4), "round " + round);
        }
    }

    @Test
    void prizeRingAndPointsSurviveRepeatedRewindAndStillPayOut() {
        Harness h = createHarness(List.of());
        RingCountingSonic player = new RingCountingSonic();
        h.camera.setFocusedSprite(player);
        h.camera.setX((short) 0x280);
        h.camera.setY((short) 0x100);
        h.objects.reset(h.camera.getX());
        // The ring deletes itself below bottom_bound + $E0; the harness camera keeps a zero bottom bound.
        h.objects.addDynamicObject(new ObjRingPrize(new ObjectSpawn(0x300, 0x60, 0x40, 0, 0, false, 0)));
        h.objects.addDynamicObject(new ObjPointsPrize(new ObjectSpawn(0x310, 0x60, 0x41, 0, 0, false, 0)));
        h.step(1, player);
        h.step(2, player);

        var saved = h.rewind.capture();
        List<String> expected = runPrizes(h, player);
        assertEquals(1, player.rings, "touching the falling ring collects one ring");

        for (int round = 0; round < 3; round++) {
            h.rewind.restore(saved);
            assertEquals(1, active(h.objects, ObjRingPrize.class).size(), "round " + round);
            assertEquals(1, active(h.objects, ObjPointsPrize.class).size(), "round " + round);
            player.rings = 0;
            assertEquals(expected, runPrizes(h, player), "round " + round);
            assertEquals(1, player.rings, "a restored ring prize still pays out, round " + round);
        }
    }

    private static List<String> runMissileIntoPlayer(Harness h, Sonic player, int frames) {
        List<String> out = new ArrayList<>();
        for (int f = 0; f < frames; f++) {
            ObjShooterMissile m = activeSingle(h.objects, ObjShooterMissile.class);
            player.setCentreX((short) (m.getX() - 6));
            player.setCentreY((short) m.getY());
            player.setGSpeed((short) 0);
            h.step(10 + f, player);
            ObjShooterMissile after = activeSingle(h.objects, ObjShooterMissile.class);
            out.add(after.getSlotIndex() + ":" + Integer.toHexString(after.getX()) + "," + Integer.toHexString(after.getY())
                    + ":p" + after.getPriorityBucket() + ":g" + player.getGSpeed());
        }
        return out;
    }

    private static List<String> runBullet(Harness h, Sonic player, int frames) {
        List<String> out = new ArrayList<>();
        for (int f = 0; f < frames; f++) {
            h.step(10 + f, player);
            ObjAmenboBullet b = activeSingle(h.objects, ObjAmenboBullet.class);
            out.add(b.getSlotIndex() + ":" + Integer.toHexString(b.getX()) + "," + Integer.toHexString(b.getY())
                    + "," + Integer.toHexString(b.getCollisionFlags()));
        }
        return out;
    }

    private static List<String> runPrizes(Harness h, RingCountingSonic player) {
        List<String> out = new ArrayList<>();
        for (int f = 0; f < 3; f++) {
            h.step(10 + f, player);
            out.add(describe(h.objects));
        }
        activeSingle(h.objects, ObjRingPrize.class).onTouchResponse(player, null, 0);
        h.step(13, player);
        out.add(describe(h.objects));
        h.step(14, player);
        out.add(describe(h.objects));
        return out;
    }

    private static String describe(ObjectManager objects) {
        StringBuilder sb = new StringBuilder();
        for (AbstractObjectInstance o : active(objects, AbstractObjectInstance.class)) {
            sb.append(o.getClass().getSimpleName()).append('@').append(o.getSlotIndex()).append(':')
                    .append(Integer.toHexString(o.getX())).append(',').append(Integer.toHexString(o.getY()));
            if (o instanceof ObjRingPrize ring) sb.append(",c").append(Integer.toHexString(ring.getCollisionFlags()));
            sb.append(' ');
        }
        return sb.toString().trim();
    }

    private static final class RingCountingSonic extends Sonic {
        int rings;

        RingCountingSonic() {
            super("sonic", (short) 0x300, (short) 0x70);
        }

        @Override
        public void addRings(int delta) {
            rings += delta;
        }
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

    /** The stage registry's view of these IDs: $42 is the shooter, $2C the Amenbo, $40/$41 unregistered. */
    private static ObjectInstance stageRegistry(ObjectSpawn spawn) {
        return switch (spawn.objectId()) {
            case 0x42 -> new ObjShooter(spawn);
            case 0x2C -> new ObjAmenbo(spawn);
            default -> null;
        };
    }

    private static Harness createHarness(List<ObjectSpawn> spawns) {
        Function<ObjectSpawn, ObjectInstance> factory = TestTtzHazardAndPrizeRewind::stageRegistry;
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
                    case "toString" -> "TtzHazardRewindTestServices";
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
