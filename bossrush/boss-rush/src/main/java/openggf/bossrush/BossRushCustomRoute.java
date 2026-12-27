package openggf.bossrush;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneStorage;
import openggf.bossrush.BossRushSettings.Character;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Custom Boss Rush route catalog, editing rules, route-key hashing and storage persistence.
 *
 * <p>Selectable units are derived directly from the cartridges' existing encounter lists:
 * linked native continuations stay paired with their opening fight, and encounters without
 * a post-fight runway ({@code departure() == null}, such as The Doomsday and Super Mecha
 * Sonic) are pinned to the final slot of any route that includes them.
 */
final class BossRushCustomRoute {
    static final String STORAGE_FILE = "custom-route.txt";
    private static final String RECOVERY_FILE = "custom-route-recovered.txt";

    private BossRushCustomRoute() { }

    record Unit(String id, String label, String detail, String gameId,
                List<BossRushEncounter> encounters, boolean finaleOnly) {
        int fights() {
            return encounters.size();
        }

        String detail(ModMessages messages) {
            return messages == null ? detail : unitDetail(encounters, finaleOnly, messages);
        }
    }

    /** Runners supported by at least one installed cartridge. */
    static List<Character> characters(List<String> installed) {
        var runners = new ArrayList<Character>();
        if (installed.contains("s1") || installed.contains("s2") || installed.contains("s3k")) {
            runners.add(Character.SONIC);
        }
        if (installed.contains("s2") || installed.contains("s3k")) {
            runners.add(Character.TAILS);
        }
        if (installed.contains("s3k")) {
            runners.add(Character.KNUCKLES);
        }
        return List.copyOf(runners);
    }

    /** All selectable units for {@code character} across {@code installed} cartridges, in cartridge order. */
    static List<Unit> catalog(List<String> installed, Character character) {
        var raw = new ArrayList<BossRushEncounter>();
        if (installed.contains("s1") && character == Character.SONIC) {
            raw.addAll(BossRushEncounter.sonic1());
        }
        if (installed.contains("s2") && character != Character.KNUCKLES) {
            raw.addAll(BossRushEncounter.sonic2());
        }
        if (installed.contains("s3k")) {
            raw.addAll(BossRushSonic3k.route(character));
        }
        var units = new ArrayList<Unit>();
        int i = 0;
        while (i < raw.size()) {
            var group = new ArrayList<BossRushEncounter>();
            group.add(raw.get(i++));
            while (i < raw.size() && raw.get(i).linked()) {
                group.add(raw.get(i++));
            }
            var first = group.getFirst();
            var last = group.getLast();
            boolean finaleOnly = last.departure() == null;
            String label = unitLabel(group);
            String detail = unitDetail(group, finaleOnly);
            units.add(new Unit(first.id(), label, detail, first.gameId(), List.copyOf(group), finaleOnly));
        }
        return List.copyOf(units);
    }

    private static String unitLabel(List<BossRushEncounter> group) {
        if (group.size() == 1) {
            return group.getFirst().name();
        }
        return switch (group.getFirst().id()) {
            case "DEZ1" -> "Death Egg";
            case "LBZ2", "LBZ2K" -> "Launch Base 2";
            case "FBZ2" -> "Flying Battery 2";
            case "SSZK" -> "Mecha Sonic";
            case "GIANT" -> "Giant Eggman";
            default -> group.getFirst().name();
        };
    }

    private static String unitDetail(List<BossRushEncounter> group, boolean finaleOnly) {
        return unitDetail(group, finaleOnly, null);
    }

    private static String unitDetail(List<BossRushEncounter> group, boolean finaleOnly, ModMessages messages) {
        String game = switch (group.getFirst().gameId()) {
            case "s1" -> "Sonic 1";
            case "s2" -> "Sonic 2";
            case "s3k" -> "Sonic 3 & Knuckles";
            default -> group.getFirst().gameId();
        };
        String names = group.stream().map(BossRushEncounter::name).collect(Collectors.joining(" \u2192 "));
        if (messages == null) {
            var sb = new StringBuilder(game).append(": ").append(names);
            if (group.size() > 1) {
                sb.append(" (").append(group.size()).append(" fights)");
            }
            if (finaleOnly) {
                int minRings = group.getFirst().minimumRings();
                sb.append(minRings > 0 ? " - final (" + minRings + "+ rings)" : " - final");
            }
            return sb.toString();
        }
        int minRings = finaleOnly ? group.getFirst().minimumRings() : 0;
        if (group.size() > 1 && finaleOnly && minRings > 0) {
            return messages.text("picker.unit.multi_final_rings",
                    Map.of("game", game, "names", names, "count", group.size(), "rings", minRings));
        }
        if (group.size() > 1 && finaleOnly) {
            return messages.text("picker.unit.multi_final",
                    Map.of("game", game, "names", names, "count", group.size()));
        }
        if (group.size() > 1) {
            return messages.text("picker.unit.multi",
                    Map.of("game", game, "names", names, "count", group.size()));
        }
        if (finaleOnly && minRings > 0) {
            return messages.text("picker.unit.final_rings",
                    Map.of("game", game, "names", names, "rings", minRings));
        }
        if (finaleOnly) {
            return messages.text("picker.unit.final", Map.of("game", game, "names", names));
        }
        return messages.text("picker.unit.single", Map.of("game", game, "names", names));
    }

