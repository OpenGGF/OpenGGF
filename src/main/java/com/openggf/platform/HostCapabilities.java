package com.openggf.platform;

/** Optional host services used to admit features in the live runtime. */
public record HostCapabilities(boolean externalProcesses, boolean discord, boolean editors,
                               boolean codeMods, boolean shaderDownloads, boolean multiplayer,
                               boolean touch) {
    public static final HostCapabilities DESKTOP = new HostCapabilities(true, true, true, true, true, true, false);
    public static final HostCapabilities BASIC = new HostCapabilities(false, false, false, false, false, false, false);
}
