package mansion;

import com.openggf.mods.ModStorage;
import com.openggf.mods.state.ModSaveLoadResult;
import com.openggf.mods.state.ModSaveSlot;

import static mansion.House.*;
import static mansion.House.Page.*;

/** Navigation and checkpoint policy for the two games. Rematches still
 * belong to the album, so an expedition can never award a story sticker. */
final class AfterHours {
    final ModSaveSlot<Games> slot;
    final Games games;
    final HideAndSeek seek = new HideAndSeek();
    private final House h;
    private boolean recovered;
    private int lastRoom;
    private Page paused;

    AfterHours(House home, ModStorage storage) {
        h = home;
        slot = new ModSaveSlot<>(storage, "hours.sav", "hours.bak", new Games.Codec());
        var read = slot.load();
        games = read.value().orElseGet(Games::new);
        recovered = read.status() == ModSaveLoadResult.Status.RECOVERED;
    }

    boolean unlocked() { return h.journal.finished() || h.journal.returning || games.series > 0; }
    boolean inRun() { return paused == RUN; }
    boolean recovered() { return recovered && !slot.pending(); }

    void enter() {
        h.arrival.set(Arrival.Beat.OFF);
        h.whisper = 0;
        h.open(slot.writable() ? EXTRAS : REPLACE_GAMES, 0);
    }

    private void checkpoint() {
        if (slot.save(games).saved()) saved();
        else h.failed(slot);
    }

    void saved() {
        recovered = false;
        h.saveTime = 58;
    }

    private void choose() {
        if (games.choice == Games.NONE) h.open(DOORS, 0);
        else beginCatch();
    }

    private void beginCatch() {
        h.startRun(games.guest(games.choice), games.rule(games.choice));
        if (games.spoiled) h.tug.clean = false;
    }

    private void leaveRun() {
        h.endRun();
        h.open(games.active() ? DOORS : SCORE, 0);
    }

    void hit(boolean escaped) {
        games.hit();
        if (!games.active()) leaveRun();
        else if (escaped) {
            beginCatch();
            h.card = 0;
            h.sound = CLUNK;
        }
        checkpoint();
    }

    void caught() {
        games.cleared(h.tug.clean);
        leaveRun();
        h.sound = games.won && !games.active() ? FIT : RING;
        checkpoint();
    }

    void pause() {
        paused = h.page;
        h.sound = PAGE;
        h.open(BREAK, 0);
    }

    boolean droppingRing() {
        // After DODGE, the player has already paid for any ring left behind.
        return h.tug.phase == Tug.Phase.DODGE && h.tug.volley.loose();
    }

    /** Pause freezes the room. Walking out starts that catch over later,
     * but cannot erase a miss or reclaim a ring still on the floor. */
    private void leaveDoor() {
        boolean drop = droppingRing();
        boolean mark = !games.spoiled && !h.tug.clean;
        if (drop) games.hit();
        else if (mark) games.spoiled = true;
        h.endRun();
        if (games.active()) h.open(EXTRAS, 1);
        else h.open(SCORE, 0);
        if (drop || mark) checkpoint();
    }

    void close() {
        if (h.page == RUN || h.page == BREAK && inRun()) leaveDoor();
        if (slot.pending()) slot.retry();
    }

    int tap(MenuLayout menu, int x, int y) {
        return switch (h.page) {
            case EXTRAS -> menu.games.hit(x, y, 3);
            case REPLACE_GAMES, BREAK -> menu.confirm.hit(x, y, 2);
            case LONG_INTRO, SCORE -> menu.confirmHit(x, y) ? h.cursor : -1;
            case DOORS -> {
                int door = menu.doorHit(x, y, games.finale());
                if (door >= 0 && door != h.cursor) {
                    h.cursor = door;
                    yield -1;
                }
                yield door >= 0 || menu.confirmHit(x, y) ? h.cursor : -1;
            }
            case CABINET -> {
                int room = menu.roomHit(x, y);
                if (room >= 0 && room != h.cursor) {
                    h.cursor = room;
                    yield -1;
                }
                yield room >= 0 || menu.confirmHit(x, y) ? h.cursor : -1;
            }
            case SEEK -> {
                if (seek.beat == HideAndSeek.Beat.FIND) {
                    int i = menu.objectHit(seek, x, y);
                    if (i < 0 || seek.missed(i)) yield -1;
                    seek.point(i);
                }
                yield h.cursor;
            }
            default -> -1;
        };
    }

    void step(int direction, boolean vertical, boolean back, boolean start, boolean yes) {
        switch (h.page) {
            case REPLACE_GAMES -> {
                h.cycle(direction, 2);
                if (back || yes && h.cursor == 0) title();
                else if (yes) {
                    slot.allowReplacement();
                    h.open(EXTRAS, 0);
                    checkpoint();
                }
            }
            case EXTRAS -> {
                h.cycle(direction, 3);
                if (back) title();
                else if (yes) switch (h.cursor) {
                    case 0 -> h.open(CABINET, lastRoom);
                    case 1 -> {
                        if (!unlocked()) h.sound = CLUNK;
                        else if (games.active()) choose();
                        else h.open(LONG_INTRO, 0);
                    }
                    case 2 -> {
                        if (!h.journal.sticker(0)) h.sound = CLUNK;
                        else h.subpage(BOOK, h.book);
                    }
                }
            }
            case LONG_INTRO -> {
                if (back) h.open(EXTRAS, 1);
                else if (yes) {
                    games.deal();
                    choose();
                    checkpoint();
                }
            }
            case DOORS -> {
                if (!games.finale()) h.cycle(direction, 2);
                if (back) h.open(EXTRAS, 1);
                else if (yes) {
                    games.choice = h.cursor;
                    beginCatch();
                    checkpoint();
                }
            }
            case BREAK -> {
                h.cycle(direction, 2);
                if (back || start || yes && h.cursor == 0) h.open(paused, 0);
                else if (yes) {
                    if (paused == RUN) leaveDoor();
                    else h.open(CABINET, lastRoom);
                }
            }
            case SCORE -> {
                if (back) h.open(EXTRAS, 1);
                else if (yes) h.open(LONG_INTRO, 0);
            }
            case CABINET -> {
                h.cycle(direction * (vertical ? 5 : 1), h.rooms.length);
                lastRoom = h.cursor;
                if (back) h.open(EXTRAS, 0);
                else if (yes) {
                    games.shuffle = (games.shuffle + 1) & 65535;
                    seek.begin(h.rooms[lastRoom], games.shuffle);
                    h.open(SEEK, 0);
                    h.sound = DOOR;
                }
            }
            case SEEK -> {
                if (back || start) {
                    pause();
                    return;
                }
                HideAndSeek.Beat previous = seek.beat;
                int result = seek.step(games, direction, yes);
                if (result < 0) {
                    h.open(CABINET, lastRoom);
                    h.sound = PAGE;
                } else {
                    h.sound = result;
                    if (previous != seek.beat && seek.beat == HideAndSeek.Beat.FOUND) checkpoint();
                }
            }
            default -> throw new IllegalStateException("Unknown game page");
        }
    }

    private void title() { h.open(TITLE, h.hasSave ? 3 : 2); }
}
