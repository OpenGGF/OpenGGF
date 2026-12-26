// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Makes long songs fit the driver's 32 KiB by turning passages that occur more than once into subroutines. */
final class Repeats {
    /** The driver's call command. Its operand is a routine's number until the addresses are known. */
    private static final int CALL = 0xf8;

    final List<List<byte[]>> tracks = new ArrayList<>(), routines = new ArrayList<>();
    private final Map<String, Integer> ids = new HashMap<>();
    private final List<byte[]> commands = new ArrayList<>();

    Repeats(List<List<byte[]>> from) {
        // Commands become numbers, and the tracks one list with a unique number after each.
        List<int[]> passages = new ArrayList<>();
        for (List<byte[]> track : from) passages.add(track.stream().mapToInt(this::id).toArray());
        for (int length = 192; length >= 4; length = length * 3 / 4) passages = fold(passages, length);
        for (int[] track : passages) tracks.add(bytes(track));
    }

    private int id(byte[] command) {
        return ids.computeIfAbsent(Arrays.toString(command), unused -> {
            commands.add(command);
            return commands.size() - 1;
        });
    }

    private List<byte[]> bytes(int[] track) {
        List<byte[]> result = new ArrayList<>();
        for (int id : track) result.add(id >= 0 ? commands.get(id) : new byte[] {(byte) CALL, (byte) ~id, (byte) (~id >> 8)});
        return result;
    }

    private int size(int[] track, int from, int length) {
        int size = 0;
        for (int i = from; i < from + length; i++) size += commands.get(track[i]).length;
        return size;
    }

    /** Replaces every passage of {@code length} commands that is worth it. Routines never call others. */
    private List<int[]> fold(List<int[]> tracks, int length) {
        Map<Long, List<int[]>> places = new HashMap<>();
        for (int t = 0; t < tracks.size(); t++) {
            int[] track = tracks.get(t);
            long hash = 0, power = 1;
            for (int i = 1; i < length; i++) power *= 1_000_003;
            int plain = 0;
            for (int i = 0; i < track.length; i++) {
                if (i >= length) hash -= (track[i - length] + 7) * power;
                hash = hash * 1_000_003 + track[i] + 7;
                plain = track[i] < 0 ? 0 : plain + 1;
                if (plain >= length) places.computeIfAbsent(hash, unused -> new ArrayList<>()).add(new int[] {t, i - length + 1});
            }
        }
        List<List<int[]>> repeated = new ArrayList<>(places.values().stream().filter(p -> p.size() > 1).toList());
        repeated.sort((a, b) -> b.size() != a.size() ? b.size() - a.size()
                : a.get(0)[0] != b.get(0)[0] ? a.get(0)[0] - b.get(0)[0] : a.get(0)[1] - b.get(0)[1]);
        boolean[][] taken = new boolean[tracks.size()][];
        for (int t = 0; t < taken.length; t++) taken[t] = new boolean[tracks.get(t).length];
        // The routine that starts at each place, plus one.
        int[][] calls = new int[tracks.size()][];
        for (int t = 0; t < calls.length; t++) calls[t] = new int[tracks.get(t).length];
        for (List<int[]> group : repeated) {
            int[] first = null;
            List<int[]> kept = new ArrayList<>();
            int[] last = {-1, 0};
            for (int[] place : group) {
                int[] track = tracks.get(place[0]);
                if (place[0] == last[0] && place[1] < last[1] + length) continue;
                if (taken[place[0]][place[1]] || taken[place[0]][place[1] + length - 1] || any(taken[place[0]], place[1], length)) continue;
                if (first == null) first = place;
                else if (!Arrays.equals(tracks.get(first[0]), first[1], first[1] + length, track, place[1], place[1] + length)) continue;
                kept.add(place);
                last = place;
            }
            if (kept.size() < 2) continue;
            int size = size(tracks.get(first[0]), first[1], length);
            if ((kept.size() - 1) * size <= 3 * kept.size() + 1) continue;
            int[] body = Arrays.copyOfRange(tracks.get(first[0]), first[1], first[1] + length);
            routines.add(bytes(body));
            for (int[] place : kept) {
                Arrays.fill(taken[place[0]], place[1], place[1] + length, true);
                calls[place[0]][place[1]] = routines.size();
            }
        }
        List<int[]> result = new ArrayList<>();
        for (int t = 0; t < taken.length; t++) {
            int[] track = tracks.get(t), folded = new int[track.length];
            int count = 0;
            for (int i = 0; i < track.length; ) {
                if (calls[t][i] > 0) {
                    folded[count++] = ~(calls[t][i] - 1);
                    i += length;
                } else folded[count++] = track[i++];
            }
            result.add(Arrays.copyOf(folded, count));
        }
        return result;
    }

    private static boolean any(boolean[] taken, int from, int length) {
        for (int i = from; i < from + length; i++) if (taken[i]) return true;
        return false;
    }
}
