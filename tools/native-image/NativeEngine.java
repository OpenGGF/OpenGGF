package com.openggf.tools.nativeimage;

import com.openggf.Engine;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.tools.NativeModMemberAudit;
import com.openggf.isolation.SessionPlan;
import com.openggf.mods.BundledModManifest;
import java.nio.file.Files;
import java.nio.file.Path;

/** Default native launcher with mandatory retention audit and bounded qualification commands. */
public final class NativeEngine {
    static Path initialize(boolean preview) throws Exception {
        if (System.getProperty("org.graalvm.nativeimage.imagecode") == null) {
            throw new IllegalStateException("Use the native executable");
        }
        Path root = Path.of(org.graalvm.nativeimage.ProcessProperties.getExecutableName()).toAbsolutePath().getParent();
        if (System.getProperty("org.lwjgl.librarypath") == null)
            System.setProperty("org.lwjgl.librarypath", root.toString());
        System.setProperty("openggf.installDir", root.toString());
        try (var input = NativeEngine.class.getResourceAsStream("/native-mod-members.tsv")) {
            if (input == null) throw new IllegalStateException("Native retention contract missing");
            // The preview parent reads one JSON response per line from stdout, starting at frame zero.
            NativeModMemberAudit.verify(new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines().toList(),
                    preview ? System.err : System.out);
        }
        return root;
    }

    public static void main(String[] args) throws Exception {
        boolean preview = args.length == 1 && args[0].equals("--stageplay-preview");
        Path root = initialize(preview);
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
        if (args.length == 3 && args[0].equals("--check-catalogue")) {
            checkCatalogue(args[1], Path.of(args[2]));
            return;
        }
        if (args.length >= 1 && args[0].equals("--benchmark-gameplay")) {
            GameplayBenchmark.main(java.util.Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args.length == 2 && args[0].equals("--check-bundle")) {
            try (var input = NativeEngine.class.getResourceAsStream("/" + BundledModManifest.RESOURCE)) {
                if (input == null) throw new IllegalStateException("Missing bundled package list");
                var manifest = BundledModManifest.parse(input.readNBytes(BundledModManifest.MAX_MANIFEST_BYTES + 1));
                var expected = manifest.mods().stream().filter(mod -> mod.id().equals(args[1])).findFirst().orElseThrow();
                var file = SessionPlan.Artifact.local(root.resolve("bundled").resolve(expected.file()));
                if (expected.size() != file.size() || !expected.sha256().equals(file.sha256())) {
                    throw new IllegalStateException("Bundled package changed");
                }
            }
            return;
        }
        if ((args.length == 2 || args.length == 3) && args[0].equals("--check-master-discovery")) {
            checkMasterDiscovery(args[1], args.length == 3 ? args[2] : null);
            return;
        }
        if (args.length != 0) throw new IllegalArgumentException(
                "Expected: [--audit | --check-bundle owner-id | --check-catalogue directory-or-https-url public-key.der"
                        + " | --check-rewind game media [input.bk2] | --benchmark-gameplay ... | --check-master-discovery host [dns://resolver:port]]");
        Engine.main(args);
    }

    /** Rehearse a signed distribution through the actual packaged reader without touching player state. */
    private static void checkCatalogue(String source, Path publicKey) throws Exception {
        if (source.startsWith("https://")) {
            System.clearProperty(CatalogueClient.DIRECTORY_PROPERTY);
            System.setProperty(CatalogueClient.URL_PROPERTY, source);
        } else {
            System.clearProperty(CatalogueClient.URL_PROPERTY);
            System.setProperty(CatalogueClient.DIRECTORY_PROPERTY, Path.of(source).toRealPath().toString());
        }
        byte[] key = com.openggf.mods.catalogue.CatalogueFiles.read(publicKey, 1024);
        System.setProperty(CatalogueClient.KEY_PROPERTY, java.util.Base64.getEncoder().encodeToString(key));
        Path temp = Files.createTempDirectory("openggf-catalogue-check-").toRealPath();
        try {
            var client = CatalogueClient.configured(temp, java.util.Set.of(), true);
            if (client == null) throw new IllegalArgumentException("Missing catalogue configuration");
            var shelf = client.refresh();
            if (shelf.offline()) throw new IllegalArgumentException("Cannot validate catalogue");
            for (var listing : shelf.index().listings())
                for (var shot : listing.screenshots()) client.preview(shot, false);
            for (var pack : shelf.index().releases()) {
                client.install(pack, null);
                var entries = client.scanInstalled();
                if (entries.size() != 1 || !(entries.getFirst() instanceof ModDescriptor entry)
                        || entry.containsCode() || !entry.sha256().equals(pack.sha256()))
                    throw new IllegalStateException("Invalid data install for " + pack.id());
                client.remove(pack);
            }
            // Resolve the handler in offline checks too. URL creation makes no request.
            java.net.URI.create("https://catalogue.invalid/").toURL();
            System.out.println("Verified " + shelf.index().releases().size() + " temporary catalogue installs");
        } finally {
            try (var paths = Files.walk(temp)) {
                for (Path file : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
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
