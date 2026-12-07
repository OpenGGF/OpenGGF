package com.openggf.game.recording;

import java.util.List;

public record RecordingLaunchContext(
        String gameId,
        int zone,
        int act,
        String mainCharacter,
        List<String> sidekickCharacters,
        boolean debugToolsEnabled,
        String launchRoute,
        HostedMediaIdentity hostedMediaIdentity,
        String objectSlotCapacity
) {
    public RecordingLaunchContext(String gameId, int zone, int act, String mainCharacter,
            List<String> sidekickCharacters, boolean debugToolsEnabled, String launchRoute) {
        this(gameId, zone, act, mainCharacter, sidekickCharacters, debugToolsEnabled, launchRoute, null);
    }

    public RecordingLaunchContext(String gameId, int zone, int act, String mainCharacter,
            List<String> sidekickCharacters, boolean debugToolsEnabled, String launchRoute,
            HostedMediaIdentity hostedMediaIdentity) {
        this(gameId, zone, act, mainCharacter, sidekickCharacters, debugToolsEnabled, launchRoute,
                hostedMediaIdentity, "ROM");
    }

    public RecordingLaunchContext {
        if (objectSlotCapacity == null) objectSlotCapacity = "ROM";
        sidekickCharacters = sidekickCharacters == null ? List.of() : List.copyOf(sidekickCharacters);
    }
}
