package threeislands.field;

import com.openggf.mods.ModMessages;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import threeislands.core.EnemyKind;
import threeislands.core.Gear;
import threeislands.core.Item;
import threeislands.core.Progress;
import threeislands.core.TextRef;
import threeislands.core.Zone;

/** An explorable two-dimensional area. Terrain, interaction and encounter distance share coordinates. */
public final class Field {
    public enum Kind { ENCOUNTER, MONITOR, STARPOST, DISCOVERY, FRIEND, MERCHANT, MIDBOSS, BOSS, DUNGEON, GUARDIAN, RELIC, CLUE, MECHANISM, CHEST, ANIMAL, ECHO }
    public static final int WIDTH = 960, HEIGHT = 640;
    public static final double WALK = 1.6, RUN = 2.8;
    public static final int TRAIL = 96, FOLLOW_GAP = 12, TOUCH = 18;
    /** Half the solid box of a badnik standing in a pass: it fills a whole 32-pixel cell. */
    public static final int BLOCK = 17;

    public static final class Spot {
        public final Kind kind;
        public final double homeX, homeY;
        public final List<EnemyKind> group;
        public final Item item;
        public final int rings;
        public final String id, label;
        /** The accessory a treasure monitor holds. */
        public final Gear gear;
        /** A badnik planted in a narrow pass: it stands still and must be fought to get by. */
        public boolean blocking;
        public boolean done;

        Spot(Kind kind, int x, int y, List<EnemyKind> group, Item item, int rings, String id, String label) {
            this(kind, x, y, group, item, rings, id, label, null);
        }

        Spot(Kind kind, int x, int y, List<EnemyKind> group, Item item, int rings, String id, String label, Gear gear) {
            this.gear = gear;
            this.kind = kind;
            homeX = x;
            homeY = y;
            this.group = group;
            this.item = item;
            this.rings = rings;
            this.id = id;
            this.label = label;
        }
        public double x(long ticks) {
            return homeX + (kind == Kind.ENCOUNTER && !blocking ? Math.sin(ticks / 70.0 + homeX) * 12 : 0);
        }
        public boolean hostile() { return kind == Kind.ENCOUNTER || kind == Kind.MIDBOSS || kind == Kind.BOSS || kind == Kind.GUARDIAN || kind == Kind.ECHO; }
    }

    /** Localized display label for {@code spot}. */
    public String spotLabel(Spot spot, ModMessages messages) {
        if (messages == null) return spot.label;
        if (spot.kind == Kind.DUNGEON) return Dungeon.of(zone).label(messages);
        if (spot.kind == Kind.RELIC && dungeon != null) return dungeon.goal(messages);
        if (spot.kind == Kind.ANIMAL) return messages.text("spot.lost_animal", Map.of("animal", animalName(zone)));
        if (spot.kind == Kind.MECHANISM && spot.id.contains("-switch-")) {
            int idx = Integer.parseInt(spot.id.substring(spot.id.lastIndexOf('-') + 1));
            return puzzle.label(idx, messages);
        }
        String key = switch (spot.label) {
            case "Refuge Starpost" -> "spot.refuge_starpost";
            case "Outer sentries" -> "spot.outer_sentries";
            case "Vault sentries" -> "spot.vault_sentries";
            case "Chamber patrol" -> "spot.chamber_patrol";
            case "Wing patrol" -> "spot.wing_patrol";
            case "Sealed supplies" -> "spot.sealed_supplies";
            case "Treasure monitor" -> "spot.treasure_monitor";
            case "Trail maintenance notice" -> "spot.trail_notice";
            case "Weathered instructions" -> "spot.weathered_instructions";
            case "Trail camp" -> "spot.trail_camp";
            case "Stranded traveller" -> "spot.stranded_traveller";
            case "Pocky's travelling stall" -> "spot.pocky_stall";
            case "Anchor relay" -> "spot.anchor_relay";
            case "Sanctuary" -> "spot.sanctuary";
            case "Shrine Starpost" -> "spot.shrine_starpost";
            case "Skywalk Starpost" -> "spot.skywalk_starpost";
            case "Badnik patrol" -> "spot.badnik_patrol";
            case "Badnik in the way" -> "spot.badnik_blocker";
            case "Expedition supplies" -> "spot.expedition_supplies";
            case "Medicine cache" -> "spot.medicine_cache";
            case "Supply cache" -> "spot.supply_cache";
            case "Hidden cache" -> "spot.hidden_cache";
            case "Overgrown monitor" -> "spot.overgrown_monitor";
            case "Anchor guardian" -> "spot.anchor_guardian";
            case "Rift anchor" -> "spot.rift_anchor";
            case "Rift echo" -> "spot.rift_echo";
            case "Weathered inscription" -> "spot.weathered_inscription";
            case "Sunrise bell" -> "spot.bell_dawn";
            case "High sun bell" -> "spot.bell_noon";
            case "Sunset bell" -> "spot.bell_dusk";
            case "Water-stained notebook" -> "spot.orchard_note";
            case "Root-bound wheel" -> "spot.sluice_west";
            case "Salt-crusted wheel" -> "spot.sluice_east";
            case "Tin beneath the roots" -> "spot.orchard_letter";
            case "Split reflection" -> "spot.horizon";
            default -> null;
        };
        return key == null ? spot.label : messages.text(key);
    }

