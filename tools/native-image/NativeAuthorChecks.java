package com.openggf.tools.nativeimage;

/** Explicit qualification build for SDK authors. Never the packaged game entry point. */
public final class NativeAuthorChecks {
    private NativeAuthorChecks() { }

    public static void main(String[] args) throws Exception {
        System.err.println("UNSANDBOXED developer build. Use only with your own test inputs.");
        var root = NativeEngine.initialize(false);
        if (args.length >= 1 && args[0].equals("--check-gameplay")) {
            com.openggf.tools.nativelinux.NativeGameplayCheck.main(
                    java.util.Arrays.copyOfRange(args, 1, args.length));
        } else if (args.length == 2 && args[0].equals("--check-engine")) {
            com.openggf.platform.PlatformRuntime.install(com.openggf.desktop.DesktopHost.forAuthor());
            try {
                com.openggf.ExperimentalEngineBootCheck.verify(args[1]);
            } finally {
                com.openggf.platform.PlatformRuntime.clear();
            }
        } else if (args.length >= 1 && args[0].equals("--check-mods")) {
            String[] registration = args.clone();
            registration[0] = root.resolve("mods").toString();
            com.openggf.tools.NativeModRegistrationProbe.main(registration);
        } else if (args.length == 0 && com.openggf.mods.DevelopmentModSource.isConfigured()) {
            com.openggf.desktop.DesktopHost.AuthorRun.main(new String[]{
                    com.openggf.mods.DevelopmentModSource.configuredPath().orElseThrow().toString()});
        } else {
            NativeEngine.main(args);
        }
    }
}
