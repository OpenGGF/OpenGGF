package com.openggf.mods.code;

import com.openggf.game.session.EngineCallerInspectionBootstrap;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.validation.ModValidationReport;
import com.openggf.mods.validation.ModValidator;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** Builds one frozen, dependency-ordered compiled-mod runtime per engine boot. */
public final class ModClassLoaderFactory {
    /** Where an official package keeps its Android bytecode, beside its Java classes. */
    public static final String ANDROID_CODE = "META-INF/openggf/android/classes.dex";
    private final ClassLoader engineParent;
    private final BiFunction<ModDescriptor, java.nio.file.Path, ModValidationReport> validator;
    private final ModInputLimits limits;

    public ModClassLoaderFactory(ClassLoader engineParent) {
        this(engineParent, (descriptor, snapshot) -> java.nio.file.Files.isDirectory(snapshot)
                ? new ModValidator().validateDirectory(snapshot,descriptor.manifest().entrypoint())
                : new ModValidator().validate(snapshot, descriptor.manifest().entrypoint()),
                ModInputLimits.production());
    }

    ModClassLoaderFactory(ClassLoader engineParent,
                          BiFunction<ModDescriptor, java.nio.file.Path, ModValidationReport> validator) {
        this(engineParent, validator, ModInputLimits.production());
    }

    ModClassLoaderFactory(ClassLoader engineParent,
                          BiFunction<ModDescriptor, java.nio.file.Path, ModValidationReport> validator,
                          ModInputLimits limits) {
        this.engineParent = Objects.requireNonNull(engineParent, "engineParent");
        this.validator = Objects.requireNonNull(validator, "validator");
        this.limits = Objects.requireNonNull(limits, "limits");
    }

    /**
     * Production remains deny-by-default until the trust workstream supplies its
     * engine-owned approved owner set.
     */
    public ModRuntime create(EffectiveModCatalog catalog) throws IOException {
        return create(catalog, Set.of());
    }

    public ModRuntime create(EffectiveModCatalog catalog, Set<String> trustedCodeOwners)
            throws IOException {
        return create(catalog, trustedCodeOwners, BundledModSource.EMPTY, descriptor -> false);
    }