    public final Zone zone;
    public final Dungeon dungeon;
    /** The stock act route is retained solely for battle scenery. */
    public final FieldPath path;
    public final AreaLayout layout;
    /** The hand-authored map of an outdoor area, or null for room-graph areas and interiors. */
    public final TileMap map;
    public final MechanismPuzzle puzzle;
    public final List<Spot> spots = new ArrayList<>();
    private double x = 88, y = 336;
    private boolean facingLeft, moving, running;
    private final double[] trail = new double[TRAIL], trailY = new double[TRAIL];
    private int trailHead, grace;
    private double distance;
    private int bellPhrase;
    private boolean cleared;

    public boolean expanded() { return dungeon == null && zone == Zone.GREEN_HILL; }
    public int width() { return map != null ? map.width() : layout != null ? layout.width : 1536; }
    public int height() { return map != null ? map.height() : layout != null ? layout.height : 1024; }
    public int exitX() { return width() - 64; }

    public Field(Zone zone, FieldPath path) {
        this(zone, path, null);
    }

    public Field(Zone zone, FieldPath path, Dungeon dungeon) {
        this.zone = zone;
        this.path = path;
        this.dungeon = dungeon;
        map = dungeon == null ? TileMap.of(zone) : null;
        layout = dungeon != null ? dungeon.layout() : map != null ? null : AreaLayout.outside(zone);
        puzzle = MechanismPuzzle.of(zone, dungeon != null);
        if (dungeon == null) place();
        else placeDungeon();
        resetTrail();
    }

    private void placeDungeon() {
        var route = layout.route;
        add(Kind.STARPOST, 144, 368, "dungeon-rest", "Refuge Starpost");
        for (int i = 0; i < 2; i++) {
            var at = route.get(i == 0 ? 1 : route.size() - 2);
            spots.add(new Spot(Kind.GUARDIAN, at.x(), at.y(), dungeon.guards(i), null, 0,
                    "dungeon-guard-" + i, i == 0 ? "Outer sentries" : "Vault sentries"));
        }
        var patrol = route.get(2);
        spots.add(new Spot(Kind.ENCOUNTER, patrol.x() + 40, patrol.y() + 32, dungeon.guards(2), null, 0,
                "dungeon-patrol", "Chamber patrol"));
        // Later interiors demand more battles along the expedition, with supplies between wings.
        for (int i = 4; i < route.size() - 2; i += 2) {
            var at = route.get(i);
            spots.add(new Spot(Kind.ENCOUNTER, at.x() + 40, at.y() + 32, dungeon.guards(i), null, 0,
                    "dungeon-patrol-" + i, "Wing patrol"));
        }
        var cache = route.get(2);
        spots.add(new Spot(Kind.MONITOR, cache.x() - 40, cache.y() + 40, List.of(), Item.BLUE_SPHERE, 0,
                "dungeon-cache", "Sealed supplies"));
        var goal = route.getLast();
        add(Kind.RELIC, goal.x(), goal.y(), "dungeon-goal", dungeon.goal());
        var vault = layout.secret();
        spots.add(new Spot(Kind.CHEST, vault.x(), vault.y(), List.of(), null, 0, "dungeon-chest", "Treasure monitor",
                dungeon.treasure()));
        placePuzzle("dungeon");
    }

    private void placePuzzle(String prefix) {
        add(Kind.CLUE, 184, 304, prefix + "-note", dungeon == null ? "Trail maintenance notice" : "Weathered instructions");
        for (int i = 0; i < puzzle.labels.length; i++) {
            // A third circuit control in the central chamber complements its two side branches.
            var at = i < layout.controlRooms() ? layout.alcoves.get(i) : layout.route.get(3);
            add(Kind.MECHANISM, at.x(), at.y(), prefix + "-switch-" + i, puzzle.labels[i]);
        }
    }

