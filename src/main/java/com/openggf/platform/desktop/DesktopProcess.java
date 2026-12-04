package com.openggf.platform.desktop;

/** Process information for desktop-only integrations. */
public final class DesktopProcess {
    private DesktopProcess() { }

    public static String command() {
        return ProcessHandle.current().info().command().orElse("");
    }

    public static long pid() {
        return ProcessHandle.current().pid();
    }

}
