package com.openggf.tools.nativeimage;

import com.openggf.Engine;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.tools.NativeModMemberAudit;
import com.openggf.tools.NativeModRegistrationProbe;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.openggf.platform.gl.GL.*;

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
        if (args.length == 2 && args[0].equals("--check-update-package")) {
            com.openggf.desktop.update.UpdateInstaller.checkPackage(Path.of(args[1]));
            return;
        }
        if (args.length == 1 && args[0].equals("--finish-update")) {
            com.openggf.desktop.update.UpdateInstaller.main(new String[0]);
            return;
        }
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
        if (args.length == 3 && args[0].equals("--check-catalogue")) {
            configureTestCatalogue(args[1], Path.of(args[2]));
            checkCatalogue(true);
            return;
        }
        if (args.length == 1 && args[0].equals("--check-online-mods")) {
            if (System.getProperty(CatalogueClient.URL_PROPERTY) != null
                    || System.getProperty(CatalogueClient.DIRECTORY_PROPERTY) != null
                    || System.getProperty(CatalogueClient.KEY_PROPERTY) != null) {
                throw new IllegalArgumentException("Online mods check requires the packaged source and key");
            }
            checkCatalogue(false);
            return;
        }
        if (args.length >= 1 && args[0].equals("--check-marketplace")) {
            com.openggf.MarketplaceCheck.main(java.util.Arrays.copyOfRange(args, 1, args.length));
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
        if (args.length == 2 && args[0].equals("--check-graphics")) {
            checkGraphics(args[1]);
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
                "Expected: [--audit | --check-graphics desktop|es | --check-mods [owner-id] | --check-engine owner-id | --check-gameplay ..."
                        + " | --check-rewind game media [input.bk2] | --benchmark-gameplay ..."
                        + " | --check-marketplace [--site https-url] [mod-id]"
                        + " | --check-online-mods | --check-catalogue directory-or-https-url public-key.der"
                        + " | --check-master-discovery host [dns://resolver:port]]");
        Engine.main(args);
    }

    /** Open the game's window from the extracted package. No media, sound or online services. */
    private static void checkGraphics(String expected) {
        try (var window = new com.openggf.desktop.DesktopHost().openWindow("OpenGGF", 640, 480,
                new com.openggf.platform.HostWindow.Events() {})) {
            window.show();
            var gl = com.openggf.platform.gl.GL.driver();
            System.out.println("Graphics: " + gl.glGetString(GL_VERSION) + " / " + gl.glGetString(GL_RENDERER));
            gl.glClearColor(1, 0, 1, 1);
            gl.glClear(GL_COLOR_BUFFER_BIT);
            if (!expected.equals(gl.isEmbedded() ? "es" : "desktop"))
                throw new IllegalStateException("Expected graphics API " + expected);
            var pixel = java.nio.ByteBuffer.allocateDirect(4);
            gl.glReadPixels(0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            if (gl.glGetError() != 0 || pixel.get(0) != -1 || pixel.get(1) != 0 || pixel.get(2) != -1)
                throw new IllegalStateException("Window framebuffer readback failed");
            window.swapBuffers();
        }
    }

    private static void configureTestCatalogue(String source, Path publicKey) throws Exception {
        if (source.startsWith("https://")) {
            System.clearProperty(CatalogueClient.DIRECTORY_PROPERTY);
            System.setProperty(CatalogueClient.URL_PROPERTY, source);
        } else {
            System.clearProperty(CatalogueClient.URL_PROPERTY);
            System.setProperty(CatalogueClient.DIRECTORY_PROPERTY, Path.of(source).toRealPath().toString());
        }
        byte[] key = com.openggf.mods.catalogue.CatalogueFiles.read(publicKey, 1024);
        System.setProperty(CatalogueClient.KEY_PROPERTY, java.util.Base64.getEncoder().encodeToString(key));
    }

    /** Verify a signed index in an empty store. Only explicit test catalogues exercise installs. */
    private static void checkCatalogue(boolean testInstalls) throws Exception {
        Path temp = Files.createTempDirectory("openggf-catalogue-check-").toRealPath();
        try {
            var client = CatalogueClient.configured(temp, java.util.Set.of(), true);
            if (client == null) throw new IllegalArgumentException("Missing catalogue configuration");
            var shelf = client.refresh();
            if (shelf.offline() || shelf.index() == null || shelf.expired())
                throw new IllegalStateException("Could not fetch a current, signed catalogue");
            if (!testInstalls) {
                if (!client.scanInstalled().isEmpty())
                    throw new IllegalStateException("Unexpected install after opening Online mods");
                System.out.println("Verified Online mods revision " + shelf.index().revision()
                        + ", " + shelf.index().listings().size() + " listings, expires " + shelf.index().expires());
                return;
            }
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
