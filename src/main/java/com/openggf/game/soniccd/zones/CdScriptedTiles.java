package com.openggf.game.soniccd.zones;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot;
import com.openggf.game.soniccd.objects.common.CdGlobalAnimations;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.level.animation.StageRingAnimationFrameProvider;

import java.util.ArrayList;
import java.util.List;

/** CD tile scripts whose displayed art is determined by their current step. */
public abstract class CdScriptedTiles implements AnimatedPatternManager, StageRingAnimationFrameProvider,
        RewindSnapshottable<PatternAnimatorSnapshot> {
    private record Window(int firstTile, Pattern[] initial) { }

    protected final Level level;
    protected final byte[] timers;
    protected final byte[] steps;
    private final List<Window> windows = new ArrayList<>();
    private final boolean[] published;

    protected CdScriptedTiles(Level level, int slots) {
        this.level = level;
        timers = new byte[slots];
        steps = new byte[slots];
        published = new boolean[slots];
    }

    // A camera or boss-door gate can hold a script before its first write.
    // Keep the untouched tiles once per level, outside the rewind history.
    protected final void addWindow(int firstTile, int count) {
        Pattern[] initial = new Pattern[count];
        for (int i = 0; i < count; i++) {
            initial[i] = new Pattern();
            initial[i].copyFrom(level.getPattern(firstTile + i));
        }
        windows.add(new Window(firstTile, initial));
    }

    protected abstract byte[] frameData(int slot, int step);

    protected final void publish(int slot) {
        published[slot] = true;
        repaint(slot);
    }

    private void repaint(int slot) {
        var window = windows.get(slot);
        byte[] art = published[slot] ? frameData(slot, steps[slot] & 0xFF) : null;
        var graphics = GameServices.graphics();
        boolean textures = graphics != null && graphics.isGlInitialized();
        boolean batch = textures && PatternAtlasInternalAccess.beginEmbeddedBatch(graphics);
        try {
            byte[] tile = new byte[Pattern.PATTERN_SIZE_IN_ROM];
            for (int i = 0; i < window.initial().length; i++) {
                int index = window.firstTile() + i;
                Pattern dest = level.getPattern(index);
                if (art == null) {
                    dest.copyFrom(window.initial()[i]);
                } else {
                    System.arraycopy(art, i * tile.length, tile, 0, tile.length);
                    dest.fromSegaFormat(tile);
                }
                if (textures) graphics.updatePatternTexture(dest, index);
            }
        } finally {
            if (batch) graphics.endPatternAtlasBatch();
        }
    }

    @Override public final int stageRingAnimationFrame() { return CdGlobalAnimations.currentRingFrame(); }
    @Override public final String key() { return "pattern-animator"; }

    @Override
    public final PatternAnimatorSnapshot capture() {
        var slots = new PatternAnimatorSnapshot.HandlerCounter[windows.size()];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = new PatternAnimatorSnapshot.HandlerCounter(timers[i], steps[i], published[i] ? 1 : 0);
        }
        return new PatternAnimatorSnapshot(new PatternAnimatorSnapshot.ScriptCounter[0], slots, null);
    }

    @Override
    public final void restore(PatternAnimatorSnapshot snapshot) {
        for (int i = 0; i < windows.size(); i++) {
            var slot = snapshot.handlerCounters()[i];
            timers[i] = (byte) slot.slot0();
            steps[i] = (byte) slot.slot1();
            published[i] = slot.slot2() != 0;
            repaint(i);
        }
    }
}
