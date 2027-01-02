package com.openggf.game.internal;

/** Internal zone policy: keep native gameplay bounds while centering their viewport. */
public interface NativeArenaCameraFraming {
    /** Resolve the active zone policy here so cameras do not depend on level orchestration. */
    static NativeArenaCameraFraming current() {
        var level = com.openggf.game.GameServices.levelOrNull();
        return level != null && level.getZoneFeatureProvider() instanceof NativeArenaCameraFraming framing
                ? framing : null;
    }

    boolean centerNativeArenaCamera();

    /** Optional fixed 320px camera origin. Wider views center on it; Y is independent.
     * The zone owns activation/retirement and captures the anchor for rewind.
     */
    default java.util.OptionalInt lockedNativeHorizontalCamera() { return java.util.OptionalInt.empty(); }

    /** How far the original camera travels inside that room on either side of the fixed origin. */
    default int lockedNativeHorizontalReach() { return 0; }

    /** Whether the view scrolls to the fixed origin at the player's pace. Otherwise it moves there at once. */
    default boolean easesToLockedHorizontalCamera() { return false; }

    /** Optional presentation origin for a native screen-coordinate scene.
     * Its 320px window no longer describes the gameplay world's camera bounds;
     * the bounds mask must use this origin without changing those native words.
     */
    default java.util.OptionalInt presentationNativeHorizontalOrigin() { return java.util.OptionalInt.empty(); }

    /** Whether the scene draws its own widescreen margins around the native window.
     * The native-bounds mask would otherwise cover that presentation extension.
     */
    default boolean ownsWidescreenMargins() { return false; }

    /** Whether an auto-scroll currently writes the native camera bounds to the camera
     * position every frame, so they track the moving 320px window instead of a finite
     * arena. The world beyond that window scrolls into view, and the scroll may wrap the
     * camera back by a loop distance; the native-bounds mask must not conceal it.
     */
    default boolean nativeBoundsFollowAutoScroll() { return false; }
}
