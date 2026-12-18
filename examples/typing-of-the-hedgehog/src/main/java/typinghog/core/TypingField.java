package typinghog.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The typing rules for everything currently on screen, independent of drawing and the engine.
 *
 * <p>Targets are added with a prompt and an urgency (frames until they strike; smaller is more
 * urgent). A character that begins an unlocked target's prompt locks the most urgent such
 * target; later characters must continue the locked prompt. A wrong character is an error: it
 * does not advance and is reported so the caller can break the chain. Backspace releases the
 * lock and starts that prompt over. A completed prompt reports {@link Kind#COMPLETE} and leaves
 * the field.
 *
 * <p>An {@linkplain #addInterrupt interrupt target} (such as a boss dodge word) can be
 * multiplexed into mid-phrase: while locked on a normal prompt, typing a character that is not
 * its next expected character but leads a typeable interrupt target at progress 0 parks the
 * locked prompt (keeping its progress) and locks the interrupt without raising an error. Ties
 * go to the locked prompt. When the interrupt completes, is removed, becomes untypeable, or is
 * released with Backspace, the parked prompt is re-locked automatically at its saved progress.
 */
public final class TypingField {
    /** What one typed character did. */
    public enum Kind { LOCK, HIT, COMPLETE, ERROR, RELEASE, IGNORED }

    /**
     * One outcome; {@code target} is -1 for errors with nothing locked and for ignored input.
     * On {@link Kind#COMPLETE}, {@code perfect} is true when the target had no errors or
     * Backspace releases while being typed.
     */
    public record Event(Kind kind, int target, int index, boolean perfect) {
        public Event(Kind kind, int target, int index) {
            this(kind, target, index, false);
        }
    }

    /** A target's live typing state. */
    public static final class Target {
        final int id;
        final Prompt prompt;
        final boolean interrupt;
        int urgency;
        int progress;
        boolean typeable = true;
        boolean flawed;
        Target(int id, Prompt prompt, int urgency, boolean interrupt) {
            this.id = id;
            this.prompt = prompt;
            this.urgency = urgency;
            this.interrupt = interrupt;
        }
        public int id() { return id; }
        public Prompt prompt() { return prompt; }
        public int progress() { return progress; }
        public int urgency() { return urgency; }
        public boolean typeable() { return typeable; }
        public boolean interrupt() { return interrupt; }
    }

    private final Map<Integer, Target> targets = new LinkedHashMap<>();
    private final boolean capitals;
    private int locked = -1;
    private int parked = -1;
    private int nextId = 1;

    public TypingField(boolean capitals) {
        this.capitals = capitals;
    }

    /** Adds a target and returns its id. */
    public int add(Prompt prompt, int urgency) {
        return add(prompt, urgency, false);
    }

    /** Adds an interrupt target (e.g. a dodge word that can be multiplexed into mid-phrase). */
    public int addInterrupt(Prompt prompt, int urgency) {
        return add(prompt, urgency, true);
    }

    private int add(Prompt prompt, int urgency, boolean interrupt) {
        Objects.requireNonNull(prompt, "prompt");
        int id = nextId++;
        targets.put(id, new Target(id, prompt, urgency, interrupt));
        return id;
    }

    /** Updates how soon a target strikes; the most urgent unlocked match wins a lock. */
    public void setUrgency(int id, int urgency) {
        Target target = targets.get(id);
        if (target != null) target.urgency = urgency;
    }

    /** Hides or shows a target's prompt (a surfacing badnik's word exists only while visible). */
    public void setTypeable(int id, boolean typeable) {
        Target target = targets.get(id);
        if (target == null) return;
        target.typeable = typeable;
        if (!typeable) {
            if (locked == id) {
                locked = -1;
                target.progress = 0;
                resumeParked();
            } else if (parked == id) {
                parked = -1;
                target.progress = 0;
            }
        }
    }

    /**
     * Pre-types the first {@code characters} of an untouched target (an assist power); never
     * completes it, so the player still types the rest.
     */
    public void assist(int id, int characters) {
        Target target = targets.get(id);
        if (target == null || target.progress != 0) return;
        String typed = target.prompt.typed();
        int progress = Math.max(0, Math.min(characters, typed.length() - 1));
        // Never stop on a space: a space cannot start a lock, so the phrase would be untypeable.
        while (progress > 0 && typed.codePointAt(progress) == ' ') progress--;
        target.progress = progress;
    }

    /** Removes a target that left without being typed (it struck, fled or was destroyed). */
    public void remove(int id) {
        targets.remove(id);
        if (locked == id) {
            locked = -1;
            resumeParked();
        } else if (parked == id) {
            parked = -1;
        }
    }

    public void clear() {
        targets.clear();
        locked = -1;
        parked = -1;
    }

    public int locked() { return locked; }
    public int parked() { return parked; }
    public Target target(int id) { return targets.get(id); }
    public List<Target> targets() { return List.copyOf(targets.values()); }

    /** Next expected normalised code point of the locked target, or -1 when nothing is locked. */
    public int expectedChar() {
        return expectedCharOf(locked);
    }

    /** Next expected normalised code point of the parked target, or -1 when nothing is parked. */
    public int parkedExpectedChar() {
        return expectedCharOf(parked);
    }

    private int expectedCharOf(int id) {
        if (id < 0) return -1;
        Target target = targets.get(id);
        if (target == null || !target.typeable || target.progress >= target.prompt.typed().length()) return -1;
        return target.prompt.typed().codePointAt(target.progress);
    }

    /** True when some visible target's prompt already starts with this character. */
    public boolean leadInUse(int lead) {
        for (Target target : targets.values()) {
            if (target.typeable && target.progress == 0 && target.prompt.lead() == lead) return true;
        }
        return false;
    }

    /** Releases the current lock (Backspace). Re-locks any parked prompt at its saved progress. */
    public Event release() {
        if (locked < 0) return new Event(Kind.IGNORED, -1, 0);
        int id = locked;
        locked = -1;
        Target target = targets.get(id);
        if (target != null) {
            target.progress = 0;
            target.flawed = true;
        }
        Target resumed = resumeParked();
        if (resumed != null) resumed.flawed = true;
        return new Event(Kind.RELEASE, id, 0);
    }

    /** Applies one typed character. */
    public Event type(int codePoint) {
        int typed = Prompt.normalise(codePoint, capitals);
        if (locked >= 0) {
            Target target = targets.get(locked);
            if (target == null || !target.typeable) {
                locked = -1;
                resumeParked();
            } else {
                int expected = target.prompt.typed().codePointAt(target.progress);
                if (expected == typed) return advance(target);
                if (!target.interrupt && typed != ' ') {
                    Target interrupt = matchInterrupt(typed);
                    if (interrupt != null) {
                        parked = locked;
                        locked = interrupt.id;
                        Event step = advance(interrupt);
                        return step.kind() == Kind.COMPLETE ? step : new Event(Kind.LOCK, interrupt.id, step.index());
                    }
                }
                target.flawed = true;
                return new Event(Kind.ERROR, target.id, target.progress);
            }
        }
        if (typed == ' ') return new Event(Kind.IGNORED, -1, 0);
        Target best = null;
        for (Target target : targets.values()) {
            if (!target.typeable || target.prompt.typed().codePointAt(target.progress) != typed) continue;
            if (best == null || target.urgency < best.urgency) best = target;
        }
        if (best == null) return new Event(Kind.ERROR, -1, 0);
        locked = best.id;
        Event step = advance(best);
        return step.kind() == Kind.COMPLETE ? step : new Event(Kind.LOCK, best.id, step.index());
    }

    private Target matchInterrupt(int typed) {
        Target best = null;
        for (Target candidate : targets.values()) {
            if (!candidate.typeable || !candidate.interrupt || candidate.progress != 0) continue;
            if (candidate.prompt.lead() != typed) continue;
            if (best == null || candidate.urgency < best.urgency) best = candidate;
        }
        return best;
    }

    private Target resumeParked() {
        if (parked < 0) return null;
        Target target = targets.get(parked);
        parked = -1;
        if (target != null && target.typeable) {
            locked = target.id;
            return target;
        }
        return null;
    }

    /** Applies a run of typed characters, in order. */
    public List<Event> type(String text) {
        List<Event> events = new ArrayList<>();
        text.codePoints().forEach(cp -> events.add(type(cp)));
        return events;
    }

    private Event advance(Target target) {
        int index = target.progress;
        target.progress += Character.charCount(target.prompt.typed().codePointAt(index));
        if (target.progress >= target.prompt.typed().length()) {
            targets.remove(target.id);
            locked = -1;
            resumeParked();
            return new Event(Kind.COMPLETE, target.id, index, !target.flawed);
        }
        return new Event(Kind.HIT, target.id, index);
    }
}
