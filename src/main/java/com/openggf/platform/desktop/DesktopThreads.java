package com.openggf.platform.desktop;

public final class DesktopThreads {
    private DesktopThreads() { }

    public static Thread virtual(String name, Runnable task) {
        var builder = Thread.ofVirtual();
        if (name != null) builder.name(name);
        return builder.unstarted(task);
    }
}