    private void placeExpedition() {
        var route = layout.route;
        add(Kind.STARPOST, 144, 336, "camp", "Trail camp");
        add(Kind.FRIEND, 112, 384, "friend", "Stranded traveller");
        add(Kind.MERCHANT, 192, 384, "merchant", "Pocky's travelling stall");
        var entrance = route.get(zone.tier % 2 == 0 ? 3 : route.size() / 2);
        add(Kind.DUNGEON, entrance.x(), entrance.y() + 48, "memory", Dungeon.of(zone).label());
        var relay = route.get(route.size() - 2);
        add(Kind.DISCOVERY, relay.x(), relay.y() - 32, "signal", "Anchor relay");
        add(Kind.STARPOST, relay.x() - 48, relay.y() + 32, "sanctuary", "Sanctuary");
        List<EnemyKind> enemies = zone.enemyKinds();
        for (int i = 1; i < route.size() - 2; i++) {
            var at = route.get(i);
            spots.add(new Spot(Kind.ENCOUNTER, at.x() + 48, at.y() + 56,
                    zone.islandIndex == 0 ? List.of(enemies.get(i % enemies.size()))
                            : List.of(enemies.get(i % enemies.size()), enemies.get((i + 1) % enemies.size())),
                    null, 0, "foe-" + (i - 1), "Badnik patrol"));
        }
        for (int i = 0; i < 3; i++) {
            var at = route.get(2 + i * 2);
            spots.add(new Spot(Kind.MONITOR, at.x() - 48, at.y() + 48, List.of(),
                    i == 2 ? Item.ONE_UP : i == 1 ? Item.BLUE_SPHERE : Item.SUPER_RING, 0,
                    "cache-" + (char) ('a' + i), "Expedition supplies"));
        }
        var arena = route.getLast();
        var bosses = zone.bossKinds();
        for (int i = 0; i < bosses.size() - 1; i++) spots.add(new Spot(Kind.MIDBOSS, arena.x() - 48, arena.y() - 48,
                List.of(bosses.get(i)), null, 0, "mid-" + i, "Anchor guardian"));
        spots.add(new Spot(Kind.BOSS, arena.x(), arena.y() - 32, List.of(bosses.getLast()), null, 0, "boss", "Rift anchor"));
        List<EnemyKind> echo = echoGroup(zone);
        if (!echo.isEmpty()) spots.add(new Spot(Kind.ECHO, arena.x() + 64, arena.y() + 48, echo, null, 0, "echo",
                "Rift echo", echoPrize(zone)));
        var hideout = layout.secret();
        add(Kind.ANIMAL, hideout.x(), hideout.y(), "animal", "Lost " + animalName(zone));
        placePuzzle("route");
    }

    public boolean dungeonComplete() {
        for (Spot spot : spots) if (spot.kind == Kind.RELIC && spot.done) return true;
        return false;
    }

    public boolean guardDefeated(int index) {
        String id = index == 0 ? "dungeon-guard-0" : "dungeon-guard-1";
        for (Spot spot : spots) if (spot.id.equals(id)) return spot.done;
        return false;
    }

    /** Physical portcullises cannot be bypassed by walking around the sentries. */
    public boolean sealed(double px, double py) {
        if (dungeon == null && !cleared && zone != Zone.DEATH_EGG && px >= exitX() - 8) return true;
        return layout != null && layout.sealed(px, py, lock -> switch (lock) {
            case "vault" -> relicReady();
            case "route" -> cleared || done("signal") || puzzleOpen();
            default -> done(lock);
        });
    }

    public boolean puzzleOpen() {
        String prefix = dungeon == null ? "route" : "dungeon";
        // Completed pre-expansion dungeons keep their reward room accessible.
        if (dungeon != null && dungeonComplete()) return true;
        for (int i = 0; i < puzzle.labels.length; i++) if (!done(prefix + "-switch-" + i)) return false;
        return true;
    }
    public boolean relicReady() { return guardDefeated(0) && guardDefeated(1) && puzzleOpen(); }
    public Spot entrance() { return spots.stream().filter(s -> s.kind == Kind.DUNGEON).findFirst().orElseThrow(); }


    private void add(Kind kind, int x, int y, String id, String label) {
        spots.add(new Spot(kind, x, y, List.of(), null, 0, id, label));
    }

