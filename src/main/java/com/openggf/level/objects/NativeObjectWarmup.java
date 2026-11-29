package com.openggf.level.objects;

import com.openggf.level.Level;

import java.util.List;
import java.util.function.Supplier;

/** Host-only preparation of stock factories. Creator factories run only under their normal dispatch. */
public interface NativeObjectWarmup {
    void warmNativeObjects(Level level);

    static void warm(ObjectRegistry registry, Level level) {
        if (registry instanceof NativeObjectWarmup warmup
                && warmup.getClass().getClassLoader() == NativeObjectWarmup.class.getClassLoader()) {
            warmup.warmNativeObjects(level);
        }
    }

    /** Metadata for registrations assembled by a fragment outside its owning registry. */
    record Declaration(Supplier<List<Class<? extends ObjectInstance>>> types, ObjectFactory factory)
            implements ObjectFactory {
        @Override
        public ObjectInstance create(ObjectSpawn spawn, ObjectRegistry registry) {
            return factory.create(spawn, registry);
        }
    }
}