    static String gameBadge(String gameId) {
        return switch (gameId) {
            case "s1" -> "S1";
            case "s2" -> "S2";
            case "s3k" -> "S3K";
            default -> gameId.toUpperCase(Locale.ROOT);
        };
    }

    static boolean contains(List<Unit> route, String unitId) {
        for (var unit : route) {
            if (unit.id().equals(unitId)) return true;
        }
        return false;
    }

    static int indexOf(List<Unit> route, String unitId) {
        for (int i = 0; i < route.size(); i++) {
            if (route.get(i).id().equals(unitId)) return i;
        }
        return -1;
    }

    /** Adds {@code unit} if absent, inserting before a pinned final encounter when needed. */
    static List<Unit> add(List<Unit> current, Unit unit) {
        if (contains(current, unit.id())) {
            return current;
        }
        var next = new ArrayList<Unit>(current);
        if (unit.finaleOnly()) {
            // Only one finale-only unit can occupy the end of a route.
            if (!next.isEmpty() && next.getLast().finaleOnly()) {
                return current;
            }
            next.add(unit);
        } else if (!next.isEmpty() && next.getLast().finaleOnly()) {
            next.add(next.size() - 1, unit);
        } else {
            next.add(unit);
        }
        return List.copyOf(next);
    }

    static List<Unit> remove(List<Unit> current, int index) {
        if (index < 0 || index >= current.size()) {
            return current;
        }
        var next = new ArrayList<Unit>(current);
        next.remove(index);
        return List.copyOf(next);
    }

    static boolean canMove(List<Unit> current, int index, int delta) {
        int target = index + delta;
        if (index < 0 || index >= current.size() || target < 0 || target >= current.size() || delta == 0) {
            return false;
        }
        return !current.get(index).finaleOnly() && !current.get(target).finaleOnly();
    }

    static List<Unit> move(List<Unit> current, int index, int delta) {
        if (!canMove(current, index, delta)) {
            return current;
        }
        var next = new ArrayList<Unit>(current);
        int target = index + delta;
        var moved = next.get(index);
        next.set(index, next.get(target));
        next.set(target, moved);
        return List.copyOf(next);
    }

    static List<BossRushEncounter> expand(List<Unit> units) {
        var fights = new ArrayList<BossRushEncounter>();
        for (var unit : units) {
            fights.addAll(unit.encounters());
        }
        return List.copyOf(fights);
    }

    static List<String> ids(List<Unit> units) {
        return units.stream().map(Unit::id).toList();
    }

    /** Resolves stored unit IDs against {@code catalog}, dropping unavailable IDs and preserving invariants. */
    static List<Unit> resolve(List<String> storedIds, List<Unit> catalog) {
        if (storedIds == null || storedIds.isEmpty() || catalog.isEmpty()) {
            return List.of();
        }
        var byId = new LinkedHashMap<String, Unit>();
        for (var unit : catalog) {
            byId.put(unit.id(), unit);
        }
        List<Unit> resolved = List.of();
        for (String id : storedIds) {
            var unit = byId.get(id);
            if (unit != null) {
                resolved = add(resolved, unit);
            }
        }
        return resolved;
    }