    /** Spots from the map's legend; blockers stand in passes the party has to cross. */
    private void placeMap() {
        List<EnemyKind> bosses = zone.bossKinds();
        for (String[] entry : map.legend()) {
            char marker = entry[0].charAt(0);
            String kind = entry[1];
            String id = entry.length > 2 ? entry[2] : "";
            String rest = entry.length > 3 ? entry[3] : "";
            for (int[] at : map.find(marker)) {
                int x = at[0], y = at[1];
                switch (kind) {
                    case "BLOCK", "PATROL" -> {
                        List<EnemyKind> group = new ArrayList<>();
                        for (String name : rest.split(",")) group.add(EnemyKind.valueOf(name.trim()));
                        Spot foe = new Spot(Kind.ENCOUNTER, x, y, List.copyOf(group), null, 0, id,
                                kind.equals("BLOCK") ? "Badnik in the way" : "Badnik patrol");
                        foe.blocking = kind.equals("BLOCK");
                        spots.add(foe);
                    }
                    case "MONITOR" -> {
                        String[] words = rest.split(" ", 2);
                        spots.add(new Spot(Kind.MONITOR, x, y, List.of(), Item.valueOf(words[0]), 0, id, words[1]));
                    }
                    case "DUNGEON" -> add(Kind.DUNGEON, x, y, "memory", Dungeon.of(zone).label());
                    case "BOSS" -> spots.add(new Spot(Kind.BOSS, x, y, List.of(bosses.getLast()), null, 0, "boss", "Rift anchor"));
                    case "MIDBOSS" -> {
                        for (int i = 0; i < bosses.size() - 1; i++) spots.add(new Spot(Kind.MIDBOSS, x - 40 * i, y, List.of(bosses.get(i)),
                                null, 0, "mid-" + i, "Anchor guardian"));
                    }
                    case "SWITCH" -> {
                        int index = Integer.parseInt(id);
                        add(Kind.MECHANISM, x, y, "route-switch-" + index, puzzle.labels[index]);
                    }
                    case "NOTE" -> add(Kind.CLUE, x, y, "route-note", "Trail maintenance notice");
                    case "ANIMAL" -> add(Kind.ANIMAL, x, y, "animal", "Lost " + animalName(zone));
                    default -> add(Kind.valueOf(kind), x, y, id, rest);
                }
            }
        }
    }

    /** The skywalk-style gate in an authored area opens with its controls or the relay. */
    public boolean routeOpen() {
        return cleared || done("signal") || puzzleOpen();
    }

    private void place() {
        if (map != null) { placeMap(); return; }
        if (layout != null) { placeExpedition(); return; }
        add(Kind.STARPOST, 144, 336, "camp", "Trail camp");
        add(Kind.MERCHANT, 192, 416, "merchant", "Pocky's travelling stall");
        add(Kind.FRIEND, 208, 288, "friend", "Stranded traveller");
        add(Kind.DUNGEON, 240, 144, "memory", Dungeon.of(zone).label());
        add(Kind.DISCOVERY, 736, 496, "signal", "Anchor relay");
        add(Kind.STARPOST, 784, 240, "sanctuary", "Sanctuary");
        spots.add(new Spot(Kind.MONITOR, 112, 528, List.of(), Item.SUPER_RING, 0, "cache-a", "Medicine cache"));
        spots.add(new Spot(Kind.MONITOR, 512, 112, List.of(), Item.BLUE_SPHERE, 0, "cache-b", "Supply cache"));
        spots.add(new Spot(Kind.MONITOR, 864, 544, List.of(), Item.ONE_UP, 0, "cache-c", "Hidden cache"));
        int[][] camps = {{320,336}, {352,160}, {600,160}, {304,512}, {624,480}, {832,352}};
        List<EnemyKind> enemies = zone.enemyKinds();
        for (int i = 0; i < camps.length; i++) {
            List<EnemyKind> group = new ArrayList<>();
            int count = i == 0 ? 1 : zone.islandIndex == 0 ? 1 + i % 2 : 2;
            for (int n = 0; n < count; n++) group.add(enemies.get((i + n + zone.ordinal()) % enemies.size()));
            spots.add(new Spot(Kind.ENCOUNTER, camps[i][0], camps[i][1], List.copyOf(group), null, 0,
                    "foe-" + i, "Badnik patrol"));
        }
        List<EnemyKind> bosses = zone.bossKinds();
        for (int i = 0; i < bosses.size() - 1; i++) {
            spots.add(new Spot(Kind.MIDBOSS, 704, 112 + i * 64, List.of(bosses.get(i)), null, 0,
                    "mid-" + i, "Anchor guardian"));
        }
        spots.add(new Spot(Kind.BOSS, 848, 128, List.of(bosses.get(bosses.size() - 1)), null, 0,
                "boss", "Rift anchor"));
        if (expanded()) {
            add(Kind.CLUE, 1152, 672, "garden-verse", "Weathered inscription");
            add(Kind.MECHANISM, 1088, 576, "bell-dawn", "Sunrise bell");
            add(Kind.MECHANISM, 1216, 512, "bell-noon", "High sun bell");
            add(Kind.MECHANISM, 1344, 576, "bell-dusk", "Sunset bell");
            add(Kind.CLUE, 832, 688, "orchard-note", "Water-stained notebook");
            add(Kind.MECHANISM, 880, 768, "sluice-west", "Root-bound wheel");
            add(Kind.MECHANISM, 1456, 864, "sluice-east", "Salt-crusted wheel");
            add(Kind.CLUE, 1232, 832, "orchard-letter", "Tin beneath the roots");
            add(Kind.CLUE, 1440, 160, "horizon", "Split reflection");
            spots.add(new Spot(Kind.MONITOR, 272, 864, List.of(), Item.BLUE_SPHERE, 0, "cache-grove", "Overgrown monitor"));
            add(Kind.ANIMAL, 112, 960, "animal", "Lost " + animalName(zone));
        }
    }

