package com.openggf.tests.trace;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Set;

/**
 * December 2026 beta audit. At first encounter with each wanted actor type, sample
 * the full registry and compare the live population by identity, type and slot.
 * Use only in a disposable replay checkout. The audit.rebuild.dir directory must
 * hold wanted.txt, one binary class name per line. Modes are force (default),
 * normal and capture. The active replay still checks subsequent gameplay.
 */
final class TrialGraph {
    private final String output = System.getProperty("audit.rebuild.dir");
    private final Set<String> hit = new HashSet<>();
    private Set<String> wanted;
    private Path log;
    private String mode;
    private int minimum;

    void step(Path directory, int row) {
        try {
            advance(directory, row);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private void advance(Path directory, int row) throws IOException {
        if (output == null) return;
        if (log == null) {
            var out = Path.of(output);
            wanted = Set.copyOf(Files.readAllLines(out.resolve("wanted.txt")));
            mode = System.getProperty("audit.rebuild.mode", "force");
            if (wanted.isEmpty() || !Set.of("force", "normal", "capture").contains(mode)) {
                throw new IllegalStateException("Empty or inconsistent graph selection");
            }
            minimum = Integer.getInteger("audit.rebuild.minimum", 0);
            log = Files.createTempFile(out, "trial-", ".tsv");
            write("START", row, directory.toString(), mode);
        }
        if (row < minimum) return;
        var level = GameServices.levelOrNull();
        var world = level == null ? null : level.getObjectManager();
        if (world == null) return;
        boolean attempt = false;
        for (var actor : world.getActiveObjects()) {
            String type = actor.getClass().getName();
            if (!actor.isDestroyed() && wanted.contains(type) && hit.add(type)) {
                write("FIRST", row, type, "");
                attempt = true;
            }
        }
        if (!attempt) return;
        var reg = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var table = world.captureIdentityContext().requireIdentityTable();
        var original = new LinkedHashMap<ObjectRefId, ObjectInstance>();
        for (var actor : world.getActiveObjects()) {
            if (actor.isDestroyed()) continue;
            var id = table.encodeObject(actor);
            if (id == null) {
                write("NOID", row, actor.getClass().getName(), "");
                continue;
            }
            if (original.putIfAbsent(id, actor) != null) {
                throw new IllegalStateException("Two live objects shared " + id + " at " + row);
            }
        }
        write("TRY", row, "-", String.valueOf(original.size()));
        var capture = reg.capture();
        var objects = (ObjectManagerSnapshot) capture.get("object-manager");
        if (objects == null) throw new IllegalStateException("No captured object manager");
        var slots = new HashMap<ObjectRefId, Integer>();
        for (var entry : objects.slots()) {
            rememberSlot(slots, entry.objectId(), entry.slotIndex());
        }
        for (var entry : objects.dynamicObjects()) {
            rememberSlot(slots, entry.objectId(), entry.slotIndex());
        }
        if (!mode.equals("capture")) {
            if (mode.equals("force")) world.setRewindInPlaceRestoreEnabledForTest(false);
            reg.restore(capture);
        }
        if (GameServices.level().getObjectManager() != world) throw new IllegalStateException("Changed manager");
        var restored = world.captureIdentityContext().requireIdentityTable();
        Set<ObjectInstance> unmatched = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var actor : world.getActiveObjects()) {
            if (!actor.isDestroyed() && !unmatched.add(actor)) {
                throw new IllegalStateException("Restored actor appears twice at " + row);
            }
        }
        StringBuilder report = new StringBuilder(4096);
        for (var e : original.entrySet()) {
            var id = e.getKey();
            String type = e.getValue().getClass().getName();
            var now = restored.resolveObject(id, false);
            var expected = slots.get(id);
            boolean live = now != null && unmatched.remove(now);
            String result = expected == null ? "OMITTED"
                : !live ? "LOST"
                : now.getClass() != e.getValue().getClass() ? "REPLACED"
                : now instanceof AbstractObjectInstance a && a.getSlotIndex() != expected ? "SHIFT"
                : now == e.getValue() ? "SAME" : "NEW";
            report.append(result).append('\t').append(row).append('\t').append(type)
                  .append('\t').append(expected).append('\t').append(id.kind()).append('\t')
                  .append(now instanceof AbstractObjectInstance a ? a.getSlotIndex() : -1).append('\n');
        }
        for (var extra : unmatched) {
            report.append("EXTRA\t").append(row).append('\t').append(extra.getClass().getName())
                  .append('\t').append(extra instanceof AbstractObjectInstance a ? a.getSlotIndex() : -1)
                  .append('\n');
        }
        Files.writeString(log, report, StandardOpenOption.APPEND);
        write("DONE", row, "-", String.valueOf(slots.size()));
    }

    private static void rememberSlot(HashMap<ObjectRefId, Integer> slots, ObjectRefId id, int slot) {
        if (slots.putIfAbsent(id, slot) != null) {
            throw new IllegalStateException("Snapshot repeats " + id);
        }
    }

    private void write(String event, int frame, String subject, String fact) throws IOException {
        Files.writeString(log, event + "\t" + frame + "\t" + subject + "\t" + fact + "\n",
                StandardOpenOption.APPEND);
    }
}
