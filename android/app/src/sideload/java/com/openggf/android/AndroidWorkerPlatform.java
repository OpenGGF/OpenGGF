package com.openggf.android;

import android.os.Build;
import android.os.Process;

import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.isolation.WorkerPlatform;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.code.IsolatedModLoader;
import com.openggf.platform.VorbisDecoder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Android services inside one isolated game. Reviewed examples are linked into the APK
 * and admitted only by the build's own manifest. Creator bytecode is admitted only in a
 * sideloaded build on API 34 or later, from the trusted package's in-memory DEX entry. That
 * DEX defines every package class and, beyond them, only D8 synthetics named after one.
 * Nothing here reads a path, a file descriptor or a caller-supplied trust flag.
 */
final class AndroidWorkerPlatform implements WorkerPlatform, IsolatedModLoader {
    /** The one Android bytecode entry a creator package may carry. */
    static final String DEX_ENTRY = "META-INF/openggf/android/classes.dex";
    private static final long MAX_DEX_BYTES = 32L << 20;
    private static final List<String> RESERVED = List.of("java.", "javax.", "jdk.", "sun.", "android.",
            "androidx.", "dalvik.", "libcore.", "kotlin.", "com.android.", "com.google.android.",
            "org.apache.harmony.", "com.openggf.");

    private final ClassLoader app = AndroidWorkerPlatform.class.getClassLoader();
    private Shipped shipped;

    AndroidWorkerPlatform() {
        if (!Process.isIsolated()) throw new SecurityException("Mod sessions run only in an isolated process");
    }

    @Override public AutoCloseable openOffscreen(int width, int height) {
        return OffscreenEgl.open(width, height);
    }

    @Override public java.nio.file.Path saveRoot(java.nio.file.Path ignored) {
        // No storage descriptor crosses Binder. The volume dies with this single-use UID.
        var options = com.google.common.jimfs.Configuration.unix().toBuilder()
                .setMaxSize(32L << 20).setMaxCacheSize(1L << 20).build();
        return com.google.common.jimfs.Jimfs.newFileSystem(options).getPath("/saves");
    }

    @Override public VorbisDecoder vorbisDecoder() { return new WorkerVorbisDecoder(); }

    @Override public boolean admitsExternalCode() {
        return BuildConfig.SIDELOAD_CODE && Build.VERSION.SDK_INT >= 34 && Process.isIsolated();
    }

    @Override public synchronized Linked link(ModDescriptor descriptor, SnapshotModAssetRoot archive,
                                              List<Linked> dependencies) throws IOException {
        if (!Process.isIsolated()) throw new Rejected("Creator code runs only in an isolated session");
        String owner = descriptor.manifest().id();
        String entrypoint = descriptor.manifest().entrypoint();
        String sha256 = archive.immutableSha256();
        if (!sha256.equals(descriptor.sha256())) throw new Rejected("Package digest differs from its snapshot");
        Set<String> names = classNames(archive);
        if (entrypoint == null || !names.contains(entrypoint)) throw new Rejected("Entrypoint is not in the package");
        for (String name : names) {
            for (String prefix : RESERVED) {
                if (name.startsWith(prefix)) throw new Rejected("Package defines a reserved class name");
            }
            for (Linked dependency : dependencies) {
                if (dependency.classNames().contains(name)) throw new Rejected("Class collides with a dependency");
            }
        }
        BundledModManifest.Entry bundled = shipped().byId.get(owner);
        if (bundled != null) return prelinked(descriptor, bundled, sha256, names, entrypoint, dependencies);
        return linkDex(archive, names, entrypoint, dependencies);
    }

    /** The build linked these exact bytes. An owner id alone never selects this path. */
    private Linked prelinked(ModDescriptor descriptor, BundledModManifest.Entry bundled, String sha256,
                             Set<String> names, String entrypoint, List<Linked> dependencies) throws Rejected {
        if (!bundled.sha256().equals(sha256) || !bundled.version().equals(descriptor.manifest().version())) {
            throw new Rejected("Package does not match this build's bundled mod");
        }
        for (Linked dependency : dependencies) {
            if (dependency.loader() != app) throw new Rejected("Bundled mods depend only on bundled mods");
        }
        Class<?> type;
        try {
            type = Class.forName(entrypoint, false, app);
        } catch (ClassNotFoundException | LinkageError missing) {
            throw new Rejected("Bundled mod is not linked into this build");
        }
        if (type.getClassLoader() != app) throw new Rejected("Bundled mod is not linked into this build");
        return new Linked(app, names);
    }