    public String key(Spot spot) { return zone.key + "-field-" + spot.id; }

    /**
     * Optional duels with two remembered bosses, appearing at each island's final anchor once
     * it is beaten (the Death Egg's once Mecha Sonic is down, before the engine).
     */
    public static List<EnemyKind> echoGroup(Zone zone) {
        return switch (zone) {
            case SPRING_YARD -> List.of(EnemyKind.GIGA_MOTOBUG, EnemyKind.BOMB_KING);
            case MYSTIC_CAVE -> List.of(EnemyKind.COCONUTS_CHIEF, EnemyKind.GRABBER_QUEEN);
            case LAUNCH_BASE -> List.of(EnemyKind.FLAME_CRAFT, EnemyKind.SCREW_MOBILE);
            case DEATH_EGG -> List.of(EnemyKind.SILVER_SONIC, EnemyKind.MECHA_SONIC);
            default -> List.of();
        };
    }

    public static Gear echoPrize(Zone zone) {
        return switch (zone) {
            case SPRING_YARD -> Gear.WARP_SHOES;
            case MYSTIC_CAVE -> Gear.RIFT_MANTLE;
            case LAUNCH_BASE -> Gear.HYPER_RING;
            default -> Gear.MASTER_SHARD;
        };
    }

    /** Echoes are fought above the area's level: optional, and meant to be hard. */
    public static int echoLevel(Zone zone) {
        return zone.level + 3;
    }

    /** Echo foes' HP percent: two bosses at once would otherwise drag on for a lone hero. */
    public static int echoHp(int partySize) {
        return partySize == 1 ? 55 : 100;
    }

    /** An echo shows itself once its area's anchor (or, aboard the Death Egg, Mecha Sonic) is beaten. */
    public boolean echoAwake() {
        if (zone == Zone.DEATH_EGG) return done("mid-0");
        return cleared;
    }

    /** Each area hides one animal carried off to power Eggman's badniks. */
    public static String animalName(Zone zone) {
        return switch (zone) {
            case GREEN_HILL -> "Picky";
            case STAR_LIGHT, MYSTIC_CAVE -> "Rocky";
            case SPRING_YARD, ANGEL_ISLAND -> "Ricky";
            case EMERALD_HILL -> "Tocky";
            case CHEMICAL_PLANT, LAUNCH_BASE -> "Pocky";
            default -> "Flicky";
        };
    }

