package com.openggf.platform;

/** Optional host services used to admit features in the live runtime. */
public record HostCapabilities(boolean externalProcesses, boolean discord, boolean editors,
                               boolean codeMods, boolean shaderDownloads, boolean multiplayer,
                               boolean touch, boolean catalogueData) {
    public HostCapabilities(boolean externalProcesses, boolean discord, boolean editors,
                            boolean codeMods, boolean shaderDownloads, boolean multiplayer, boolean touch) {
        this(externalProcesses, discord, editors, codeMods, shaderDownloads, multiplayer, touch, codeMods);
    }
    public boolean modManager() { return codeMods || catalogueData; }

    public static final HostCapabilities DESKTOP = new HostCapabilities(true, true, true, true, true, true, false);
    public static final HostCapabilities BASIC = new HostCapabilities(false, false, false, false, false, false, false);
}
