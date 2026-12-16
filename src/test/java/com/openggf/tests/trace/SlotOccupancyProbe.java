package com.openggf.tests.trace;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectCallbackDispatch;
import com.openggf.level.objects.ObjectManager;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceExecutionModel;
import com.openggf.trace.TraceFiles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Optional, comparison-only SST evidence. The recorder dumps dynamic slots on
 * appearances, not on every row. S1 and S2 store byte IDs. S3K stores the current
 * 32-bit routine pointer, which cannot be equated with an engine placement ID.
 * Reservations and unattributed allocations prove occupation only.
 */
public final class SlotOccupancyProbe implements AutoCloseable {
    // V5 recorder ranges in tracechaser's S1Ram, S2Ram, ScdRam and S3KRam.
    // The engine's allocatable range is separate. In particular S3K records
    // 3..92, while AllocateObject and the occupancy map cover 4..93.
    private record DumpFormat(int first, int end, boolean codePointers) {
        static DumpFormat forGame(String game) {
            return switch (game) {
                case "s1", "scd" -> new DumpFormat(32, 128, false);
                case "s2" -> new DumpFormat(16, 128, false);
                case "s3", "s3k" -> new DumpFormat(3, 93, true);
                default -> throw new IllegalArgumentException("Unknown slot_dump format for " + game);
            };
        }

        String describe(long value) {
            return String.format(codePointers ? "0x%08X" : "0x%02X", value);
        }
    }

    private final Map<Integer, Map<Integer, Long>> samples;
    private final Set<Integer> observed = new HashSet<>();
    private final Writer out;
    private final DumpFormat format;
    private final boolean full;
    private final RingSlotAudit ringAudit;
    private int firstSlot = -1;
    private int endSlot = -1;
    private int outsideRom;
    private int outsideEngine;
    private int reportedDivergentFrames;
    private int repeatedVisits;
    private int romOnly;
    private int engineOnly;
    private int comparedIds;
    private int differentIds;
    private int occupancyOnly;
    private int reservations;
    private int unattributed;

    private SlotOccupancyProbe(Map<Integer, Map<Integer, Long>> samples, Writer out,
                               DumpFormat format, boolean full, RingSlotAudit ringAudit) {
        this.ringAudit = ringAudit;
        this.samples = samples;
        this.out = out;
        this.format = format;
        this.full = full;
    }

    /** Normal replays do no extra IO and install no observer. */
    public static SlotOccupancyProbe createIfEnabled(TraceData trace, String label) {
        if (!"1".equals(System.getenv("OGGF_SLOT_PROBE"))) {
            return null;
        }
        String dir = System.getenv("OGGF_SLOT_PROBE_OUT");
        Path outputRoot = dir == null || dir.isBlank()
                ? TestSessionOutputPaths.diagnostics("slot-occupancy")
                : Path.of(dir);
        String ringDir = System.getenv("OGGF_RING_AUDIT_OUT");
        return open(trace, label, outputRoot, "1".equals(System.getenv("OGGF_SLOT_PROBE_FULL")),
                ringDir == null || ringDir.isBlank() ? null : Path.of(ringDir));
    }

    static SlotOccupancyProbe open(TraceData trace, String label, Path outputRoot, boolean full) {
        return open(trace, label, outputRoot, full, null);
    }