    /** The ROM sprite key for a zone's lost animal, from that island's own game. */
    public static String animalArt(Zone zone) {
        String name = animalName(zone).toLowerCase(java.util.Locale.ROOT);
        return switch (zone.game) {
            case "s1" -> "s1:" + name;
            case "s2" -> "s2:" + (name.equals("tocky") || name.equals("pocky") ? name : "flicky");
            default -> "s3k:" + (name.equals("ricky") || name.equals("pocky") ? name : "flicky");
        };
    }
    public void restore(Progress progress) {
        cleared = progress.isCleared(zone);
        for (Spot spot : spots) spot.done = progress.seen(key(spot))
                || (dungeon == null && progress.isCleared(zone) && (spot.kind == Kind.BOSS || spot.kind == Kind.MIDBOSS));
    }
    public void complete(Progress progress, Spot spot) {
        if (spot.kind == Kind.RELIC && !relicReady()) return;
        spot.done = true;
        progress.markSeen(key(spot));
        if (spot.kind == Kind.RELIC) {
            progress.markSeen(dungeon.completionKey());
            progress.markSeen(zone.key + "-field-memory");
        }
    }
    public int discoveries() {
        int n = 0;
        for (Spot spot : spots) if ((spot.kind == Kind.DISCOVERY || spot.kind == Kind.DUNGEON) && spot.done) n++;
        return n;
    }
    public boolean relayReady() { return cleared || done("memory"); }
    public boolean anchorExposed() { return cleared || (relayReady() && done("signal")); }
    public boolean bossReady() {
        if (!anchorExposed()) return false;
        for (Spot spot : spots) if (spot.kind == Kind.MIDBOSS && !spot.done) return false;
        return true;
    }
    /** Optional mysteries never participate in chapter/boss admission. */
    public boolean orchardOpen() { return done("sluice-west") && done("sluice-east"); }
    private boolean done(String id) {
        return spots.stream().anyMatch(spot -> spot.id.equals(id) && spot.done);
    }
    public boolean bellsOpen() { return done("bell-dawn") && done("bell-noon") && done("bell-dusk"); }

    /** A failed phrase starts afresh; solved mechanisms and each wheel survive saves. */
    public String mechanism(Progress progress, Spot spot) {
        return mechanism(progress, spot, null);
    }

    public String mechanism(Progress progress, Spot spot, ModMessages messages) {
        if (spot.kind != Kind.MECHANISM) return "";
        if (spot.id.contains("-switch-")) {
            if (puzzleOpen()) return TextRef.of("puzzle.done", "The mechanism is secure. The way stays open.").format(messages);
            int index = Integer.parseInt(spot.id.substring(spot.id.lastIndexOf('-') + 1));
            if (puzzle.rule == MechanismPuzzle.Rule.RESTORE && spot.done) {
                return TextRef.of("puzzle.already_restored", "This mechanism is already restored.").format(messages);
            }
            TextRef response = puzzle.attemptRef(index, messages);
            if (puzzle.rule == MechanismPuzzle.Rule.RESTORE) {
                complete(progress, spot);
                return TextRef.of("puzzle.restore.step", Map.of("open", puzzleOpen() ? "yes" : "no"),
                        "The mechanism locks into place. A distant counterweight shifts."
                                + (puzzleOpen() ? " The crossing is now open." : "")).format(messages);
            }
            if (puzzle.solved()) for (Spot control : spots) if (control.id.contains("-switch-")) complete(progress, control);
            return response.format(messages);
        }
        if (!expanded()) return "";
        if (spot.id.startsWith("sluice-")) {
            if (spot.done) return TextRef.of("puzzle.sluice.done", "The wheel rests against its stop. The inlet is closed.").format(messages);
            complete(progress, spot);
            return orchardOpen()
                    ? TextRef.of("puzzle.sluice.both", "Both inlets are closed. The water drains away, exposing the orchard's old crossing.").format(messages)
                    : TextRef.of("puzzle.sluice.one", "The wheel turns. One inlet stops flowing, but water is still coming in from the other side.").format(messages);
        }
        if (bellsOpen()) return TextRef.of("puzzle.bells.done", "The bells ring. The storage compartment is already open.").format(messages);
        String[] phrase = {"bell-dusk", "bell-dawn", "bell-noon"};
        if (!spot.id.equals(phrase[bellPhrase])) {
            bellPhrase = spot.id.equals(phrase[0]) ? 1 : 0;
            return bellPhrase == 1
                    ? TextRef.of("puzzle.bells.first", "The low bell rings. A catch moves inside the stone housing.").format(messages)
                    : TextRef.of("puzzle.bells.reset", "The bell rings, but the catch drops back into place.").format(messages);
        }
        bellPhrase++;
        if (bellPhrase < phrase.length) {
            return bellPhrase == 1
                    ? TextRef.of("puzzle.bells.first", "The low bell rings. A catch moves inside the stone housing.").format(messages)
                    : TextRef.of("puzzle.bells.second", "A second bell rings. Another catch moves inside the housing.").format(messages);
        }
        bellPhrase = 0;
        for (Spot bell : spots) if (bell.id.startsWith("bell-")) complete(progress, bell);
        progress.markSeen("ghz-garden-song");
        progress.addItem(Item.LIGHTNING_SHIELD, 1);
        return TextRef.of("puzzle.bells.solved",
                "The final catch releases. The compartment holds a Lightning Shield and a faded photograph of the garden crew.").format(messages);
    }

