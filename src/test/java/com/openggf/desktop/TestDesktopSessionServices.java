package com.openggf.desktop;

import com.openggf.isolation.SessionInput;
import com.openggf.isolation.SessionKeyboard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class TestDesktopSessionServices {
    @Test @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void packageSearchSettingsDoNotAuthorizeASupervisor(@TempDir Path root) throws Exception {
        var dir = Files.createDirectories(root.resolve("isolation"));
        Files.createDirectories(dir.resolve("runtime/lib"));
        Files.createFile(dir.resolve("runtime/lib/openggf-worker.jar"));
        assertNull(DesktopSessionLauncher.at(root));
        var expected = DesktopSessionLauncher.installed();
        String previous = System.setProperty("openggf.installDir", root.toString());
        try {
            String suffix = System.getProperty("os.name").startsWith("Windows") ? ".exe" : "";
            Files.createFile(dir.resolve("openggf-isolate" + suffix)).toFile().setExecutable(true);
            assertEquals(expected == null, DesktopSessionLauncher.installed() == null);
        } finally {
            if (previous == null) System.clearProperty("openggf.installDir");
            else System.setProperty("openggf.installDir", previous);
        }
    }

    @Test @Timeout(12) @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void onlyAPairedConsentingPeerCanSupplyTheSecondController() throws Exception {
        String previous = System.setProperty("openggf.modPairAddress", "127.0.0.1");
        try (var host = new DesktopPairing(); var guest = new DesktopPairing()) {
            var profile = "ba".repeat(32);
            var invite = host.invite(profile);
            assertThrows(IOException.class, () -> guest.inspect("ff".repeat(32), invite));
            assertTrue(guest.inspect(profile, invite).startsWith("127.0.0.1:"));
            var connecting = CompletableFuture.runAsync(() -> {
                try { guest.connect(); }
                catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
            });
            await(() -> host.pendingRequestId() != null);
            String request = host.pendingRequestId();
            assertFalse(host.accept("expired-request"));
            assertEquals(request, host.pendingRequestId());
            assertFalse(host.connected());
            assertEquals(0, host.sample(SessionInput.NONE).second());
            assertTrue(host.accept(request));
            assertFalse(host.accept(request));
            connecting.get(3, TimeUnit.SECONDS);
            await(() -> host.connected() && guest.connected());
            var one = new SessionInput(16, 0, false, false, -1, -1, false, 0);
            var two = new SessionInput(32, 0, true, true, true, 45, 35, true, 3, new SessionKeyboard(0, "a"));
            guest.sample(two);
            await(() -> host.sample(one).second() == 32 && guest.sample(two).first() == 16);
            assertEquals(new SessionInput(16, 32, false, false, -1, -1, false, 0), host.sample(one));
            var local = guest.sample(two);
            assertTrue(local.details());
            assertEquals(new SessionKeyboard(0, ""), local.typing());
        } finally {
            if (previous == null) System.clearProperty("openggf.modPairAddress");
            else System.setProperty("openggf.modPairAddress", previous);
        }
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(10);
        }
        fail("Controller exchange timed out");
    }
}
