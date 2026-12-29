package com.openggf.game.internal;

import com.openggf.game.GameModule;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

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