    /** Water and raised banks are shared with the renderer, including the revealed causeway. */
    public boolean orchardCrossing(double px, double py) {
        if (map != null) return map.cell(px, py) == 'O' && orchardOpen();
        return expanded() && orchardOpen() && px >= 1200 && px <= 1248 && py >= 736 && py <= 816;
    }
    public boolean water(double px, double py) {
        if (map != null) {
            char c = map.cell(px, py);
            return c == '~' || c == 'O' && !orchardOpen();
        }
        if (layout != null) return !layout.floor(px, py);
        if (px > 400 && px < 560 && py > 224 && py < 432 && !(py >= 308 && py <= 356)) return true;
        if (!expanded()) return false;
        if (px > 384 && px < 656 && py > 672 && py < 928 && !(py >= 784 && py <= 832)) return true;
        if (px > 896 && px <= 960 && py > 752 && py < 784) return true;
        if (px >= 1408 && px < 1440 && py > 848 && py < 880) return true;
        boolean pool = px > 960 && px < 1408 && py > 736 && py < 928;
        boolean island = px >= 1184 && px <= 1296 && py >= 800 && py <= 864;
        boolean crossing = orchardCrossing(px, py);
        return pool && !island && !crossing;
    }
    public int[][] banks() {
        if (layout != null || map != null) return new int[0][];
        return expanded() ? new int[][] {{112,144,64,80},{784,400,96,64},{240,624,112,128},
                {736,832,112,112},{1008,176,192,112},{1040,352,224,64}}
                : new int[][] {{112,144,64,80},{784,400,96,64}};
    }
    public boolean walkable(double px, double py) {
        if (dungeon != null) return dungeon.floor(px, py) && !sealed(px, py);
        if (map != null) {
            if (px < 4 || py < 4 || px > width() - 4 || py > height() - 4) return false;
            char c = map.cell(px, py);
            if (TileMap.solid(c) || c == 'O' && !orchardOpen() || c == 'R' && !routeOpen() || sealed(px, py)) return false;
            for (Spot spot : spots) {
                // A blocker is solid: the party can only get past by beating it.
                if (spot.blocking && !spot.done && Math.abs(spot.homeX - px) < BLOCK && Math.abs(spot.homeY - py) < BLOCK) return false;
            }
            return true;
        }
        Spot door = entrance();
        if (px > door.homeX - 80 && px < door.homeX + 80 && py > door.homeY - 120 && py < door.homeY - 12) return false;
        if (layout != null) return layout.floor(px, py) && !sealed(px, py);
        if (px < 48 || px > width() - 48 || py < 88 || py > height() - 48 || water(px, py) || sealed(px, py)) return false;
        for (int[] bank : banks()) if (px > bank[0] && px < bank[0] + bank[2]
                && py > bank[1] && py < bank[1] + bank[3]) return false;
        return true;
    }
    public double x() { return x; }
    public double y() { return y; }
    public boolean facingLeft() { return facingLeft; }
    public boolean moving() { return moving; }
    public boolean running() { return running; }
    public double distance() { return distance; }
    public double followerX(int n) { return trail[Math.floorMod(trailHead - Math.min(TRAIL - 1, n * FOLLOW_GAP), TRAIL)]; }
    public double followerY(int n) { return trailY[Math.floorMod(trailHead - Math.min(TRAIL - 1, n * FOLLOW_GAP), TRAIL)]; }
    private void resetTrail() {
        for (int back = 0; back < TRAIL; back++) {
            int index = Math.floorMod(trailHead - back, TRAIL);
            double offset = Math.min(back, FOLLOW_GAP * 2) * WALK;
            double px = x - offset, py = y;
            if (!walkable(px, py)) { px = x; py = y - offset; }
            trail[index] = walkable(px, py) ? px : x;
            trailY[index] = walkable(px, py) ? py : y;
        }
    }
    public void setPosition(double px, double py) {
        if (!walkable(px, py)) return;
        x = px; y = py; resetTrail();
    }
    public void setX(double value) { setPosition(Math.max(48, Math.min(width() - 48, value)), y); }

