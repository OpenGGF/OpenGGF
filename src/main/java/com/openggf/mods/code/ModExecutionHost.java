package com.openggf.mods.code;

import com.openggf.platform.PlatformHost;

/** Process role supplied by the installed host, independent of mod preferences and JVM flags. */
public interface ModExecutionHost extends PlatformHost {
    /**
     * {@code STANDARD} is 0.8's player: a mod the player trusts runs in this process.
     * {@code PLAYER} never runs mod code itself. It starts a {@code WORKER} for each game.
     */
    enum Role { STANDARD, PLAYER, WORKER, AUTHORING }

    /**
     * The one switch for ordinary launches. Return {@code PLAYER} to isolate mods by default,
     * once isolation is qualified on each system. Until then the isolated player starts only from
     * its developer entry points: {@code DesktopHost.IsolatedRun} and the isolated Android builds.
     */
    static Role ordinaryRole() { return Role.STANDARD; }

    Role modRole();

    /** An isolated mobile worker supplies its own linker. Desktop workers use the JDK loader. */
    default IsolatedModLoader isolatedModLoader() { return null; }

    static boolean isPlayer(PlatformHost host) {
        return host instanceof ModExecutionHost execution && execution.modRole() == Role.PLAYER;
    }
}
