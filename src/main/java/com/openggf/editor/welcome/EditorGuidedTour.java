package com.openggf.editor.welcome;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.control.ControllerPromptStyle;
import com.openggf.i18n.UiMessages;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Skippable, reversible, resumable, action-driven guided tour of 8 core creator steps, plus a
 * one-time celebratory banner when the creator beats a template level for the first time during
 * playtest. Advances when the creator performs each real action (step 8 completes only on a real
 * share or export, never on opening a menu), adapts copy to the input device in their hands, and
 * never blocks editor input.
 */
public final class EditorGuidedTour {
    private static final Logger LOGGER = Logger.getLogger(EditorGuidedTour.class.getName());
    private static final int MOVE_THRESHOLD_PX = 32;
    private static final int CELEBRATION_DURATION_FRAMES = 300;

    /** Which real editor control the tour's pointer indicator highlights. */
    public enum Target { CANVAS, HOTBAR, MENU_BUTTON, PROMPT_BAR, UNSAVED_CHIP }

    public enum Step {
        MOVE_VIEW(Target.CANVAS),
        PAINT_GROUND(Target.HOTBAR),
        PLACE_ENEMY(Target.HOTBAR),
        DRAW_SPRITE(Target.MENU_BUTTON),
        PLAYTEST(Target.PROMPT_BAR),
        RETURN_TO_EDITOR(Target.PROMPT_BAR),
        SAVE_PROJECT(Target.UNSAVED_CHIP),
        SHARE_LEVEL(Target.MENU_BUTTON);

        private final Target target;

        Step(Target target) {
            this.target = target;
        }

        public String title() {
            return switch (this) {
                case MOVE_VIEW -> UiMessages.text("editor.welcome.tour.step_move_title");
                case PAINT_GROUND -> UiMessages.text("editor.welcome.tour.step_paint_title");
                case PLACE_ENEMY -> UiMessages.text("editor.welcome.tour.step_enemy_title");
                case DRAW_SPRITE -> UiMessages.text("editor.welcome.tour.step_sprite_title");
                case PLAYTEST -> UiMessages.text("editor.welcome.tour.step_play_title");
                case RETURN_TO_EDITOR -> UiMessages.text("editor.welcome.tour.step_return_title");
                case SAVE_PROJECT -> UiMessages.text("editor.welcome.tour.step_save_title");
                case SHARE_LEVEL -> UiMessages.text("editor.welcome.tour.step_share_title");
            };
        }

