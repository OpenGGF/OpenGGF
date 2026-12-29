package com.openggf.game.internal;

import com.openggf.game.GameModule;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSpriteTableBuildProfile {
    @Test
    void nestedHostsInheritTheNativeSpriteTableProfile() {
        assertInherited(new Sonic1GameModule());
        assertInherited(new Sonic2GameModule());
        assertInherited(new Sonic3kGameModule());
        assertInherited(new SonicCdGameModule());
    }

    @Test
    void patchServiceTakesPrecedenceOverTheNativeProfile() {
        var service = new Sonic2GameModule();
        var patch = new DelegatingGameModule(new Sonic1GameModule(), "override") {
            @Override public <T> T getGameService(Class<T> type) {
                return type == SpriteTableBuildProfile.class ? type.cast(service) : super.getGameService(type);
            }
        };
        assertSame(service, SpriteTableBuildProfile.forModule(patch));
        var outer = new DelegatingGameModule(patch, "outer") {};
        assertSame(service, SpriteTableBuildProfile.forModule(outer));
    }

    @Test
    void scatteredRingPriorityUnderStackedPatchesAvoidsPerReadLineageAllocation() {
        var nativeModule = new Sonic1GameModule();
        GameModule host = nativeModule;
        for (int depth = 1; depth <= 16; depth++) {
            host = new DelegatingGameModule(host, "patch-" + depth) {};
            if (depth != 2 && depth != 16) continue;
            var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            for (int i = 0; i < 1_000; i++) SpriteTableBuildProfile.forModule(host);
            long before = threads.getCurrentThreadAllocatedBytes();
            int matched = 0;
            for (int i = 0; i < 100; i++) {
                if (SpriteTableBuildProfile.forModule(host) == nativeModule) matched++;
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertEquals(100, matched);
            assertTrue(allocated < 4096, "depth " + depth + " allocated " + allocated + " bytes");
        }
        var deeper = new DelegatingGameModule(host, "overflow") {};
        assertSame(nativeModule, SpriteTableBuildProfile.forModule(deeper));
    }

    @Test
    void aProxyAdvertisingTheProfileIsNotItselfANativeRoot() {
        var proxy = (GameModule) Proxy.newProxyInstance(GameModule.class.getClassLoader(),
                new Class<?>[]{GameModule.class, SpriteTableBuildProfile.class},
                (instance, method, args) -> null);
        var patch = new DelegatingGameModule(proxy, "projection") {};
        assertNull(SpriteTableBuildProfile.forModule(patch));
    }

    private static void assertInherited(GameModule nativeModule) {
        var wrapped = new DelegatingGameModule(nativeModule, "inner") {};
        assertSame(nativeModule, SpriteTableBuildProfile.forModule(wrapped));
        var host = new DelegatingGameModule(wrapped, "outer") {};
        assertSame(nativeModule, SpriteTableBuildProfile.forModule(host), nativeModule.getIdentifier());
    }
}
