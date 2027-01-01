package com.openggf.debug.playback;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.debug.playback.Bk2SystemAction.NONE;
import static com.openggf.debug.playback.Bk2SystemAction.POWER;
import static com.openggf.debug.playback.Bk2SystemAction.RESET;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestBk2SystemActionList {
    private static final String KEY = "#Reset|Power|#P1 Start|";

    @Test
    void neutralListsKeepOneEntryPerRowWithOrWithoutSystemBindings() {
        var padOnly = Bk2SystemActions.parse("P1 Start", List.of(frame(0, null), frame(1, "|R|")));
        var neutral = Bk2SystemActions.parse(KEY, List.of(frame(0, "|..|S|"), frame(1, "|0 |.|")));
        for (var actions : List.of(padOnly, neutral)) {
            assertEquals(List.of(NONE, NONE), actions);
            assertThrows(UnsupportedOperationException.class, () -> actions.set(0, RESET));
            assertThrows(IndexOutOfBoundsException.class, () -> actions.get(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> actions.get(2));
        }
    }

    @Test
    void emptyInputHasNoActionAtFrameZero() {
        for (String key : List.of("P1 Start", KEY)) {
            var actions = Bk2SystemActions.parse(key, List.of());
            assertEquals(List.of(), actions);
            assertThrows(IndexOutOfBoundsException.class, () -> actions.get(0));
        }
    }

    @Test
    void latePressKeepsTheNeutralPrefixAndUsesListPositionsForPlayback() {
        var actions = Bk2SystemActions.parse(KEY, List.of(
                frame(40, "|..|.|"), frame(41, "|..|S|"), frame(42, "|0 |.|"),
                frame(43, "|r.|.|"), frame(44, "|r.|S|"), frame(45, "|..|.|"),
                frame(46, "|rP|S|"), frame(47, "|..|.|")));
        assertEquals(List.of(NONE, NONE, NONE, RESET, RESET, NONE, POWER, NONE), actions);
        assertThrows(UnsupportedOperationException.class, () -> actions.set(3, POWER));
        assertThrows(IndexOutOfBoundsException.class, () -> actions.get(8));
    }

    @Test
    void everyRowCanChangeTheActionStartingAtTheFirstRow() {
        var actions = Bk2SystemActions.parse("Power|P1 Start|Reset", List.of(
                frame(0, "|P|.|.|"), frame(1, "|.|S|r|"), frame(2, "|P|S|r|")));
        assertEquals(List.of(POWER, RESET, POWER), actions);
    }

    @Test
    void firstMalformedRowWinsBeforeAndAfterTheFirstPress() {
        var neutral = frame(10, "|..|.|");
        var power = frame(11, "|.P|.|");
        var truncated = frame(12, "|r|.|");
        var wrongCount = frame(13, "|r|");
        var before = assertThrows(IllegalArgumentException.class, () ->
                Bk2SystemActions.parse(KEY, List.of(neutral, truncated, wrongCount)));
        assertEquals("Truncated BK2 system-action field at row 12", before.getMessage());
        var after = assertThrows(IllegalArgumentException.class, () ->
                Bk2SystemActions.parse(KEY, List.of(neutral, power, wrongCount, frame(14, null))));
        assertEquals("BK2 system-action field count at row 13", after.getMessage());
    }

    private static Bk2FrameInput frame(int index, String raw) {
        return new Bk2FrameInput(index, 0, 0, false, raw);
    }
}
