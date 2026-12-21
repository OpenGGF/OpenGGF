package openggf.timeattack;

import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.ModStorage;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.mods.scene.SceneStorage;
import openggf.timeattack.ghost.GhostFileCodec;
import openggf.timeattack.ghost.GhostHeader;
import openggf.timeattack.ghost.GhostRecording;
import openggf.timeattack.ui.RecordingSceneCanvas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** Solo bests kept in the mod's own storage, as the isolated worker's Time Attack uses them. */
class TestStoredGhostStore {
    private static final GhostStore.RecordKey KEY = GhostStore.RecordKey.act("s3k", 0, 0, "sonic");

    @Test
    void bestAndItsInputsSurviveReopeningTheStorage() throws IOException {
        Storage storage = new Storage();
        GhostStore first = GhostStore.inStorage(storage);
        assertTrue(first.loadBest(KEY).isEmpty());
        assertEquals(GhostStore.SaveStatus.SAVED, first.saveBest(ghost(4000), inputs()).status());

        // A later session opens a fresh store over the same saved files.
        GhostStore reopened = GhostStore.inStorage(storage);
        GhostRecording loaded = reopened.loadBest(KEY).orElseThrow();
        assertEquals(4000, loaded.header().finalTimeFrames());
        assertArrayEquals(inputs().encode(), reopened.findInputRecording(GhostStore.hex(inputs().sha256())).orElseThrow());
        assertEquals(GhostStore.SaveStatus.NOT_BEST, reopened.saveBest(ghost(4100), inputs()).status());
        assertEquals(GhostStore.SaveStatus.SAVED, reopened.saveBest(ghost(3900), inputs()).status());
        assertEquals(3900, GhostStore.inStorage(storage).loadBest(KEY).orElseThrow().header().finalTimeFrames());

        // One snapshot per record, named within ModStorage's rules; nothing else is written.
        assertEquals(1, storage.binary.size());
        String name = storage.binary.keySet().iterator().next();
        assertTrue(name.matches("[a-z0-9][a-z0-9._-]{0,63}"), name);
        assertTrue(GhostStore.inStorage(storage).listImports("s3k").isEmpty());
        assertThrows(IOException.class, () -> reopened.pathFor(KEY));
    }

    @Test
    void arenaRecordsAreSeparateSnapshots() throws IOException {
        Storage storage = new Storage();
        GhostStore store = GhostStore.inStorage(storage);
        assertTrue(store.saveBest(ghost(4000), inputs()).saved());
        for (int laps : new int[]{3, 5}) {
            var arena = arenaInputs(laps);
            assertTrue(store.saveBest(arenaGhost(arena, 1000), arena).saved());
        }
        assertEquals(3, storage.binary.size());
        assertEquals(3000, store.loadBest(GhostStore.RecordKey.arena("s3k", 2, "tails", 3, MonitorRule.OFF))
                .orElseThrow().header().finalTimeFrames());
        assertEquals(4000, store.loadBest(KEY).orElseThrow().header().finalTimeFrames());
        assertTrue(store.loadBest(GhostStore.RecordKey.arena("s3k", 2, "tails", 4, MonitorRule.OFF)).isEmpty());
    }

    @Test
    void refusedOrThrowingWritesLeaveThePriorBestUsable() throws IOException {
        Storage storage = new Storage();
        GhostStore store = GhostStore.inStorage(storage);
        assertTrue(store.saveBest(ghost(4000), inputs()).saved());
        byte[] before = storage.only();
        for (boolean throwing : new boolean[]{false, true}) {
            storage.failWrites = true;
            storage.throwWrites = throwing;
            GhostStore.SaveResult result = store.saveBest(ghost(3000), inputs());
            assertEquals(GhostStore.SaveStatus.FAILED, result.status());
            assertEquals("SAVE NOT CONFIRMED", result.notice());
            assertArrayEquals(before, storage.only());
            assertEquals(4000, GhostStore.inStorage(storage).loadBest(KEY).orElseThrow().header().finalTimeFrames());
        }
        storage.failWrites = false;
        assertTrue(store.saveBest(ghost(3000), inputs()).saved(), "a later save succeeds once storage recovers");
    }

