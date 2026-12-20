package threeislands.field;

import com.openggf.mods.ModMessages;
import java.util.Map;
import threeislands.core.TextRef;
import threeislands.core.Zone;

/** Local attempts are freely retryable; a solved mechanism latches permanently in the save. */
public final class MechanismPuzzle {
    public enum Rule { RESTORE, SEQUENCE, CIRCUIT, ROTATE }
    public final Rule rule;
    public final String[] labels;
    public final String clue;
    private final String prefix;
    private final int[] order;
    private final int[] targets;
    private final int[] facing;
    private int cursor, switches;

    private MechanismPuzzle(String prefix, Rule rule, String clue, String... labels) {
        this(prefix, rule, clue, new int[labels.length], labels);
    }

    private MechanismPuzzle(String prefix, Rule rule, String clue, int[] targets, String... labels) {
        this.prefix = prefix;
        this.rule = rule;
        this.clue = clue;
        this.labels = labels;
        this.targets = targets;
        facing = new int[labels.length];
        order = labels.length == 4 ? new int[] {2,0,3,1} : labels.length == 3 ? new int[] {2,0,1}
                : labels.length == 2 ? new int[] {1,0} : new int[] {0};
    }

    public static String direction(int point) {
        return switch (Math.floorMod(point, 4)) { case 0 -> "north"; case 1 -> "east"; case 2 -> "south"; default -> "west"; };
    }

    public static String direction(int point, ModMessages messages) {
        String key = direction(point);
        return messages == null ? key : messages.text("puzzle.dir." + key);
    }

    public String labelKey(int index) {
        return prefix + ".label." + index;
    }

    public String label(int index, ModMessages messages) {
        return messages == null ? labels[index] : messages.text(labelKey(index));
    }

    public int facing(int index) { return facing[index]; }

    public int target(int index) { return targets[index]; }

    public TextRef attemptRef(int index, ModMessages messages) {
        if (rule == Rule.RESTORE) {
            return TextRef.of("puzzle.restore.step", Map.of("open", "no"),
                    "The mechanism locks into place. A distant counterweight shifts.");
        }
        if (rule == Rule.ROTATE) {
            facing[index] = (facing[index] + 1) % 4;
            String lbl = label(index, messages);
            String dir = direction(facing[index], messages);
            if (solved()) {
                return TextRef.of("puzzle.rotate.solved", Map.of("label", lbl, "direction", dir),
                        "The " + labels[index] + " clicks round to " + direction(facing[index])
                                + ". Every dial lines up, and the seal withdraws. The crossing is now open.");
            }
            return TextRef.of("puzzle.rotate.step", Map.of("label", lbl, "direction", dir),
                    "The " + labels[index] + " clicks round to point " + direction(facing[index]) + ".");
        }
        if (rule == Rule.SEQUENCE) {
            if (index != order[cursor]) {
                cursor = index == order[0] ? 1 : 0;
                return cursor == 1
                        ? TextRef.of("puzzle.seq.restart_one", "The first tone holds. The new phrase has begun.")
                        : TextRef.of("puzzle.seq.reset", "The tones fade. The phrase starts again; nothing is lost.");
            }
            cursor++;
            if (cursor == labels.length) {
                return TextRef.of("puzzle.seq.solved", "The whole phrase rings out. The seal withdraws. The crossing is now open.");
            }
            return TextRef.of("puzzle.seq.step", Map.of("done", cursor, "total", labels.length),
                    "The tone holds. " + cursor + " of " + labels.length + " marks glow.");
        }
        switches ^= 1 << index;
        int lamps = ((switches & 1) != 0 ? 3 : 0) ^ ((switches & 2) != 0 ? 6 : 0) ^ ((switches & 4) != 0 ? 4 : 0);
        if (lamps == 7) {
            return TextRef.of("puzzle.circuit.solved", "All three lamps shine. The pressure stabilises and the seal withdraws. The crossing is now open.");
        }
        String lit = messages == null ? "lit" : messages.text("puzzle.lamp.lit");
        String dark = messages == null ? "dark" : messages.text("puzzle.lamp.dark");
        String a = (lamps & 1) != 0 ? lit : dark;
        String b = (lamps & 2) != 0 ? lit : dark;
        String c = (lamps & 4) != 0 ? lit : dark;
        return TextRef.of("puzzle.circuit.step", Map.of("a", a, "b", b, "c", c),
                "Lamps: " + a + " / " + b + " / " + c + ". The controls can be turned again.");
    }

    public String attempt(int index) {
        return attemptRef(index, null).fallback();
    }

    public boolean solved() {
        if (rule == Rule.SEQUENCE) return cursor == labels.length;
        if (rule == Rule.CIRCUIT) return switches == 5;
        if (rule == Rule.ROTATE) return java.util.Arrays.equals(facing, targets);
        return false;
    }

    public String instructions() {
        return instructions(null);
    }

    public String instructions(ModMessages messages) {
        String c = messages == null ? clue : messages.text(prefix + ".clue");
        if (rule == Rule.ROTATE) {
            return TextRef.of("puzzle.inst.rotate", Map.of("clue", c),
                    c + " Each turn moves a dial a quarter turn clockwise: north, east, south, west. All dials start pointing north.")
                    .format(messages);
        }
        if (rule == Rule.CIRCUIT) {
            return TextRef.of("puzzle.inst.circuit",
                    Map.of("clue", c, "a", label(0, messages), "b", label(1, messages), "c", label(2, messages)),
                    c + " Three lamps must shine together. " + labels[0] + " flips lamps one and two; " + labels[1]
                            + " flips two and three; " + labels[2] + " flips only three. Each control can be reversed.")
                    .format(messages);
        }
        if (rule == Rule.SEQUENCE) {
            return TextRef.of("puzzle.inst.sequence", Map.of("clue", c),
                    c + " Let each tone finish before trying the next. A wrong tone resets the phrase.")
                    .format(messages);
        }
        return TextRef.of("puzzle.inst.restore", Map.of("clue", c),
                c + " Each restored mechanism stays in place; their order does not matter.")
                .format(messages);
    }

