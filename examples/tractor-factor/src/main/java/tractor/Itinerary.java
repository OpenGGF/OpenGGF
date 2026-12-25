package tractor;

import com.openggf.mods.scene.SceneStorage;

import java.util.List;

import static tractor.Route.*;

/** One zone pool. Start anywhere and wrap once. A skipped act uses up a stop, never a clear. */
final class Itinerary {
    private final List<Mode> routes;
    private final int regularStops;
    private final String key;
    final List<Field> fields;
    Mode mode = Mode.TOUR;
    boolean manual;
    int cursor;
    int position;
    int visited, clears, harvest;
    boolean saveFailed;

    Itinerary(List<String> available) {
        fields = Route.fields(available);
        regularStops = (int) fields.stream().filter(Field::tourStart).count();
        routes = available.contains(Game.CD.code) ? List.of(Mode.TOUR, Mode.ALL_DATES, Mode.SINGLE)
                : List.of(Mode.TOUR, Mode.SINGLE);
        StringBuilder games = new StringBuilder("route-1");
        for (var game : Game.values()) if (available.contains(game.code)) games.append('-').append(game.code);
        key = games.toString();
    }

    Field current() { return fields.get(position); }
    int stops() {
        return switch (mode) {
            case TOUR -> regularStops;
            case ALL_DATES -> fields.size();
            case SINGLE -> 1;
        };
    }

    void begin() { visited = clears = harvest = 0; }

    void change(int delta) {
        Field old = current();
        switch (cursor) {
            case 0 -> {
                do { move(delta); } while (old.sameZone(current()));
                while (current().sameZone(at(-1))) move(-1);
            }
            case 1 -> {
                if (old.sameZone(at(delta))) move(delta);
                else while (old.sameZone(at(-delta))) move(-delta);
            }
            case 2 -> mode = routes.get(Math.floorMod(routes.indexOf(mode) + delta, routes.size()));
            case 3 -> manual = !manual;
        }
    }

    private Field at(int delta) { return fields.get(Math.floorMod(position + delta, fields.size())); }
    private void move(int delta) { position = Math.floorMod(position + delta, fields.size()); }

    boolean advance() {
        if (++visited >= stops()) return false;
        var old = current();
        // Start in any chosen CD period. The ordinary route then visits each remaining act
        // once, in its present (the bad future for act three). The extended route sees all ten.
        do { move(1); } while (mode == Mode.TOUR && (current().sameAct(old) || !current().tourStart()));
        return true;
    }

    record Bookmark(int position, int visited, int clears, int harvest) { }

    private String file() { return key + (mode == Mode.TOUR ? "-tour" : "-dates"); }

    /** Keep different installed libraries and tour lengths independent. One-offs never touch the book. */
    Bookmark read(SceneStorage storage) {
        if (mode == Mode.SINGLE || fields.isEmpty()) return null;
        String raw = storage.read(file()).orElse("");
        if (raw.isEmpty() || raw.length() > 80) return null;
        String[] values = raw.split(",", -1);
        if (values.length != 4) return null;
        try {
            int at = Integer.parseInt(values[0]), done = Integer.parseInt(values[1]);
            int won = Integer.parseInt(values[2]), rings = Integer.parseInt(values[3]);
            if (at < 0 || at >= fields.size() || done < 1 || done >= stops()
                    || won < 0 || won > done || rings < 0 || rings > 999_999_999) return null;
            return new Bookmark(at, done, won, rings);
        } catch (NumberFormatException badEntry) {
            return null;
        }
    }

    void resume(Bookmark mark) {
        position = mark.position();
        visited = mark.visited();
        clears = mark.clears();
        harvest = mark.harvest();
    }

    void save(SceneStorage storage) {
        if (mode == Mode.SINGLE) return;
        String saved = visited >= stops() ? "" : position + "," + visited + "," + clears + "," + harvest;
        saveFailed = !storage.write(file(), saved);
    }
}