    @Test
    void invalidCandidatesAreRejectedBeforeAnyWrite() {
        Storage storage = new Storage();
        GhostStore store = GhostStore.inStorage(storage);
        GhostRecording wrongHash = new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s3k", 0, 0,
                "sonic", "p", 0, 3000, new int[0], new byte[32]), new byte[7]);
        assertThrows(IllegalArgumentException.class, () -> store.saveIfBest(wrongHash, inputs()));
        GhostRecording tooLong = new GhostRecording(ghost(3000).header(), new byte[(GhostFileCodec.MAX_FRAMES + 1) * 7]);
        assertEquals(GhostStore.SaveStatus.FAILED, store.saveBest(tooLong, inputs()).status());
        assertEquals(0, storage.writes);
    }

    @Test
    void corruptOrForeignSnapshotsAreRejectedAndNeverOverwritten() throws IOException {
        Storage storage = new Storage();
        GhostStore store = GhostStore.inStorage(storage);
        assertTrue(store.saveBest(ghost(4000), inputs()).saved());
        String name = storage.binary.keySet().iterator().next();
        byte[] good = storage.only();

        var arena = arenaInputs(3);
        Storage other = new Storage();
        assertTrue(GhostStore.inStorage(other).saveBest(arenaGhost(arena, 1000), arena).saved());
        byte[] flipped = good.clone();
        flipped[flipped.length - 3] ^= 0x40; // input bytes no longer hash to the ghost's recording
        byte[] badMagic = good.clone();
        badMagic[0] = 'X';
        List<byte[]> corruptions = List.of(
                flipped, badMagic,
                java.util.Arrays.copyOf(good, good.length - 1),
                java.util.Arrays.copyOf(good, good.length + 1),
                other.only(), // another record's valid snapshot under this record's name
                new byte[0]);
        for (byte[] corrupt : corruptions) {
            storage.binary.put(name, corrupt);
            GhostStore reopened = GhostStore.inStorage(storage);
            assertThrows(IOException.class, () -> reopened.loadBest(KEY));
            GhostStore.SaveResult result = reopened.saveBest(ghost(1000), inputs());
            assertEquals(GhostStore.SaveStatus.REJECTED_PRIMARY, result.status());
            assertArrayEquals(corrupt, storage.binary.get(name), "a rejected snapshot is preserved");
            assertTrue(reopened.findInputRecording(GhostStore.hex(inputs().sha256())).isEmpty());
        }
        // Listed but unreadable is not "no record": it keeps overwrite authority away from a slower run.
        storage.binary.put(name, good);
        storage.unreadable = true;
        assertThrows(IOException.class, () -> GhostStore.inStorage(storage).loadBest(KEY));
        assertEquals(GhostStore.SaveStatus.REJECTED_PRIMARY, store.saveBest(ghost(9000), inputs()).status());
        storage.unreadable = false;
        assertEquals(4000, store.loadBest(KEY).orElseThrow().header().finalTimeFrames());
    }

    @Test
    void ghostsStayWithinTheirShareOfTheSaveArea() throws IOException {
        Storage storage = new Storage();
        GhostStore store = GhostStore.inStorage(storage);
        assertTrue(store.saveBest(ghost(4000), inputs()).saved());
        storage.binary.put("settings.bin", new byte[ModStorage.MAX_BINARY_BYTES]); // not Time Attack's ghosts
        for (int i = 0; i < StoredGhosts.MAX_FILES - 1; i++) storage.binary.put("ghost-filler" + i + ".ggfbest", new byte[8]);
        byte[] before = storage.binary.get(StoredGhosts.nameFor(KEY));

        var arena = arenaInputs(3);
        GhostStore.SaveResult full = store.saveBest(arenaGhost(arena, 1000), arena);
        assertEquals(GhostStore.SaveStatus.FAILED, full.status());
        assertEquals("GHOST STORAGE FULL", full.notice());
        assertTrue(store.loadBest(GhostStore.RecordKey.arena("s3k", 2, "tails", 3, MonitorRule.OFF)).isEmpty());
        // Improving an existing record replaces its snapshot, so it fits at the file limit.
        assertTrue(store.saveBest(ghost(3000), inputs()).saved());
        assertFalse(java.util.Arrays.equals(before, storage.binary.get(StoredGhosts.nameFor(KEY))));

        for (int i = 0; i < StoredGhosts.MAX_FILES - 1; i++) storage.binary.remove("ghost-filler" + i + ".ggfbest");
        storage.binary.put("ghost-large.ggfbest", new byte[StoredGhosts.MAX_TOTAL_BYTES - 64]);
        assertEquals("GHOST STORAGE FULL", store.saveBest(ghost(2000), inputs()).notice());
        assertEquals(3000, store.loadBest(KEY).orElseThrow().header().finalTimeFrames());
    }

    @Test
    void hostDirectoryStoreKeepsItsFilesAndHistory(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        assertTrue(store.saveBest(ghost(4000), inputs()).saved());
        assertTrue(store.saveBest(ghost(3800), inputs()).saved());
        assertEquals(3800, GhostFileCodec.read(root.resolve("s3k/0-0-sonic.ggfghost")).header().finalTimeFrames());
        assertEquals(4000, GhostFileCodec.read(root.resolve("s3k/0-0-sonic-prev1.ggfghost")).header().finalTimeFrames());
        assertArrayEquals(inputs().encode(), Files.readAllBytes(root.resolve("s3k/0-0-sonic.ggfinputs")));
        assertTrue(Files.exists(root.resolve("s3k/0-0-sonic.recordings")
                .resolve(GhostStore.hex(inputs().sha256()) + ".ggfinputs")), "hash sidecar names stay lower-case hex");
        assertEquals(root.resolve("s3k/0-0-sonic.ggfghost").toAbsolutePath(), store.pathFor(KEY));
    }

    @Test
    void codecBytesMatchTheFileFormat(@TempDir Path root) throws IOException {
        GhostRecording ghost = ghost(4000);
        Path file = root.resolve("g.ggfghost");
        GhostFileCodec.write(ghost, file);
        assertArrayEquals(Files.readAllBytes(file), GhostFileCodec.encode(ghost));
        assertEquals(ghost.header(), GhostFileCodec.decode(GhostFileCodec.encode(ghost)).header());
        byte[] trailing = java.util.Arrays.copyOf(Files.readAllBytes(file), (int) Files.size(file) + 1);
        assertThrows(IOException.class, () -> GhostFileCodec.decode(trailing));
    }

    @Test
    void isolatedSceneReadsBestsFromItsOwnStorageWithoutHostFiles(@TempDir Path root) throws Exception {
        Path ghostsRoot = root.resolve("ghosts"), identity = root.resolve("identity");
        // A host store at these paths would fail: both are plain files.
        Files.writeString(ghostsRoot, "not a directory");
        Files.writeString(identity, "not a directory");
        Files.writeString(root.resolve("config.json"), "{\"TIME_ATTACK_NET_DISPLAY_NAME\":\"Legacy Ray\"}");
        Storage storage = new Storage();
        var probe = new TimeAttackMenuState(List.of("s2"), "s2", GhostStore.inStorage(new Storage()),
                TimeAttackMenuState.PoolChoices.none(), true);
        var track = probe.currentTrack();
        String character = probe.currentCharacter();
        var recording = new AttemptInputRecording(new AttemptStartDescriptor("s2", track.zone(), track.act(), character, "fp"));
        recording.appendFrame(0x08, false);
        GhostRecording best = new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s2", track.zone(),
                track.act(), character, "", 0, 3600, new int[0], recording.sha256()), new byte[7]);
        assertTrue(GhostStore.inStorage(storage).saveBest(best, recording).saved());

        String previous = System.getProperty("openggf.isolatedSession");
        System.setProperty("openggf.isolatedSession", "true");
        TimeAttackScene scene = new TimeAttackScene(ghostsRoot, identity);
        SceneContext context = context(storage);
        try {
            scene.enter(context);
            assertNotEquals("Legacy Ray", scene.settings().displayName(), "isolated play does not import host identity");
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
            scene.draw(context, canvas);
            assertTrue(canvas.shows("Best ghost saved"), "the isolated menu finds the best in its own storage");
        } finally {
            scene.exit(context);
            if (previous == null) System.clearProperty("openggf.isolatedSession");
            else System.setProperty("openggf.isolatedSession", previous);
        }
        assertEquals("not a directory", Files.readString(ghostsRoot));
        assertEquals("not a directory", Files.readString(identity));
    }

    private static SceneContext context(Storage storage) {
        SceneGameplay gameplay = new SceneGameplay() {
            public List<String> availableGames() { return List.of("s2"); }
            public Optional<String> determinismFingerprint(String game) { return Optional.empty(); }
            public RunHandle launch(RunSpec spec, RunHost host) { throw new AssertionError("not launching"); }
        };
        return (SceneContext) Proxy.newProxyInstance(SceneContext.class.getClassLoader(),
                new Class<?>[]{SceneContext.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "storage" -> storage;
                    case "gameplay" -> gameplay;
                    case "width" -> 320;
                    case "height" -> 224;
                    case "ticks" -> 0L;
                    case "typedText" -> "";
                    case "physicalInput" -> com.openggf.control.PhysicalInput.neutral();
                    case "buttonLabel" -> Optional.empty();
                    case "art" -> Proxy.newProxyInstance(SceneContext.class.getClassLoader(),
                            new Class<?>[]{com.openggf.mods.scene.SceneArt.class}, (art, call, values) -> null);
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    private static AttemptInputRecording inputs() {
        AttemptInputRecording rec = new AttemptInputRecording(new AttemptStartDescriptor("s3k", 0, 0, "sonic", "fp"));
        rec.appendFrame(0x08, false);
        return rec;
    }

    private static GhostRecording ghost(int finish) {
        return new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s3k", 0, 0, "sonic", "p",
                0, finish, new int[0], inputs().sha256()), new byte[7]);
    }

    private static AttemptInputRecording arenaInputs(int laps) {
        var recording = new AttemptInputRecording(new AttemptStartDescriptor("s3k", 2, 0, "tails", "fp",
                com.openggf.mods.run.TrackKind.ARENA, CompetitionRoomSettings.Mode.TIME_ATTACK, MonitorRule.OFF,
                com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT, false,
                new com.openggf.game.arena.ArenaOptions(com.openggf.game.arena.ArenaMode.TIME_ATTACK, laps)));
        recording.appendFrame(1, false);
        return recording;
    }

    private static GhostRecording arenaGhost(AttemptInputRecording inputs, int lapFrames) {
        int laps = inputs.start().arenaOptions().laps();
        int[] lapTimes = new int[laps];
        java.util.Arrays.fill(lapTimes, lapFrames);
        return new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s3k", 2, 0, "tails", "me",
                200, 200 + laps * lapFrames, new int[0], inputs.sha256(), com.openggf.mods.run.TrackKind.ARENA,
                CompetitionRoomSettings.Mode.TIME_ATTACK, MonitorRule.OFF, lapTimes), new byte[7]);
    }

    /** ModStorage's contract: name rules, the binary cap, atomic replacement and injected failures. */
    private static final class Storage implements SceneStorage {
        final Map<String, String> text = new TreeMap<>();
        final Map<String, byte[]> binary = new TreeMap<>();
        boolean failWrites, throwWrites, unreadable;
        int writes;

        byte[] only() {
            assertEquals(1, binary.size());
            return binary.values().iterator().next().clone();
        }

        private static String checked(String name) {
            if (name == null || !name.matches("[a-z0-9_-][a-z0-9._-]{0,63}")) throw new IllegalArgumentException(name);
            return name;
        }

        @Override public Optional<String> read(String name) { return Optional.ofNullable(text.get(checked(name))); }
        @Override public boolean write(String name, String value) { text.put(checked(name), value); return true; }
        @Override public Optional<byte[]> readBytes(String name) {
            byte[] stored = binary.get(checked(name));
            return stored == null || unreadable ? Optional.empty() : Optional.of(stored.clone());
        }
        @Override public boolean writeBytes(String name, byte[] bytes) {
            checked(name);
            writes++;
            if (failWrites) {
                if (throwWrites) throw new IllegalStateException("storage unavailable");
                return false;
            }
            if (bytes.length > MAX_BINARY_BYTES) return false;
            binary.put(name, bytes.clone());
            return true;
        }
        @Override public boolean delete(String name) { return text.remove(checked(name)) != null | binary.remove(name) != null; }
        @Override public List<String> list() {
            TreeMap<String, Boolean> names = new TreeMap<>();
            text.keySet().forEach(name -> names.put(name, true));
            binary.keySet().forEach(name -> names.put(name, true));
            return List.copyOf(names.keySet());
        }
    }
}
