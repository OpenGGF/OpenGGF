package com.openggf.game.recording;

import com.openggf.route.RomIdentity;

import java.util.List;

public record RecordingLaunchContext(
        String gameId,
        int zone,
        int act,
        String mainCharacter,
        List<String> sidekickCharacters,
        boolean debugToolsEnabled,
        String launchRoute,
        RomIdentity hostedMediaIdentity
) {
    public RecordingLaunchContext(String gameId, int zone, int act, String mainCharacter,
            List<String> sidekickCharacters, boolean debugToolsEnabled, String launchRoute) {
        this(gameId, zone, act, mainCharacter, sidekickCharacters, debugToolsEnabled, launchRoute, null);
    }

    public RecordingLaunchContext {
        sidekickCharacters = sidekickCharacters == null ? List.of() : List.copyOf(sidekickCharacters);
    }
}