    /**
     * Prelinked hosts admit code only from the build-verified source and the official marketplace.
     *
     * @param official accepts a copy whose signatures the official marketplace checked during this boot
     */
    public ModRuntime create(EffectiveModCatalog catalog, Set<String> trustedCodeOwners,
                             BundledModSource bundled, Predicate<ModDescriptor> official) throws IOException {
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(official, "official");
        Objects.requireNonNull(bundled, "bundled");
        boolean prelinked = !EngineCallerInspectionBootstrap.allowsExternalCode();
        Set<String> trusted = Set.copyOf(Objects.requireNonNull(trustedCodeOwners,
                "trustedCodeOwners"));
        Map<String, ModClasses> loaders = new LinkedHashMap<>();
        Map<String, SnapshotModAssetRoot> snapshots = new LinkedHashMap<>();
        Map<String, ModDescriptor> loadedDescriptors = new LinkedHashMap<>();
        Set<String> availableOwners = new java.util.LinkedHashSet<>();
        Map<String, ModRuntime.Rejection> rejections = new LinkedHashMap<>();
        long inspectedBytes = 0;
        try {
            for (ModDescriptor descriptor : catalog.orderedEnabled()) {
                String owner = descriptor.manifest().id();
                if (descriptor.containsCode() && !trusted.contains(owner)) continue;
                if (descriptor.containsCode() && prelinked && !bundled.owns(descriptor)
                        && !official.test(descriptor)) {
                    rejections.put(owner, rejection(ModRuntime.RejectionReason.VALIDATION_FAILED,
                            "Loading creator classes is unavailable on this platform"));
                    continue;
                }
                String unavailableDependency = descriptor.manifest().dependencies().stream()
                        .map(ModDependency::id)
                        .filter(dependency -> !availableOwners.contains(dependency))
                        .findFirst().orElse(null);
                if (unavailableDependency != null) {
                    rejections.put(owner, rejection(ModRuntime.RejectionReason.DEPENDENCY_UNAVAILABLE,
                            unavailableDependency + ": dependency is unavailable"));
                    continue;
                }
                boolean loadCode = descriptor.containsCode()
                        && descriptor.manifest().entrypoint() != null;
                boolean retainData = !descriptor.manifest().artOverrides().isEmpty()
                        || descriptor.manifest().campaign() != null
                        || descriptor.settings() != null
                        || descriptor.retainedSource()!=null;
                if (!loadCode && !retainData) {
                    availableOwners.add(owner);
                    continue;
                }
                java.nio.file.Path source = descriptor.jarPath().toAbsolutePath().normalize();
                final long currentSourceBytes;
                try {
                    currentSourceBytes = descriptor.retainedSource() == null
                            ? java.nio.file.Files.size(source) : 0L;
                } catch (IOException expectedOwnerFailure) {
                    rejections.put(owner, rejection(ModRuntime.RejectionReason.SNAPSHOT_FAILED,
                            "immutable snapshot unavailable"));
                    continue;
                }
                if (currentSourceBytes > limits.maxRepositoryValidationBytes() - inspectedBytes) {
                    rejections.put(owner, rejection(
                            ModRuntime.RejectionReason.INSPECTION_BUDGET_EXCEEDED,
                            "boot loader inspection budget exceeded"));
                    continue;
                }
                inspectedBytes += currentSourceBytes;
                SnapshotModAssetRoot snapshot;
                try {
                    snapshot = descriptor.retainedSource() != null ? descriptor.retainedSource()
                            : ModAssetRoot.jar(source.getParent(), source, limits, currentSourceBytes);
                } catch (IOException expectedOwnerFailure) {
                    rejections.put(owner, rejection(ModRuntime.RejectionReason.SNAPSHOT_FAILED,
                            "immutable snapshot unavailable"));
                    continue;
                }
                snapshots.put(owner, snapshot);
                final String snapshotHash;
                final java.nio.file.Path snapshotPath;
                try {
                    snapshotHash = snapshot.immutableSha256();
                    snapshotPath = snapshot.immutableContentPath();
                } catch (IOException expectedOwnerFailure) {
                    rejections.put(owner, rejection(ModRuntime.RejectionReason.SNAPSHOT_FAILED,
                            "immutable snapshot unavailable"));
                    closeRejected(snapshot);
                    snapshots.remove(owner);
                    continue;
                }
                if (!descriptor.sha256().equals(snapshotHash)) {
                    rejections.put(owner, rejection(ModRuntime.RejectionReason.HASH_MISMATCH,
                            "catalog SHA-256 differs from immutable snapshot"));
                    closeRejected(snapshot);
                    snapshots.remove(owner);
                    continue;
                }
                if (loadCode && prelinked && !bundled.owns(descriptor)) {
                    try {
                        // Taken from the snapshot whose hash was just matched to the signed list.
                        byte[] code = snapshot.readBounded(ANDROID_CODE, limits.maxAssetBytes());
                        loaders.put(owner, ModClasses.downloaded(owner,
                                PlatformRuntime.host().modClasses(snapshotHash, code,
                                        ModClasses.packages(snapshot)), snapshot));
                    } catch (IOException | IllegalArgumentException | SecurityException refused) {
                        rejections.put(owner, rejection(ModRuntime.RejectionReason.VALIDATION_FAILED,
                                "Downloaded code could not be loaded: " + refused.getMessage()));
                        closeRejected(snapshot);
                        snapshots.remove(owner);
                        continue;
                    }
                } else if (loadCode && prelinked) {
                    // The packager validated these exact bytes before linking the classes.
                    // The shared app loader never receives a URL or a writable code path.
                    loaders.put(owner, ModClasses.prelinked(engineParent, snapshot));
                } else if (loadCode) {
                    DependencyResolution dependencyResolution = directDependencies(
                            descriptor, catalog, loaders, trusted);
                    if (dependencyResolution.rejection() != null) {
                        rejections.put(owner, dependencyResolution.rejection());
                        closeRejected(snapshot);
                        snapshots.remove(owner);
                        continue;
                    }
                    ModValidationReport validation = validator.apply(descriptor, snapshotPath);
                    if (!validation.eligible()) {
                        rejections.put(owner, rejection(ModRuntime.RejectionReason.VALIDATION_FAILED,
                                validationSummary(validation)));
                        closeRejected(snapshot);
                        snapshots.remove(owner);
                        continue;
                    }
                    URL jarUrl = snapshotPath.toUri().toURL();
                    ModDependencyClassLoader loader = new ModDependencyClassLoader(owner,
                            new URL[] {jarUrl}, engineParent, dependencyResolution.loaders());
                    if (loaders.putIfAbsent(owner, loader) != null) {
                        loader.close();
                        throw new IOException("Duplicate compiled-mod owner: " + owner);
                    }
                }
                loadedDescriptors.put(owner, descriptor);
                availableOwners.add(owner);
            }
            return new ModRuntime(loaders, snapshots, loadedDescriptors, availableOwners, rejections);
        } catch (IOException | RuntimeException failure) {
            closeAll(loaders, snapshots, rejections);
            throw failure;
        }
    }