    static SlotOccupancyProbe open(TraceData trace, String label, Path outputRoot, boolean full,
                                   Path ringOutput) {
        String game = trace.metadata().game();
        var format = DumpFormat.forGame(game);
        Path source = trace.sourceDirectory().orElse(null);
        String fixture = source == null ? "memory" : source.toAbsolutePath().normalize().getFileName().toString();
        try {
            var samples = readSamples(trace, source, format);
            int recorded = samples.size();
            // vfc is the gameplay counter. Only the immediately following physics
            // row can show a held iteration. The next appearance may be minutes away.
            if (trace.frameCount() == 0) {
                samples.clear(); // Metadata-only segment, no level rows to compare.
            } else {
                samples.keySet().removeIf(row -> row + 1 < trace.frameCount()
                        && TraceExecutionModel.isIterationHeldIntoNextRow(
                                trace.getFrame(row), trace.getFrame(row + 1)));
            }
            Files.createDirectories(outputRoot);
            // Atomically claim a new report even on retries, parallel forks or equal
            // module/zone/act labels (stock EHZ and Knuckles in Sonic 2).
            String stem = (label + "-" + fixture).replaceAll("[^a-zA-Z0-9._-]", "_");
            Path path = Files.createTempFile(outputRoot, "slot-occupancy-" + stem + "-", ".txt");
            Files.writeString(path, "# ROM-vs-engine SST occupancy, " + label
                    + " (" + samples.size() + " lag-filtered slot_dump samples)\n"
                    + "# source: " + (source == null ? "in-memory" : source.toUri())
                    + " game=" + game + " bk2_offset=" + trace.metadata().bk2FrameOffset() + "\n"
                    + "# identity: " + (format.codePointers() ? "presence only (ROM routine pointers)" : "byte IDs")
                    + " (RESERVED and UNATTRIB count as occupied, identity unknown)\n"
                    + "# coverage: rows=" + trace.frameCount() + " dumps=" + recorded
                    + " held=" + (trace.frameCount() == 0 ? 0 : recorded - samples.size())
                    + " no_physics=" + (trace.frameCount() == 0 ? recorded : 0)
                    + " eligible=" + samples.size() + "\n", StandardOpenOption.APPEND);
            var writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
            RingSlotAudit ringAudit;
            try {
                ringAudit = RingSlotAudit.open(source, ringOutput);
            } catch (IOException | RuntimeException failure) {
                writer.close();
                throw failure;
            }
            var probe = new SlotOccupancyProbe(samples, writer, format, full, ringAudit);
            if (samples.isEmpty() && ringAudit == null) {
                probe.close();
                return null;
            }
            return probe;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot collect slot dumps for " + source, e);
        }
    }

