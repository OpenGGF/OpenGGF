package com.openggf.game.internal;

import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectDestination;
import com.openggf.game.save.SaveSlotSummary;

import java.util.List;
import java.util.Map;

/** Adapts a hosted game's own save record to the borrowed Data Select presentation. */
public interface HostedDataSelect {
    boolean requestedFromTitle();
    SaveSlotSummary summarize(int slot);
    void delete(int slot);
    List<Integer> collectibleIndices(Map<String, Object> payload);
    void stopTitleMusic();
    DataSelectDestination start(DataSelectAction action);
}
