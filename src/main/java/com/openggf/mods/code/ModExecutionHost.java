package com.openggf.mods.code;

import com.openggf.platform.PlatformHost;

/** Process role supplied by the installed host, independent of mod preferences and JVM flags. */
public interface ModExecutionHost extends PlatformHost {
    enum Role { PLAYER, WORKER, AUTHORING }

    Role modRole();

    /** An isolated mobile worker supplies its own linker. Desktop workers use the JDK loader. */
    default IsolatedModLoader isolatedModLoader() { return null; }

    static boolean isPlayer(PlatformHost host) {
        return host instanceof ModExecutionHost execution && execution.modRole() == Role.PLAYER;
    }
}
