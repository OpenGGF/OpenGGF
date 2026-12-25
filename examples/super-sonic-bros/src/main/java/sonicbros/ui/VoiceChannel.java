package sonicbros.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * The game's one voice channel, as in an arcade fighter's announcer: lines play one after
 * another and never on top of each other. A line starts at once when the channel is quiet, or
 * waits for the line before it to finish, judged by the clip's measured length
 * ({@link VoiceClips}). Everything runs on the scene's tick count, so a replay of the same
 * inputs on the same host says the same lines on the same ticks. A line the host did not start
 * (its clip unavailable, or playback suppressed, as in a host without audio) holds nothing.
 *
 * <ul>
 *   <li>{@link #say} queues a line behind whatever is waiting.</li>
 *   <li>{@link #sayLatest} replaces a group's waiting lines: picking a new fighter before the
 *       last pick's lines have been said drops them instead of building a backlog.</li>
 *   <li>{@link #cue} is a line tied to a moment (the countdown, "Game!"): anything still
 *       waiting is out of date and dropped, so the cue only waits for the line being said.</li>
 *   <li>{@link #dropQueuedBefore} drops lines queued before a tick; the game calls it when a
 *       screen change completes, so the old screen's leftovers are not said over the new one.</li>
 * </ul>
 * A line already being said always finishes: the mod cannot stop a sound effect once started.
 * A line the {@linkplain #setAllowed filter} rejects (fighter voices or the announcer switched
 * off) is never queued, so it holds nothing.
 */
public final class VoiceChannel {
    private record Line(String id, String group, long queued) { }

    private final ToIntFunction<String> lengthTicks;
    private final Predicate<String> player;
    private final ArrayDeque<Line> waiting = new ArrayDeque<>();
    private Predicate<String> allowed = id -> true;
    private long now;
    private long quietAt;

    /**
     * @param lengthTicks each line's length in ticks
     * @param player      starts a line (plays its clip); false when the host did not start it
     */
    public VoiceChannel(ToIntFunction<String> lengthTicks, Predicate<String> player) {
        this.lengthTicks = Objects.requireNonNull(lengthTicks, "lengthTicks");
        this.player = Objects.requireNonNull(player, "player");
    }

    /** Sets which lines may be said; the rest are dropped when they are asked for. */
    public void setAllowed(Predicate<String> allowed) {
        this.allowed = Objects.requireNonNull(allowed, "allowed");
    }

    /** Advances to {@code tick} and starts the next waiting line if the channel has gone quiet. */
    public void tick(long tick) {
        now = tick;
        drain();
    }

    /** Queues {@code id} behind the waiting lines. */
    public void say(String id) {
        if (allowed.test(id)) waiting.add(new Line(id, null, now));
        drain();
    }

    /** Drops {@code group}'s waiting lines, then queues {@code ids} in order as that group. */
    public void sayLatest(String group, String... ids) {
        Objects.requireNonNull(group, "group");
        waiting.removeIf(l -> group.equals(l.group()));
        for (String id : ids) if (allowed.test(id)) waiting.add(new Line(id, group, now));
        drain();
    }

    /** Drops every waiting line, then queues {@code id}. */
    public void cue(String id) {
        waiting.clear();
        say(id);
    }

    /**
     * Keeps, in order, only the waiting lines that can be said in full by {@code deadline}, so a
     * line cued then (the countdown's "Three!") starts on time; the rest are dropped. The line
     * being said always finishes.
     */
    public void fitBefore(long deadline) {
        long end = Math.max(now, quietAt);
        for (java.util.Iterator<Line> it = waiting.iterator(); it.hasNext(); ) {
            long length = Math.max(1, lengthTicks.applyAsInt(it.next().id()));
            if (end + length > deadline) it.remove();
            else end += length;
        }
    }

    /** Drops waiting lines that were queued before {@code tick}. */
    public void dropQueuedBefore(long tick) {
        waiting.removeIf(l -> l.queued() < tick);
    }

    /** The tick the line being said ends on (the channel is quiet from then). */
    public long quietAt() {
        return quietAt;
    }

    /** The ids still waiting, oldest first. */
    public List<String> waiting() {
        List<String> ids = new ArrayList<>();
        for (Line l : waiting) ids.add(l.id());
        return ids;
    }

    private void drain() {
        while (!waiting.isEmpty() && now >= quietAt) {
            Line line = waiting.poll();
            if (player.test(line.id())) quietAt = now + Math.max(1, lengthTicks.applyAsInt(line.id()));
        }
    }
}
