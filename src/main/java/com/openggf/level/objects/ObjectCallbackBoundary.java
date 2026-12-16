package com.openggf.level.objects;

import java.util.function.Supplier;

/** Engine-owned boundary contract for creator object callbacks. */
public interface ObjectCallbackBoundary {
    <T> T call(String owner, Supplier<T> callback);

    /** A missing registration and a verified stock creation have different inheritance rules. */
    interface FactoryOrigins {
        // A creation with no creator denotes a stock object. Only a missing creation inherits.
        interface Creation {
            String owner();
        }

        Creation takeCreation(ObjectInstance instance);
    }
}
