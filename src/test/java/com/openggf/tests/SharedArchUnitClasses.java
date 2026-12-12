package com.openggf.tests;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.LocationProvider;

import java.lang.ref.SoftReference;
import java.util.List;
import java.util.Set;

/**
 * Shared soft-cached ArchUnit bytecode graphs for structural guards.
 *
 * <p>Importing {@code target/classes} directly via {@link ClassFileImporter#importPath}
 * avoids scanning third-party classpath JARs and reuses the production graph across
 * guards in the same JVM while allowing the GC to reclaim it under heap pressure.
 */
public final class SharedArchUnitClasses {

    private static SoftReference<JavaClasses> productionRef = new SoftReference<>(null);
    private static SoftReference<JavaClasses> testRef = new SoftReference<>(null);

    private SharedArchUnitClasses() {
    }

    /** Production classes from {@code target/classes}, soft-cached per JVM. */
    public static synchronized JavaClasses production() {
        JavaClasses cached = productionRef.get();
        if (cached == null) {
            // Release test graph before importing production if heap is tight.
            testRef = new SoftReference<>(null);
            cached = new ClassFileImporter()
                    .importPath(TestSessionOutputPaths.compiledClasses());
            productionRef = new SoftReference<>(cached);
        }
        return cached;
    }

    /** Test classes from {@code target/test-classes}, soft-cached per JVM. */
    public static synchronized JavaClasses testsOnly() {
        JavaClasses cached = testRef.get();
        if (cached == null) {
            // Release production graph before importing tests to keep peak heap bounded.
            productionRef = new SoftReference<>(null);
            cached = new ClassFileImporter()
                    .importPath(TestSessionOutputPaths.compiledTestClasses());
            testRef = new SoftReference<>(cached);
        }
        return cached;
    }

    /**
     * ArchUnit {@link LocationProvider} pointing strictly at {@code target/classes},
     * preventing {@code @AnalyzeClasses(packages = ...)} from scanning dependency JARs.
     */
    public static final class ProductionLocations implements LocationProvider {
        @Override
        public Set<Location> get(Class<?> testClass) {
            return Set.of(Location.of(TestSessionOutputPaths.compiledClasses()));
        }
    }
}
