package com.openggf;

import com.openggf.mods.DevelopmentModSource;
import com.openggf.platform.PlatformRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestIsolatedPlayerPolicy {
    @Test @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void ordinaryPlayerIgnoresDevelopmentPropertyAndNeverDiscoversModsAtBoot(@TempDir Path root) {
        String previous = System.getProperty(DevelopmentModSource.PROPERTY);
        try {
            System.setProperty(DevelopmentModSource.PROPERTY, root.toAbsolutePath().toString());
            var player = PlatformRuntime.desktopHost();
            assertTrue(ModSubsystem.isPlayer(player));
            var policy = ModSubsystem.livePolicy(player, ExternalContentMode.NORMAL);
            assertFalse(policy.mayScanAtBoot());
            assertFalse(policy.mayImportMods());
            assertFalse(policy.mayUseInSession());
            ModSubsystem.installAtBoot(policy, () -> { throw new AssertionError("Discovery in player"); });
            assertTrue(ModSubsystem.current().trustedCodeOwners().isEmpty());
        } finally {
            ModSubsystem.clearProcess();
            if (previous == null) System.clearProperty(DevelopmentModSource.PROPERTY);
            else System.setProperty(DevelopmentModSource.PROPERTY, previous);
        }
    }
}
