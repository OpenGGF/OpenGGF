package openggf.bossrush;

import com.openggf.mods.scene.SceneStorage;

import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Uses Act Practice's one integer frame count per private scene-storage file. */
final class BossRushRecords {
    static final int NO_BEST = -1;
    private final SceneStorage storage;

    BossRushRecords(SceneStorage storage) {
        this.storage = storage;
    }

    Bests load(BossRushSettings settings, List<BossRushEncounter> route) {
        var splits = new HashMap<BossRushEncounter, Integer>();
        for (var encounter : route) {
            splits.put(encounter, read(file(settings, encounter.id())).frames());
        }
        return new Bests(read(file(settings, "total")).frames(), Map.copyOf(splits));
    }

    /** Saves splits for every defeated boss and a total only for a complete route. */
    boolean save(BossRushSettings settings, BossRushRun.Result result) {
        boolean saved = !result.cleared() || saveIfBetter(file(settings, "total"), result.totalFrames());
        for (var split : result.clearedBestSplits().entrySet()) {
            saved &= saveIfBetter(file(settings, split.getKey().id()), split.getValue());
        }
        return saved;
    }

    private boolean saveIfBetter(String name, int frames) {
        var existing = read(name);
        if (!existing.writable()) {
            return false;
        }
        if (existing.frames() != NO_BEST && existing.frames() <= frames) {
            return true;
        }
        try {
            return storage.write(name, Integer.toString(frames));
        } catch (UncheckedIOException unavailable) {
            return false;
        }
    }

    private StoredTime read(String name) {
        try {
            var record = storage.read(name);
            if (record.isEmpty()) {
                return new StoredTime(NO_BEST, !storage.list().contains(name));
            }
            int frames = Integer.parseInt(record.get().trim());
            return frames >= 0 ? new StoredTime(frames, true) : new StoredTime(NO_BEST, false);
        } catch (NumberFormatException | UncheckedIOException invalid) {
            return new StoredTime(NO_BEST, false);
        }
    }

    private static String file(BossRushSettings settings, String subject) {
        return "best-" + settings.fingerprint() + "-" + subject.toLowerCase(Locale.ROOT) + ".txt";
    }

    record Bests(int total, Map<BossRushEncounter, Integer> splits) {
        int split(BossRushEncounter encounter) {
            return splits.getOrDefault(encounter, NO_BEST);
        }

        Long prefixDelta(List<BossRushRun.Split> previous, BossRushEncounter encounter, int totalFrames) {
            int best = split(encounter);
            if (best == NO_BEST) return null;
            long target = best;
            for (var completed : previous) {
                int priorBest = split(completed.encounter());
                if (priorBest == NO_BEST) return null;
                target += priorBest;
            }
            return totalFrames - target;
        }
    }

    private record StoredTime(int frames, boolean writable) { }
}