    /**
     * Merges an edited list of currently available units back with {@code previousStoredIds},
     * keeping IDs from temporarily unavailable cartridges in their original relative positions
     * while applying additions, removals and reorders among currently available units.
     */
    static List<String> mergePreservingUnavailable(List<String> previousStoredIds,
                                                   List<Unit> editedUnits,
                                                   List<Unit> catalog) {
        var editedIds = ids(editedUnits);
        if (previousStoredIds == null || previousStoredIds.isEmpty()) {
            return editedIds;
        }
        var catalogIds = new java.util.HashSet<String>();
        for (var unit : catalog) {
            catalogIds.add(unit.id());
        }
        var editedSet = new java.util.HashSet<>(editedIds);
        var previousAvailableSet = new java.util.HashSet<String>();
        for (String id : previousStoredIds) {
            if (catalogIds.contains(id)) {
                previousAvailableSet.add(id);
            }
        }
        var merged = new ArrayList<String>();
        var emitted = new java.util.HashSet<String>();
        int editIndex = 0;
        for (String prevId : previousStoredIds) {
            if (!catalogIds.contains(prevId)) {
                if (emitted.add(prevId)) {
                    merged.add(prevId);
                }
                continue;
            }
            if (!editedSet.contains(prevId)) {
                continue;
            }
            // Emit any newly added items positioned ahead of this surviving slot, then the surviving slot.
            while (editIndex < editedIds.size() && !previousAvailableSet.contains(editedIds.get(editIndex))) {
                String added = editedIds.get(editIndex++);
                if (emitted.add(added)) {
                    merged.add(added);
                }
            }
            if (editIndex < editedIds.size()) {
                String surviving = editedIds.get(editIndex++);
                if (emitted.add(surviving)) {
                    merged.add(surviving);
                }
            }
        }
        while (editIndex < editedIds.size()) {
            String trailing = editedIds.get(editIndex++);
            if (emitted.add(trailing)) {
                merged.add(trailing);
            }
        }
        return List.copyOf(merged);
    }

    /** Deterministic 16-hex-char key derived from the exact ordered encounter ID list. */
    static String routeKey(List<BossRushEncounter> route) {
        String canonical = route.stream().map(BossRushEncounter::id).collect(Collectors.joining(","));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    // Only replace an existing recovery file when its bytes confirm damage.
    private static boolean damagedText(byte[] bytes) {
        if (bytes.length > SceneStorage.MAX_TEXT_BYTES) return true;
        try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
            return false;
        } catch (java.nio.charset.CharacterCodingException invalid) {
            return true;
        }
    }

    record LoadedRoutes(Map<Character, List<String>> routes, String saveFile) {
        boolean save(SceneStorage storage) {
            if (storage == null || saveFile == null) return false;
            var content = new StringBuilder();
            for (Character character : Character.values()) {
                var ids = routes.get(character);
                if (ids != null && !ids.isEmpty()) {
                    content.append(character.code).append('=').append(String.join(",", ids)).append('\n');
                }
            }
            try {
                // A restored original takes priority over the recovery file.
                if (!STORAGE_FILE.equals(saveFile) && storage.read(STORAGE_FILE).isPresent()) return false;
                return storage.write(saveFile, content.toString());
            } catch (UncheckedIOException unavailable) {
                return false;
            }
        }
    }

    static LoadedRoutes loadAll(SceneStorage storage) {
        var routes = new EnumMap<Character, List<String>>(Character.class);
        if (storage == null) return new LoadedRoutes(routes, null);
        String file = STORAGE_FILE;
        String raw;
        try {
            var input = storage.read(file);
            if (input.isEmpty()) {
                var files = storage.list();
                if (!files.contains(file)) {
                    // A numbered recovery may be the only route file left.
                    for (String candidate : files) {
                        if (!candidate.matches("custom-route-recovered(-[0-9]+)?\\.txt")) continue;
                        input = storage.read(candidate);
                        if (input.isPresent()) {
                            file = candidate;
                            break;
                        }
                    }
                } else {
                    // If the binary limit prevents checking a recovery file, preserve it too.
                    file = RECOVERY_FILE;
                    for (int n = 2; ; n++) {
                        input = storage.read(file);
                        if (input.isPresent() || !files.contains(file)
                                || storage.readBytes(file).map(BossRushCustomRoute::damagedText).orElse(false)) break;
                        file = "custom-route-recovered-" + n + ".txt";
                    }
                }
            }
            raw = input.orElse("");
        } catch (UncheckedIOException unavailable) {
            return new LoadedRoutes(routes, null);
        }
        for (String line : raw.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            int sep = trimmed.indexOf('=');
            if (sep <= 0) continue;
            String code = trimmed.substring(0, sep).trim().toLowerCase(Locale.ROOT);
            Character runner = parseCharacter(code);
            if (runner == null) continue;
            String value = trimmed.substring(sep + 1).trim();
            var parsed = new ArrayList<String>();
            if (!value.isEmpty()) {
                for (String token : value.split(",")) {
                    String id = token.trim();
                    if (!id.isEmpty()) parsed.add(id);
                }
            }
            routes.put(runner, List.copyOf(parsed));
        }
        return new LoadedRoutes(routes, file);
    }

    private static Character parseCharacter(String code) {
        for (Character candidate : Character.values()) {
            if (candidate.code.equals(code)) return candidate;
        }
        return null;
    }
}
