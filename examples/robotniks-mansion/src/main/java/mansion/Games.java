package mansion;

import com.openggf.mods.state.ModSaveCodec;
import com.openggf.mods.state.ModSaveLoadResult;

import static com.openggf.mods.state.ModSaveLoadResult.Status.*;

/** The games have their own file. A new invitation cannot wipe out an
 * expedition or its records, and visiting the arcade never writes night.sav. */
final class Games {
    enum Rule {
        PLAIN("long.plain"), STEAM("long.steam"), HUSH("long.hush"), AMBUSH("long.ambush"),
        FRAY("long.fray"), EXTRA("long.extra"), GALE("long.gale");

        final String label;
        boolean opener() { return this == STEAM || this == HUSH || this == AMBUSH; }
        Rule(String label) { this.label = label; }
    }

    private final Rule[] rules = Rule.values();
    private final Tug.Guest[] guests = Tug.Guest.values();
    private static final int PAIRS = 6;
    static final int NONE = -1;
    private final Rule[] offers = new Rule[PAIRS];
    int series, depth, route, choice = NONE, rings, wins, best;
    boolean spoiled;
    int stars, visited, shuffle;
    // The last plaque stays up until the player leaves the result screen.
    int score, previous;
    boolean won;

    boolean active() { return rings > 0; }
    boolean finale() { return depth == PAIRS; }
    int hours() { return depth + Integer.bitCount(route); }

    void deal() {
        series = series % 84 + 1;
        depth = route = 0;
        rings = 2;
        choice = NONE;
        dealRules();
    }

    /** Adjacent arithmetic progressions modulo seven give two different
     * guests at every choice. Persist the deal before the first door. */
    Tug.Guest guest(int door) {
        return finale() ? Tug.Guest.CLOCK : guest(depth, door);
    }

    private Tug.Guest guest(int row, int door) {
        int offset = series - 1;
        int stride = 1 + offset / 7 % 6;
        int index = offset + row * stride + (door == 1 ? 2 + offset % 4 : 0);
        return guests[index % 7];
    }

    private boolean ownOpening(int row) {
        Tug.Guest g = guest(row, 1);
        return g == Tug.Guest.STOKER || g == Tug.Guest.FOLIO;
    }

    /** Deal all six dares exactly once. At most two of the guests begin
     * with an obstacle. One of the three pull rules can always trade with
     * them, so no dare can erase a guest's opening move. */
    private void dealRules() {
        for (int i = 0; i < PAIRS; i++)
            offers[i] = rules[1 + (series - 1 + i * 5) % PAIRS];
        for (int i = 0; i < PAIRS; i++) {
            if (!offers[i].opener() || !ownOpening(i)) continue;
            for (int j = 0; j < PAIRS; j++) {
                if (offers[j].opener() || ownOpening(j)) continue;
                Rule temporary = offers[i];
                offers[i] = offers[j];
                offers[j] = temporary;
                break;
            }
        }
    }

    Rule rule(int door) {
        return door == 0 || finale() ? Rule.PLAIN : offers[depth];
    }

    void cleared(boolean clean) {
        if (finale()) finish(true);
        else {
            if (clean && !spoiled) rings = Math.min(3, rings + 1);
            spoiled = false;
            route |= choice << depth;
            depth++;
            choice = NONE;
        }
    }

    void hit() {
        spoiled = true;
        if (--rings == 0) finish(false);
    }

    private void finish(boolean success) {
        score = hours() + (success ? 1 : 0);
        previous = best;
        won = success;
        if (success) {
            wins = Math.min(99, wins + 1);
            best = Math.max(best, score);
        }
        rings = depth = route = 0;
        spoiled = false;
        choice = NONE;
    }

    int stars(Room room) { return (stars >>> (3 * room.ordinal())) & 7; }
    boolean visited(Room room) { return (visited & 1 << room.ordinal()) != 0; }
    void found(Room room, int round, boolean firstTry) {
        if (firstTry) stars |= 1 << (3 * room.ordinal() + round);
        if (round == 2) visited |= 1 << room.ordinal();
    }

    static final class Codec implements ModSaveCodec<Games> {
        private static final String VERSION = "MansionGames/1";
        @Override public String encode(Games g) {
            return VERSION + "|" + g.series + "|" + g.depth + "|" + g.route + "|" + g.choice
                    + "|" + g.rings + "|" + g.wins + "|" + g.best
                    + "|" + g.stars + "|" + g.visited + "|" + g.shuffle + (g.spoiled ? "|miss" : "");
        }

        @Override public ModSaveLoadResult<Games> decode(String text) {
            if (!text.startsWith("MansionGames/")) return ModSaveLoadResult.rejected(CORRUPT);
            int at = text.indexOf('|');
            if (!VERSION.equals(at < 0 ? text : text.substring(0, at))) return ModSaveLoadResult.rejected(INCOMPATIBLE);
            if (text.length() > 150) return ModSaveLoadResult.rejected(CORRUPT);
            String[] s = text.split("[|]", -1);
            if (s.length != 11 && s.length != 12) return ModSaveLoadResult.rejected(CORRUPT);
            Games g = new Games();
            g.spoiled = s.length == 12 && s[11].equals("miss");
            try {
                g.series = Integer.parseInt(s[1]);
                g.depth = Integer.parseInt(s[2]);
                g.route = Integer.parseInt(s[3]);
                g.choice = Integer.parseInt(s[4]);
                g.rings = Integer.parseInt(s[5]);
                g.wins = Integer.parseInt(s[6]);
                g.best = Integer.parseInt(s[7]);
                g.stars = Integer.parseInt(s[8]);
                g.visited = Integer.parseInt(s[9]);
                g.shuffle = Integer.parseInt(s[10]);
            } catch (NumberFormatException invalid) {
                return ModSaveLoadResult.rejected(CORRUPT);
            }
            if (!encode(g).equals(text) || g.series < 0 || g.series > 84 || g.depth < 0 || g.depth > PAIRS
                    || g.route >>> g.depth != 0 || g.choice < NONE || g.choice > (g.finale() ? 0 : 1)
                    || g.rings < 0 || g.rings > 3 || g.wins < 0 || g.wins > 99
                    || (g.wins == 0 ? g.best != 0 : g.best < 7 || g.best > 13)
                    || g.stars >>> 30 != 0 || g.visited >>> 10 != 0 || g.shuffle < 0 || g.shuffle > 65535
                    || g.series == 0 && (g.wins > 0 || g.active())
                    || g.spoiled && g.choice == NONE
                    || !g.active() && (g.depth != 0 || g.choice != NONE))
                return ModSaveLoadResult.rejected(CORRUPT);
            if (g.active()) g.dealRules();
            return ModSaveLoadResult.valid(g);
        }
    }
}
