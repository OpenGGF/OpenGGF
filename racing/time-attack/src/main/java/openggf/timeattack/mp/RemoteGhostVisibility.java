package openggf.timeattack.mp;

import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.mods.run.GhostPose;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Presentation envelope over the last drawable network pose of each room slot. */
final class RemoteGhostVisibility {
    // Use the existing short presentation fade cadence for both directions.
    static final int FADE_FRAMES = PaletteFadePresentation.ROM_FADE_FRAMES;

    private static final class Slot {
        GhostPose pose;
        int visibleFrames;
        boolean streaming;
    }

    private final Map<String, Slot> slots = new LinkedHashMap<>();

    List<GhostPose> advance(List<GhostPose> streaming) {
        for (GhostPose pose : streaming) {
            Slot slot = slots.computeIfAbsent(pose.slotId(), ignored -> new Slot());
            slot.pose = pose;
            slot.streaming = true;
        }
        List<GhostPose> visible = new ArrayList<>(slots.size());
        var iterator = slots.values().iterator();
        while (iterator.hasNext()) {
            Slot slot = iterator.next();
            boolean retiring = !slot.streaming;
            slot.streaming = false;
            slot.visibleFrames = Math.min(FADE_FRAMES, slot.visibleFrames + (retiring ? -1 : 1));
            if (slot.visibleFrames == 0) {
                iterator.remove();
                continue;
            }
            GhostPose pose = slot.pose;
            float opacity = pose.opacity() * slot.visibleFrames / FADE_FRAMES;
            visible.add(new GhostPose(pose.slotId(), pose.characterCode(), pose.pose(),
                    pose.nameplate(), opacity, pose.appearance(), retiring));
        }
        return List.copyOf(visible);
    }

    void clear() {
        slots.clear();
    }
}
