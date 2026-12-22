package com.openggf.game.soniccd;

import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.identity.ObjectRefKind;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.rewind.snapshot.SolidExecutionSnapshot;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.trace.HostedTraceTestBoot;
import com.openggf.trace.TraceCharacterState;
import com.openggf.trace.TraceData;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.trace.replay.CdStageTraceComparison;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * December 2026 release audit. Replay local USA stage movies from ordinary V5 entry.
 * Keep observations in a fresh private directory for comparison against the original CSV.
 * Copy into src/test/java/com/openggf/game/soniccd in a disposable checkout.
 * Inputs are a USA disc, local native root, audit.cd.list (group/movie per line),
 * audit.cd.dir (new directory), audit.cd.mode (observe, restore, reuse) and
 * optional audit.cd.advance (physical inputs to discard before a restore). Read with
 * tools/traces/compare_cd_actors.py. Each capture follows a completed update.
 * Only the stage session supplies timing. Observations never enter the simulation.
 */
class TestCdLocalDynamicAudit {
    @TempDir Path scratch;

    @Test
    void observeLocalStages() throws Exception {
        Path input = CdTestMedia.nativeRoot().orElseThrow().toRealPath();
        Path out = Path.of(System.getProperty("audit.cd.dir"));
        var selection = Files.readAllLines(Path.of(System.getProperty("audit.cd.list")));
        assertFalse(selection.isEmpty());
        var names = new HashSet<String>();
        for (String name : selection) {
            if (!name.matches("[a-z0-9-]+/[a-zA-Z0-9_-]+") || !names.add(name)) {
                throw new IOException("Invalid or duplicate stage recording " + name);
            }
        }
        String mode = System.getProperty("audit.cd.mode", "");
        if (!Set.of("observe", "restore", "reuse").contains(mode)) {
            throw new IOException("Expected observe, restore or reuse for audit.cd.mode");
        }
        int advance = Integer.parseInt(System.getProperty("audit.cd.advance", "0"));
        if (advance < 0 || (advance != 0 && mode.equals("observe"))) {
            throw new IOException("audit.cd.advance requires a restore mode and a nonnegative count");
        }
        Files.createDirectory(out);
        Files.writeString(out.resolve("mode"), mode + "\n");
        Files.writeString(out.resolve("advance"), advance + "\n");
        Files.write(out.resolve("selection.txt"), selection);
        var failed = new ArrayList<String>();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            for (String name : selection) {
                var source = input.resolve(name).toRealPath();
                assertTrue(source.startsWith(input));
                var target = Files.createDirectories(out.resolve(name));
                try {
                    observe(disc, source, target, Files.createDirectories(scratch.resolve(name)), mode, advance);
                } catch (Exception | AssertionError error) {
                    failed.add(name + " " + error);
                    try (var report = new PrintWriter(target.resolve("error.txt").toFile())) {
                        error.printStackTrace(report);
                    }
                }
            }
        }
        assertTrue(failed.isEmpty(), () -> String.join("\n", failed));
    }

    private static void observe(CdDiscDataSource disc, Path source, Path target, Path config,
                                String mode, int advance) throws Exception {
        var previous = EngineServices.current();
        TestEnvironment.resetAll();
        try (var output = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                target.resolve("actors.bin"), StandardOpenOption.CREATE_NEW)));
             var contacts = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                     target.resolve("contacts.bin"), StandardOpenOption.CREATE_NEW)));
             var log = new PrintWriter(Files.newBufferedWriter(target.resolve("owners.tsv"),
                     StandardOpenOption.CREATE_NEW))) {
            var root = new SonicCdGameModule();
            var trace = TraceData.load(source.resolve("trace"));
            var session = CdStageReplaySession.prepare(trace, source.resolve("movie.bk2"), root);
            var sonic = HostedTraceTestBoot.boot(config, root, disc, session.level(), "NONE",
                    host -> session.prepareStageLoad(host, disc));
            session.validateLoadedStage();
            var runner = new HeadlessTestRunner(sonic);
            runner.setBk2Movie(session.movie(), session.movieOffset());
            var slots = new CdStageObjectCheck(session.payload());
            var binder = CdStageTraceComparison.binder();
            int comparisons = 0, differences = 0, slotDifferences = 0;
            String first = "", firstSlot = "";
            var world = GameServices.level().getObjectManager();
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            if (mode.equals("restore")) world.setRewindInPlaceRestoreEnabledForTest(false);
            boolean restoring = !mode.equals("observe");
            var sampling = new Sampling();
            while (!session.isComplete()) {
                var row = session.step(runner::stepFrameFromRecording, runner::skipFrameFromRecording,
                        runner::consumeRecordingFrameInputOnly);
                var result = CdStageTraceComparison.compareRow(binder, trace, row, sonic);
                if (result == null) continue;
                comparisons++;
                if (result.hasError()) {
                    if (differences++ == 0) first = row.comparisonIndex() + " " + result.divergentFields();
                }
                var mismatch = slots.mismatch(session, row);
                if (mismatch != null) {
                    if (slotDifferences++ == 0) firstSlot = mismatch;
                    log.printf("SLOT\t%d\t%s%n", row.comparisonIndex(), mismatch);
                }
                recordPlayer(output, contacts, log, row, sonic);
                sampling.capture(registry, log, comparisons, row.comparisonIndex(), restoring,
                        session, sonic, advance);
            }
            if (log.checkError()) throw new IOException("Failed writing owner events for " + source);
            assertEquals(trace.frameCount(), session.nextIndex());
            assertTrue(comparisons > 0);
            Files.writeString(target.resolve("summary.txt"), String.join("\n", session.payload().name(),
                    trace.frameCount() + " " + comparisons + " " + differences + " " + slotDifferences,
                    first, firstSlot, ""));
        } finally {
            GroundSensor.setLevelManager(null);
            SessionManager.clear();
            GameModuleRegistry.reset();
            if (previous != null) EngineServices.configure(previous);
            TestEnvironment.resetAll();
        }
    }

    private static void recordPlayer(DataOutputStream output, DataOutputStream contacts, PrintWriter log,
                                     CdStageReplaySession.Row row, AbstractPlayableSprite sonic) throws IOException {
        var p = TraceCharacterState.fromSprite(sonic);
        output.writeInt(row.index());
        output.writeInt(row.comparisonIndex());
        output.writeShort(p.present() ? 1 : 0);
        output.writeShort(p.x());
        output.writeShort(p.xSub());
        output.writeShort(p.y());
        output.writeShort(p.ySub());
        output.writeShort(p.xSpeed());
        output.writeShort(p.ySpeed());
        output.writeShort(p.gSpeed());
        output.writeShort(p.angle() & 255);
        output.writeShort(p.air() ? 1 : 0);
        output.writeShort(p.rolling() ? 1 : 0);
        output.writeShort(p.groundMode());
        output.writeShort(p.routine());
        output.writeShort(CdStageTraceComparison.statusByte(sonic));
        output.writeShort(p.standOnObj());
        output.writeShort(p.animationId());
        output.writeShort(p.mappingFrame());
        output.writeShort(GameServices.camera().getX());
        output.writeShort(GameServices.camera().getY());
        output.writeShort(sonic.getRingCount());
        int f = row.comparisonIndex();
        // Gameplay contact, the remembered byte, and the flipper latch have distinct lifetimes.
        contacts.writeShort(sonic.getInteractSlotIndex());
        contacts.writeShort(sonic.getLatchedSolidObjectInstance()
                instanceof AbstractObjectInstance latch ? latch.getSlotIndex() : -1);
        contacts.writeBoolean(sonic.isLatchedSolidObjectReleased());
        if (sonic.isOnObject()) {
            var ride = GameServices.level().getObjectManager().getRidingObject(sonic);
            var bound = sonic.getLatchedSolidObjectInstance();
            log.printf("RIDE\t%d\t%d\t%s\t%d\t%d\t%s\t%s%n", f,
                    p.standOnObj(), ride == null ? "-" : ride.getClass().getName(),
                    sonic.getInteractSlotIndex(),
                    bound instanceof AbstractObjectInstance active
                            ? active.getSlotIndex() : -1,
                    bound == null ? "-" : bound.getClass().getName(), sonic.isLatchedSolidObjectReleased());
        }
    }

    /** One trial per class/parent pair and another if a solid later refers to it. */
    private static final class Sampling {
        private final Set<ObjectInstance> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<String> families = new HashSet<>();
        private final Set<String> standing = new HashSet<>();

        void capture(RewindRegistry registry, PrintWriter log, int updates, int frame, boolean restoring,
                     CdStageReplaySession session, AbstractPlayableSprite sonic, int advance) {
            var world = GameServices.level().getObjectManager();
            boolean born = false;
            for (var actor : world.getActiveObjects()) {
                born |= seen.add(actor);
            }
            // Periodic samples also catch disappearing parents when nothing new was created.
            if (!born && updates % 53 != 0) return;
            var before = world.captureIdentityContext().requireIdentityTable();
            var active = new LinkedHashMap<ObjectRefId, ObjectInstance>();
            for (var actor : world.getActiveObjects()) {
                var id = before.encodeObject(actor);
                if (id != null && !actor.isDestroyed() && id.kind() == ObjectRefKind.DYNAMIC) {
                    active.put(id, actor);
                }
            }

            log.printf("CAPTURE\t%d%n", frame);
            var capture = registry.capture();
            var objects = (ObjectManagerSnapshot) capture.get("object-manager");
            // A layout actor may also have a DYNAMIC identity. Use the population
            // owner to tell placed actors from objects made during play.
            var savedSlots = new HashMap<ObjectRefId, Integer>();
            for (var entry : objects.slots()) savedSlots.put(entry.objectId(), entry.slotIndex());
            var dynamic = new HashMap<ObjectRefId, ObjectManagerSnapshot.DynamicObjectEntry>();
            for (var entry : objects.dynamicObjects()) {
                dynamic.put(entry.objectId(), entry);
                savedSlots.put(entry.objectId(), entry.slotIndex());
            }
            var solid = (SolidExecutionSnapshot) capture.get("solid-execution");
            var needed = new HashSet<ObjectRefId>();
            if (solid != null) {
                for (var entry : solid.previousStanding()) needed.add(entry.objectId());
            }
            boolean attempt = false;
            for (var entry : active.entrySet()) {
                var id = entry.getKey();
                var actor = entry.getValue();
                var type = actor.getClass().getName();
                var saved = dynamic.get(id);
                if (saved == null) {
                    if (savedSlots.containsKey(id)) continue;
                    log.printf("OMITTED\t%d\t%d\t%s%n", frame, id.dynamicId(), type);
                    continue;
                }
                var family = saved.constructionFamily();
                var parent = family != null && family.parentId() != null
                        ? before.resolveObject(family.parentId(), false) : null;
                var key = type + " " + (parent == null ? "-" : parent.getClass().getName());
                boolean first = families.add(key);
                boolean firstStanding = needed.contains(id) && standing.add(key);
                if (!first && !firstStanding) continue;
                var spawn = actor.getSpawn();
                log.printf("NEW\t%d\t%d\t%s\t%s\t%s\t%d\t%d\t%d%n", frame, id.dynamicId(), type,
                        actor instanceof RewindRecreatable, needed.contains(id), spawn == null ? -1 : spawn.objectId(),
                        spawn == null ? Integer.MIN_VALUE : actor.getX(),
                        spawn == null ? Integer.MIN_VALUE : actor.getY());
                log.printf("VIA\t%d\t%d\t%s\t%s\t%d%n", frame, id.dynamicId(), key,
                        family != null && family.known(), saved.spawn() == null ? -1 : saved.spawn().subtype());
                attempt = true;
            }
            if (!attempt || !restoring) return;

            log.printf("TRY\t%d%n", frame);
            for (var entry : active.entrySet()) {
                var id = entry.getKey();
                log.printf("REQ\t%d\t%d\t%s\t%s%n", frame, id.dynamicId(),
                        entry.getValue().getClass().getName(), needed.contains(id));
            }
            log.flush();
            int next = session.nextIndex();
            int discarded = Math.min(advance, session.trace().frameCount() - next);
            if (discarded > 0) {
                // Play a disposable branch with its own movie cursor. The original runner retains
                // its input edges. Only the trace admission cursor is shared between the two.
                var future = new HeadlessTestRunner(sonic);
                future.setBk2Movie(session.movie(), session.movieOffset() + next);
                for (int n = 0; n < discarded; n++) {
                    session.step(future::stepFrameFromRecording, future::skipFrameFromRecording,
                            future::consumeRecordingFrameInputOnly);
                }
            }
            assertEquals(next + discarded, session.nextIndex());
            registry.restore(capture);
            if (discarded > 0) session.rewindAfterRestore(next);
            var after = world.captureIdentityContext().requireIdentityTable();
            for (var entry : active.entrySet()) {
                var slot = savedSlots.get(entry.getKey());
                if (slot == null) continue;
                var actor = entry.getValue();
                var restored = after.resolveObject(entry.getKey(), false);
                if (restored == null || restored.getClass() != actor.getClass()) {
                    log.printf("LOST\t%d\t%s\t%s%n", frame, actor.getClass().getName(),
                            restored == null ? "-" : restored.getClass().getName());
                } else if (restored instanceof AbstractObjectInstance live && slot != live.getSlotIndex()) {
                    log.printf("SHIFT\t%d\t%s\t%d\t%d%n", frame, actor.getClass().getName(),
                            slot, live.getSlotIndex());
                }
            }
            log.printf("DONE\t%d\t%d\t%d%n", frame, next, discarded);
        }
    }
}
