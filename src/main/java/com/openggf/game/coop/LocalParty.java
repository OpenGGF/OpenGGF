package com.openggf.game.coop;

import com.openggf.game.GameId;
import com.openggf.platform.StorageLocations;

import java.util.List;

/** Machine-local companions to the immutable session. Never serialized with it. */
public record LocalParty(List<String> names, Project project) {
    public static final LocalParty EMPTY = new LocalParty(List.of(), null);

    public LocalParty {
        names = List.copyOf(names);
    }

    /** The lobby only needs the label, portable start choice and any refusal. */
    public interface Projects {
        List<CoopStartChoice> list(GameId game, StorageLocations storage);
        Project resolve(CoopSession session);
    }

    public interface Project {
        String reason();
    }
}
