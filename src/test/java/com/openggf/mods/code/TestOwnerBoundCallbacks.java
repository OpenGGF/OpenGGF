package com.openggf.mods.code;

import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.runtime.OwnerBoundCallbacks;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class TestOwnerBoundCallbacks {
    public interface Factory { Callback create(int index); }
    public interface Callback { String currentOwner(); }

    @Test void sharedFactoryMetadataKeepsCallbackIdentityAndOwnerLocalToEachRegistration() {
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                ignored -> new ModStateSaveResult.Saved(), ignored -> { });
        Callback shared = OwnerCallbackScope::current;
        Factory factory = ignored -> shared;
        var first = new OwnerBoundCallbacks("first", boundary, 2, Map.of()).bind(Factory.class, factory);
        var second = new OwnerBoundCallbacks("second", boundary, 2, Map.of()).bind(Factory.class, factory);
        Callback firstCallback = first.create(1);
        Callback secondCallback = second.create(1);
        assertSame(firstCallback, first.create(2));
        assertNotSame(firstCallback, secondCallback);
        assertEquals("first", firstCallback.currentOwner());
        assertEquals("second", secondCallback.currentOwner());
        assertNull(OwnerCallbackScope.current());
    }
}
