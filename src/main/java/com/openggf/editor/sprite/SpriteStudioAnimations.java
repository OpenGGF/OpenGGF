package com.openggf.editor.sprite;

import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Animation;
import com.openggf.level.objects.creation.CreationDefinition.Frame;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationDefinition.Step;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Keeps a creation's animations true while its frames are added, removed and reordered. */
public final class SpriteStudioAnimations {
    static final int DEFAULT_DURATION = 8;
    /** How long a one-shot animation rests on its last frame before a preview starts it again. */
    private static final int ONCE_REST = 45;

    private SpriteStudioAnimations() { }

    /** The roles worth drawing for a behaviour; any other role shows the idle animation in play. */
    public static List<Role> roles(CreationBehaviour behaviour) {
        return switch (behaviour) {
            case CreationBehaviour.Enemy ignored -> List.of(Role.values());
            case CreationBehaviour.Platform ignored -> List.of(Role.IDLE, Role.MOVE);
            case CreationBehaviour.Spring ignored -> List.of(Role.IDLE, Role.ACTION);
            case CreationBehaviour.Pickup ignored -> List.of(Role.IDLE);
            case CreationBehaviour.Talker ignored -> List.of(Role.IDLE, Role.ACTION);
            case CreationBehaviour.Solid ignored -> List.of(Role.IDLE);
            case CreationBehaviour.Scenery scenery -> scenery.actions().has(CreationBehaviour.Option.DEVICE) ? List.of(Role.IDLE, Role.ACTION) : List.of(Role.IDLE);
            case CreationBehaviour.Hazard ignored -> List.of(Role.IDLE);
        };
    }

    public static Animation own(CreationDefinition creation, Role role) {
        for (Animation animation : creation.animations()) if (animation.role() == role) return animation;
        return null;
    }

    /** The step showing at {@code tick} sixtieths of a second. A one-shot repeats after a rest when previewed. */
    public static int stepAt(Animation animation, long tick, boolean preview) {
        List<Step> steps = animation.steps();
        int count = steps.size();
        if (count == 1) return 0;
        int cycle = animation.loop() == Loop.PING_PONG ? 2 * count - 2 : count;
        long total = 0;
        for (int i = 0; i < cycle; i++) total += steps.get(fold(i, count)).duration();
        if (animation.loop() == Loop.ONCE) {
            if (preview) tick = Math.floorMod(tick, total + ONCE_REST);
            if (tick >= total) return count - 1;
        } else tick = Math.floorMod(tick, total);
        for (int i = 0; i < cycle; i++) {
            tick -= steps.get(fold(i, count)).duration();
            if (tick < 0) return fold(i, count);
        }
        return count - 1;
    }

    public static int frameAt(Animation animation, long tick) {
        return animation.steps().get(stepAt(animation, tick, true)).frame();
    }

    /** Times climb gently while short and faster once long. */
    public static int notch(int duration, int direction) {
        int step = duration + (direction < 0 ? -1 : 0) < 12 ? 1 : duration + (direction < 0 ? -1 : 0) < 30 ? 3 : 10;
        return Math.clamp((direction > 0 ? duration / step + 1 : (duration + step - 1) / step - 1) * step, 1, 600);
    }

    private static int fold(int index, int count) { return index < count ? index : 2 * count - 2 - index; }

    static CreationDefinition with(CreationDefinition creation, List<Frame> frames, List<Animation> animations) {
        return new CreationDefinition(creation.id(), creation.name(), creation.width(), creation.height(), creation.palette(),
                frames, animations, creation.hitbox(), creation.behaviour());
    }

    static CreationDefinition withAnimation(CreationDefinition creation, Animation next) {
        var animations = new ArrayList<>(creation.animations());
        animations.removeIf(animation -> animation.role() == next.role());
        animations.add(next);
        animations.sort(java.util.Comparator.comparing(Animation::role));
        return with(creation, creation.frames(), animations);
    }

    /**
     * Puts a frame at {@code index} and plays it right after the frame before it, so a creator who
     * only adds pictures gets a moving sprite without meeting animation steps.
     */
    static CreationDefinition insert(CreationDefinition creation, int index, Frame frame, Role role) {
        var frames = new ArrayList<>(creation.frames());
        frames.add(index, frame);
        int before = index - 1;
        Role target = playing(creation, before, role);
        var animations = new ArrayList<Animation>();
        for (Animation animation : creation.animations()) {
            var steps = new ArrayList<Step>();
            for (Step step : animation.steps()) steps.add(step.frame() >= index ? new Step(step.frame() + 1, step.duration()) : step);
            if (animation.role() == target && steps.size() < CreationDefinition.MAX_STEPS) {
                int at = steps.size();
                for (int i = 0; i < steps.size(); i++) if (steps.get(i).frame() == before) at = i + 1;
                steps.add(at, new Step(index, steps.get(Math.max(0, at - 1)).duration()));
            }
            animations.add(new Animation(animation.role(), animation.loop(), steps));
        }
        return with(creation, frames, animations);
    }

    /** The animation a new frame joins: the chosen one, else one that shows the frame before it, else idle. */
    private static Role playing(CreationDefinition creation, int frame, Role chosen) {
        if (own(creation, chosen) != null) return chosen;
        for (Animation animation : creation.animations())
            for (Step step : animation.steps()) if (step.frame() == frame) return animation.role();
        return Role.IDLE;
    }

    static CreationDefinition remove(CreationDefinition creation, int index) {
        var frames = new ArrayList<>(creation.frames());
        frames.remove(index);
        var animations = new ArrayList<Animation>();
        for (Animation animation : creation.animations()) {
            var steps = new ArrayList<Step>();
            for (Step step : animation.steps())
                if (step.frame() != index) steps.add(step.frame() > index ? new Step(step.frame() - 1, step.duration()) : step);
            if (steps.isEmpty()) {
                // Only idle must exist; another role goes back to showing idle.
                if (animation.role() != Role.IDLE) continue;
                steps.add(new Step(Math.min(index, frames.size() - 1), animation.steps().getFirst().duration()));
            }
            animations.add(new Animation(animation.role(), animation.loop(), steps));
        }
        return with(creation, frames, animations);
    }

    /**
     * Moves a frame in the filmstrip. An animation that played its frames in filmstrip order still
     * does, which is what dragging a frame along the strip means; a custom order keeps its pictures.
     */
    static CreationDefinition move(CreationDefinition creation, int from, int to) {
        var frames = new ArrayList<>(creation.frames());
        frames.add(to, frames.remove(from));
        var animations = new ArrayList<Animation>();
        for (Animation animation : creation.animations()) {
            boolean ordered = true;
            for (int i = 1; i < animation.steps().size(); i++)
                ordered &= animation.steps().get(i).frame() > animation.steps().get(i - 1).frame();
            var steps = new ArrayList<Step>();
            for (Step step : animation.steps()) {
                int frame = step.frame();
                if (frame == from) frame = to;
                else if (from < to && frame > from && frame <= to) frame--;
                else if (from > to && frame >= to && frame < from) frame++;
                steps.add(new Step(frame, step.duration()));
            }
            if (ordered) steps.sort(java.util.Comparator.comparingInt(Step::frame));
            animations.add(new Animation(animation.role(), animation.loop(), steps));
        }
        return with(creation, frames, animations);
    }

    static Animation steps(Animation animation, UnaryOperator<List<Step>> edit) {
        return new Animation(animation.role(), animation.loop(), edit.apply(new ArrayList<>(animation.steps())));
    }
}
