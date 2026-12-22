package com.openggf.game.internal;

import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectDestination;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.level.Pattern;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Adapts a hosted game's own save record to the borrowed Data Select presentation. */
public interface HostedDataSelect {
    /** One tile per save bit, in order, with indices into the host's first two palette lines. */
    record CollectibleIcon(Pattern tile, int paletteLine) { }
    record CollectibleArt(List<CollectibleIcon> icons, byte[] palettes) { }

    boolean requestedFromTitle();
    SaveSlotSummary summarize(int slot);
    void delete(int slot);
    List<Integer> collectibleIndices(Map<String, Object> payload);
    CollectibleArt collectibleArt(int iconSize) throws IOException;
    void stopTitleMusic();
    DataSelectDestination start(DataSelectAction action);
}
