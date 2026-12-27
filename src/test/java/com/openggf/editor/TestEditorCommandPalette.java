package com.openggf.editor;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TestEditorCommandPalette {
    @Test
    void everyActionIsAvailableAndDispatchesThroughTheHost() {
        var actions = new ArrayList<EditorInputHandler.Action>();
        var commands = new EditorCommandPalette().actionCommands(actions::add);
        assertEquals(EditorInputHandler.Action.values().length, commands.size());
        commands.forEach(command -> command.action().run());
        assertEquals(List.of(EditorInputHandler.Action.values()), actions);
        assertTrue(commands.stream().noneMatch(command -> command.label().contains("pane")
                || command.label().toLowerCase(java.util.Locale.ROOT).startsWith("browse")));
    }

    @Test
    void hostsCanSelectTheirActionMenu() {
        var actions = new ArrayList<EditorInputHandler.Action>();
        var commands = new EditorCommandPalette().actionCommands(actions::add,
                action -> action == EditorInputHandler.Action.UNDO);
        assertEquals(1, commands.size());
        assertEquals("Undo", commands.getFirst().label());
        commands.getFirst().action().run();
        assertEquals(List.of(EditorInputHandler.Action.UNDO), actions);
    }

    @Test
    void workflowCommandsRetainTheirActionsWithoutThePaletteUi() {
        var palette = EditorCommandPalette.forController(new LevelEditorController());
        var playtests = new AtomicInteger();
        var starts = new AtomicInteger();
        var projects = new AtomicInteger();
        palette.setHostActions(playtests::incrementAndGet, starts::incrementAndGet);
        palette.setHostCommands(List.of(new EditorCommandPalette.HostCommand("Editor projects", "F4", projects::incrementAndGet)));
        var workspaces = new AtomicInteger();
        palette.setWorkspaceCommands(List.of(new EditorCommandPalette.HostCommand("Stageplay workspace", "F4", workspaces::incrementAndGet)));
        var commands = palette.extraCommands();
        assertEquals(List.of("Playtest from cursor", "Playtest from level start", "Stageplay workspace", "Editor projects"),
                commands.stream().map(EditorCommandPalette.HostCommand::label).toList());
        // The keys GameLoopEditorController binds to the two playtest actions.
        assertEquals(List.of("Shift+Tab", "F5", "F4", "F4"), commands.stream().map(EditorCommandPalette.HostCommand::shortcut).toList(),
                "a host's real key travels with its command");
        assertEquals(List.of("Playtest from cursor", "Playtest from level start"),
                palette.extraCommands(EditorCommandPalette.Group.PLAYTEST).stream().map(EditorCommandPalette.HostCommand::label).toList());
        assertEquals(List.of("Stageplay workspace"),
                palette.extraCommands(EditorCommandPalette.Group.EDITOR).stream().map(EditorCommandPalette.HostCommand::label).toList());
        assertEquals(List.of("Editor projects"),
                palette.extraCommands(EditorCommandPalette.Group.PROJECT).stream().map(EditorCommandPalette.HostCommand::label).toList());
        commands.forEach(command -> command.action().run());
        assertEquals(1, playtests.get());assertEquals(1, starts.get());assertEquals(1, projects.get());assertEquals(1, workspaces.get());
        palette.setHostCommands(List.of());
        palette.setWorkspaceCommands(List.of());
        assertEquals(2, palette.extraCommands().size());
    }

    @Test
    void everyActionHasOneAuthoredDescriptorOrAReasonToStayOutOfMenus() {
        var described = EditorCommandPalette.descriptors().stream().map(EditorCommandPalette.Descriptor::action).toList();
        assertEquals(described.size(), described.stream().distinct().count(), "one descriptor per action");
        for (var action : EditorInputHandler.Action.values()) {
            boolean excluded = EditorCommandPalette.excluded().containsKey(action);
            assertTrue(described.contains(action) ^ excluded, action + " is described or excluded, not both");
            if (excluded) assertFalse(EditorCommandPalette.excluded().get(action).isBlank());
        }
        var labels = EditorCommandPalette.descriptors().stream().map(EditorCommandPalette.Descriptor::label).toList();
        assertEquals(labels.size(), labels.stream().distinct().count(), "labels are unique: " + labels);
        for (var descriptor : EditorCommandPalette.descriptors()) {
            assertFalse(descriptor.label().matches("(Increment|Decrement|Cycle|Toggle [hv] |Perform|Apply primary).*"),
                    "authored, not derived from the enum: " + descriptor.label());
            assertEquals(descriptor.label(), descriptor.label().strip());
            assertTrue(Character.isUpperCase(descriptor.label().charAt(0)), "sentence case: " + descriptor.label());
        }
        var groups = EditorCommandPalette.descriptors().stream().map(EditorCommandPalette.Descriptor::group).distinct().toList();
        // Editor holds the HUD's own pages and workspace switches; Playtest holds only host actions.
        assertEquals(java.util.Arrays.stream(EditorCommandPalette.Group.values())
                        .filter(group -> group != EditorCommandPalette.Group.EDITOR && group != EditorCommandPalette.Group.PLAYTEST).toList(),
                groups, "descriptors are in menu group order");
        assertEquals(List.of(EditorInputHandler.Action.UNDO, EditorInputHandler.Action.REDO),
                EditorCommandPalette.descriptors().stream().limit(2).map(EditorCommandPalette.Descriptor::action).toList(),
                "history leads the Edit group");
    }

    @Test
    void semanticWorkflowCommandsKeepTheExistingDesktopCommandProjection() {
        var palette = new EditorCommandPalette();
        var calls = new AtomicInteger();
        var command = new EditorCommandPalette.HostCommand("Probar nivel", calls::incrementAndGet);
        palette.setWorkflowCommands(List.of(new EditorCommandPalette.WorkflowCommand(
                EditorCommandPalette.WorkflowKind.PLAYTEST, command)));

        assertEquals(List.of(command), palette.extraCommands());
        palette.extraCommands().getFirst().action().run();
        assertEquals(1, calls.get(), "Desktop chrome still receives the original label/action contract");

        palette.setHostCommands(List.of(command));
        assertEquals(EditorCommandPalette.WorkflowKind.COMMAND,
                palette.extraWorkflowCommands().getFirst().kind(), "Legacy host commands have no inferred label semantics");
    }

    @Test
    void hostCommandsFollowTheLanguage() {
        var before = com.openggf.i18n.UiMessages.locale().toLanguageTag();
        try {
            com.openggf.i18n.UiMessages.selectLanguage("en");
            var palette = new EditorCommandPalette();
            palette.setHostActions(() -> { }, () -> { });
            palette.setHostCommands(() -> List.of(new EditorCommandPalette.HostCommand(
                    com.openggf.i18n.UiMessages.text("editor.editor_hud.undo_1klxg"), () -> { })));
            palette.setWorkspaceCommands(() -> List.of(new EditorCommandPalette.HostCommand(
                    com.openggf.i18n.UiMessages.text("editor.editor_hud.redo_1iiam"), () -> { })));
            var english = palette.extraCommands().stream().map(EditorCommandPalette.HostCommand::label).toList();
            com.openggf.i18n.UiMessages.selectLanguage("de");
            var german = palette.extraCommands().stream().map(EditorCommandPalette.HostCommand::label).toList();
            assertEquals(english.size(), german.size());
            for (int i = 0; i < english.size(); i++) assertNotEquals(english.get(i), german.get(i));
            assertEquals(com.openggf.i18n.UiMessages.text("editor.editor_hud.redo_1iiam"), german.get(2));
        } finally { com.openggf.i18n.UiMessages.selectLanguage(before); }
    }
}
