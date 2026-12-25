package com.openggf.game.nativemenu;

import com.openggf.control.InputHandler;
import com.openggf.game.GameplayLaunchTeam;

/** Internal host contract for a ROM-native menu outside the title provider. */
public interface NativeMenuScreen {
    default com.openggf.game.GameMode mode() { return com.openggf.game.GameMode.OPTIONS; }
    /** Native logical output rows; window aspect remains owned by the host. */
    default int presentationHeight() { return 224; }
    /** The stage and participants shown by a native screen, or null outside a stage visit. */
    default StageDisplay stageDisplay() { return null; }
    /** {@code stage} is the stage as facts; {@code teamName} names its player characters, or is null. */
    record StageDisplay(com.openggf.game.StageVisit stage, String teamName) { }

    void initialize();
    void update(InputHandler input);
    /**
     * Completes synchronous transition setup after this update's outer PLC frame
     * has finished. Loads may run their existing entry iterations here; this is
     * not another input, menu, or gameplay update.
     */
    default void afterFrame() { }
    void draw();
    void setClearColor();
    void reset();
    Exit consumeExit();

    /** {@code SPECIAL_STAGE} runs the module's armed {@link NativeMenuSpecialStage} and keeps this screen open. */
    enum Destination { NONE, LEVEL, COMPETITION, TITLE_SCREEN, SEGA_SCREEN, SPECIAL_STAGE }

    enum RetainedProgress { NONE, SPECIAL_STAGES, SPECIAL_STAGES_AND_CONTINUES }

    /** A launch team and its retained progress apply to this launch only. */
    record Exit(Destination destination, GameplayLaunchTeam team, RetainedProgress retainedProgress, int zone, int act) {
        public Exit(Destination destination, GameplayLaunchTeam team, boolean resetProgress, int zone, int act) {
            this(destination, team, resetProgress ? RetainedProgress.NONE : RetainedProgress.SPECIAL_STAGES, zone, act);
        }
        public Exit(Destination destination, GameplayLaunchTeam team, boolean resetProgress) {
            this(destination, team, resetProgress, 0, 0);
        }
        public static final Exit NONE = new Exit(Destination.NONE, null, false);
        public Exit {
            java.util.Objects.requireNonNull(destination, "destination");
            java.util.Objects.requireNonNull(retainedProgress, "retainedProgress");
            if (zone < 0 || act < 0) throw new IllegalArgumentException("Negative native launch zone/act");
        }

        public boolean resetProgress() { return retainedProgress == RetainedProgress.NONE; }
    }
}
