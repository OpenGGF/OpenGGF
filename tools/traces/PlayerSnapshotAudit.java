package com.openggf.trace;

import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.objects.Sonic1BridgeObjectInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance;
import com.openggf.game.sonic2.objects.LauncherSpringObjectInstance;
import com.openggf.game.sonic3k.objects.FbzEggPrisonAnimalInstance;
import com.openggf.game.sonic3k.objects.FbzEndEggCapsuleAnimalInstance;
import com.openggf.game.sonic3k.objects.Mgz2CapsuleAnimalInstance;
import com.openggf.game.sonic3k.objects.Mgz2LevelCollapseSolidInstance;
import com.openggf.game.sonic3k.objects.Mhz1CutsceneButtonInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.EggPrisonAnimalInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.MultiPieceSolidProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * December 2026 beta audit. Observe both players immediately before the replay
 * comparison, including the fractions that some field reports omit. In a
 * disposable checkout only, install beside TraceFrame and connect the call
 * sites in the audit. Give each invocation a fresh -Daudit.contact.dir.
 * compare_player_snapshots.py reads the resulting big-endian records.
 * With -Daudit.contact.supports=true also write sidecars for
 * player_support_positions.py, keeping the actual piece and its parent.
 * -Daudit.contact.interactions=true records live occupants of standing
 * players' persistent interaction slots, including released contacts.
 * -Daudit.contact.words=true records both players' raw interaction slots,
 * including when airborne, for player_support_positions.py --slot-history.
 * -Daudit.contact.counters=true keeps observed counters in separate files.
 * -Daudit.contact.random=true writes S3K seeds and animal positions for
 * s3k_random_samples.py. Add -Daudit.contact.draws=true and the optional
 * GameRng call in the audit for caller stacks on selected S3K visits.
 */
public final class PlayerSnapshotAudit {
    private static final Path ROOT = Path.of("src/test/resources/traces").toAbsolutePath().normalize();
    private static Path current;
    private static DataOutputStream out;
    private static BufferedWriter supports;
    private static BufferedWriter interactions;
    private static DataOutputStream words;
    private static DataOutputStream counters;
    private static DataOutputStream seeds;
    private static BufferedWriter children;

    // This observer runs only in a disposable replay checkout. Each row ends
    // an interval on the simulation thread. Separate the active generator
    // from any other instance before attributing calls to the interval.
    private static final boolean TRACE_CALLS = Boolean.getBoolean("audit.contact.draws");
    private record Draw(GameRng generator, long before, long after, String caller) {}
    private static final ThreadLocal<List<Draw>> DRAWS = ThreadLocal.withInitial(ArrayList::new);
    private static BufferedWriter drawLog;

    public static void observe(GameRng generator, long before, long after) {
        if (!TRACE_CALLS || generator.flavour() != GameRng.Flavour.S3K) return;
        String origin = StackWalker.getInstance().walk(frames -> frames
                .dropWhile(frame -> frame.getClassName().equals(PlayerSnapshotAudit.class.getName())
                        || frame.getClassName().equals(GameRng.class.getName()))
                .limit(5)
                .map(frame -> {
                    String name = frame.getClassName();
                    return name.substring(name.lastIndexOf('.') + 1) + "."
                            + frame.getMethodName() + ":" + frame.getLineNumber();
                })
                .collect(Collectors.joining(" ")));
        DRAWS.get().add(new Draw(generator, before, after, origin));
    }

    private static void writeDraws(int frame, GameRng live) throws IOException {
        var draws = DRAWS.get();
        for (Draw draw : draws) {
            String source = draw.generator() == live ? "game" : "other";
            drawLog.write(frame + "\t" + source + "\t" + draw.before()
                    + "\t" + draw.after() + "\t" + draw.caller());
            drawLog.newLine();
        }
        draws.clear();
        drawLog.flush();
    }

    private PlayerSnapshotAudit() {}

