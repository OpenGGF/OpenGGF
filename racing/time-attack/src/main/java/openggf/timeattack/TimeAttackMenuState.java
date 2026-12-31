package openggf.timeattack;

import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.ModMessages;
import openggf.timeattack.mp.VoteTrackPools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Pure input/selection logic for {@link TimeAttackMenu}: game &rarr; zone &rarr; track
 * &rarr; character columns, a ghost summary for the current selection, and
 * GO/BACK. Kept GL-free so it is unit testable with a stub {@link GhostStore}.
 *
 * <p>Solo races pick from every eligible act of the game ({@link TimeAttackTrackCatalog#eligibleFor})
 * and, for S3K, the five Competition arenas; the zone row steps between zones (the arenas are one
 * group) and the track row between the zone's acts. A solo arena adds Laps and Items rows. Rooms
 * open on the curated acts ({@link TimeAttackTrackCatalog#tracksFor}) or, in Competition, an arena.
 * Their default vote pool includes every track eligible for the room's mode.
 */
public final class TimeAttackMenuState {
    private final Logger LOGGER = Logger.getLogger(TimeAttackMenuState.class.getName());

    /** Ghosts raced alongside the player, in addition to the auto-loaded best. */
    static final int MAX_GHOSTS_RACED = 7;

    /**
     * Menu rows. RACE_MODE picks Time Attack or Competition for a hosted room; MONITORS, CUTOFF and
     * START_IN are Competition's host settings and WINDOW is Time Attack's, so each mode hides the
     * other's rows.
     */
    public enum Row { GAME, ZONE, TRACK, CHARACTER, MODE, LAPS, ITEMS, RACE_MODE, POLICY, WINDOW, MONITORS, CUTOFF,
        START_IN, POOL }

    /**
     * The saved custom vote pools a hosted room can use, and the one chosen per game (the
     * scene backs it with {@link TimeAttackSettings}).
     */
    public interface PoolChoices {
        /** Saved pool names of {@code gameId}, in order. */
        List<String> names(String gameId);

        /** The chosen pool of {@code gameId}; empty for the game's default pool. */
        String chosen(String gameId);

        /** Records the choice (empty selects the default pool). */
        void choose(String gameId, String name);

        /**
         * The protocol track keys of pool {@code name} of {@code gameId} (empty name: the default
         * pool), which decide the Competition monitor choices the room may offer.
         */
        default List<String> keys(String gameId, String name) {
            return name == null || name.isEmpty() ? VoteTrackPools.forGame(gameId) : List.of();
        }

        /** No saved pools: every room uses its game's default pool. */
        static PoolChoices none() {
            return new PoolChoices() {
                @Override public List<String> names(String gameId) { return List.of(); }
                @Override public String chosen(String gameId) { return ""; }
                @Override public void choose(String gameId, String name) { }
            };
        }
    }
    public enum Mode { SOLO, HOST_LAN, JOIN_LAN, BROWSE }

    private final int[] WINDOW_MINUTES = {1, 2, 5, 10};

    private final List<String> games;
    private final GhostStore ghostStore;
    private final PoolChoices pools;
    private final List<Row> competitionRows = buildCompetitionRows(false);
    private final List<Row> competitionRowsWithLaps = buildCompetitionRows(true);
    private final Map<String, TimeAttackTrackCatalog> catalogs = new HashMap<>();
    private List<String> customKeys = List.of();
    private List<TimeAttackTrackCatalog.Track> customTracks = List.of();
    private boolean poolEditorRequested;
    private int gameIndex;
    private int trackIndex;
    private int characterIndex;
    private Mode mode = Mode.SOLO;
    private int policyIndex;
    private int windowIndex = 2;
    private CompetitionRoomSettings.Mode raceMode = CompetitionRoomSettings.Mode.TIME_ATTACK;
    private MonitorRule monitors = MonitorRule.NORMAL;
    private int cutoffIndex = CompetitionRoomSettings.cutoffChoices().indexOf(
            CompetitionRoomSettings.defaults().cutoffSeconds());
    private int startInIndex = CompetitionRoomSettings.startInChoices().indexOf(
            CompetitionRoomSettings.defaults().startInSeconds());
    /**
     * The arena lap totals, kept apart so a solo arena's choice never seeds a hosted room: each
     * starts at the ROM's {@code move.b #5,(Competition_total_laps).w} (sonic3k.asm:73966).
     */
    private int soloLaps = com.openggf.game.arena.ArenaOptions.DEFAULT_LAPS;
    private int roomLaps = com.openggf.game.arena.ArenaOptions.DEFAULT_LAPS;
    /** A solo arena's items: off (native Time Attack) by default, on for native Match Race items. */
    private boolean items;
    private Row focusedRow = Row.GAME;
    private boolean closeRequested;
    private TimeAttackLaunchRequest launchRequest;
    private boolean bestExists;
    private int importCount;
    private final boolean onlineModes;

    public TimeAttackMenuState(List<String> availableGameIds, String initialGameId, GhostStore ghostStore) {
        this(availableGameIds, initialGameId, ghostStore, PoolChoices.none());
    }

    public TimeAttackMenuState(List<String> availableGameIds, String initialGameId, GhostStore ghostStore,
                               PoolChoices pools) {
        this(availableGameIds, initialGameId, ghostStore, pools, true);
    }

    /**
     * @param onlineModes false where online racing cannot run (Android): the menu offers solo runs
     *                    only and hides the Mode row, so no room, LAN or master-server path can open.
     */
    public TimeAttackMenuState(List<String> availableGameIds, String initialGameId, GhostStore ghostStore,
                               PoolChoices pools, boolean onlineModes) {
        this.onlineModes = onlineModes;
        this.pools = Objects.requireNonNull(pools, "pools");
        this.games = List.copyOf(Objects.requireNonNull(availableGameIds, "availableGameIds"));
        if (this.games.isEmpty()) {
            throw new IllegalArgumentException("At least one ROM-available game is required");
        }
        this.ghostStore = Objects.requireNonNull(ghostStore, "ghostStore");
        int initial = this.games.indexOf(initialGameId);
        this.gameIndex = initial >= 0 ? initial : 0;
        refreshGhostSummary();
    }

    /** Edge-triggered menu input for one tick (the scene maps buttons and keys to it). */
    public record MenuKeys(boolean up, boolean down, boolean left, boolean right, boolean accept, boolean back) {
    }

    public void update(MenuKeys keys) {
        Objects.requireNonNull(keys, "keys");
        if (keys.back()) {
            closeRequested = true;
            return;
        }
        if (keys.up()) {
            moveFocus(-1);
        }
        if (keys.down()) {
            moveFocus(1);
        }
        if (keys.left()) {
            adjust(-1);
        }
        if (keys.right()) {
            adjust(1);
        }
        if (keys.accept()) {
            if (focusedRow == Row.POOL) {
                poolEditorRequested = true;
            } else {
                pressGo();
            }
        }
    }

    public void moveFocus(int delta) {
        List<Row> rows = visibleRows();
        int index = wrap(rows.indexOf(focusedRow) + delta, rows.size());
        focusedRow = rows.get(index);
    }

    public List<Row> visibleRows() {
        if (!onlineModes) {
            return soloArena()
                    ? List.of(Row.GAME, Row.ZONE, Row.TRACK, Row.CHARACTER, Row.LAPS, Row.ITEMS)
                    : List.of(Row.GAME, Row.ZONE, Row.TRACK, Row.CHARACTER);
        }
        if (!hosting()) {
            return mode() == Mode.SOLO && soloArena()
                    ? List.of(Row.GAME, Row.ZONE, Row.TRACK, Row.CHARACTER, Row.MODE, Row.LAPS, Row.ITEMS)
                    : List.of(Row.GAME, Row.ZONE, Row.TRACK, Row.CHARACTER, Row.MODE);
        }
        if (raceMode() != CompetitionRoomSettings.Mode.COMPETITION) {
            return List.of(Row.GAME, Row.ZONE, Row.TRACK, Row.CHARACTER, Row.MODE, Row.RACE_MODE, Row.POLICY,
                    Row.WINDOW, Row.POOL);
        }
        return roomRacesArenas() ? competitionRowsWithLaps : competitionRows;
    }

    private static List<Row> buildCompetitionRows(boolean withLaps) {
        List<Row> rows = new ArrayList<>(List.of(Row.GAME, Row.ZONE, Row.TRACK, Row.CHARACTER, Row.MODE,
                Row.RACE_MODE, Row.POLICY, Row.MONITORS));
        if (withLaps) rows.add(Row.LAPS);
        rows.addAll(List.of(Row.CUTOFF, Row.START_IN, Row.POOL));
        return List.copyOf(rows);
    }

    /** The chosen track is an arena raced solo (its Laps and Items rows show). */
    public boolean soloArena() {
        TimeAttackTrackCatalog.Track track = currentTrack();
        return mode() == Mode.SOLO && track != null && track.kind() == com.openggf.mods.run.TrackKind.ARENA;
    }

    private boolean roomRacesArenas() {
        for (TimeAttackTrackCatalog.Track track : roomTracks()) {
            if (track.kind() == com.openggf.mods.run.TrackKind.ARENA) return true;
        }
        return false;
    }

    /** True for the modes that open a room, whose host settings the menu shows. */
    private boolean hosting() {
        return mode() == Mode.HOST_LAN || mode() == Mode.BROWSE;
    }

    public void adjust(int delta) {
        switch (focusedRow) {
            case GAME -> {
                gameIndex = wrap(gameIndex + delta, games.size());
                trackIndex = 0;
                characterIndex = 0;
                if (!legalRaceModes().contains(raceMode)) raceMode = CompetitionRoomSettings.Mode.TIME_ATTACK;
                snapMonitors();
                refreshGhostSummary();
            }
            case ZONE -> {
                List<List<Integer>> zones = zoneGroups();
                if (zones.isEmpty()) return;
                int zone = wrap(zoneIndex() + delta, zones.size());
                selectTrack(zones.get(zone).getFirst());
            }
            case TRACK -> {
                List<Integer> zone = currentZoneTracks();
                if (zone.isEmpty()) {
                    return;
                }
                selectTrack(zone.get(wrap(zone.indexOf(trackIndex) + delta, zone.size())));
            }
            case LAPS -> {
                int span = com.openggf.game.arena.ArenaOptions.MAX_LAPS - com.openggf.game.arena.ArenaOptions.MIN_LAPS + 1;
                int laps = com.openggf.game.arena.ArenaOptions.MIN_LAPS
                        + wrap(laps() - com.openggf.game.arena.ArenaOptions.MIN_LAPS + delta, span);
                if (hosting()) roomLaps = laps; else soloLaps = laps;
                refreshGhostSummary();
            }
            case ITEMS -> {
                items = !items;
                refreshGhostSummary();
            }
            case CHARACTER -> {
                int characterCount = currentCharacters().size();
                if (characterCount == 0) {
                    return;
                }
                characterIndex = wrap(characterIndex + delta, characterCount);
                refreshGhostSummary();
            }
            case MODE -> {
                if (!onlineModes) return;
                TimeAttackTrackCatalog.Track before = currentTrack();
                Mode[] modes = Mode.values();
                mode = modes[wrap(mode.ordinal() + delta, modes.length)];
                keepTrack(before);
            }
            case RACE_MODE -> {
                List<CompetitionRoomSettings.Mode> modes = legalRaceModes();
                TimeAttackTrackCatalog.Track before = currentTrack();
                raceMode = modes.get(wrap(modes.indexOf(raceMode) + delta, modes.size()));
                keepTrack(before);
            }
            case POLICY -> policyIndex = wrap(policyIndex + delta, 2);
            case WINDOW -> windowIndex = wrap(windowIndex + delta, WINDOW_MINUTES.length);
            case MONITORS -> {
                List<MonitorRule> legal = legalMonitors();
                if (!legal.isEmpty()) monitors = legal.get(wrap(legal.indexOf(monitors) + delta, legal.size()));
            }
            case CUTOFF -> cutoffIndex = wrap(cutoffIndex + delta, CompetitionRoomSettings.cutoffChoices().size());
            case START_IN -> startInIndex = wrap(startInIndex + delta, CompetitionRoomSettings.startInChoices().size());
            case POOL -> {
                List<String> names = pools.names(currentGameId());
                int index = names.indexOf(currentPoolName()) + 1; // 0 = the default pool
                int next = wrap(index + delta, names.size() + 1);
                pools.choose(currentGameId(), next == 0 ? "" : names.get(next - 1));
                snapMonitors();
            }
        }
    }

    /**
     * After the track list changes (mode or race mode), stays on the same track when the new list
     * has it; an arena left behind by Time Attack falls back to the first track.
     */
    private void keepTrack(TimeAttackTrackCatalog.Track before) {
        List<TimeAttackTrackCatalog.Track> tracks = currentTracks();
        int index = before == null ? -1 : tracks.indexOf(before);
        if (index < 0) {
            trackIndex = 0;
            characterIndex = 0;
        } else {
            trackIndex = index;
        }
        snapMonitors();
        refreshGhostSummary();
    }

    /**
     * Moves to the track at {@code index} of {@link #currentTracks()}, keeping the character when
     * the new track lets them race.
     */
    private void selectTrack(int index) {
        String character = currentCharacter();
        trackIndex = index;
        int kept = currentCharacters().indexOf(character);
        characterIndex = Math.max(0, kept);
        snapMonitors();
        refreshGhostSummary();
    }

    /** The zone groups of {@link #currentTracks()}: each a list of track indices, in catalog order. */
    public List<List<Integer>> zoneGroups() {
        List<TimeAttackTrackCatalog.Track> tracks = currentTracks();
        List<String> names = new ArrayList<>();
        List<List<Integer>> groups = new ArrayList<>();
        for (int i = 0; i < tracks.size(); i++) {
            String zone = tracks.get(i).zoneName();
            int group = names.indexOf(zone);
            if (group < 0) {
                names.add(zone);
                groups.add(new ArrayList<>());
                group = names.size() - 1;
            }
            groups.get(group).add(i);
        }
        return groups;
    }

    private int zoneIndex() {
        List<List<Integer>> zones = zoneGroups();
        for (int i = 0; i < zones.size(); i++) if (zones.get(i).contains(trackIndex)) return i;
        return 0;
    }

    /** The track indices of the chosen track's zone. */
    private List<Integer> currentZoneTracks() {
        List<List<Integer>> zones = zoneGroups();
        return zones.isEmpty() ? List.of() : zones.get(zoneIndex());
    }

    /** The chosen zone's name as the menu shows it ("Angel Island", "Arenas"). */
    public String currentZoneName() {
        TimeAttackTrackCatalog.Track track = currentTrack();
        return track == null ? "" : track.zoneName();
    }

    /** The chosen track's place in its zone, 1-based, and the zone's track count. */
    public int[] zonePosition() {
        List<Integer> zone = currentZoneTracks();
        return new int[]{zone.indexOf(trackIndex) + 1, zone.size()};
    }

    /** Keeps the monitor choice legal for the race mode, track and pool (D13, D21). */
    private void snapMonitors() {
        List<MonitorRule> legal = legalMonitors();
        if (!legal.contains(monitors)) monitors = legal.isEmpty() ? MonitorRule.NORMAL : legal.getFirst();
    }

    public void pressGo() {
        TimeAttackLaunchRequest request = selectionRequest(List.of());
        if (request == null) {
            return;
        }
        // Only Solo races imported ghosts. Rooms build their own launch when the round starts.
        if (mode() != Mode.SOLO) {
            launchRequest = request;
            return;
        }
        List<Path> extraGhosts;
        try {
            extraGhosts = ghostStore.listImports(currentGameId()).stream()
                    .filter(path -> matchesTrack(path, request))
                    .limit(MAX_GHOSTS_RACED)
                    .toList();
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed listing ghost imports for " + currentGameId(), e);
            extraGhosts = List.of();
        }
        launchRequest = selectionRequest(extraGhosts);
    }

    /**
     * The launch the selection describes. A solo arena maps items off to native Time Attack with
     * monitors off and items on to native Match Race with Competition items, over the chosen laps.
     */
    private TimeAttackLaunchRequest selectionRequest(List<Path> extraGhosts) {
        TimeAttackTrackCatalog.Track track = currentTrack();
        String character = currentCharacter();
        if (track == null || character == null) return null;
        if (soloArena()) {
            return TimeAttackLaunchRequest.soloArena(track.zone(), character, extraGhosts, soloLaps, items);
        }
        return new TimeAttackLaunchRequest(currentGameId(), track.zone(), track.act(), character, extraGhosts,
                track.kind(), raceMode(), competitionSettings().monitors(), false);
    }

    private boolean matchesTrack(Path path, TimeAttackLaunchRequest request) {
        try {
            return TimeAttackRuntime.matchesTrack(openggf.timeattack.ghost.GhostFileCodec.read(path).header(), request);
        } catch (IOException invalid) {
            LOGGER.log(Level.WARNING, "Skipping unreadable ghost import " + path, invalid);
            return false;
        }
    }

    public void refreshGhostSummary() {
        TimeAttackTrackCatalog.Track track = currentTrack();
        List<String> characters = currentCharacters();
        if (track == null || characters.isEmpty()) {
            bestExists = false;
            importCount = 0;
            return;
        }
        TimeAttackLaunchRequest request = selectionRequest(List.of());
        try {
            bestExists = request != null && !request.competition()
                    && ghostStore.loadBest(request.recordKey()).isPresent();
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed loading best ghost for menu summary", e);
            bestExists = false;
        }
        try {
            importCount = ghostStore.listImports(currentGameId()).size();
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed listing ghost imports for menu summary", e);
            importCount = 0;
        }
    }

    private static int wrap(int value, int size) {
        return ((value % size) + size) % size;
    }

    public List<String> games() {
        return games;
    }

    public String currentGameId() {
        return games.get(gameIndex);
    }

    private TimeAttackTrackCatalog catalog() {
        return catalogs.computeIfAbsent(currentGameId(), TimeAttackTrackCatalog::new);
    }

    /**
     * The track row's choices. Solo: every eligible act, then S3K's five arenas (design D19, Time
     * Attack v2). Rooms: the curated acts, and in a Competition room also the ARENAS group (in rooms
     * arenas race in Competition only). Acts that do not race in the room's mode (Sonic 1 in
     * Competition) are left out.
     */
    public List<TimeAttackTrackCatalog.Track> currentTracks() {
        return mode() == Mode.SOLO ? catalog().solo() : catalog().openers(raceMode());
    }

    /** The race modes the current game offers: Sonic 1 races Time Attack only (D2). */
    public List<CompetitionRoomSettings.Mode> legalRaceModes() {
        return catalog().raceModes();
    }

    /** The room's race mode: the chosen one while hosting; solo runs and joins are Time Attack. */
    public CompetitionRoomSettings.Mode raceMode() {
        return hosting() ? raceMode : CompetitionRoomSettings.Mode.TIME_ATTACK;
    }

    /**
     * The tracks the room can race: the chosen pool's tracks and the menu's track. The monitor
     * choices are the ones every one of them permits.
     */
    private List<TimeAttackTrackCatalog.Track> roomTracks() {
        String name = currentPoolName();
        List<TimeAttackTrackCatalog.Track> pool = name.isEmpty()
                ? catalog().defaultPool(raceMode()) : customPool(pools.keys(currentGameId(), name));
        TimeAttackTrackCatalog.Track opener = currentTrack();
        if (opener == null || pool.contains(opener)) return pool;
        List<TimeAttackTrackCatalog.Track> tracks = new ArrayList<>(pool);
        tracks.add(opener);
        return tracks;
    }

    private List<TimeAttackTrackCatalog.Track> customPool(List<String> keys) {
        // The editor can replace a pool under the same name. Compare a snapshot of the actual keys.
        if (!customKeys.equals(keys)) {
            customTracks = catalog().resolvePool(keys);
            customKeys = new ArrayList<>(keys);
        }
        return customTracks;
    }

    /**
     * The monitor settings the room may use (design 7): only the values every track of the room
     * permits in its mode; empty when the pool cannot race in this mode at all.
     */
    public List<MonitorRule> legalMonitors() {
        return CompetitionRoomSettings.legalMonitors(raceMode(), roomTracks());
    }

    /** The chosen pool holds a track that does not race in the room's mode (arenas in Time Attack). */
    public boolean poolIllegalForMode() {
        return legalMonitors().isEmpty();
    }

    /**
     * The room's Competition settings as the host chose them. Time Attack always races normal
     * monitors; a choice the room's tracks no longer permit falls back to the first legal one.
     */
    public CompetitionRoomSettings competitionSettings() {
        CompetitionRoomSettings.Mode mode = raceMode();
        MonitorRule rule = mode == CompetitionRoomSettings.Mode.TIME_ATTACK ? MonitorRule.NORMAL : monitors;
        return new CompetitionRoomSettings(mode, rule, cutoffSeconds(), startInSeconds(), roomLaps);
    }

    public MonitorRule monitors() {
        return competitionSettings().monitors();
    }

    public int cutoffSeconds() {
        return CompetitionRoomSettings.cutoffChoices().get(cutoffIndex);
    }

    /** The lap total the Laps row edits, 1 to 9: the hosted room's, or the solo arena's. */
    public int laps() {
        return hosting() ? roomLaps : soloLaps;
    }

    /** A solo arena's items: true races native Match Race with Competition items. */
    public boolean items() {
        return items;
    }

    public int startInSeconds() {
        return CompetitionRoomSettings.startInChoices().get(startInIndex);
    }

    /** The label of a host-settings row this class owns ({@code RACE_MODE}, {@code MONITORS}, ...). */
    public static String settingLabel(Row row) {
        return settingLabel(row, null);
    }

    public static String settingLabel(Row row, ModMessages messages) {
        if (messages == null) {
            return switch (row) {
                case RACE_MODE -> "Race mode";
                case MONITORS -> "Monitors";
                case CUTOFF -> "Cutoff";
                case START_IN -> "Start in";
                case LAPS -> "Laps";
                case ITEMS -> "Items";
                default -> row.name();
            };
        }
        return switch (row) {
            case RACE_MODE -> messages.text("menu.row.race_mode");
            case MONITORS -> messages.text("menu.row.monitors");
            case CUTOFF -> messages.text("menu.row.cutoff");
            case START_IN -> messages.text("menu.row.start_in");
            case LAPS -> messages.text("menu.row.laps");
            case ITEMS -> messages.text("menu.row.items");
            default -> row.name();
        };
    }

    /** The value of a host-settings row, in sentence case as the menu shows it. */
    public String settingValue(Row row) {
        return settingValue(row, null);
    }

    public String settingValue(Row row, ModMessages messages) {
        if (messages == null) {
            return switch (row) {
                case RACE_MODE -> legalRaceModes().size() < 2 ? raceModeName(raceMode()) + " only"
                        : raceModeName(raceMode());
                case MONITORS -> poolIllegalForMode() ? "Pool not raceable" : monitorName(monitors());
                case CUTOFF -> cutoffSeconds() + " s after the winner";
                case START_IN -> startInSeconds() + " s";
                case LAPS -> laps() + (laps() == 1 ? " lap" : " laps") + (hosting() ? " on arenas" : "");
                case ITEMS -> items ? "On" : "Off";
                default -> "";
            };
        }
        return switch (row) {
            case RACE_MODE -> {
                String mode = raceModeName(raceMode(), messages);
                yield legalRaceModes().size() < 2 ? messages.text("mode.only", Map.of("mode", mode)) : mode;
            }
            case MONITORS -> poolIllegalForMode() ? messages.text("menu.value.pool_not_raceable")
                    : monitorName(monitors(), messages);
            case CUTOFF -> messages.text("menu.value.cutoff_after_winner", Map.of("seconds", cutoffSeconds()));
            case START_IN -> messages.text("common.seconds_short", Map.of("seconds", startInSeconds()));
            case LAPS -> messages.text(hosting() ? "common.laps_on_arenas" : "common.laps_count",
                    Map.of("count", laps()));
            case ITEMS -> messages.text(items ? "common.on" : "common.off");
            default -> "";
        };
    }

    public static String raceModeName(CompetitionRoomSettings.Mode mode) {
        return raceModeName(mode, null);
    }

    public static String raceModeName(CompetitionRoomSettings.Mode mode, ModMessages messages) {
        if (messages == null) return mode == CompetitionRoomSettings.Mode.COMPETITION ? "Competition" : "Time Attack";
        return messages.text(mode == CompetitionRoomSettings.Mode.COMPETITION ? "mode.competition" : "mode.time_attack");
    }

    public static String monitorName(MonitorRule rule) {
        return monitorName(rule, null);
    }

    public static String monitorName(MonitorRule rule, ModMessages messages) {
        if (messages == null) {
            return switch (rule) {
                case NORMAL -> "Normal";
                case RANDOMISED -> "Randomised";
                case COMPETITION_ITEMS -> "Competition items";
                case OFF -> "Off";
            };
        }
        return switch (rule) {
            case NORMAL -> messages.text("monitor.normal");
            case RANDOMISED -> messages.text("monitor.randomised");
            case COMPETITION_ITEMS -> messages.text("monitor.competition_items");
            case OFF -> messages.text("monitor.off");
        };
    }

    public List<String> focusBadges(Row row) {
        return focusBadges(row, null);
    }

    public List<String> focusBadges(Row row, ModMessages messages) {
        TimeAttackTrackCatalog.Track track = currentTrack();
        if (row != Row.TRACK || track == null || !hosting()) return List.of();
        return openggf.timeattack.ui.TrackBadges.of(track, laps(), messages);
    }

    /** The track's group as the pool editor captions it. */
    public static String groupName(TimeAttackTrackCatalog.Group group) {
        return groupName(group, null);
    }

    public static String groupName(TimeAttackTrackCatalog.Group group, ModMessages messages) {
        if (messages == null) return group == TimeAttackTrackCatalog.Group.ARENAS ? "Arenas" : "Acts";
        return messages.text(group == TimeAttackTrackCatalog.Group.ARENAS ? "common.arenas" : "common.acts");
    }

    public TimeAttackTrackCatalog.Track currentTrack() {
        List<TimeAttackTrackCatalog.Track> tracks = currentTracks();
        return trackIndex < tracks.size() ? tracks.get(trackIndex) : null;
    }

    /**
     * The protocol key of the chosen track ({@code game:zone:act} or {@code game:arena:N}): an
     * arena's menu index shares the zone field with acts, so only the key tells them apart.
     */
    public String currentTrackKey() {
        TimeAttackTrackCatalog.Track track = currentTrack();
        return track == null ? null : track.key();
    }

    public List<String> currentCharacters() {
        TimeAttackTrackCatalog.Track track = currentTrack();
        return track == null ? List.of() : track.characters();
    }

    public String currentCharacter() {
        List<String> characters = currentCharacters();
        return characterIndex < characters.size() ? characters.get(characterIndex) : null;
    }

    public int gameIndex() {
        return gameIndex;
    }

    public int trackIndex() {
        return trackIndex;
    }

    public int characterIndex() {
        return characterIndex;
    }

    public Row focusedRow() {
        return focusedRow;
    }

    public Mode mode() {
        return mode;
    }

    public String characterPolicy() {
        return policyIndex == 0 ? "OPEN" : "LOCKED";
    }

    public String lockedCharacter() {
        return policyIndex == 0 ? null : currentCharacter();
    }

    /** The custom pool hosted rooms of the current game vote from; empty for the default pool. */
    public String currentPoolName() {
        String chosen = pools.chosen(currentGameId());
        if (chosen == null || chosen.isEmpty()) return "";
        return pools.names(currentGameId()).contains(chosen) ? chosen : "";
    }

    /** True once after the player confirms the pool row (the scene opens the pool editor). */
    public boolean consumePoolEditorRequested() {
        boolean result = poolEditorRequested;
        poolEditorRequested = false;
        return result;
    }

    public int windowSeconds() {
        return WINDOW_MINUTES[windowIndex] * 60;
    }

    public boolean bestExists() {
        return bestExists;
    }

    public int importCount() {
        return importCount;
    }

    public boolean consumeCloseRequested() {
        boolean result = closeRequested;
        closeRequested = false;
        return result;
    }

    public TimeAttackLaunchRequest consumeLaunchRequest() {
        TimeAttackLaunchRequest result = launchRequest;
        launchRequest = null;
        return result;
    }

    /** Test-only: force a pending launch request as if GO had been confirmed. */
    public void forceLaunchRequestForTest(TimeAttackLaunchRequest request) {
        this.launchRequest = request;
    }
}
