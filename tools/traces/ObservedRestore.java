package com.openggf.level.objects;

import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Set;

/**
 * December 2026 beta audit. Record the distinct identity, type and slot outcomes
 * at the end of ObjectManager.restoreObjectSnapshot, with the nearest test frame as a lead.
 * Install only in a disposable checkout. Supply an empty existing directory with
 * -Daudit.graph.dir. Count unique rows across forks, not executions.
 */
final class ObservedRestore {
    private static final String DIRECTORY = System.getProperty("audit.graph.dir");
    private static final Set<String> SEEN = new HashSet<>();
    private static final StackWalker STACK = StackWalker.getInstance();

    static void record(ObjectManagerSnapshot state, RewindIdentityTable table) {
        if (DIRECTORY == null || (state.slots().isEmpty() && state.dynamicObjects().isEmpty())) return;
        String caller = STACK.walk(frames -> frames.filter(frame -> {
            String type = frame.getClassName();
            return type.startsWith("com.openggf.") && type.substring(type.lastIndexOf('.') + 1).startsWith("Test");
        }).map(f -> f.getClassName() + "#" + f.getMethodName()).findFirst().orElse("unattributed"));
        for (var entry : state.slots()) {
            check("layout", entry.className(), entry.objectId(), entry.slotIndex(), table, caller);
        }
        for (var entry : state.dynamicObjects()) {
            check("dynamic", entry.className(), entry.objectId(), entry.slotIndex(), table, caller);
        }
    }

    private static void check(String kind, String type, ObjectRefId id, int slot,
                              RewindIdentityTable table, String caller) {
        var found = id == null ? null : table.resolveObject(id, false);
        String status = id == null || type == null ? "no-key"
                : found == null ? "lost"
                : !found.getClass().getName().equals(type) ? "replaced"
                : !(found instanceof AbstractObjectInstance actor) ? "unknown"
                : slot != actor.getSlotIndex() ? "moved" : "match";
        String line = String.join("\t", kind, String.valueOf(type), status,
                found == null ? "-" : found.getClass().getName(), caller);
        synchronized (SEEN) {
            if (!SEEN.add(line)) return;
            var file = Path.of(DIRECTORY, "restored-" + ProcessHandle.current().pid() + ".tsv");
            try {
                Files.writeString(file, line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }
    }
}