        public Target target() { return target; }
        public int number() { return ordinal() + 1; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record PersistedState(
            int stepIndex,
            boolean active,
            boolean completed,
            boolean paused,
            boolean celebratedFirstClear
    ) { }

    private final Path stateFile;
    private final ObjectMapper mapper = EngineMappers.json();
    private int stepIndex;
    private boolean active;
    private boolean completed;
    private boolean paused;
    private boolean celebratedFirstClear;
    private int celebrationFrames;
    private boolean moveAnchorSet;
    private int moveAnchorX;
    private int moveAnchorY;
    private int panAccumulated;
    private String completionToast;

    public EditorGuidedTour(Path stateFile) {
        this.stateFile = Objects.requireNonNull(stateFile, "stateFile").toAbsolutePath().normalize();
        load();
    }

    public boolean isActive() { return active && !completed && !paused && stepIndex < Step.values().length; }
    public boolean isCompleted() { return completed; }
    public boolean isPaused() { return paused && !completed; }
    public boolean canGoBack() { return isActive() && stepIndex > 0; }
    public int totalSteps() { return Step.values().length; }

    public Step currentStep() {
        return isActive() ? Step.values()[stepIndex] : null;
    }

    /** Consumes the one-shot completion message if the tour just finished. */
    public String consumeCompletionToast() {
        String msg = completionToast;
        completionToast = null;
        return msg;
    }

    /** Starts the tour automatically on first visit unless already paused or completed. */
    public void ensureStartedForNewSession() {
        if (!completed && !paused && !active) {
            active = true;
            resetMoveAnchor();
            save();
        }
    }

    /** Restarts the tour from step 1 (callable from keyboard, mouse, or controller via the editor menu). */
    public void replay() {
        stepIndex = 0;
        active = true;
        completed = false;
        paused = false;
        completionToast = null;
        resetMoveAnchor();
        save();
    }

    /** Resumes a paused tour right where the creator left off. */
    public void resume() {
        if (completed) {
            replay();
            return;
        }
        paused = false;
        active = true;
        resetMoveAnchor();
        save();
    }

    /** Pauses and hides the tour without losing progress so it can be resumed later. */
    public void pause() {
        if (completed) return;
        paused = true;
        active = false;
        save();
    }

    /** Skips the current step and moves to the next (finishing the tour if on the last step). */
    public void skipStep() {
        if (!isActive()) return;
        advance();
    }

    /** Returns to the previous tour step so creators can review an earlier step at any time. */
    public boolean previousStep() {
        if (!canGoBack()) return false;
        stepIndex--;
        completed = false;
        active = true;
        paused = false;
        resetMoveAnchor();
        save();
        return true;
    }

    // ------------------------------------------------------------------ First-template celebration

    /** Triggers the one-time first-clear celebration when a creator finishes a template level in playtest. */
    public boolean triggerFirstTemplateClear() {
        if (celebratedFirstClear) return false;
        celebratedFirstClear = true;
        celebrationFrames = CELEBRATION_DURATION_FRAMES;
        save();
        return true;
    }

    public boolean isCelebrationVisible() { return celebrationFrames > 0; }
    public int celebrationFramesRemaining() { return celebrationFrames; }
    public void tickCelebration() { if (celebrationFrames > 0) celebrationFrames--; }
    public void dismissCelebration() { celebrationFrames = 0; }
    public void showCelebrationPreview() { celebrationFrames = CELEBRATION_DURATION_FRAMES; }

    /** Returns the localized instruction tailored to the creator's active input device. */
    public String instruction(Step step, boolean controller, ControllerPromptStyle style) {
        Objects.requireNonNull(step, "step");
        ControllerPromptStyle pad = style == null ? ControllerPromptStyle.forName("") : style;
        return switch (step) {
            case MOVE_VIEW -> controller
                    ? UiMessages.text("editor.welcome.tour.step_move_pad")
                    : UiMessages.text("editor.welcome.tour.step_move_kb");
            case PAINT_GROUND -> controller
                    ? UiMessages.text("editor.welcome.tour.step_paint_pad", Map.of("confirm", pad.confirm()))
                    : UiMessages.text("editor.welcome.tour.step_paint_kb");
            case PLACE_ENEMY -> controller
                    ? UiMessages.text("editor.welcome.tour.step_enemy_pad", Map.of("confirm", pad.confirm()))
                    : UiMessages.text("editor.welcome.tour.step_enemy_kb");
            case DRAW_SPRITE -> controller
                    ? UiMessages.text("editor.welcome.tour.step_sprite_pad", Map.of("menu", pad.start()))
                    : UiMessages.text("editor.welcome.tour.step_sprite_kb");
            case PLAYTEST -> controller
                    ? UiMessages.text("editor.welcome.tour.step_play_pad", Map.of("menu", pad.start()))
                    : UiMessages.text("editor.welcome.tour.step_play_kb");
            case RETURN_TO_EDITOR -> controller
                    ? UiMessages.text("editor.welcome.tour.step_return_pad")
                    : UiMessages.text("editor.welcome.tour.step_return_kb");
            case SAVE_PROJECT -> controller
                    ? UiMessages.text("editor.welcome.tour.step_save_pad", Map.of("menu", pad.start()))
                    : UiMessages.text("editor.welcome.tour.step_save_kb");
            case SHARE_LEVEL -> controller
                    ? UiMessages.text("editor.welcome.tour.step_share_pad", Map.of("menu", pad.start()))
                    : UiMessages.text("editor.welcome.tour.step_share_kb");
        };
    }

    // ------------------------------------------------------------------ Real editor action hooks

    public boolean recordCursorPosition(int worldX, int worldY) {
        if (!isActive() || currentStep() != Step.MOVE_VIEW) return false;
        if (!moveAnchorSet) {
            moveAnchorX = worldX;
            moveAnchorY = worldY;
            moveAnchorSet = true;
            return false;
        }
        if (Math.hypot(worldX - moveAnchorX, worldY - moveAnchorY) >= MOVE_THRESHOLD_PX) {
            advance();
            return true;
        }
        return false;
    }

    public boolean recordCameraPan(int dx, int dy) {
        if (!isActive() || currentStep() != Step.MOVE_VIEW) return false;
        panAccumulated += Math.abs(dx) + Math.abs(dy);
        if (panAccumulated >= MOVE_THRESHOLD_PX) {
            advance();
            return true;
        }
        return false;
    }

    public boolean recordTerrainPainted() {
        return advanceIf(Step.PAINT_GROUND);
    }

    public boolean recordObjectPlaced() {
        return advanceIf(Step.PLACE_ENEMY);
    }

    public boolean recordSpriteStudioEdited() {
        return advanceIf(Step.DRAW_SPRITE);
    }

    public boolean recordPlaytestStarted() {
        return advanceIf(Step.PLAYTEST);
    }

    public boolean recordPlaytestReturned() {
        return advanceIf(Step.RETURN_TO_EDITOR);
    }

    public boolean recordProjectSaved() {
        return advanceIf(Step.SAVE_PROJECT);
    }

    /** Completes step 8 ONLY when a playable level or campaign was really shared or exported. */
    public boolean recordLevelSharedOrExported() {
        return advanceIf(Step.SHARE_LEVEL);
    }

    private boolean advanceIf(Step expected) {
        if (!isActive() || currentStep() != expected) return false;
        advance();
        return true;
    }

    private void advance() {
        stepIndex++;
        resetMoveAnchor();
        if (stepIndex >= Step.values().length) {
            completed = true;
            active = false;
            paused = false;
            completionToast = UiMessages.text("editor.welcome.tour.completed");
        }
        save();
    }

    private void resetMoveAnchor() {
        moveAnchorSet = false;
        panAccumulated = 0;
    }

    private void load() {
        if (!Files.isRegularFile(stateFile)) {
            stepIndex = 0;
            active = false;
            completed = false;
            paused = false;
            celebratedFirstClear = false;
            return;
        }
        try {
            PersistedState persisted = mapper.readValue(Files.readAllBytes(stateFile), PersistedState.class);
            if (persisted != null) {
                stepIndex = Math.clamp(persisted.stepIndex(), 0, Step.values().length);
                completed = persisted.completed() || stepIndex >= Step.values().length;
                paused = persisted.paused() && !completed;
                active = persisted.active() && !completed && !paused;
                celebratedFirstClear = persisted.celebratedFirstClear();
            }
        } catch (IOException | IllegalArgumentException failure) {
            LOGGER.warning("Ignoring unreadable guided tour state: " + failure.getMessage());
        }
    }

    private void save() {
        try {
            Path parent = stateFile.getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tmp = Files.createTempFile(parent, ".tour-", ".json.tmp");
            try {
                Files.write(tmp, mapper.writeValueAsBytes(new PersistedState(
                        stepIndex, active, completed, paused, celebratedFirstClear)));
                Files.move(tmp, stateFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException failure) {
            LOGGER.warning("Unable to persist guided tour state: " + failure.getMessage());
        }
    }
}
