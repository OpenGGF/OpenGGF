package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomManager;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.StorageLocations;
import org.graalvm.nativeimage.IsolateThread;
import org.graalvm.nativeimage.c.function.CEntryPoint;
import org.graalvm.nativeimage.c.type.CCharPointer;
import org.graalvm.nativeimage.c.type.CTypeConversion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** #1333. Start the headless engine in a fresh, empty app container on the JVM and in one isolate. */
public final class EngineStartup {
    private EngineStartup() {}

    public static void main(String[] args) throws Exception {
        check(Path.of(args[0]));
    }

    @CEntryPoint(name = "openggf_startup")
    public static int start(IsolateThread thread, CCharPointer temporaryDirectory) {
        try {
            check(Path.of(CTypeConversion.utf8ToJavaString(temporaryDirectory)));
            return 0;
        } catch (Throwable failure) {
            failure.printStackTrace();
            return 1;
        }
    }

    private static void check(Path directory) throws Exception {
        Path root = Files.createTempDirectory(directory, "engine-");
        PlatformRuntime.install(new ProbeHost(StorageLocations.rootedAt(root)));
        try {
            EngineContext services = EngineContext.fromLegacySingletonsForBootstrap();
            var config = services.configuration();
            config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.DEFAULT_ROM, "s2");
            config.setSessionOverride(SonicConfiguration.SONIC_2_ROM, "absent.gen");
            try (var boot = ArtFeasibilityProbe.openHeadless(services)) {
                boot.installAudioBackend();
                if (EngineServices.current() != services || !services.graphics().isHeadlessMode()
                        || !boot.hasInstalledNullAudioBackend()) {
                    throw new IllegalStateException("Headless services did not start");
                }
                checkEmptyCatalogue(services.roms());
                var message = UiMessages.forLanguage("en").text("menu.mods.discover.rom_missing",
                        Map.of("game", "probe"));
                if (!message.contains("probe")) throw new IllegalStateException("Missing catalogue text");
                ArtFeasibilityProbe.checkPersistence(root);
            }
        } finally {
            PlatformRuntime.clear();
        }
        System.out.println("PASS engine startup, empty media catalogue, UI text, settings, save and shutdown");
    }

    private static void checkEmptyCatalogue(RomManager roms) throws IOException {
        if (!roms.catalogue().images().isEmpty()) throw new IllegalStateException("Unexpected media");
        try {
            roms.getRom();
            throw new IllegalStateException("Unexpected cartridge");
        } catch (IOException missing) {
            if (!RomManager.isConfiguredRomMissing(missing) || roms.isRomAvailable()) throw missing;
        }
    }

    private record ProbeHost(StorageLocations storage) implements PlatformHost {
        @Override public HostCapabilities capabilities() { return HostCapabilities.BASIC; }

        @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
            throw new IllegalStateException("Unexpected window");
        }

        @Override public PcmDevice openPcmDevice(boolean isolated) {
            throw new IllegalStateException("Unexpected audio device");
        }
    }
}
