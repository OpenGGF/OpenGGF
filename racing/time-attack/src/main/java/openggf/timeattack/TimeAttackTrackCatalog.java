package openggf.timeattack;

import com.openggf.mods.run.TrackKind;
import com.openggf.net.protocol.TrackKey;
import openggf.timeattack.CompetitionRoomSettings.Mode;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Time Attack tracks: the curated default list ({@link #tracksFor}, solo ghost racing phase-1
 * spec &sect;2 &mdash; signpost acts of the stable zones) and the complete eligible catalog
 * ({@link #eligibleFor}): every act a Time Attack run can finish, i.e. every act that ends in the
 * game's results tally, and every act whose own ROM exit (a level change or the ending it raises
 * instead of a tally) completes an isolated-act run ({@link Finish#EXIT}). Special and bonus
 * stages are not tracks.
 *
 * <p>{@code zone}/{@code act} are the ENGINE ints the engine's level loader takes for that
 * game &mdash; not ROM zone bytes. See the engine's {@code Sonic1ZoneConstants},
 * {@code Sonic2ZoneConstants} and {@code Sonic3kZoneConstants} for the mapping; the track
 * validation test loads every entry headless against a real ROM to catch a wrong int.
 *
 * <p>Eligibility evidence (pinned disassemblies):
 * <ul>
 *   <li><b>S1</b>: the tally ({@code id_GotThroughCard}) is launched only by
 *   {@code GotThroughAct (_incObj/0D Signpost.asm:158-206)} from the signpost and by the prison
 *   capsule ({@code _incObj/3E Prison Capsule.asm:224}). Signposts are placed in GHZ1-2, MZ1-2,
 *   SYZ1-2, LZ1-2, SLZ1-2 and SBZ1-2, prison capsules in every act 3. SBZ2 tallies before its
 *   collapse cutscene ({@code Got_Bonus (_incObj/3A Got Through Card.asm:123-153)}). Two acts
 *   end without a tally and are {@link Finish#EXIT} tracks. SBZ3 (engine SBZ act index 2; the ROM
 *   plays it as Labyrinth act 4 data) ends when {@code DLE_SBZ3
 *   (_inc/DynamicLevelEvents.asm:271-283)} sees the camera at $D00 or beyond with Sonic above
 *   y $18 and restarts the level into FZ. FZ ends when the escaping Eggman passes
 *   {@code boss_fz_end+$200} off screen and {@code BossFinal_Eggman_Escape} sets
 *   {@code id_Ending}
 *   ({@code .ending (_incObj/85,84,86 Boss - FZ Main, Cylinders, and Plasma Balls.asm:559-569)}):
 *   the run finishes at that request, not at the last boss hit, because
 *   the ROM keeps the act running through Eggman's escape and only then leaves it.</li>
 *   <li><b>S2</b>: the 1P tally is launched by {@code Load_EndOfAct (s2.asm:34848-34860)}, reached
 *   from the signpost (Obj0D) and the egg prison (Obj3E, {@code s2.asm:85138}). In one-player
 *   mode the signpost parks itself in every act 2 except MTZ2 ({@code loc_19208
 *   (s2.asm:34650-34657)}), so act 2 of EHZ, CPZ, ARZ, CNZ, HTZ, MCZ and OOZ and MTZ3 end at
 *   their placed egg prison. SCZ, WFZ and DEZ have neither object; they are {@link Finish#EXIT}
 *   tracks. SCZ ends at {@code ObjB2_SCZ_Finished (s2.asm:78988-78991)}, when the camera has
 *   reached $1400 and the riding player $1568; WFZ ends at {@code ObjB2_Start_DEZ
 *   (s2.asm:79312-79319)}, after the docking Tornado's $9C0-frame count ({@code ObjB2_Dock_on_DEZ
 *   (s2.asm:79255-79257)}); DEZ ends where the Death Egg Robot's white fade completes and sets
 *   {@code GameModeID_EndingSequence} ({@code loc_3D9D6 (s2.asm:83196-83225)}), after the robot's
 *   defeat rather than at its last hit, for the same reason as S1 FZ. Tails alone plays all three;
 *   in SCZ and WFZ, with {@code Player_mode} 2, the Tornado carries Sonic as its pilot ({@code ObjB2_Init
 *   (s2.asm:78914-78928)}, {@code ObjB2_Animate_Pilot (s2.asm:79652-79681)}).</li>
 *   <li><b>S3K</b>: see {@link #s3kEligible()}.</li>
 * </ul>
 *
 * <p>Each menu owns one catalog per game it visits. No track lists are held in static state.
 */
public final class TimeAttackTrackCatalog {

    /** How a track's act ends: the object that launches its results tally, or its own exit. */
    public enum Finish {
        SIGNPOST, CAPSULE, BOSS, LAPS,
        /**
         * The act's own ROM exit: the level change or ending request the act raises instead of a
         * tally. These race solo only: their scripted exits (DDZ's $2000 flight wrap, HPZ's
         * teleporter lift) move the player in ways a room's ghost-stream bounds and speed checks
         * cannot tell from a forged stream, so rooms keep the tally-ending acts.
         */
        EXIT
    }

    public enum Group { ACTS, ARENAS }

    /** One selectable Time Attack track. */
    public record Track(String gameId, int zone, int act, String label, List<String> characters,
                        Finish finish, TrackKind kind, int lapCount, Set<CompetitionRoomSettings.Mode> modes) {
        public Track(String gameId, int zone, int act, String label, List<String> characters, Finish finish) {
            this(gameId, zone, act, label, characters, finish, TrackKind.ACT, 0,
                    finish == Finish.EXIT ? Set.of()
                    : gameId.equals("s1") ? Set.of(CompetitionRoomSettings.Mode.TIME_ATTACK)
                            : Set.of(CompetitionRoomSettings.Mode.TIME_ATTACK, CompetitionRoomSettings.Mode.COMPETITION));
        }
        public Track {
            characters = List.copyOf(characters);
            modes = Set.copyOf(modes);
        }

        public Group group() { return kind == TrackKind.ARENA ? Group.ARENAS : Group.ACTS; }

        /**
         * The zone the menu groups this track under: the label without its act number or BOSS
         * ({@code LAVA REEF BOSS} sits with Lava Reef), and one {@code ARENAS} group for the arenas.
         */
        public String zoneName() {
            if (kind == TrackKind.ARENA) return "ARENAS";
            return label.replaceFirst(" ([0-9]+|BOSS)$", "");
        }

        /** The protocol key: {@code game:zone:act} or {@code game:arena:index}. */
        public String key() {
            return new TrackKey(gameId, kind.name(), zone, act).format();
        }
    }

    private final String gameId;
    private final List<Track> solo;
    private final Map<Mode, List<Track>> openers = new EnumMap<>(Mode.class);
    private final Map<Mode, List<Track>> defaults = new EnumMap<>(Mode.class);
    private final List<Mode> raceModes;

    /** Build the menu's ordered views once from the same acts and arenas. */
    TimeAttackTrackCatalog(String gameId) {
        this.gameId = gameId;
        solo = withArenas(gameId);
        List<Mode> modes = new ArrayList<>();
        for (Mode mode : Mode.values()) {
            List<Track> pool = forMode(solo, mode);
            defaults.put(mode, pool);
            // A room can vote for more acts than it can start on.
            List<Track> choices = pool.stream().filter(t -> t.kind() == TrackKind.ARENA || curated(t)).toList();
            openers.put(mode, choices);
            if (!choices.isEmpty()) modes.add(mode);
        }
        raceModes = modes.isEmpty() ? List.of(Mode.TIME_ATTACK) : List.copyOf(modes);
    }

    List<Track> solo() { return solo; }
    List<Track> openers(Mode mode) { return openers.get(mode); }
    List<Track> defaultPool(Mode mode) { return defaults.get(mode); }
    List<Mode> raceModes() { return raceModes; }

    /** Like {@link #forKey}, ignore unknown keys but keep solo-only and wrong-mode tracks for validation. */
    List<Track> resolvePool(List<String> keys) {
        Map<String, List<Track>> games = new HashMap<>();
        games.put(gameId, solo);
        Set<Track> tracks = new LinkedHashSet<>();
        for (String key : keys) {
            TrackKey parsed;
            try {
                parsed = TrackKey.parse(key);
            } catch (IllegalArgumentException malformed) {
                continue;
            }
            find(parsed, games.computeIfAbsent(parsed.gameId(), TimeAttackTrackCatalog::withArenas))
                    .ifPresent(tracks::add);
        }
        return List.copyOf(tracks);
    }

    /** The curated acts used as room openers and by the legacy vote pool. */
    public static List<Track> tracksFor(String gameId) {
        List<Track> curated = new ArrayList<>();
        for (Track track : eligibleFor(gameId)) {
            if (curated(track)) {
                curated.add(track);
            }
        }
        return List.copyOf(curated);
    }

    /** Every act of {@code gameId} a Time Attack run can finish, in game order. */
    public static List<Track> eligibleFor(String gameId) {
        return switch (gameId == null ? "" : gameId) {
            case "s1" -> s1Eligible();
            case "s2" -> s2Eligible();
            case "s3k" -> s3kEligible();
            default -> List.of();
        };
    }

    /** Mode-aware catalog; the legacy overload remains the solo Time Attack catalog. */
    public static List<Track> eligibleFor(String gameId, CompetitionRoomSettings.Mode mode) {
        return forMode(withArenas(gameId), mode);
    }

    private static List<Track> withArenas(String gameId) {
        List<Track> acts = eligibleFor(gameId);
        if (!"s3k".equals(gameId)) return acts;
        List<Track> tracks = new ArrayList<>(acts);
        tracks.addAll(arenas());
        return List.copyOf(tracks);
    }

    private static List<Track> forMode(List<Track> tracks, Mode mode) {
        return tracks.stream().filter(t -> t.modes().contains(mode)).toList();
    }

    /**
     * ROM Comp_ZoneList order; zone is the arena menu index, act is always zero. Rooms race them in
     * Competition only; solo races pick them too (design D19, Time Attack v2). {@code lapCount} is
     * the native total; a room or a solo race may choose 1 to 9.
     */
    public static List<Track> arenas() {
        List<String> names = List.of("AZURE LAKE", "BALLOON PARK", "CHROME GADGET", "DESERT PALACE", "ENDLESS MINE");
        List<Track> tracks = new ArrayList<>();
        for (int index = 0; index < names.size(); index++) {
            tracks.add(new Track("s3k", index, 0, names.get(index), List.of("sonic", "tails", "knuckles"),
                    Finish.LAPS, TrackKind.ARENA, 5, Set.of(CompetitionRoomSettings.Mode.COMPETITION)));
        }
        return List.copyOf(tracks);
    }

    /**
     * True when the act moves the player to its finish on its own, so a clock started by the
     * first input would measure only how long the player waited: S2 Sky Chase's Tornado scrolls
     * the camera and pushes the player right until the finish ({@code ObjB2_SCZ_Finished
     * (s2.asm:78988-78991)}), and S3K Doomsday's flight controller holds Sonic with
     * {@code object_control = $81} while it flies him in and autoscrolls the camera
     * ({@code loc_81554}/{@code loc_8160A}, sonic3k.asm:173259-173511), so a press during the
     * scripted entry would start the clock while waiting would not. Such an act is timed from its
     * release instead.
     */
    public static boolean clockStartsAtRelease(String gameId, int zone, int act) {
        return ("s2".equals(gameId) && zone == 8 && act == 0)
                || ("s3k".equals(gameId) && zone == 12 && act == 0);
    }

    /** The eligible track for {@code game:zone:act}, if there is one. */
    public static Optional<Track> eligible(String gameId, int zone, int act) {
        for (Track track : eligibleFor(gameId)) {
            if (track.zone() == zone && track.act() == act) {
                return Optional.of(track);
            }
        }
        return Optional.empty();
    }

    /** The eligible act or arena for a protocol key; empty when malformed. */
    public static Optional<Track> forKey(String key) {
        try {
            TrackKey parsed = TrackKey.parse(key);
            return find(parsed, parsed.kind().equals("ARENA") ? arenas() : eligibleFor(parsed.gameId()));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static Optional<Track> find(TrackKey key, List<Track> tracks) {
        for (Track track : tracks) {
            if (track.zone() == key.zone() && track.act() == key.act()
                    && track.kind().name().equals(key.kind()) && track.gameId().equals(key.gameId())) {
                return Optional.of(track);
            }
        }
        return Optional.empty();
    }

    /**
     * True when {@code key} names a catalog act or arena a room can race (solo-only
     * {@link Finish#EXIT} acts are not); mode eligibility is checked separately.
     */
    public static boolean isEligibleKey(String key) {
        return forKey(key).filter(track -> !track.modes().isEmpty()).isPresent();
    }

    /**
     * The curated v1 list: the signpost acts of the stable zones. Its keys are the default vote
     * pools rooms received before custom pools existed; keep them unchanged.
     */
    private static boolean curated(Track track) {
        return switch (track.gameId()) {
            case "s1" -> track.finish() == Finish.SIGNPOST
                    && !(track.zone() == 5 && track.act() == 1);
            case "s2" -> track.finish() == Finish.SIGNPOST;
            case "s3k" -> track.act() == 0 && (track.zone() == 0 || track.zone() == 1
                    || track.zone() == 2 || track.zone() == 3 || track.zone() == 5 || track.zone() == 7);
            default -> false;
        };
    }

    // Sonic1ZoneConstants: GHZ=0, MZ=1, SYZ=2, LZ=3, SLZ=4, SBZ=5 (SBZ3 = act 2), FZ=6.
    private static List<Track> s1Eligible() {
        List<String> sonic = List.of("sonic");
        return List.of(
                new Track("s1", 0, 0, "GREEN HILL 1", sonic, Finish.SIGNPOST),
                new Track("s1", 0, 1, "GREEN HILL 2", sonic, Finish.SIGNPOST),
                new Track("s1", 0, 2, "GREEN HILL 3", sonic, Finish.CAPSULE),
                new Track("s1", 1, 0, "MARBLE 1", sonic, Finish.SIGNPOST),
                new Track("s1", 1, 1, "MARBLE 2", sonic, Finish.SIGNPOST),
                new Track("s1", 1, 2, "MARBLE 3", sonic, Finish.CAPSULE),
                new Track("s1", 2, 0, "SPRING YARD 1", sonic, Finish.SIGNPOST),
                new Track("s1", 2, 1, "SPRING YARD 2", sonic, Finish.SIGNPOST),
                new Track("s1", 2, 2, "SPRING YARD 3", sonic, Finish.CAPSULE),
                new Track("s1", 3, 0, "LABYRINTH 1", sonic, Finish.SIGNPOST),
                new Track("s1", 3, 1, "LABYRINTH 2", sonic, Finish.SIGNPOST),
                new Track("s1", 3, 2, "LABYRINTH 3", sonic, Finish.CAPSULE),
                new Track("s1", 4, 0, "STAR LIGHT 1", sonic, Finish.SIGNPOST),
                new Track("s1", 4, 1, "STAR LIGHT 2", sonic, Finish.SIGNPOST),
                new Track("s1", 4, 2, "STAR LIGHT 3", sonic, Finish.CAPSULE),
                new Track("s1", 5, 0, "SCRAP BRAIN 1", sonic, Finish.SIGNPOST),
                new Track("s1", 5, 1, "SCRAP BRAIN 2", sonic, Finish.SIGNPOST),
                new Track("s1", 5, 2, "SCRAP BRAIN 3", sonic, Finish.EXIT),
                new Track("s1", 6, 0, "FINAL ZONE", sonic, Finish.EXIT));
    }

    // Sonic2ZoneConstants (engine loadZoneAndAct index, NOT the ROM zone byte):
    // EHZ=0, CPZ=1, ARZ=2, CNZ=3, HTZ=4, MCZ=5, OOZ=6, MTZ=7, SCZ=8, WFZ=9, DEZ=10.
    private static List<Track> s2Eligible() {
        List<String> team = List.of("sonic", "tails");
        return List.of(
                new Track("s2", 0, 0, "EMERALD HILL 1", team, Finish.SIGNPOST),
                new Track("s2", 0, 1, "EMERALD HILL 2", team, Finish.CAPSULE),
                new Track("s2", 1, 0, "CHEMICAL PLANT 1", team, Finish.SIGNPOST),
                new Track("s2", 1, 1, "CHEMICAL PLANT 2", team, Finish.CAPSULE),
                new Track("s2", 2, 0, "AQUATIC RUIN 1", team, Finish.SIGNPOST),
                new Track("s2", 2, 1, "AQUATIC RUIN 2", team, Finish.CAPSULE),
                new Track("s2", 3, 0, "CASINO NIGHT 1", team, Finish.SIGNPOST),
                new Track("s2", 3, 1, "CASINO NIGHT 2", team, Finish.CAPSULE),
                new Track("s2", 4, 0, "HILL TOP 1", team, Finish.SIGNPOST),
                new Track("s2", 4, 1, "HILL TOP 2", team, Finish.CAPSULE),
                new Track("s2", 5, 0, "MYSTIC CAVE 1", team, Finish.SIGNPOST),
                new Track("s2", 5, 1, "MYSTIC CAVE 2", team, Finish.CAPSULE),
                new Track("s2", 6, 0, "OIL OCEAN 1", team, Finish.SIGNPOST),
                new Track("s2", 6, 1, "OIL OCEAN 2", team, Finish.CAPSULE),
                new Track("s2", 7, 0, "METROPOLIS 1", team, Finish.SIGNPOST),
                new Track("s2", 7, 1, "METROPOLIS 2", team, Finish.SIGNPOST),
                new Track("s2", 7, 2, "METROPOLIS 3", team, Finish.CAPSULE),
                new Track("s2", 8, 0, "SKY CHASE", team, Finish.EXIT),
                new Track("s2", 9, 0, "WING FORTRESS", team, Finish.EXIT),
                new Track("s2", 10, 0, "DEATH EGG", team, Finish.EXIT));
    }

    /**
     * S3K (Sonic3kZoneConstants: AIZ=0, HCZ=1, MGZ=2, CNZ=3, FBZ=4, ICZ=5, LBZ=6, MHZ=7, SOZ=8,
     * LRZ=9, SSZ=10, DEZ=11, DDZ=12; the Lava Reef boss act is ROM zone $16 act 0, engine zone 22,
     * Hidden Palace is zone 22 act 1 and the Death Egg boss act is ROM zone $17 act 0, engine zone 23).
     *
     * <p>{@code Obj_LevelResults} is allocated only by the signpost ({@code Obj_EndSignResults
     * (sonic3k.asm:176326-176337)}, raised through {@code Obj_EndSignControl}), the egg capsule
     * ({@code sub_868F8 (sonic3k.asm:181991-182009)}, {@code loc_869AA (sonic3k.asm:182055-182066)}),
     * {@code loc_72B46 (sonic3k.asm:152165-152185)} (LBZ2's first final boss) and Mecha Sonic's
     * {@code loc_7D056} path ({@code sonic3k.asm:166764-166776}, SSZ act 1 only).
     * {@code Obj_LevelResultsWait2} ({@code loc_2DCE2 (sonic3k.asm:62738-62751)}) then ends the
     * act, or for an apparent act 1 turns it into act 2 ({@code loc_2DD06 (sonic3k.asm:62753-62768)}):
     * a hosted run of an act 1 completes at that tally, before or during the seamless reload.
     * AIZ1 and ICZ1 reach their act-1 tally after reloading into act-2 data; a direct act-2 entry
     * skips that miniboss ({@code AIZ2_SonicResize1}, {@code Obj_ICZMiniboss}'s {@code $501} check),
     * so act 2 runs reach their own capsule.
     *
     * <p>{@link Finish#EXIT} tracks end without a tally; an isolated-act run completes on the
     * frame the act raises its own exit, where the shipped game leaves the act:
     * <ul>
     *   <li>LRZ2: Sonic and Tails at {@code loc_63C14 (sonic3k.asm:131250-131258)}, the
     *   {@code Act3_flag} StartNewLevel {@code $1600} into the boss act after the boulder ride;
     *   Knuckles (whose cutscene object deletes itself) at the placed {@code Obj_StartNewLevel}
     *   subtype {@code $2D}, {@code loc_86418 (sonic3k.asm:181478-181483)}, into HPZ.</li>
     *   <li>HPZ (zone {@code $16} act 1): Sonic and Tails at the altar teleporter,
     *   {@code loc_45D8A (sonic3k.asm:91758-91766)}, StartNewLevel {@code $A00}; Knuckles at
     *   {@code loc_45B94 (sonic3k.asm:91560-91573)}, StartNewLevel {@code $A01}.</li>
     *   <li>SSZ act 2 (Knuckles only): {@code loc_7BCFC (sonic3k.asm:165095-165109)} hands the act
     *   to the ending objects.</li>
     *   <li>DEZ2: {@code loc_7F310 (sonic3k.asm:169871-169877)}, the {@code Act3_flag}
     *   StartNewLevel {@code $1700} into the Death Egg boss act.</li>
     *   <li>The Death Egg boss act (zone {@code $17} act 0): {@code loc_803D6
     *   (sonic3k.asm:171607-171632)}, StartNewLevel {@code $C00} to DDZ with seven emeralds or
     *   {@code $D01} to the ending.</li>
     *   <li>DDZ: {@code loc_81CA4 (sonic3k.asm:173905-173911)}, StartNewLevel {@code $D01} to the
     *   ending.</li>
     * </ul>
     *
     * <p>Characters: Knuckles never plays the Lava Reef boss act (its cutscene object deletes itself
     * for him, {@code sonic3k.asm:131177-131179}) and goes from HPZ to SSZ act 2, never act 1 or DEZ
     * ({@code sub_DA4E (sonic3k.asm:17516-17532)}); Sonic and Tails (alone or together) play SSZ
     * act 1 and DEZ. DDZ follows the Death Egg boss act only for Sonic with seven emeralds
     * ({@code loc_803D6}'s {@code Player_mode} test), so it is Sonic's alone.
     */
    private static List<Track> s3kEligible() {
        List<String> team = List.of("sonic", "tails", "knuckles");
        List<String> sonicTails = List.of("sonic", "tails");
        List<String> knuckles = List.of("knuckles");
        return List.of(
                new Track("s3k", 0, 0, "ANGEL ISLAND 1", team, Finish.SIGNPOST),
                new Track("s3k", 0, 1, "ANGEL ISLAND 2", team, Finish.CAPSULE),
                new Track("s3k", 1, 0, "HYDROCITY 1", team, Finish.SIGNPOST),
                new Track("s3k", 1, 1, "HYDROCITY 2", team, Finish.CAPSULE),
                new Track("s3k", 2, 0, "MARBLE GARDEN 1", team, Finish.SIGNPOST),
                new Track("s3k", 2, 1, "MARBLE GARDEN 2", team, Finish.CAPSULE),
                new Track("s3k", 3, 0, "CARNIVAL NIGHT 1", team, Finish.SIGNPOST),
                new Track("s3k", 3, 1, "CARNIVAL NIGHT 2", team, Finish.CAPSULE),
                new Track("s3k", 4, 0, "FLYING BATTERY 1", team, Finish.SIGNPOST),
                new Track("s3k", 4, 1, "FLYING BATTERY 2", team, Finish.CAPSULE),
                new Track("s3k", 5, 0, "ICECAP 1", team, Finish.SIGNPOST),
                new Track("s3k", 5, 1, "ICECAP 2", team, Finish.CAPSULE),
                new Track("s3k", 6, 0, "LAUNCH BASE 1", team, Finish.SIGNPOST),
                new Track("s3k", 6, 1, "LAUNCH BASE 2", team, Finish.BOSS),
                new Track("s3k", 7, 0, "MUSHROOM HILL 1", team, Finish.SIGNPOST),
                new Track("s3k", 7, 1, "MUSHROOM HILL 2", team, Finish.CAPSULE),
                new Track("s3k", 8, 0, "SANDOPOLIS 1", team, Finish.SIGNPOST),
                new Track("s3k", 8, 1, "SANDOPOLIS 2", team, Finish.CAPSULE),
                new Track("s3k", 9, 0, "LAVA REEF 1", team, Finish.SIGNPOST),
                new Track("s3k", 9, 1, "LAVA REEF 2", team, Finish.EXIT),
                new Track("s3k", 22, 0, "LAVA REEF BOSS", sonicTails, Finish.CAPSULE),
                new Track("s3k", 22, 1, "HIDDEN PALACE", team, Finish.EXIT),
                new Track("s3k", 10, 0, "SKY SANCTUARY", sonicTails, Finish.BOSS),
                new Track("s3k", 10, 1, "SKY SANCTUARY 2", knuckles, Finish.EXIT),
                new Track("s3k", 11, 0, "DEATH EGG 1", sonicTails, Finish.SIGNPOST),
                new Track("s3k", 11, 1, "DEATH EGG 2", sonicTails, Finish.EXIT),
                new Track("s3k", 23, 0, "DEATH EGG BOSS", sonicTails, Finish.EXIT),
                new Track("s3k", 12, 0, "DOOMSDAY", List.of("sonic"), Finish.EXIT));
    }
}
