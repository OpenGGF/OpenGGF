package com.openggf.game.sonic3k.objects;

/** Seeds native rider state and steps individual routines without production test hooks. */
public final class RiderTestAccess {
    private RiderTestAccess() {}

    private static java.lang.reflect.Field field(Object owner, String name) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    public static Object get(Object owner, String name) throws Exception {
        return field(owner, name).get(owner);
    }

    public static void set(Object owner, String name, Object value) throws Exception {
        field(owner, name).set(owner, value);
    }

    public static Object call(Object owner, String name, Object... args) throws Exception {
        for (var method : owner.getClass().getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                method.setAccessible(true);
                return method.invoke(owner, args);
            }
        }
        throw new NoSuchMethodException(name);
    }
}