    private static DependencyResolution directDependencies(ModDescriptor descriptor,
            EffectiveModCatalog catalog, Map<String, ModClasses> loaders,
            Set<String> trusted) throws IOException {
        Map<String, ModDescriptor> descriptors = new LinkedHashMap<>();
        for (ModDescriptor candidate : catalog.orderedEnabled()) {
            descriptors.put(candidate.manifest().id(), candidate);
        }
        java.util.ArrayList<ModDependencyClassLoader> result = new java.util.ArrayList<>();
        for (ModDependency dependency : descriptor.manifest().dependencies()) {
            ModDescriptor dependencyDescriptor = descriptors.get(dependency.id());
            if (dependencyDescriptor == null) {
                return dependencyRejected(dependency.id(), "missing compiled dependency");
            }
            if (!dependencyDescriptor.containsCode()) continue;
            if (!trusted.contains(dependency.id())) {
                return dependencyRejected(dependency.id(), "compiled dependency is not trusted");
            }
            if (!(loaders.get(dependency.id()) instanceof ModDependencyClassLoader loader)) {
                return dependencyRejected(dependency.id(), "compiled dependency was rejected");
            }
            result.add(loader);
        }
        return new DependencyResolution(List.copyOf(result), null);
    }

    private static void closeAll(Map<String, ModClasses> loaders,
                                 Map<String, SnapshotModAssetRoot> snapshots,
                                 Map<String, ModRuntime.Rejection> rejections) {
        try {
            new ModRuntime(loaders, snapshots, Map.of(), rejections).close();
        } catch (IOException ignored) {
            // Preserve the construction failure; no runtime escaped.
        }
    }

    private static DependencyResolution dependencyRejected(String dependencyId, String cause) {
        return new DependencyResolution(List.of(), rejection(
                ModRuntime.RejectionReason.DEPENDENCY_UNAVAILABLE,
                dependencyId + ": " + cause));
    }

    private static ModRuntime.Rejection rejection(ModRuntime.RejectionReason reason, String detail) {
        return new ModRuntime.Rejection(reason, detail);
    }

    private static String validationSummary(ModValidationReport report) {
        String summary = report.findings().stream()
                .filter(finding -> finding.severity()
                        == com.openggf.mods.validation.ModValidationFinding.Severity.ERROR)
                .map(com.openggf.mods.validation.ModValidationFinding::code)
                .distinct().sorted().collect(java.util.stream.Collectors.joining(","));
        return summary.isEmpty() ? "structural validation failed" : summary;
    }

    private static void closeRejected(SnapshotModAssetRoot snapshot) {
        try {
            snapshot.close();
        } catch (IOException ignored) {
            // The owner remains rejected and the snapshot cannot reach a loader.
        }
    }

    private record DependencyResolution(List<ModDependencyClassLoader> loaders,
                                        ModRuntime.Rejection rejection) { }
}
