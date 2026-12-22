package com.openggf.tools.nativeimage;

import com.openggf.Engine;
import com.openggf.tools.NativeModMemberAudit;
import com.openggf.tools.NativeModRegistrationProbe;
import java.nio.file.Path;

/** Default native launcher with mandatory retention audit and bounded qualification commands. */
public final class NativeEngine {
    public static void main(String[] args) throws Exception {
        if (System.getProperty("org.graalvm.nativeimage.imagecode") == null) {
            throw new IllegalStateException("Use the native executable");
        }
        Path root = Path.of(org.graalvm.nativeimage.ProcessProperties.getExecutableName()).toAbsolutePath().getParent();
        if (System.getProperty("org.lwjgl.librarypath") == null)
            System.setProperty("org.lwjgl.librarypath", root.toString());
        if (System.getProperty("openggf.installDir") == null)
            System.setProperty("openggf.installDir", root.toString());
        boolean preview = args.length == 1 && args[0].equals("--stageplay-preview");
        try (var input = NativeEngine.class.getResourceAsStream("/native-mod-members.tsv")) {
            if (input == null) throw new IllegalStateException("Native retention contract missing");
            // The preview parent reads one JSON response per line from stdout, starting at frame zero.
            NativeModMemberAudit.verify(new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines().toList(),
                    preview ? System.err : System.out);
        }
        if (preview) {
            com.openggf.tools.StageplayPreviewTool.main(new String[]{"--rom-descriptor"});
            return;
        }
        if (args.length == 2 && args[0].equals("--audit")) {
            NativeModMemberAudit.verify(Path.of(args[1]));
            return;
        }
        if (args.length == 1 && args[0].equals("--audit")) {
            com.openggf.i18n.CatalogTool.checkPackaged();
            NativeReflectionAudit.verifyPackaged();
            return;
        }
        if (args.length >= 1 && args[0].equals("--check-rewind")) {
            NativeRewindCheck.run(args);
            return;
        }
        if (args.length >= 1 && args[0].equals("--benchmark-gameplay")) {
            GameplayBenchmark.main(java.util.Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args.length >= 1 && args[0].equals("--check-gameplay")) {
            com.openggf.tools.nativelinux.NativeGameplayCheck.main(
                    java.util.Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args.length == 2 && args[0].equals("--check-engine")) {
            com.openggf.ExperimentalEngineBootCheck.verify(args[1]);
            return;
        }
        if (args.length >= 1 && args[0].equals("--check-mods")) {
            String[] registration = new String[args.length];
            registration[0] = root.resolve("mods").toString();
            System.arraycopy(args, 1, registration, 1, args.length - 1);
            NativeModRegistrationProbe.main(registration);
            return;
        }
        if ((args.length == 2 || args.length == 3) && args[0].equals("--check-master-discovery")) {
            checkMasterDiscovery(args[1], args.length == 3 ? args[2] : null);
            return;
        }
        if (args.length != 0) throw new IllegalArgumentException(
                "Expected: [--audit | --check-mods [owner-id] | --check-engine owner-id | --check-gameplay ..."
                        + " | --check-rewind game media [input.bk2] | --benchmark-gameplay ..."
                        + " | --check-master-discovery host [dns://resolver:port]]");
        Engine.main(args);
    }

    /**
     * Packaged qualification of master discovery: the engine's own parse, JNDI SRV lookup
     * (platform resolvers, or the given {@code dns://} resolver) and candidate policy. Only DNS
     * traffic; no master connection. Prints the dial order, or the fail-closed reason and exits 1.
     */
    private static void checkMasterDiscovery(String host, String resolverOrNull) {
        try {
            var order = com.openggf.net.client.MasterDiscoveryCheck.resolve(host, resolverOrNull);
            System.out.println("master discovery " + host + ": " + order);
        } catch (java.io.IOException | IllegalArgumentException failed) {
            System.err.println("master discovery " + host + " failed: " + failed.getMessage()
                    + (failed.getCause() == null ? "" : " (" + failed.getCause() + ")"));
            System.exit(1);
        }
    }
}
