package com.openggf.game.coop;

import com.openggf.editor.project.CoopProjects;
import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.game.GameModule;

import java.io.IOException;
import java.util.List;

/** Machine-local companions to the immutable session. Never serialized with it. */
public record LocalParty(List<String> names, CoopProjects.Selection project) {
    public static final LocalParty EMPTY = new LocalParty(List.of(), null);

    public LocalParty {
        names = List.copyOf(names);
    }

    public EditorProjectRuntimeModule prepare(CoopSession session, GameModule module) throws IOException {
        if (project == null || !session.start().contentDigest().equals(project.digest()))
            throw new IOException("The starting level is unavailable");
        return project.prepare(module);
    }
}
