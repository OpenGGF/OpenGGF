package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneMouse;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/**
 * Builds {@link SceneMouse} values for the host. The API type keeps its constructor private so
 * that only the engine makes mice (mods read them, or use {@code SceneMouse.none()}); this is the
 * engine's one route to it, resolved once. Engine-internal.
 */
final class SceneMouses {
    private static final MethodHandle CONSTRUCTOR;

    static {
        try {
            var constructor = SceneMouse.class.getDeclaredConstructor(int.class, int.class,
                    boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, boolean.class,
                    boolean.class, boolean.class, int.class, boolean.class);
            // Override access only for this constructor in our own engine. No private Lookup escapes.
            if (SceneMouse.class.getClassLoader() != SceneMouses.class.getClassLoader()
                    || !java.lang.reflect.Modifier.isPrivate(constructor.getModifiers())) {
                throw new IllegalAccessException("SceneMouse constructor must be private and engine-owned");
            }
            constructor.setAccessible(true);
            CONSTRUCTOR = MethodHandles.lookup().unreflectConstructor(constructor);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private SceneMouses() {
    }

    static SceneMouse create(int x, int y, boolean inside, boolean moved, boolean leftDown, boolean leftPressed,
            boolean leftReleased, boolean rightDown, boolean rightPressed, boolean rightReleased, int wheel,
            boolean lastInputWasMouse) {
        try {
            return (SceneMouse) CONSTRUCTOR.invokeExact(x, y, inside, moved, leftDown, leftPressed, leftReleased,
                    rightDown, rightPressed, rightReleased, wheel, lastInputWasMouse);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
