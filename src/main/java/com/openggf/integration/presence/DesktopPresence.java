package com.openggf.integration.presence;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.integration.presence.discord.DiscordIpcPresenceClient;
import com.openggf.integration.presence.discord.DiscordIpcTransports;

/** Builds the desktop Discord presence manager from the engine configuration. */
public final class DesktopPresence {
    private DesktopPresence() {
    }

    /**
     * Publishing needs the desktop launcher's permission, the user's setting, no test mode and a
     * run that {@link PresenceRunPolicy} allows.
     */
    public static PresenceManager create(SonicConfigurationService config,
                                         PresenceSnapshotProvider snapshotProvider,
                                         boolean desktopPresenceAllowed) {
        return new PresenceManager(
                desktopPresenceAllowed
                        && config.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED)
                        && !config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
                        && PresenceRunPolicy.allowsPublishing(),
                config.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_SHOW_TIMER),
                config.getBoolean(SonicConfiguration.DISCORD_RICH_PRESENCE_SHOW_ZONE),
                snapshotProvider,
                new PresenceFormatter(),
                new DiscordIpcPresenceClient(DiscordIpcTransports.defaultFactory()),
                System::currentTimeMillis);
    }
}
