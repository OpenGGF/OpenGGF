package com.openggf.mods.code;

import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModType;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.validation.ModValidationFinding;
import com.openggf.mods.validation.ModValidationReport;
import com.openggf.io.ModInputLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestModRuntime {
    @TempDir Path temp;

    @Test
    void factoryFreezesValidatedTrustedCodeOwnersAndLoadOwnedIsOwnerExact() throws Exception {
        ModDescriptor dependency = descriptor("dependency", List.of(), "example.shared.Same");
        ModDescriptor owner = descriptor("owner", List.of(new ModDependency("dependency", VersionRange.parse("*"))),
                "example.shared.Same", "example.owner.Entry");
        EffectiveModCatalog catalog = new EffectiveModCatalog(List.of(dependency, owner));
        ModClassLoaderFactory factory = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> new ModValidationReport(List.of()));

        try (ModRuntime runtime = factory.create(catalog, Set.of("dependency", "owner"))) {
            Class<?> dependencyType = runtime.loadOwned("dependency", "example.shared.Same");
            Class<?> ownerType = runtime.loadOwned("owner", "example.shared.Same");
            assertNotSame(dependencyType, ownerType);
            assertEquals("owner", runtime.owners().get(1));
            assertThrows(UnsupportedOperationException.class, () -> runtime.owners().add("later"));
            assertThrows(ClassNotFoundException.class, () -> runtime.loadOwned("missing", "example.shared.Same"));
        }
    }

    /** Not even with a signature from the official store. */
    @Test
    void playerWithoutAnIsolatedLoaderNeverLinksTrustedCode() throws Exception {
        ModDescriptor descriptor = descriptor("owner", List.of(), "example.owner.Entry");
        var validations = new java.util.ArrayList<String>();
        ModClassLoaderFactory player = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> {
                    validations.add(snapshot.toString());
                    return new ModValidationReport(List.of());
                }, ModInputLimits.production(), () -> ModClassLoaderFactory.LocalCode.NONE, () -> null);
        try (ModRuntime runtime = player.create(new EffectiveModCatalog(List.of(descriptor)),
                Set.of("owner"), com.openggf.mods.BundledModSource.EMPTY, signed -> true)) {
            assertTrue(runtime.owners().isEmpty());
            assertEquals(new ModRuntime.Rejection(ModRuntime.RejectionReason.VALIDATION_FAILED,
                    ModClassLoaderFactory.ISOLATED_ONLY), runtime.rejectedOwners().get("owner"));
            assertTrue(validations.isEmpty());
            assertThrows(ClassNotFoundException.class, () -> runtime.loadOwned("owner", "example.owner.Entry"));
        }
    }

    /** Android's 0.8 player runs the mods compiled into its APK and no other code. */
    @Test
    void prelinkedPlayerRunsOnlyItsBuiltInMods() throws Exception {
        ModDescriptor builtIn = descriptor("built-in", List.of(), ClassWriter.class.getName());
        ModDescriptor external = descriptor("external", List.of(), MethodVisitor.class.getName());
        var bundled = org.mockito.Mockito.mock(com.openggf.mods.BundledModSource.class);
        org.mockito.Mockito.when(bundled.owns(builtIn)).thenReturn(true);
        ModClassLoaderFactory player = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> new ModValidationReport(List.of()), ModInputLimits.production(),
                () -> ModClassLoaderFactory.LocalCode.BUILT_IN, () -> null);
        try (ModRuntime runtime = player.create(new EffectiveModCatalog(List.of(builtIn, external)),
                Set.of("built-in", "external"), bundled, unsigned -> false)) {
            assertEquals(List.of("built-in"), runtime.owners());
            assertSame(ClassWriter.class, runtime.loadOwned("built-in", ClassWriter.class.getName()));
            assertThrows(ClassNotFoundException.class,
                    () -> runtime.loadOwned("built-in", MethodVisitor.class.getName()));
            assertEquals("Loading creator classes is unavailable on this platform",
                    runtime.rejectedOwners().get("external").detail());
        }
    }

    @Test
    void isolatedWorkerLinksThroughItsPlatformWithExactlyItsDirectDependencies() throws Exception {
        ModDescriptor dependency = descriptor("dependency", List.of(), "example.shared.Same");
        ModDescriptor owner = descriptor("owner", List.of(new ModDependency("dependency", VersionRange.parse("*"))),
                "example.owner.Entry");
        var requests = new java.util.ArrayList<String>();
        var linkedByOwner = new java.util.HashMap<String, IsolatedModLoader.Linked>();
        IsolatedModLoader worker = new IsolatedModLoader() {
            @Override public Linked link(ModDescriptor descriptor, com.openggf.io.SnapshotModAssetRoot archive,
                                         List<Linked> dependencies) throws java.io.IOException {
                String id = descriptor.manifest().id();
                requests.add(id + dependencies.stream().map(linkedByOwner::containsValue).toList());
                assertEquals(descriptor.sha256(), archive.immutableSha256());
                if (id.equals("owner")) assertEquals(List.of(linkedByOwner.get("dependency")), dependencies);
                var names = new java.util.HashSet<String>();
                for (String entry : archive.validatedEntryNames()) {
                    if (entry.endsWith(".class")) names.add(entry.substring(0, entry.length() - 6).replace('/', '.'));
                }
                var loader = new java.net.URLClassLoader(new java.net.URL[] {
                        archive.immutableContentPath().toUri().toURL()}, getClass().getClassLoader());
                Linked linked = new Linked(loader, names);
                linkedByOwner.put(id, linked);
                return linked;
            }

            @Override public boolean admitsExternalCode() { return true; }
        };
        ModClassLoaderFactory factory = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> { throw new AssertionError("Workers never validate by host path"); },
                ModInputLimits.production(), () -> ModClassLoaderFactory.LocalCode.ANY, () -> worker);
        try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(dependency, owner)),
                Set.of("dependency", "owner"), com.openggf.mods.BundledModSource.EMPTY, signed -> true)) {
            assertEquals(List.of("dependency[]", "owner[true]"), requests);
            assertEquals(List.of("dependency", "owner"), runtime.owners());
            Class<?> shared = runtime.loadOwned("dependency", "example.shared.Same");
            assertSame(linkedByOwner.get("dependency").loader(), shared.getClassLoader());
            // A dependency's class never becomes another owner's class.
            assertThrows(ClassNotFoundException.class, () -> runtime.loadOwned("owner", "example.shared.Same"));
            assertSame(linkedByOwner.get("owner").loader(),
                    runtime.loadOwned("owner", "example.owner.Entry").getClassLoader());
        }
    }

    @Test
    void isolatedRefusalIsOwnerLocalAndBlocksItsDependents() throws Exception {
        ModDescriptor refused = descriptor("refused", List.of(), "example.refused.Entry");
        ModDescriptor dependent = descriptor("dependent", List.of(new ModDependency("refused", VersionRange.parse("*"))),
                "example.dependent.Entry");
        var attempts = new java.util.ArrayList<String>();
        IsolatedModLoader worker = new IsolatedModLoader() {
            @Override public Linked link(ModDescriptor descriptor, com.openggf.io.SnapshotModAssetRoot archive,
                                         List<Linked> dependencies) throws java.io.IOException {
                attempts.add(descriptor.manifest().id());
                throw new Rejected("Package does not match this build's bundled mod");
            }

            @Override public boolean admitsExternalCode() { return false; }
        };
        ModClassLoaderFactory factory = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> new ModValidationReport(List.of()),
                ModInputLimits.production(), () -> ModClassLoaderFactory.LocalCode.NONE, () -> worker);
        try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(refused, dependent)),
                Set.of("refused", "dependent"), com.openggf.mods.BundledModSource.EMPTY, signed -> true)) {
            assertTrue(runtime.owners().isEmpty());
            assertEquals(List.of("refused"), attempts);
            assertEquals(new ModRuntime.Rejection(ModRuntime.RejectionReason.VALIDATION_FAILED,
                    "Package does not match this build's bundled mod"), runtime.rejectedOwners().get("refused"));
            assertEquals(ModRuntime.RejectionReason.DEPENDENCY_UNAVAILABLE,
                    runtime.rejectedOwners().get("dependent").reason());
        }
    }

    @Test
    void productionGateIsEmptyAndValidationErrorsNeverCreateLoaders() throws Exception {
        ModDescriptor descriptor = descriptor("owner", List.of(), "example.owner.Entry");
        EffectiveModCatalog catalog = new EffectiveModCatalog(List.of(descriptor));

        try (ModRuntime production = new ModClassLoaderFactory(getClass().getClassLoader())
                .create(catalog)) {
            assertTrue(production.owners().isEmpty());
        }

        ModValidationFinding error = new ModValidationFinding(ModValidationFinding.Severity.ERROR,
                "INVALID", "", "", "invalid fixture");
        ModClassLoaderFactory rejecting = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> new ModValidationReport(List.of(error)));
        try (ModRuntime runtime = rejecting.create(catalog, Set.of("owner"))) {
            assertTrue(runtime.owners().isEmpty());
            assertEquals(ModRuntime.RejectionReason.VALIDATION_FAILED,
                    runtime.rejectedOwners().get("owner").reason());
            assertEquals("INVALID", runtime.rejectedOwners().get("owner").detail());
            assertThrows(ClassNotFoundException.class,
                    () -> runtime.loadOwned("owner", "example.owner.Entry"));
        }
    }

    @Test
    void rejectsDigestMismatchMissingDirectDependencyAndClosesPartialConstruction() throws Exception {
        ModDescriptor valid = descriptor("valid", List.of(), "example.valid.Entry");
        ModDescriptor mismatch = new ModDescriptor(valid.jarPath(), valid.manifest(), "0".repeat(64),
                true, List.of());
        ModClassLoaderFactory factory = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> new ModValidationReport(List.of()));
        try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(mismatch)), Set.of("valid"))) {
            assertTrue(runtime.owners().isEmpty());
            assertEquals(ModRuntime.RejectionReason.HASH_MISMATCH,
                    runtime.rejectedOwners().get("valid").reason());
        }

        ModDescriptor missing = descriptor("needs-missing",
                List.of(new ModDependency("absent", VersionRange.parse("*"))), "example.needs.Entry");
        try (ModRuntime runtime = factory.create(
                new EffectiveModCatalog(List.of(valid, missing)), Set.of("valid", "needs-missing"))) {
            assertEquals(List.of("valid"), runtime.owners());
            assertEquals(ModRuntime.RejectionReason.DEPENDENCY_UNAVAILABLE,
                    runtime.rejectedOwners().get("needs-missing").reason());
        }

        Path moved = temp.resolve("valid-after-failed-build.jar");
        Files.move(valid.jarPath(), moved);
        assertTrue(Files.exists(moved));

        ModDescriptor first = descriptor("first", List.of(), "example.first.Entry");
        ModDescriptor exploding = descriptor("exploding", List.of(), "example.exploding.Entry");
        java.util.concurrent.atomic.AtomicInteger validations = new java.util.concurrent.atomic.AtomicInteger();
        ModClassLoaderFactory partialFailure = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> {
                    if (validations.incrementAndGet() == 2) throw new IllegalStateException("boom");
                    return new ModValidationReport(List.of());
                });
        assertThrows(IllegalStateException.class, () -> partialFailure.create(
                new EffectiveModCatalog(List.of(first, exploding)), Set.of("first", "exploding")));
        Files.move(first.jarPath(), temp.resolve("first-after-partial-failure.jar"));

        ModDescriptor brokenSnapshot = descriptor("broken-snapshot", List.of(), "example.broken.Entry");
        Files.delete(brokenSnapshot.jarPath());
        ModDescriptor independent = descriptor("independent", List.of(), "example.independent.Entry");
        try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(brokenSnapshot, independent)),
                Set.of("broken-snapshot", "independent"))) {
            assertEquals(List.of("independent"), runtime.owners());
            assertEquals(ModRuntime.RejectionReason.SNAPSHOT_FAILED,
                    runtime.rejectedOwners().get("broken-snapshot").reason());
        }

        ModDescriptor rejectedDependencySource = descriptor("rejected-dependency", List.of(),
                "example.rejected.Entry");
        ModDescriptor rejectedDependency = new ModDescriptor(rejectedDependencySource.jarPath(),
                rejectedDependencySource.manifest(), "0".repeat(64), true, List.of());
        ModDescriptor dependent = descriptor("dependent", List.of(new ModDependency(
                "rejected-dependency", VersionRange.parse("*"))), "example.dependent.Entry");
        ModDescriptor laterIndependent = descriptor("later-independent", List.of(),
                "example.later.Entry");
        try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(
                rejectedDependency, dependent, laterIndependent)),
                Set.of("rejected-dependency", "dependent", "later-independent"))) {
            assertEquals(List.of("later-independent"), runtime.owners());
            assertEquals(ModRuntime.RejectionReason.HASH_MISMATCH,
                    runtime.rejectedOwners().get("rejected-dependency").reason());
            assertEquals(ModRuntime.RejectionReason.DEPENDENCY_UNAVAILABLE,
                    runtime.rejectedOwners().get("dependent").reason());
        }
    }

    @Test
    void closeIsIdempotentAndAReplacementRuntimeUsesFreshLoaders() throws Exception {
        ModDescriptor descriptor = descriptor("owner", List.of(), "example.owner.Entry");
        EffectiveModCatalog catalog = new EffectiveModCatalog(List.of(descriptor));
        ModClassLoaderFactory factory = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> new ModValidationReport(List.of()));

        ModRuntime first = factory.create(catalog, Set.of("owner"));
        Path sourceMovedWhileOpen = temp.resolve("owner-source-moved.jar");
        Files.move(descriptor.jarPath(), sourceMovedWhileOpen);
        Class<?> firstClass = first.loadOwned("owner", "example.owner.Entry");
        first.close();
        first.close();
        assertTrue(first.isClosed());
        assertThrows(ClassNotFoundException.class, () -> first.loadOwned("owner", "example.owner.Entry"));

        Files.move(sourceMovedWhileOpen, descriptor.jarPath());
        ModRuntime replacement = factory.create(catalog, Set.of("owner"));
        assertNotSame(firstClass, replacement.loadOwned("owner", "example.owner.Entry"));
        replacement.close();
        Path replacementJar = temp.resolve("replacement.jar");
        Files.move(descriptor.jarPath(), replacementJar);
        assertTrue(Files.exists(replacementJar));
    }

    @Test
    void enforcesBootWideInspectionBudgetBeforeSnapshotAndKeepsLaterFittingOwner() throws Exception {
        ModDescriptor first = descriptor("budget-first", List.of(), "example.budget.First");
        ModDescriptor grown = descriptor("budget-grown", List.of(), "example.budget.Grown");
        ModDescriptor later = descriptor("budget-later", List.of(), "example.budget.Later");
        long firstSize = Files.size(first.jarPath());
        long laterSize = Files.size(later.jarPath());
        int grownSize = Math.toIntExact(Math.max(Files.size(grown.jarPath()), laterSize) + 128);
        Files.write(grown.jarPath(), new byte[grownSize]);
        ModInputLimits limits = ModInputLimits.loweringBuilder()
                .maxRepositoryValidationBytes(firstSize + laterSize).build();
        java.util.concurrent.atomic.AtomicInteger validations = new java.util.concurrent.atomic.AtomicInteger();
        ModClassLoaderFactory factory = new ModClassLoaderFactory(getClass().getClassLoader(),
                (ignored, snapshot) -> {
                    validations.incrementAndGet();
                    return new ModValidationReport(List.of());
                }, limits);

        try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(first, grown, later)),
                Set.of("budget-first", "budget-grown", "budget-later"))) {
            assertEquals(List.of("budget-first", "budget-later"), runtime.owners());
            assertEquals(ModRuntime.RejectionReason.INSPECTION_BUDGET_EXCEEDED,
                    runtime.rejectedOwners().get("budget-grown").reason());
            assertEquals("boot loader inspection budget exceeded",
                    runtime.rejectedOwners().get("budget-grown").detail());
            assertEquals(2, validations.get());
        }
    }

    private ModDescriptor descriptor(String id, List<ModDependency> dependencies,
                                     String... binaryNames) throws Exception {
        Path jar = temp.resolve(id + ".jar");
        try (OutputStream output = Files.newOutputStream(jar); JarOutputStream archive = new JarOutputStream(output)) {
            for (String binaryName : binaryNames) {
                archive.putNextEntry(new JarEntry(binaryName.replace('.', '/') + ".class"));
                archive.write(emptyClass(binaryName.replace('.', '/')));
                archive.closeEntry();
            }
        }
        ModManifest manifest = new ModManifest(1, id, id, SemanticVersion.parse("1.0.0"), List.of("test"),
                "test", VersionRange.parse("*"), ModType.PATCH, "s1", "example.owner.Entry",
                dependencies, Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(jar, manifest, sha256(jar), true, List.of());
    }

    private static String sha256(Path path) throws Exception {
        return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(path)));
    }

    private static byte[] emptyClass(String internalName) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
