package com.openggf.level.objects;

/**
 * Opt-in for objects whose on-screen routine, not their constructor, writes the palette colours
 * their own art draws with.
 *
 * <p>Stageplay prepares a Posed or Puppet picture of an object from another set by constructing it
 * once in a disposable source world, with no frame step and no update. An object that writes its
 * colours each frame it is visible would otherwise be captured with the level palette's colours.
 * Preparation calls {@link #prepareDirectedAppearance()} once, after construction and before the
 * picture is captured.
 *
 * <p>An implementation applies, and resolves immediately, only the palette writes its own visible
 * routine would make on its first on-screen frame, citing that routine. It must not advance AI,
 * timers, scripts or counters, spawn children, or change anything the gameplay update reads.
 */
public interface DirectedAppearancePreparation {
    void prepareDirectedAppearance();
}