    public static synchronized void record(TraceData trace, TraceFrame expected,
            AbstractPlayableSprite player, TraceCharacterState partner) {
        Path source = trace.sourceDirectory().orElse(null);
        if (source == null || !source.toAbsolutePath().normalize().startsWith(ROOT)) {
            return; // Synthetic comparisons in temporary directories have no recording.
        }
        Path relative = ROOT.relativize(source.toAbsolutePath().normalize());
        try {
            if (!relative.equals(current)) {
                if (out != null) out.close();
                if (supports != null) supports.close();
                if (interactions != null) interactions.close();
                if (words != null) words.close();
                if (counters != null) counters.close();
                if (seeds != null) seeds.close();
                if (drawLog != null) drawLog.close();
                if (children != null) children.close();
                Path directory = Path.of(System.getProperty("audit.contact.dir")).resolve(relative);
                Files.createDirectories(directory);
                // Several JVMs can visit the same recording. Keep all of their samples.
                Path file = Files.createTempFile(directory, "visit-", ".bin");
                out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)));
                supports = Boolean.getBoolean("audit.contact.supports")
                        ? Files.newBufferedWriter(directory.resolve(file.getFileName() + ".supports.tsv")) : null;
                interactions = Boolean.getBoolean("audit.contact.interactions")
                        ? Files.newBufferedWriter(directory.resolve(file.getFileName() + ".interactions.tsv")) : null;
                counters = Boolean.getBoolean("audit.contact.counters") ? new DataOutputStream(
                        new BufferedOutputStream(Files.newOutputStream(
                                directory.resolve(file.getFileName() + ".counters")))) : null;
                boolean random = Boolean.getBoolean("audit.contact.random") && relative.startsWith("s3k");
                seeds = random ? new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                        directory.resolve(file.getFileName() + ".rng")))) : null;
                drawLog = random && TRACE_CALLS ? Files.newBufferedWriter(
                        directory.resolve(file.getFileName() + ".draws.tsv")) : null;
                children = random ? Files.newBufferedWriter(
                        directory.resolve(file.getFileName() + ".capsule.tsv")) : null;
                words = Boolean.getBoolean("audit.contact.words")
                        ? new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                            directory.resolve(file.getFileName() + ".slots")))) : null;
                current = relative;
            }
            out.writeInt(expected.frame());
            write(expected.primaryCharacterState());
            var lead = TraceCharacterState.fromSprite(player);
            write(lead);
            write(expected.sidekick());
            write(partner);
            out.flush();
            if (words != null) {
                words.writeInt(expected.frame());
                words.writeShort(lead.present() ? player.getInteractSlotIndex() : Short.MIN_VALUE);
                words.writeShort(partner == null || !partner.present() ? Short.MIN_VALUE
                        : GameServices.sprites().getRegisteredSidekicks().getFirst().getInteractSlotIndex());
                words.flush();
            }
            if (counters != null) writeCounters(expected.frame(), player);
            if (seeds != null) writeRandomSample(expected.frame());
            support(expected.frame(), 1, player, lead);
            support(expected.frame(), 2, null, partner);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Keep raw live values. The offline reader looks up native values by frame.
    private static void writeCounters(int frame, AbstractPlayableSprite player) throws IOException {
        var level = GameServices.levelOrNull();
        var objects = level != null ? level.getObjectManager() : null;
        var state = GameServices.gameStateOrNull();
        counters.writeInt(frame);
        counters.writeInt(level != null ? level.getFrameCounter() : -1);
        counters.writeInt(objects != null ? objects.getVblaCounter() : -1);
        counters.writeInt(player.getRingCount());
        counters.writeInt(state != null ? state.getLives() : -1);
        counters.flush();
    }

    private static void writeRandomSample(int row) throws IOException {
        var rng = GameServices.rngOrNull();
        seeds.writeInt(row);
        seeds.writeLong(rng == null ? -1L : rng.getSeed());
        seeds.flush();
        if (drawLog != null) writeDraws(row, rng);
        var level = GameServices.levelOrNull();
        var objects = level != null ? level.getObjectManager() : null;
        if (objects == null) return;
        for (var active : objects.getActiveObjects()) {
            if (!(active instanceof AbstractObjectInstance object)) continue;
            if (!(object instanceof Mgz2CapsuleAnimalInstance
                    || object instanceof FbzEndEggCapsuleAnimalInstance
                    || object instanceof FbzEggPrisonAnimalInstance
                    || object instanceof EggPrisonAnimalInstance)) continue;
            children.write(row + "\t" + object.getSlotIndex() + "\t" + object.getClass().getSimpleName()
                    + "\t" + (object.getSpawn() == null ? -1 : object.getSpawn().subtype())
                    + "\t" + object.getX() + "\t" + object.getY());
            children.newLine();
        }
        children.flush();
    }

    private static void support(int row, int who, AbstractPlayableSprite player,
                                TraceCharacterState state) throws IOException {
        if ((supports == null && interactions == null) || state == null || !state.present()
                || (state.statusByte() & 8) == 0) return;
        if (who == 2) {
            // The replay compares the first registered follower. The level driver
            // omits a suppressed follower, in which case there is no state here.
            player = GameServices.sprites().getRegisteredSidekicks().getFirst();
        }
        var manager = GameServices.level().getObjectManager();
        var owner = manager == null ? null : manager.getRidingObject(player);
        if (interactions != null) {
            // The last interaction slot, its current occupant and the ride are
            // different facts. A release need not clear the stored index.
            int slot = player.getInteractSlotIndex();
            var occupant = manager == null || slot <= 0 ? null : NativeSstSlotAccess.currentOwner(manager, slot);
            var latch = player.getLatchedSolidObjectInstance();
            interactions.write(row + "\t" + who + "\t" + state.standOnObj() + "\t" + slot
                    + "\t" + (owner == null ? "-" : owner.getClass().getSimpleName())
                    + "\t" + (latch == null ? "-" : latch.getClass().getSimpleName())
                    + "\t" + (occupant == null ? "-\t-\t-" : occupant.getClass().getSimpleName()
                            + "\t" + occupant.getX() + "\t" + occupant.getY())
                    + "\t" + (occupant != null && occupant == owner)
                    + "\t" + (occupant != null && occupant == latch)
                    + "\t" + player.isLatchedSolidObjectReleased() + "\t" + player.isObjectControlled() + "\n");
            interactions.flush();
        }
        if (supports == null || state.standOnObj() <= 0) return;
        if (!(owner instanceof AbstractObjectInstance object) || object.getSlotIndex() != state.standOnObj()) {
            throw new IllegalStateException("Live support changed before observation at " + current + " row " + row);
        }
        int piece = manager.getRidingPieceIndex(player);
        int x = object.getX(), y = object.getY();
        int pieceX = x, pieceY = y;
        if (owner instanceof MultiPieceSolidProvider parts && piece >= 0 && piece < parts.getPieceCount()) {
            pieceX = parts.getPieceX(piece);
            pieceY = parts.getPieceY(piece);
        }
        // Keep all raw values above. Where the cartridge and Java use different
        // origins, also observe the corresponding point without touching state.
        int pointX = pieceX, pointY = pieceY;
        String basis = "piece";
        if (object instanceof LauncherSpringObjectInstance || object instanceof Mhz1CutsceneButtonInstance
                || object instanceof Sonic1FalseFloorInstance) {
            // The solid carries the plunger, button or retreating floor offset.
            var shape = ((SolidObjectProvider) object).getSolidParams();
            pointX = x + shape.offsetX();
            pointY = y + shape.offsetY();
            basis = "solid";
        } else if (object instanceof Sonic1BridgeObjectInstance bridge) {
            // Bri_Main uses the middle log for the parent's slot. The engine's
            // parent stays level and its half-resolution slope holds the sag.
            int logs = bridge.getSolidParams().halfWidth() / 8;
            pointY = y - bridge.getSlopeData()[(logs / 2) * 8];
            basis = "middle_log";
        } else if (object instanceof Mgz2LevelCollapseSolidInstance) {
            // getY reads the event's live scroll. The dynamic spawn holds the
            // height actually written by the solid on its own turn.
            pointY = object.getSpawn().y();
            basis = "dispatch";
        }
        // A stale standing slot can point to a new object or to a vacant slot.
        var currentOwner = NativeSstSlotAccess.currentOwner(manager, state.standOnObj());
        String identity = currentOwner == object ? "same"
                : currentOwner == null ? "vacant" : "reused:" + currentOwner.getClass().getSimpleName();
        supports.write(row + "\t" + who + "\t" + state.standOnObj() + "\t" + object.getClass().getSimpleName()
                + "\t" + x + "\t" + y + "\t" + piece + "\t" + pieceX + "\t" + pieceY
                + "\t" + pointX + "\t" + pointY + "\t" + basis + "\t" + identity + "\n");
        supports.flush();
    }

    // One presence word, ten movement fields, then six diagnostic words.
    private static void write(TraceCharacterState state) throws IOException {
        if (state == null) state = TraceCharacterState.absent();
        out.writeShort(state.present() ? 1 : 0);
        out.writeShort(state.x());
        out.writeShort(state.xSub());
        out.writeShort(state.y());
        out.writeShort(state.ySub());
        out.writeShort(state.xSpeed());
        out.writeShort(state.ySpeed());
        out.writeShort(state.gSpeed());
        out.writeShort(state.angle() & 0xff);
        out.writeShort(state.air() ? 1 : 0);
        out.writeShort(state.rolling() ? 1 : 0);
        out.writeShort(state.groundMode());
        out.writeShort(state.routine());
        out.writeShort(state.statusByte());
        out.writeShort(state.standOnObj());
        out.writeShort(state.animationId());
        out.writeShort(state.mappingFrame());
    }
}
