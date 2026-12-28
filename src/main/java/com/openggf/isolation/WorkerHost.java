package com.openggf.isolation;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomImageCatalogue;
import com.openggf.mods.ModDescriptor;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostGamepads;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PcmDevice;
import com.openggf.mods.code.IsolatedModLoader;
import com.openggf.mods.code.ModExecutionHost;
import com.openggf.platform.RuntimeMemory;
import com.openggf.platform.StorageLocations;
import com.openggf.platform.VorbisDecoder;
import com.openggf.platform.memory.NativePointers;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;
import java.util.Locale;

/** Worker composition root. No host paths, import, external processes or online services. */
public final class WorkerHost implements ModExecutionHost, RomImageCatalogue.Provider {
    private final WorkerPlatform platform;
    private final StorageLocations storage;
    private final WorkerPayload payload;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final WorkerAudio audio = new WorkerAudio();
    private SonicConfigurationService config;
    private WorkerWindow window;

    WorkerHost(WorkerPlatform platform, StorageLocations storage, WorkerPayload payload,
               DataInputStream input, DataOutputStream output) {
        this.platform = platform;
        this.storage = storage;
        this.payload = payload;
        this.input = input;
        this.output = output;
    }

    public void configure(SonicConfigurationService service) {
        config = service;
        payload.settings().apply(config);
        config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, payload.hub());
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        if (payload.primary() != null) {
            config.setConfigValue(SonicConfiguration.DEFAULT_ROM, payload.primary().name().toLowerCase(Locale.ROOT));
        }
    }

    /** The worker can suggest one of three layouts, never a binding or a permission. */
    public void observeControls(java.util.function.BooleanSupplier menu, java.util.function.BooleanSupplier rewind) {
        window.observeControls(menu, rewind);
    }

    /** The shared level that this process was started for was left or finished. */
    public void levelsOver() { window.over(); }

    public List<ModDescriptor> mods() { return payload.mods(); }
    @Override public RomImageCatalogue images() { return payload.catalogue(); }
    @Override public Role modRole() { return Role.WORKER; }
    @Override public IsolatedModLoader isolatedModLoader() {
        return platform instanceof IsolatedModLoader loader ? loader : null;
    }
    boolean saveRequested() { return window != null && window.saveRequested(); }

    @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        if (window != null || config == null) throw new IllegalStateException();
        window = new WorkerWindow(platform, events, input, output, audio, config, storage.saves());
        return window;
    }

    @Override public HostGamepads gamepads() {
        return () -> window == null ? List.of() : window.gamepads().pollDevices();
    }

    @Override public HostCapabilities capabilities() { return HostCapabilities.BASIC; }
    @Override public StorageLocations storage() { return storage; }
    @Override public PcmDevice openPcmDevice(boolean isolated) { return audio; }
    @Override public NativePointers nativePointers() { return platform.nativePointers(); }
    @Override public VorbisDecoder vorbisDecoder() { return platform.vorbisDecoder(); }
    @Override public RuntimeMemory runtimeMemory() { return platform.runtimeMemory(); }
    @Override public Thread virtualWorker(String name, Runnable task) { return platform.virtualWorker(name, task); }
}
