package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The voice channel says one line at a time, for each clip's length, and drops stale lines. */
class VoiceChannelTest {
    private static final Map<String, Integer> LENGTH = Map.of("a", 30, "b", 20, "c", 10, "d", 5);

    private final List<String> said = new ArrayList<>();
    private long tick;
    private final List<String> unplayable = new ArrayList<>();
    private final VoiceChannel channel = new VoiceChannel(LENGTH::get,
            id -> unplayable.contains(id) ? false : said.add(tick + ":" + id));

    private void runTo(long end) {
        while (tick < end) channel.tick(++tick);
    }

    @Test void linesFollowEachOtherWithoutOverlap() {
        channel.tick(tick);
        channel.say("a");
        channel.say("b");
        channel.say("c");
        runTo(100);
        assertEquals(List.of("0:a", "30:b", "50:c"), said);
    }

    @Test void aQuietChannelStartsALineOnTheSameTick() {
        runTo(7);
        channel.say("d");
        runTo(40);
        channel.say("c");
        assertEquals(List.of("7:d", "40:c"), said);
    }

    @Test void aNewerPickReplacesTheGroupsWaitingLinesButNotTheOneBeingSaid() {
        channel.say("a");                       // someone else's line, playing
        channel.sayLatest("pick-0", "b", "c");  // waiting
        channel.sayLatest("pick-1", "d");       // another player's pick, waiting
        runTo(10);
        channel.sayLatest("pick-0", "c", "d");  // player 0 changes their mind before "b" is said
        runTo(200);
        assertEquals(List.of("0:a", "30:d", "35:c", "45:d"), said);
    }

    @Test void aCueDropsEverythingWaitingAndOnlyWaitsForTheLineBeingSaid() {
        channel.say("a");
        channel.say("b");
        channel.say("c");
        runTo(12);
        channel.cue("d");
        runTo(200);
        assertEquals(List.of("0:a", "30:d"), said);
    }

    @Test void aLineTheHostDidNotStartHoldsNothing() {
        unplayable.add("a");
        channel.say("a");
        channel.say("b");
        runTo(100);
        assertEquals(List.of("0:b"), said);
    }

    @Test void aScreenChangeDropsOnlyLinesQueuedBeforeIt() {
        channel.say("a");
        channel.say("b");     // queued on tick 0: stale after a change asked for on tick 3
        runTo(3);
        channel.say("c");     // queued with the change itself: still said
        runTo(9);
        channel.dropQueuedBefore(3);
        channel.say("d");     // the new screen's line
        runTo(200);
        assertEquals(List.of("0:a", "30:c", "40:d"), said);
        assertEquals(List.of(), channel.waiting());
    }
}
