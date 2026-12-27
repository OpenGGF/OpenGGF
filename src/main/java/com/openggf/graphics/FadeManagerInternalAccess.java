package com.openggf.graphics;

/** Engine composition bridge; graphics consumes host semantics without resolving a world. */
public final class FadeManagerInternalAccess {
    private FadeManagerInternalAccess() {
    }

    /** Both paths release the outgoing picture. Only normal completion opens the destination. */
    public record ScopedCompletion(Runnable release, Runnable destination, Runnable onCancel) implements Runnable {
        @Override public void run() {
            release.run();
            destination.run();
        }

        void cancel() {
            release.run();
            onCancel.run();
        }
    }

    public static void bindWhiteFadePresentation(FadeManager fade, boolean paletteWhiteFade,
                                                 int fromWhiteVintsPerStep) {
        java.util.Objects.requireNonNull(fade, "fade")
                .bindWhiteFadePresentation(paletteWhiteFade, fromWhiteVintsPerStep);
    }

    public static boolean isNextUpdateDeferred(FadeManager fade) {
        return fade.isNextUpdateDeferred();
    }

    /** Release an indefinite field while preserving in-flight fades and timed holds. */
    public static void releaseHeldOverlayForImmediatePaletteLoad(FadeManager fade) {
        fade.releaseHeldOverlayForImmediatePaletteLoad();
    }

    /** Native palette routines may retain counted waits after their colour steps. */
    public static void startFadeFromWhite(FadeManager fade, Runnable onComplete, int terminalNoOpFrames) {
        java.util.Objects.requireNonNull(fade, "fade").startFadeFromWhite(onComplete, terminalNoOpFrames);
    }

    public static void startFadeToWhite(FadeManager fade, Runnable onComplete, int passesPerChannel) {
        if (passesPerChannel < 7) throw new IllegalArgumentException("Whiteout must reach white");
        java.util.Objects.requireNonNull(fade, "fade").startFadeToWhite(onComplete, 0, passesPerChannel);
    }
}