    public Spot step(int dx, boolean run, long ticks) { return step(dx, 0, run, ticks); }
    public Spot step(int dx, int dy, boolean run, long ticks) {
        double speed = run ? RUN : WALK;
        double norm = dx != 0 && dy != 0 ? Math.sqrt(2) : 1;
        double oldX = x, oldY = y;
        if (dx != 0) facingLeft = dx < 0;
        double nx = x + Math.signum(dx) * speed / norm;
        if (walkable(nx, y)) x = nx;
        else if (dy == 0) y = slide(y, speed, offset -> walkable(nx, y + offset) && walkable(x, y + offset));
        double ny = y + Math.signum(dy) * speed / norm;
        if (walkable(x, ny)) y = ny;
        else if (dx == 0) x = slide(x, speed, offset -> walkable(x + offset, ny) && walkable(x + offset, y));
        moving = oldX != x || oldY != y;
        running = moving && run;
        if (moving) {
            distance += Math.hypot(x - oldX, y - oldY);
            trailHead = (trailHead + 1) % TRAIL;
            trail[trailHead] = x; trailY[trailHead] = y;
        }
        if (grace > 0) grace--;
        for (Spot spot : spots) {
            if (spot.done || !spot.hostile() || grace > 0) continue;
            // Bosses are deliberate interactions so players can prepare first.
            if (spot.kind != Kind.ENCOUNTER) continue;
            if (Math.hypot(spot.x(ticks) - x, spot.homeY - y) <= (spot.blocking ? BLOCK + 9 : TOUCH)) return spot;
        }
        return null;
    }
    /**
     * Corner assist: pressing into a wall beside an opening nudges the party toward it, so
     * single-cell trails can be entered without pixel-perfect alignment.
     */
    private static double slide(double value, double speed, java.util.function.DoublePredicate opening) {
        for (int offset = 1; offset <= 14; offset++) {
            if (opening.test(offset)) return value + Math.min(speed, offset);
            if (opening.test(-offset)) return value - Math.min(speed, offset);
        }
        return value;
    }

    public Spot nearby(long ticks) {
        Spot best = null;
        double nearest = 38;
        for (Spot spot : spots) {
            if (spot.kind == Kind.ECHO && !echoAwake()) continue;
            if (spot.kind == Kind.ENCOUNTER || (spot.done && spot.kind != Kind.STARPOST && spot.kind != Kind.CHEST && spot.kind != Kind.FRIEND && spot.kind != Kind.MERCHANT && spot.kind != Kind.DUNGEON && spot.kind != Kind.RELIC && spot.kind != Kind.CLUE && spot.kind != Kind.MECHANISM)) continue;
            double d = Math.hypot(spot.x(ticks) - x, spot.homeY - y);
            if (d < nearest) { nearest = d; best = spot; }
        }
        return best;
    }
    public void retreat(Spot from) {
        // Step back the way the party came, so a blocker still bars the pass after fleeing.
        for (int back = 40; back >= 8; back -= 4) {
            int index = Math.floorMod(trailHead - back, TRAIL);
            double px = trail[index], py = trailY[index];
            if (Math.hypot(px - from.homeX, py - from.homeY) > (from.blocking ? BLOCK + 18 : TOUCH + 6) && walkable(px, py)) {
                setPosition(px, py);
                grace = 150;
                return;
            }
        }
        for (int direction : new int[] {-1, 1}) {
            double nx = x + direction * 48;
            if (walkable(nx, y)) { setPosition(nx, y); break; }
        }
        grace = 150;
    }
    public boolean atStart() { return x <= 64 && Math.abs(y - 336) < 44; }
    public Spot nextAhead() {
        for (Spot spot : spots) if (!spot.done && (spot.kind == Kind.DISCOVERY || spot.kind == Kind.DUNGEON || spot.kind == Kind.RELIC)) return spot;
        return boss();
    }
    /** Debug only. Runtime resumes restore a camp, never infer completed content from position. */
    public void skipTo(double toX) { setPosition(Math.max(48, Math.min(exitX(), toX)), 336); }
    public Spot boss() {
        for (Spot spot : spots) if (spot.kind == Kind.BOSS) return spot;
        throw new IllegalStateException("Missing anchor");
    }
    public void resumeAtCamp(int saved) {
        // New checkpoints use small identifiers (1 camp, 2 sanctuary, 3 a mid-route waypoint);
        // old side-on X coordinates return to the entrance camp.
        if (dungeon != null) { setPosition(144, 360); return; }
        String id = saved == 2 ? "sanctuary" : saved == 3 ? "waypoint" : "camp";
        Spot camp = spots.stream().filter(s -> s.id.equals(id)).findFirst()
                .orElseGet(() -> spots.stream().filter(s -> s.id.equals("camp")).findFirst().orElseThrow());
        setPosition(camp.homeX, camp.homeY + 24);
    }

}
