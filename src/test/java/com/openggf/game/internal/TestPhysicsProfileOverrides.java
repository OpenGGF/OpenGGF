package com.openggf.game.internal;

import com.openggf.game.PhysicsProfile;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kPhysicsProvider;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestPhysicsProfileOverrides {
    @Test void transformsComposeAndPreserveNativePhysicsInputs() {
        var nativeProvider = new Sonic3kPhysicsProvider() {
            @Override public PhysicsProfile getInitProfile(String character) {
                return character.equals("sonic") ? PhysicsProfile.SONIC_3K_SONIC_INIT : null;
            }
        };
        var stock = new Sonic3kGameModule() {
            @Override public PhysicsProvider getPhysicsProvider() { return nativeProvider; }
        };
        var provider = stock.getPhysicsProvider()
                .transform("sonic"::equals, profile -> profile.withMax(0x800))
                .transform("sonic"::equals, profile -> profile.withMax(profile.max() + 0x100));
        var module = new DelegatingGameModule(stock, "movement:speed") {
            @Override public PhysicsProvider getPhysicsProvider() { return provider; }
        };
        assertEquals(0x900, provider.getProfile("sonic").max());
        assertEquals(0x900, provider.getInitProfile("sonic").max());
        assertEquals(stock.getPhysicsProvider().getProfile("tails"), provider.getProfile("tails"));
        assertEquals(stock.getPhysicsProvider().getInitProfile("tails"), provider.getInitProfile("tails"));
        assertEquals(stock.getPhysicsProvider().getModifiers(), provider.getModifiers());
        assertSame(nativeProvider, PhysicsProfileOverrides.nativeSource(provider));
        assertSame(stock.getPolicies(), module.getPolicies());

        TestEnvironment.configureGameModuleFixture(module);
        try {
            Sonic player = new Sonic("sonic", (short) 0, (short) 0);
            assertEquals(0x900, player.getPhysicsProfile().max());
        } finally {
            TestEnvironment.resetAll();
        }
    }
}
