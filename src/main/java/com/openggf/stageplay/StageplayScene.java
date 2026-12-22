package com.openggf.stageplay;

import java.util.Objects;

/**
 * A saved scene as the engine carries it: the public {@link StageplayDocument} plus its
 * {@link StageplayStaging} (picture props and holds). Not Mod API. Every internal path that reads,
 * edits, saves or plays a scene file carries this pair, so props are never dropped by a
 * document-only copy.
 */
public record StageplayScene(StageplayDocument document, StageplayStaging staging) {
    public StageplayScene {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(staging, "staging");
        staging.validate(document);
    }

    public static StageplayScene of(StageplayDocument document) {
        return new StageplayScene(document, StageplayStaging.EMPTY);
    }

    public StageplayScene withDocument(StageplayDocument value) { return new StageplayScene(value, staging); }
    public StageplayScene withStaging(StageplayStaging value) { return new StageplayScene(document, value); }
}