    public static MechanismPuzzle of(Zone zone, boolean interior) {
        if (!interior) {
            String p = "puzzle.ext." + zone.key;
            switch (zone) {
                case CHEMICAL_PLANT -> {
                    return new MechanismPuzzle(p, Rule.SEQUENCE, "The upper pipeway is flooded. A maintenance plate reads:"
                            + " 'Shut down along the flow: intake first, then feed, then return.'", "Feed pump", "Return pump", "Intake pump");
                }
                case HYDROCITY -> {
                    return new MechanismPuzzle(p, Rule.CIRCUIT, "The aqueduct is submerged. Three intake gauges must all read"
                            + " level before the water drains.", "North intake", "South intake", "Return intake");
                }
                case DEATH_EGG -> {
                    return new MechanismPuzzle(p, Rule.ROTATE, "The archive district is isolated. A wiring diagram shows the"
                            + " four auxiliary relays: A must face east, B south, C west and D stays north.",
                            new int[] {1, 2, 3, 0}, "Relay A", "Relay B", "Relay C", "Relay D");
                }
                default -> { }
            }
            String[] controls = switch (zone) {
                case STAR_LIGHT -> new String[] {"Upper feeder", "Lower feeder"};
                case SPRING_YARD -> new String[] {"Loading brake", "Return brake"};
                case EMERALD_HILL -> new String[] {"Orchard guide rope", "Hill guide rope", "Workshop guide rope"};
                case MYSTIC_CAVE -> new String[] {"Upper winch", "Deep winch", "Bridge winch"};
                case ANGEL_ISLAND -> new String[] {"Root warden", "Ash warden", "Stone warden"};
                case LAUNCH_BASE -> new String[] {"Cargo mooring", "Fuel mooring", "Tower mooring"};
                default -> new String[] {"Relay A", "Relay B", "Relay C", "Relay D"};
            };
            String pKey = zone == Zone.GREEN_HILL ? "puzzle.ext.dez" : p;
            return new MechanismPuzzle(pKey, Rule.RESTORE, switch (zone) {
                case STAR_LIGHT -> "The skywalk has no power. Its two feeder stations lie off the main promenade.";
                case SPRING_YARD -> "The freight lift is chained down. Release the brakes in the two loading yards.";
                case EMERALD_HILL -> "The orchard ferry is stranded. Repair the three guide ropes in the hillside workshops.";
                case MYSTIC_CAVE -> "The mine bridge has collapsed. Wind the three support winches in the side shafts.";
                case ANGEL_ISLAND -> "Roots bind the eastern stair. Wake the three stone wardens around the terraces.";
                case LAUNCH_BASE -> "The gantry cannot turn. Release the three moorings in the maintenance spurs.";
                default -> "The archive district is isolated. Restore four auxiliary relays around the outer ring.";
            }, controls);
        }
        String p = "puzzle.int." + zone.key;
        return switch (zone) {
            case GREEN_HILL -> new MechanismPuzzle(p, Rule.RESTORE, "A small feather is caught under the floodgate. A winch in the side crypt will raise it.", "Floodgate winch");
            case STAR_LIGHT -> new MechanismPuzzle(p, Rule.SEQUENCE, "The observatory records: 'First the distant star; then the near moon.'", "Moon lens", "Star lens");
            case SPRING_YARD -> new MechanismPuzzle(p, Rule.CIRCUIT, "A freight diagram shows the lift's three power lamps.", "Freight switch", "Track switch", "Lift switch");
            case EMERALD_HILL -> new MechanismPuzzle(p, Rule.ROTATE, "Tails' survey notes: 'From the workshop, the orchard ferry lies east,"
                    + " the hilltop beacon north and the old pier west.' Three sighting dials sit in the abandoned workrooms.",
                    new int[] {1, 0, 3}, "Ferry dial", "Beacon dial", "Pier dial");
            case CHEMICAL_PLANT -> new MechanismPuzzle(p, Rule.CIRCUIT, "The chart links each valve to pressure lamps above the sealed reservoir.", "Intake valve", "Return valve", "Vent valve");
            case MYSTIC_CAVE -> new MechanismPuzzle(p, Rule.SEQUENCE, "The miner's verse reads: 'Deep below, a spark is born; then the lantern carries it home.'", "Spark brazier", "Lantern brazier", "Deep brazier");
            case ANGEL_ISLAND -> new MechanismPuzzle(p, Rule.RESTORE, "Three memorial seals have fallen silent. Visit the ancestor alcoves and renew their vows.", "Courage seal", "Mercy seal", "Memory seal");
            case HYDROCITY -> new MechanismPuzzle(p, Rule.CIRCUIT, "The tide engine balances three chambers. The mural hall opens only at equal pressure.", "Upper sluice", "Lower sluice", "Balance sluice");
            case LAUNCH_BASE -> new MechanismPuzzle(p, Rule.SEQUENCE, "The flight checklist reads: 'Fuel, ignition, release.' The old terminals still answer.", "Ignition terminal", "Release terminal", "Fuel terminal");
            case DEATH_EGG -> new MechanismPuzzle(p, Rule.SEQUENCE, "The archive's chronology reads: 'Memory precedes the present. The future comes before the final silence.'", "Present key", "Silence key", "Memory key", "Future key");
        };
    }
}
