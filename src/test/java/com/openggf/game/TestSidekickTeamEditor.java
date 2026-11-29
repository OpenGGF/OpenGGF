package com.openggf.game;

import com.openggf.graphics.PixelFont;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TestSidekickTeamEditor {
    @Test
    void parsingMatchesTheGameplayStartupReader() {
        assertEquals(List.of(), SidekickTeamEditor.parse(""));
        assertEquals(List.of("tails", "knuckles"), SidekickTeamEditor.parse(" Tails , ,knuckles "));
    }

    @Test
    void editorAddsBeyondSixteenAndWarnsOnlyAboveThirtyTwo() {
        var saved = new ArrayList<String>();
        var editor = SidekickTeamEditor.directLaunch("knuckles", "", "tails", saved::add);
        for (int i = 0; i < 32; i++) {
            editor.activate(editor.rows().stream().filter(r -> r.kind() == SidekickTeamEditor.Kind.ADD).findFirst().orElseThrow());
        }
        assertEquals(32, editor.team().size());
        assertPerformanceWarning(editor, false);
        editor.activate(editor.rows().stream().filter(r -> r.kind() == SidekickTeamEditor.Kind.ADD).findFirst().orElseThrow());
        assertEquals(33, editor.team().size());
        assertPerformanceWarning(editor, true);
        editor.activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.SLOT, 32));
        editor.perform(SidekickTeamEditor.Action.REMOVE);
        assertPerformanceWarning(editor, false);
        editor.activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.DEFAULT, -1));
        assertEquals(List.of("tails"), editor.team());
        editor.activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.DONE, -1));
        assertEquals(List.of("tails"), saved);
        assertTrue(editor.closed());
    }

    @Test
    void longTeamKeepsSlotNumbersClearOfTheCharacterControls() {
        String team = String.join(",", java.util.Collections.nCopies(99, "tails"));
        var editor = SidekickTeamEditor.directLaunch("sonic", team, "tails", value -> { });
        editor.activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.ADD, -1));
        PixelFont font = mock(PixelFont.class);
        editor.render(font, 320);

        int firstClearNameX = 16 + MenuChrome.compactWidth("100") + 7;
        verify(font).drawText(eq("Tails"), intThat(x -> x >= firstClearNameX), anyInt(), eq(MenuStyle.COMPACT),
                eq(MenuChrome.GOLD[0]), eq(MenuChrome.GOLD[1]), eq(MenuChrome.GOLD[2]), eq(1f));
    }

    private static void assertPerformanceWarning(SidekickTeamEditor editor, boolean expected) {
        PixelFont font = mock(PixelFont.class);
        editor.render(font, 320);
        verify(font, times(expected ? 1 : 0)).drawText(eq("Large teams may slow the game down."),
                anyInt(), anyInt(), eq(MenuStyle.COMPACT),
                eq(MenuChrome.AMBER[0]), eq(MenuChrome.AMBER[1]), eq(MenuChrome.AMBER[2]), eq(1f));
    }

    @Test
    void anUnlistedModCharacterIsKeptUntilChanged() {
        var editor = SidekickTeamEditor.directLaunch("sonic", "amy,tails", "tails", value -> { });
        assertEquals("amy,tails", editor.value());
        editor.cycle(0, 1);
        assertEquals("sonic,tails", editor.value());
        editor.cycle(0, -1);
        assertEquals("knuckles,tails", editor.value());
    }

    @Test
    void aSaveScreenTeamLeadsWithItsEditablePlayerAndHasNoStockValue() {
        var saved = new ArrayList<String>();
        var editor = SidekickTeamEditor.saveScreenTeam("Team 1", "knuckles,tails", saved::add);
        assertEquals(SidekickTeamEditor.Kind.MAIN, editor.rows().getFirst().kind());
        assertTrue(editor.rows().stream().noneMatch(r -> r.kind() == SidekickTeamEditor.Kind.DEFAULT));
        editor.cycle(-1, 1); // Knuckles wraps to Sonic.
        editor.activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.SLOT, 0));
        editor.perform(SidekickTeamEditor.Action.REMOVE);
        editor.activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.DONE, -1));
        assertEquals(List.of("sonic"), saved, "a team may play alone");
    }

    @Test
    void extraTeamsKeepTheSaveScreenFormatAndReadAsNames() {
        assertEquals(List.of("sonic,knuckles", "knuckles,tails"), ExtraTeamsEditor.parse("sonic, knuckles;;Knuckles,tails;"));
        assertEquals("Sonic + Knuckles; Tails alone", ExtraTeamsEditor.summary("sonic,knuckles;tails"));
        var saved = new ArrayList<String>();
        var editor = new ExtraTeamsEditor("sonic,knuckles", saved::add);
        editor.activate(new ExtraTeamsEditor.Row(ExtraTeamsEditor.Kind.ADD, -1));
        assertNotNull(editor.child(), "Add team opens the new team");
        editor.child().activate(new SidekickTeamEditor.Row(SidekickTeamEditor.Kind.DONE, -1));
        assertEquals(List.of("sonic,knuckles", "sonic,tails"), editor.teams());
        editor.activate(new ExtraTeamsEditor.Row(ExtraTeamsEditor.Kind.TEAM, 1));
        editor.perform(ExtraTeamsEditor.Action.MOVE_EARLIER);
        editor.activate(new ExtraTeamsEditor.Row(ExtraTeamsEditor.Kind.DONE, -1));
        assertEquals(List.of("sonic,tails;sonic,knuckles"), saved);
    }
}