    private Linked linkDex(SnapshotModAssetRoot archive, Set<String> names, String entrypoint,
                           List<Linked> dependencies) throws IOException {
        if (!BuildConfig.SIDELOAD_CODE) throw new Rejected("This build runs only its bundled examples");
        if (!admitsExternalCode()) throw new Rejected("Creator code needs Android 14 or later");
        if (!archive.validatedEntryNames().contains(DEX_ENTRY)) throw new Rejected("Package has no Android bytecode");
        byte[] dex = archive.readBounded(DEX_ENTRY, MAX_DEX_BYTES);
        Set<String> defined;
        try {
            defined = withoutPackageInfo(DexClassNames.read(dex, Build.VERSION.SDK_INT == 34));
        } catch (IOException malformed) {
            throw new Rejected("Invalid Android bytecode");
        }
        Set<String> own = withoutPackageInfo(names);
        if (!defined.containsAll(own)) throw new Rejected("Android bytecode does not match the package classes");
        for (String name : defined) {
            // D8 adds lambda, backport and private-access classes. Each must be named after one
            // of this package's classes. This attributes ownership; the isolated process and
            // CreatorClassScope remain the boundary, whatever a name says.
            if (!own.contains(name) && !compilerSynthetic(name, own)) {
                throw new Rejected("Android bytecode does not match the package classes");
            }
            for (String prefix : RESERVED) {
                if (name.startsWith(prefix)) throw new Rejected("Package defines a reserved class name");
            }
            for (Linked dependency : dependencies) {
                if (dependency.classNames().contains(name)) throw new Rejected("Class collides with a dependency");
            }
            if (engineDefines(name)) throw new Rejected("Class collides with the engine or a bundled mod");
        }
        Set<String> visible = new HashSet<>();
        dependencies.forEach(dependency -> visible.addAll(dependency.classNames()));
        Set<String> bundledNames = shipped().classNames(app);
        var scope = new CreatorClassScope(app, dependencies, defined,
                name -> bundledNames.contains(name) && !visible.contains(name));
        ClassLoader loader;
        Class<?> type;
        try {
            if (BuildConfig.SIDELOAD_CODE) {
                // A compile-time constant: javac omits this branch, so Play builds contain no DEX loader.
                loader = new dalvik.system.InMemoryDexClassLoader(ByteBuffer.wrap(dex), scope);
            } else {
                throw new Rejected("This build runs only its bundled examples");
            }
            type = loader.loadClass(entrypoint);
        } catch (ClassNotFoundException | LinkageError | RuntimeException unusable) {
            throw new Rejected("Entrypoint cannot be linked");
        }
        if (type.getClassLoader() != loader) throw new Rejected("Entrypoint is not owned by its package");
        return new Linked(loader, defined);
    }

    private boolean engineDefines(String name) {
        try {
            Class.forName(name, false, app);
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (LinkageError present) {
            return true;
        }
    }

    /** The snapshot's .class entries as binary names. Version-specific classes are refused. */
    private static Set<String> classNames(SnapshotModAssetRoot archive) throws IOException {
        Set<String> names = new HashSet<>();
        for (String entry : archive.validatedEntryNames()) {
            if (!entry.endsWith(".class") || entry.equals("module-info.class")) continue;
            if (entry.startsWith("META-INF/")) throw new Rejected("Version-specific classes are unsupported");
            names.add(entry.substring(0, entry.length() - ".class".length()).replace('/', '.'));
        }
        return Set.copyOf(names);
    }

    /** D8 names a synthetic {@code Context$suffix} or {@code Context-suffix} after its context class. */
    static boolean compilerSynthetic(String name, Set<String> own) {
        for (int i = 1; i < name.length() - 1; i++) {
            char separator = name.charAt(i);
            if ((separator == '$' || separator == '-') && own.contains(name.substring(0, i))
                    && syntheticSuffix(name, i + 1)) {
                return true;
            }
        }
        return false;
    }

    private static boolean syntheticSuffix(String name, int start) {
        for (int i = start; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '$' || c == '-';
            if (!allowed) return false;
        }
        return true;
    }

    private static Set<String> withoutPackageInfo(Set<String> names) {
        Set<String> result = new HashSet<>(names);
        result.removeIf(name -> name.equals("package-info") || name.endsWith(".package-info"));
        return result;
    }

    private Shipped shipped() throws IOException {
        if (shipped == null) shipped = Shipped.read(app);
        return shipped;
    }

    /** The APK's own bundled catalog. Present in the isolatedMods and sideload builds. */
    private static final class Shipped {
        final Map<String, BundledModManifest.Entry> byId;
        private Set<String> classNames;

        private Shipped(Map<String, BundledModManifest.Entry> byId) {
            this.byId = byId;
        }

        static Shipped read(ClassLoader app) throws IOException {
            if (!BuildConfig.EXAMPLE_MODS) return new Shipped(Map.of());
            BundledModManifest manifest;
            try (InputStream input = app.getResourceAsStream(BundledModManifest.RESOURCE)) {
                if (input == null) throw new Rejected("Bundled mod manifest missing from this build");
                manifest = BundledModManifest.parse(com.openggf.platform.android.AndroidCompat.readNBytes(
                        input, BundledModManifest.MAX_MANIFEST_BYTES + 1));
            } catch (IllegalArgumentException invalid) {
                throw new Rejected("Bundled mod manifest is invalid");
            }
            Map<String, BundledModManifest.Entry> byId = new HashMap<>();
            for (BundledModManifest.Entry entry : manifest.mods()) byId.put(entry.id(), entry);
            return new Shipped(Map.copyOf(byId));
        }

        /** Every class name any shipped example owns, read from the APK's retained archives. */
        Set<String> classNames(ClassLoader app) throws IOException {
            if (classNames != null) return classNames;
            Set<String> names = new HashSet<>();
            for (BundledModManifest.Entry entry : byId.values()) {
                try (InputStream input = app.getResourceAsStream(BundledModManifest.EMBEDDED_PREFIX + entry.file())) {
                    if (input == null) throw new Rejected("Bundled mod archive missing from this build");
                    try (var zip = new ZipInputStream(input)) {
                        for (ZipEntry item; (item = zip.getNextEntry()) != null;) {
                            String name = item.getName();
                            if (name.endsWith(".class") && !name.startsWith("META-INF/")) {
                                names.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
                            }
                        }
                    }
                }
            }
            classNames = Set.copyOf(names);
            return classNames;
        }
    }
}
