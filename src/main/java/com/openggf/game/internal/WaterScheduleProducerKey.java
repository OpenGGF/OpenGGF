package com.openggf.game.internal;

/**
 * Engine-only capability proving that a water schedule selection call comes
 * from the actual level water producer. The single key is handed out once,
 * after one caller check, to that producer's static initializer; per-frame
 * selection calls then compare identity instead of walking the stack.
 */
public final class WaterScheduleProducerKey {
    private static final WaterScheduleProducerKey KEY = new WaterScheduleProducerKey();

    private WaterScheduleProducerKey() { }

    /** Hands the key to the actual engine water producer; every other caller is rejected. */
    public static WaterScheduleProducerKey claim() {
        if (!isWaterProducer(com.openggf.util.EngineCallerAccess.callerOutside(WaterScheduleProducerKey.class)))
            throw new SecurityException("Water selection belongs to its actual engine producer");
        return KEY;
    }

    /** True only for the single key held by the engine water producer. */
    public static boolean isProducerKey(Object key) {
        return key == KEY;
    }

    /** The producer is package-private, so compare its exact loaded engine identity by loader/name. */
    public static boolean isWaterProducer(Class<?> caller) {
        return caller.getClassLoader() == WaterScheduleProducerKey.class.getClassLoader()
                && caller.getName().equals("com.openggf.level.LevelWaterCoordinator");
    }
}
