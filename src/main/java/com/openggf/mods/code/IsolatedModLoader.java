package com.openggf.mods.code;

import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.ModDescriptor;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Code admission owned by an isolated mod worker. A player process never has one.
 *
 * <p>The worker platform decides how an owner's classes are linked, from its own trusted
 * build inputs. It never trusts a caller's claim that an archive is bundled or prelinked.
 */
public interface IsolatedModLoader {
    /** One owner's defining loader and the exact binary names it defines. */
    record Linked(ClassLoader loader, Set<String> classNames) {
        public Linked {
            Objects.requireNonNull(loader, "loader");
            classNames = Set.copyOf(classNames);
        }

        public boolean owns(Class<?> type) {
            return type.getClassLoader() == loader && classNames.contains(type.getName());
        }
    }

    /** An owner-local refusal. The detail is engine text, never creator-controlled. */
    final class Rejected extends IOException {
        public Rejected(String detail) {
            super(detail);
        }
    }

    /**
     * Link one trusted owner's verified snapshot. {@code directDependencies} holds exactly the
     * already-linked compiled owners named by its manifest. Collisions with the engine, a
     * dependency or another owner reject the owner. No other source or path is consulted.
     */
    Linked link(ModDescriptor descriptor, SnapshotModAssetRoot archive, List<Linked> directDependencies)
            throws IOException;

    /** True only when this worker links creator bytecode and caller identity is exact. */
    boolean admitsExternalCode();

    /** The installed worker's loader, or null in a player or desktop process. */
    static IsolatedModLoader current() {
        var host = com.openggf.platform.PlatformRuntime.host();
        return host instanceof ModExecutionHost execution && execution.modRole() == ModExecutionHost.Role.WORKER
                ? execution.isolatedModLoader() : null;
    }

    /** Read reflectively by the Android caller-inspection bootstrap. */
    static boolean externalCodeAdmitted() {
        IsolatedModLoader loader = current();
        return loader != null && loader.admitsExternalCode();
    }
}