    private static Map<Integer, Map<Integer, Long>> readSamples(
            TraceData trace, Path source, DumpFormat format) throws IOException {
        var samples = new HashMap<Integer, Map<Integer, Long>>();
        var mapper = new ObjectMapper()
                .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        if (source == null) {
            for (TraceEvent event : trace.getEventsInRange(0, trace.frameCount() - 1)) {
                if (event instanceof TraceEvent.StateSnapshot state
                        && "slot_dump".equals(state.fields().get("event"))) {
                    var dump = RecordedDump.fromSnapshot(state, mapper);
                    addSample(samples, trace, format, dump);
                }
            }
        } else {
            // TraceData defers positive-row slot dumps. A per-row lookup would
            // repeatedly decompress the entire journal for small diagnostic windows.
            Path aux = TraceFiles.resolve(source, "aux_state.jsonl");
            if (aux != null) {
                try (var reader = TraceFiles.openReader(aux)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (!line.contains("slot_dump")) continue;
                        JsonNode event = mapper.readTree(line);
                        if (!"slot_dump".equals(event.path("event").asText())) continue;
                        addSample(samples, trace, format, RecordedDump.fromJournal(event));
                    }
                }
            }
        }
        return samples;
    }

    /** Normalize the two storage formats before checking the row against the physics log. */
    record RecordedDump(int frame, JsonNode vfc, JsonNode slots) {
        static RecordedDump fromSnapshot(TraceEvent.StateSnapshot state, ObjectMapper mapper)
                throws IOException {
            // TraceEvent stores nested JSON as text. Hand-built snapshots can hold a list.
            Object table = state.fields().get("slots");
            JsonNode slots = table instanceof String json ? mapper.readTree(json) : mapper.valueToTree(table);
            return new RecordedDump(state.frame(), mapper.valueToTree(state.fields().get("vfc")), slots);
        }

        static RecordedDump fromJournal(JsonNode event) {
            return new RecordedDump(requiredInt(event.get("frame")), event.get("vfc"), event.get("slots"));
        }
    }

    private static int requiredInt(JsonNode value) {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Expected integer in slot_dump: " + value);
        }
        return value.intValue();
    }

    private static void addSample(Map<Integer, Map<Integer, Long>> samples, TraceData trace,
                                  DumpFormat format, RecordedDump dump) {
        int frame = dump.frame();
        JsonNode slots = dump.slots();
        if (frame < 0 || (trace.frameCount() > 0 && (frame >= trace.frameCount()
                || requiredInt(dump.vfc()) != trace.getFrame(frame).gameplayFrameCounter()))) {
            throw new IllegalArgumentException("slot_dump does not match physics at row " + frame);
        }
        if (slots == null || !slots.isArray() || samples.containsKey(frame)) {
            throw new IllegalArgumentException("Missing or duplicate slot_dump at row " + frame);
        }
        Map<Integer, Long> ids = new HashMap<>();
        for (JsonNode pair : slots) {
            if (!pair.isArray() || pair.size() != 2) {
                throw new IllegalArgumentException("Malformed slot_dump pair at row " + frame + ": " + pair);
            }
            int slot = requiredInt(pair.get(0));
            String raw = pair.get(1).asText();
            long id = raw.startsWith("0x") || raw.startsWith("0X")
                    ? Long.parseLong(raw.substring(2), 16) : Long.parseLong(raw);
            if (slot < format.first() || slot >= format.end()
                    || id <= 0 || id > (format.codePointers() ? 0xffff_ffffL : 0xffL)
                    || ids.putIfAbsent(slot, id) != null) {
                throw new IllegalArgumentException("Invalid or duplicate slot_dump entry at row "
                        + frame + ": " + pair);
            }
        }
        samples.put(frame, ids); // [] is positive evidence of an empty table.
    }

    /** Called after the replay row, without feeding any state back into the game. */
    public void observe(int traceFrame, ObjectManager objectManager) {
        // A spill can start and end between sparse occupancy dumps.
        if (ringAudit != null) ringAudit.observe(traceFrame, objectManager);
        var rom = samples.get(traceFrame);
        if (rom == null || objectManager == null) return;
        if (observed.contains(traceFrame)) {
            repeatedVisits++;
            return;
        }
        int end = objectManager.getLastDynamicSlotExclusive();
        int first = Math.max(format.first(), end - objectManager.getObjectSlotCapacity());
        end = Math.min(format.end(), end);
        if (firstSlot != first || endSlot != end) {
            firstSlot = first;
            endSlot = end;
            write("# comparable physical slots from f" + traceFrame + ": " + first + ".." + (end - 1) + "\n");
        }
        var engine = objectManager.occupiedDynamicSlotIdsWithReservations();
        // Fail before crediting the row if the ID map hid duplicate physical owners.
        for (int slot : engine.keySet()) NativeSstSlotAccess.currentOwner(objectManager, slot);
        Set<Integer> slots = new TreeSet<>(rom.keySet());
        slots.addAll(engine.keySet());
        List<String> diffs = new ArrayList<>();
        for (int slot : slots) {
            Long romId = rom.get(slot);
            Integer engId = engine.get(slot);
            if (slot < first || slot >= end) {
                if (romId != null) outsideRom++;
                if (engId != null) outsideEngine++;
                continue;
            }
            if (engId != null) {
                if (engId == ObjectManager.SLOT_STATE_RESERVED_CHILD) reservations++;
                if (engId == ObjectManager.SLOT_STATE_UNATTRIBUTED) unattributed++;
            }
            if (romId == null) {
                engineOnly++;
                diffs.add("s" + slot + " rom=- eng=" + describe(engId)
                        + describeOccupant(objectManager, slot));
            } else if (engId == null) {
                romOnly++;
                diffs.add("s" + slot + " rom=" + format.describe(romId) + " eng=-");
            } else if (format.codePointers() || engId <= 0 || engId > 0xff) {
                // Reserved slots, synthetic owners and routine pointers have no comparable byte ID.
                occupancyOnly++;
            } else {
                comparedIds++;
                if (romId.longValue() != engId.intValue()) {
                    differentIds++;
                    diffs.add("s" + slot + " rom=" + format.describe(romId) + " eng=" + describe(engId));
                }
            }
        }
        observed.add(traceFrame);
        if (diffs.isEmpty()) return;
        reportedDivergentFrames++;
        write("f" + traceFrame + " (" + diffs.size() + " slots): " + String.join(", ", diffs) + "\n");
        if (full) {
            write("    rom: " + formatMap(rom, null)
                    + "\n    eng: " + formatMap(engine, objectManager) + "\n");
            var level = GameServices.levelOrNull();
            if (level != null && GameServices.module().getTitleCardProvider() instanceof Sonic3kTitleCardManager s3k) {
                var state = level.getLevelGamestate();
                write("    level: rings=" + (state == null ? "-" : state.getRings())
                        + " title=" + s3k.getStateName() + " timer=" + s3k.getStateTimer()
                        + " art=" + s3k.hasPublishedInLevelRuntimeArtAdmission() + "\n");
            }
        }
    }

    private String formatMap(Map<Integer, ? extends Number> map, ObjectManager manager) {
        StringBuilder result = new StringBuilder();
        for (int slot : new TreeSet<>(map.keySet())) {
            if (slot < firstSlot || slot >= endSlot) continue;
            result.append(slot).append('=');
            if (manager == null) {
                result.append(format.describe(map.get(slot).longValue()));
            } else {
                result.append(describe(map.get(slot).intValue())).append(describeOccupant(manager, slot));
            }
            result.append(' ');
        }
        return result.toString().trim();
    }

    /** Class + centre position of the engine occupant of {@code slot}, for extra-slot triage. */
    private static String describeOccupant(ObjectManager objectManager, int slot) {
        // A detached logical actor can still render beside its replacement. Read the actual SST owner.
        var instance = NativeSstSlotAccess.currentOwner(objectManager, slot);
        if (instance == null) return "";
        String detail = ObjectCallbackDispatch.call(objectManager, instance, instance::traceDebugDetails);
        var spawn = instance.getSpawn();
        // Palette controllers can own a slot without a placement. The default
        // position accessors dereference that placement, even in a debug dump.
        String position = spawn == null ? "-" : instance.getX() + "," + instance.getY();
        return String.format("(%s @%s spawn=%s persist=%s%s)",
                instance.getClass().getSimpleName(), position,
                spawn == null ? "-" : spawn.x() + "," + spawn.y(), instance.isPersistent(),
                detail == null || detail.isBlank() ? "" : " diag={" + detail + "}");
    }

    private static String describe(Integer engId) {
        if (engId == null) {
            return "-";
        }
        if (engId == ObjectManager.SLOT_STATE_RESERVED_CHILD) {
            return "RESERVED";
        }
        if (engId == ObjectManager.SLOT_STATE_UNATTRIBUTED) {
            return "UNATTRIB";
        }
        return String.format("0x%02X", engId);
    }

    private void write(String text) {
        try {
            out.write(text);
            out.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Frames on which ROM and engine occupancy disagreed. */
    public int divergentFrameCount() {
        return reportedDivergentFrames;
    }

    @Override
    public void close() {
        try (out; ringAudit) {
            out.write("# observations: unobserved=" + (samples.size() - observed.size())
                    + " repeated=" + repeatedVisits
                    + " outside_rom=" + outsideRom + " outside_engine=" + outsideEngine + "\n"
                    + "# slots: rom_only=" + romOnly + " engine_only=" + engineOnly
                    + " compared_ids=" + comparedIds + " different_ids=" + differentIds
                    + " occupancy_only=" + occupancyOnly + " reserved=" + reservations
                    + " unattributed=" + unattributed + "\n"
                    + "# compared frames: " + observed.size()
                    + " / divergent frames: " + reportedDivergentFrames + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Eligible rows, including any the replay did not reach. */
    public Set<Integer> comparedFrames() {
        return new TreeSet<>(samples.keySet());
    }
}
