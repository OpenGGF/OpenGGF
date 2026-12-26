package com.openggf;

import com.openggf.desktop.DesktopHost;
import com.openggf.mods.DevelopmentModSource;
import com.openggf.mods.code.ModExecutionHost;
import com.openggf.platform.PlatformRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestIsolatedPlayerPolicy {
    /** 0.8's player is the default. The isolated player starts only from its developer entry point. */
    @Test
    void ordinaryPlayerKeepsTheReleasedModRules() {
        assertEquals(ModExecutionHost.Role.STANDARD, ModExecutionHost.ordinaryRole());
        for (var player : java.util.Arrays.asList(PlatformRuntime.desktopHost(), new DesktopHost(), null)) {
            assertFalse(ModSubsystem.isPlayer(player));
            for (var mode : ExternalContentMode.values()) {
                assertEquals(new ExternalContentPolicy(mode), ModSubsystem.livePolicy(player, mode));
            }
        }
    }

    @Test @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void isolatedPlayerIgnoresDevelopmentPropertyAndNeverDiscoversModsAtBoot(@TempDir Path root) {
        String previous = System.getProperty(DevelopmentModSource.PROPERTY);
        try {
            System.setProperty(DevelopmentModSource.PROPERTY, root.toAbsolutePath().toString());
            var player = DesktopHost.forIsolatedMods();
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
