package openggf.timeattack;

import openggf.timeattack.ghost.GhostFileCodec;
import openggf.timeattack.ghost.GhostHeader;
import openggf.timeattack.ghost.GhostRecording;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestGhostStore {
    // Generated with GhostFileCodec.write and AttemptInputRecording.encode from v0.7.20261105.
    // Six frames, input from frame 1, checkpoint 3, finish 5. Same run on AIZ and Sky Chase.
    private static final byte[] ACT = java.util.Base64.getDecoder().decode(
            "R0dGR0hPU1QAAQADczNrAAAABXNvbmljAAZQbGF5ZXIAAAABAAAABQEAAAADINn1pZbEhqy2LbborKgvSJv+1Q2gUQByy5VWiIG/2AE6AAAABgBkAMgAAAIAZQDIAQACAGYAyAIAAgBnAMgDAAIAaADIBAACAGkAyAUEAg==");
    private static final byte[] INPUTS = java.util.Base64.getDecoder().decode("AANzM2sAAAAFc29uaWMAAmZwAAAABgAICAgICA==");
    private static final byte[] SKY_CHASE = java.util.Base64.getDecoder().decode(
            "R0dGR0hPU1QAAQACczIIAAAFc29uaWMABlBsYXllcgAAAAEAAAAFAQAAAAMgMXnR+o9egSF3tVKbpB9/dz99hQ0ftBrnZ5UoH9IcstAAAAAGAGQAyAAAAgBlAMgBAAIAZgDIAgACAGcAyAMAAgBoAMgEAAIAaQDIBQQC");

    static Path archived(Path original) throws IOException {
        try (var entries = Files.list(original.getParent())) {
            return entries.filter(p -> p.getFileName().toString().startsWith("archive-"))
                    .map(p -> p.resolve(original.getFileName())).filter(Files::exists).findFirst().orElseThrow();
        }
    }

    @Test void releasedActIsPlayableAndRemainsTheBestUntilBeaten(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        Path dir = Files.createDirectory(root.resolve("s3k"));
        Path primary = Files.write(dir.resolve("0-0-sonic.ggfghost"), ACT);
        Path alias = Files.write(dir.resolve("0-0-sonic.ggfinputs"), INPUTS);
        var old = store.loadBest("s3k", 0, 0, "sonic").orElseThrow();
        Path selected = Files.write(Files.createDirectory(dir.resolve("0-0-sonic.recordings"))
                .resolve(java.util.HexFormat.of().formatHex(old.header().inputRecordingHash()) + ".ggfinputs"), INPUTS);
        assertEquals(1, old.header().formatVersion());
        assertEquals(4, old.header().finalTimeFrames());
        assertArrayEquals(new int[]{3}, old.header().splitFrames());
        assertTrue(old.frameAt(5).finished());
        assertEquals(105, old.frameAt(5).x());
        assertThrows(IOException.class, () -> GhostFileCodec.write(old, primary));
        assertFalse(store.saveIfBest(ghost(0, 5), inputs()));
        assertFalse(store.saveIfBest(ghost(0, 4), inputs()));
        assertArrayEquals(ACT, Files.readAllBytes(primary));
        assertTrue(store.saveIfBest(ghost(0, 3), inputs()));
        assertEquals(2, GhostFileCodec.read(primary).header().formatVersion());
        assertTrue(store.saveIfBest(ghost(0, 2), inputs()));
        assertTrue(store.saveIfBest(ghost(0, 1), inputs()));
        Path original = archived(primary);
        assertArrayEquals(ACT, Files.readAllBytes(original));
        assertArrayEquals(INPUTS, Files.readAllBytes(original.resolveSibling(alias.getFileName())));
        assertArrayEquals(INPUTS, Files.readAllBytes(original.resolveSibling(selected.getFileName())));
    }

    @Test void beatsAReleasedRecordWithoutLoadingItFirst(@TempDir Path root) throws IOException {
        Path dir = Files.createDirectory(root.resolve("s3k"));
        Files.write(dir.resolve("0-0-sonic.ggfghost"), ACT);
        Files.write(dir.resolve("0-0-sonic-prev1.ggfghost"), ACT);
        GhostStore store = new GhostStore(root);
        assertEquals(GhostStore.SaveStatus.SAVED, store.saveBest(ghost(0, 3), inputs()).status());
        assertTrue(store.saveIfBest(ghost(0, 2), inputs()));
        assertArrayEquals(ACT, Files.readAllBytes(archived(dir.resolve("0-0-sonic-prev1.ggfghost"))));
    }

    @Test void lateFirstInputCannotBeatAReleaseClock(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        Path primary = Files.write(Files.createDirectory(root.resolve("s2")).resolve("8-0-sonic.ggfghost"), SKY_CHASE);
        assertTrue(store.loadBest("s2", 8, 0, "sonic").isEmpty());
        var input = new AttemptInputRecording(new AttemptStartDescriptor("s2", 8, 0, "sonic", "fp"));
        input.appendFrame(8, false);
        var candidate = new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s2", 8, 0, "sonic",
                "Player", 0, 7, new int[0], input.sha256()), new byte[7]);
        assertTrue(store.saveBest(candidate, input).saved());
        assertEquals(7, store.loadBest("s2", 8, 0, "sonic").orElseThrow().header().finalTimeFrames());
        assertArrayEquals(SKY_CHASE, Files.readAllBytes(archived(primary)));
    }

    @Test void failedArchiveLeavesTheOldRecordInPlace(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        Path dir = Files.createDirectory(root.resolve("s3k"));
        Path primary = Files.write(dir.resolve("0-0-sonic.ggfghost"), ACT);
        Files.createDirectory(dir.resolve("0-0-sonic.ggfinputs"));
        assertEquals(GhostStore.SaveStatus.REJECTED_PRIMARY, store.saveBest(ghost(0, 3), inputs()).status());
        assertArrayEquals(ACT, Files.readAllBytes(primary));
    }

    @Test void arenaPathsDoNotCollideWithActsOrOtherArenaRules(@TempDir Path dir) throws Exception {
        var store = new GhostStore(dir);
        var arena = GhostStore.RecordKey.arena("s3k", 1, "sonic", 5, com.openggf.game.arena.MonitorRule.OFF);
        assertNotEquals(store.pathFor(arena), store.pathFor(GhostStore.RecordKey.act("s3k", 1, 0, "sonic")));
        assertEquals("arena-1-5laps-noitems-sonic.ggfghost", store.pathFor(arena).getFileName().toString());
        assertNotEquals(store.pathFor(arena), store.pathFor(GhostStore.RecordKey.arena("s3k", 1, "sonic", 3,
                com.openggf.game.arena.MonitorRule.OFF)));
        assertNotEquals(store.pathFor(arena), store.pathFor(GhostStore.RecordKey.arena("s3k", 1, "sonic", 5,
                com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS)));
        assertThrows(IllegalArgumentException.class, () -> GhostStore.RecordKey.arena("s3k", 1, "sonic", 10,
                com.openggf.game.arena.MonitorRule.OFF));
        assertThrows(IllegalArgumentException.class, () -> GhostStore.RecordKey.arena("s3k", 1, "sonic", 5,
                com.openggf.game.arena.MonitorRule.NORMAL));
    }

    /** A solo arena attempt's input recording: native mode follows items, laps the chosen total. */
    private static AttemptInputRecording arenaInputs(int laps, boolean items) {
        var recording = new AttemptInputRecording(new AttemptStartDescriptor("s3k", 2, 0, "tails", "fp",
                com.openggf.mods.run.TrackKind.ARENA, CompetitionRoomSettings.Mode.TIME_ATTACK,
                items ? com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS : com.openggf.game.arena.MonitorRule.OFF,
                com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT, false,
                new com.openggf.game.arena.ArenaOptions(items ? com.openggf.game.arena.ArenaMode.MATCH_RACE
                        : com.openggf.game.arena.ArenaMode.TIME_ATTACK, laps)));
        recording.appendFrame(1, false);
        return recording;
    }

    private static GhostRecording arenaGhost(AttemptInputRecording inputs, int lapFrames) {
        var start = inputs.start();
        int laps = start.arenaOptions().laps();
        int[] lapTimes = new int[laps];
        java.util.Arrays.fill(lapTimes, lapFrames);
        return new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s3k", start.zone(), 0,
                start.character(), "me", 200, 200 + laps * lapFrames, new int[0], inputs.sha256(),
                com.openggf.mods.run.TrackKind.ARENA, CompetitionRoomSettings.Mode.TIME_ATTACK, start.monitors(),
                lapTimes), new byte[7]);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"1,false", "1,true", "5,false", "5,true", "9,false", "9,true"})
    void soloArenaBestsRoundTripPerLapTotalAndItems(int laps, boolean items, @TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        var inputs = arenaInputs(laps, items);
        var key = GhostStore.RecordKey.arena("s3k", 2, "tails", laps,
                items ? com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS : com.openggf.game.arena.MonitorRule.OFF);
        assertTrue(store.saveBest(arenaGhost(inputs, 1200), inputs).saved());
        var loaded = store.loadBest(key).orElseThrow();
        assertEquals(laps, loaded.header().lapFrames().length);
        assertEquals(laps * 1200, loaded.header().finalTimeFrames());
        assertFalse(store.saveBest(arenaGhost(inputs, 1300), inputs).saved(), "slower runs keep the record");
        assertTrue(store.saveBest(arenaGhost(inputs, 1100), inputs).saved());
        assertEquals(laps * 1100, store.loadBest(key).orElseThrow().header().finalTimeFrames());
        // Another lap total or items setting is another record; the act at the same index is untouched.
        int other = laps == 9 ? 8 : laps + 1;
        assertTrue(store.loadBest(GhostStore.RecordKey.arena("s3k", 2, "tails", other, key.monitors())).isEmpty());
        assertTrue(store.loadBest(GhostStore.RecordKey.arena("s3k", 2, "tails", laps, items
                ? com.openggf.game.arena.MonitorRule.OFF : com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS)).isEmpty());
        assertTrue(store.loadBest("s3k", 2, 0, "tails").isEmpty());
    }

    @Test void competitionArenaRunsNeverPublishSoloBests(@TempDir Path root) {
        var inputs = arenaInputs(5, true);
        var solo = arenaGhost(inputs, 1000).header();
        var room = new GhostRecording(new GhostHeader(solo.formatVersion(), "s3k", 2, 0, "tails", "me",
                solo.firstInputFrame(), solo.finishFrame(), new int[0], inputs.sha256(),
                com.openggf.mods.run.TrackKind.ARENA, CompetitionRoomSettings.Mode.COMPETITION, solo.monitors(),
                solo.lapFrames()), new byte[7]);
        assertEquals(GhostStore.SaveStatus.FAILED, new GhostStore(root).saveBest(room, inputs).status());
    }

    @Test void arenaGhostWhoseLapsDifferFromItsRecordingIsRefused(@TempDir Path root) {
        var five = arenaInputs(5, false);
        var three = arenaInputs(3, false);
        var ghost = arenaGhost(three, 1000);
        var mismatched = new GhostRecording(new GhostHeader(ghost.header().formatVersion(), "s3k", 2, 0, "tails", "me",
                ghost.header().firstInputFrame(), ghost.header().finishFrame(), new int[0], five.sha256(),
                com.openggf.mods.run.TrackKind.ARENA, CompetitionRoomSettings.Mode.TIME_ATTACK,
                ghost.header().monitors(), ghost.header().lapFrames()), new byte[7]);
        assertEquals(GhostStore.SaveStatus.FAILED, new GhostStore(root).saveBest(mismatched, five).status());
    }

    @Test
    void rejectedCandidateNeverMovesOrReplacesExistingPrimaryPair(@TempDir Path root) throws IOException {
        GhostStore store=new GhostStore(root);
        store.saveIfBest(ghost(0,4000),inputs());
        Path primary=root.resolve("s3k/0-0-sonic.ggfghost"),sidecar=root.resolve("s3k/0-0-sonic.ggfinputs");
        byte[] before=Files.readAllBytes(primary),inputBefore=Files.readAllBytes(sidecar);
        GhostRecording invalid=new GhostRecording(ghost(0,3000).header(),
                new byte[(GhostFileCodec.MAX_FRAMES+1)*7]);
        assertThrows(IOException.class,()->store.saveIfBest(invalid,inputs()));
        assertTrue(Files.exists(primary),"validate the candidate before moving the prior best");
        assertArrayEquals(before,Files.readAllBytes(primary));
        assertArrayEquals(inputBefore,Files.readAllBytes(sidecar));
    }

    @Test
    void malformedLegacySidecarIsSkippedWithoutUncheckedSceneFault(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("s3k"));
        Files.write(root.resolve("s3k/broken.ggfinputs"),new byte[]{0});
        GhostStore store=new GhostStore(root);
        assertTrue(store.findInputRecording(java.util.HexFormat.of().formatHex(inputs().sha256())).isEmpty());
        Files.write(root.resolve("s3k/good.ggfinputs"),inputs().encode());
        assertArrayEquals(inputs().encode(),store.findInputRecording(
                java.util.HexFormat.of().formatHex(inputs().sha256())).orElseThrow());
    }

    @Test
    void futurePrimaryKeepsRecoveryTimeUntilBeatenAndIsArchived(@TempDir Path root) throws IOException {
        GhostStore store=new GhostStore(root);
        store.saveIfBest(ghost(0,4000),inputs());
        store.saveIfBest(ghost(0,3800),inputs());
        Path primary=root.resolve("s3k/0-0-sonic.ggfghost");
        byte[] rejected=Files.readAllBytes(primary);rejected[9]=99;Files.write(primary,rejected);
        assertEquals(4000,store.loadBest("s3k",0,0,"sonic").orElseThrow().header().finalTimeFrames());
        assertEquals(GhostStore.SaveStatus.NOT_BEST,store.saveBest(ghost(0,4100),inputs()).status());
        assertArrayEquals(rejected,Files.readAllBytes(primary));
        assertTrue(store.saveIfBest(ghost(0,3000),inputs()));
        assertArrayEquals(rejected,Files.readAllBytes(archived(primary)));
        assertEquals(3000,store.loadBest("s3k",0,0,"sonic").orElseThrow().header().finalTimeFrames());
    }

    @Test
    void failedAtomicPublicationRetainsOldPrimaryAndLegacyPair(@TempDir Path root) throws IOException {
        GhostStore initial=new GhostStore(root);initial.saveIfBest(ghost(0,4000),inputs());
        Path primary=root.resolve("s3k/0-0-sonic.ggfghost").toAbsolutePath();
        Path alias=root.resolve("s3k/0-0-sonic.ggfinputs");
        byte[] before=Files.readAllBytes(primary),inputBefore=Files.readAllBytes(alias);
        GhostStore failing=new GhostStore(root,(from,to)-> {
            if(to.equals(primary))throw new IOException("injected atomic publication failure");
            Files.move(from,to,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        });
        assertEquals(GhostStore.SaveStatus.FAILED,failing.saveBest(ghost(0,3000),inputs()).status());
        assertArrayEquals(before,Files.readAllBytes(primary));assertArrayEquals(inputBefore,Files.readAllBytes(alias));
        try(var files=Files.walk(root)) { assertFalse(files.anyMatch(p->p.getFileName().toString().endsWith(".tmp"))); }
    }

    @Test
    void hashSidecarKeepsCommittedPairUsableWhenLegacyAliasMaintenanceFails(@TempDir Path root) throws IOException {
        GhostStore initial=new GhostStore(root);initial.saveIfBest(ghost(0,4000),inputs());
        AttemptInputRecording changed=inputs();changed.appendFrame(0x04,false);
        GhostRecording faster=new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION,"s3k",0,0,"sonic","x",0,3000,
                new int[0],changed.sha256()),new byte[7]);
        Path alias=root.resolve("s3k/0-0-sonic.ggfinputs").toAbsolutePath();
        byte[] original=Files.readAllBytes(alias);
        GhostStore failingAlias=new GhostStore(root,(from,to)-> {
            if(to.equals(alias))throw new IOException("injected alias maintenance failure");
            Files.move(from,to,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        });
        var saved=failingAlias.saveBest(faster,changed);
        assertTrue(saved.saved());assertFalse(saved.notice().isEmpty());
        assertArrayEquals(original,Files.readAllBytes(alias));
        assertEquals(3000,new GhostStore(root).loadBest("s3k",0,0,"sonic").orElseThrow().header().finalTimeFrames());
        assertArrayEquals(changed.encode(),new GhostStore(root).findInputRecording(
                java.util.HexFormat.of().formatHex(changed.sha256())).orElseThrow());
        assertTrue(new GhostStore(root).saveIfBest(ghost(0,2500),inputs()),"stale advisory alias must not block the next publication");
        Path previous=root.resolve("s3k/0-0-sonic-prev1.ggfinputs");
        assertArrayEquals(changed.encode(),Files.readAllBytes(previous),"history copies the hash-selected pair");
    }

    @Test
    void sidecarLookupBoundsBytesAndVisits(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("s3k"));
        Path big=root.resolve("s3k/big.ggfinputs");
        try(var channel=java.nio.channels.FileChannel.open(big,java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.WRITE)) {
            channel.position(AttemptInputRecording.MAX_ENCODED_BYTES+1);channel.write(java.nio.ByteBuffer.wrap(new byte[]{0}));
        }
        assertTrue(new GhostStore(root).findInputRecording("00".repeat(32)).isEmpty());
        for(int i=0;i<GhostStore.MAX_SCAN_SIDECARS;i++)Files.write(root.resolve("s3k/"+i+".ggfinputs"),new byte[]{0});
        assertThrows(IOException.class,()->new GhostStore(root).findInputRecording("00".repeat(32)));
        Path hashed=root.resolve("s3k/0-0-sonic.recordings");Files.createDirectories(hashed);
        String hash=java.util.HexFormat.of().formatHex(inputs().sha256());
        Files.write(hashed.resolve(hash+".ggfinputs"),inputs().encode());
        assertArrayEquals(inputs().encode(),new GhostStore(root).findInputRecording(hash).orElseThrow(),
                "bounded legacy decode exhaustion must still permit hash-directed lookup");
    }

    @Test
    void retainedHashSidecarsStayBoundedToThreeDistinctBestPairs(@TempDir Path root) throws IOException {
        GhostStore store=new GhostStore(root);
        String oldestHash=null;
        for(int i=0;i<8;i++) {
            AttemptInputRecording recording=new AttemptInputRecording(new AttemptStartDescriptor("s3k",0,0,"sonic","fp"));
            recording.appendFrame(i,false);
            GhostRecording candidate=new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION,"s3k",0,0,"sonic","x",0,6000-i*500,
                    new int[0],recording.sha256()),new byte[7]);
            assertTrue(store.saveIfBest(candidate,recording));
            if(i==0)oldestHash=java.util.HexFormat.of().formatHex(recording.sha256());
        }
        try(var files=Files.list(root.resolve("s3k/0-0-sonic.recordings"))) { assertEquals(3,files.count()); }
        assertTrue(store.findInputRecording(oldestHash).isEmpty());
        for(String suffix:java.util.List.of("","-prev1","-prev2")) {
            GhostRecording retained=GhostFileCodec.read(root.resolve("s3k/0-0-sonic"+suffix+".ggfghost"));
            assertTrue(store.findInputRecording(java.util.HexFormat.of().formatHex(retained.header().inputRecordingHash())).isPresent());
        }
    }
    private static AttemptInputRecording inputs() {
        AttemptInputRecording rec = new AttemptInputRecording(
                new AttemptStartDescriptor("s3k", 0, 0, "sonic", "fp"));
        rec.appendFrame(0x08, false);
        return rec;
    }

    private static GhostRecording ghost(int firstInput, int finish) {
        byte[] frames = new byte[7];
        // Header hash must match the inputs the store persists alongside (binding enforced).
        return new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s3k", 0, 0, "sonic", "p",
                firstInput, finish, new int[0], inputs().sha256()), frames);
    }

    @Test
    void savesFirstRunAsBestWithInputSidecar(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        assertTrue(store.saveIfBest(ghost(0, 3600), inputs()));
        assertTrue(Files.exists(root.resolve("s3k").resolve("0-0-sonic.ggfghost")));
        assertTrue(Files.exists(root.resolve("s3k").resolve("0-0-sonic.ggfinputs")));
        assertEquals(3600, store.loadBest("s3k", 0, 0, "sonic").orElseThrow()
                .header().finalTimeFrames());
    }

    @Test
    void rejectsSlowerRunKeepsBest(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        store.saveIfBest(ghost(0, 3600), inputs());
        assertFalse(store.saveIfBest(ghost(0, 4000), inputs()));
        assertEquals(3600, store.loadBest("s3k", 0, 0, "sonic").orElseThrow()
                .header().finalTimeFrames());
    }

    @Test
    void rotatesPreviousBestsKeepingThree(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        store.saveIfBest(ghost(0, 4000), inputs());
        store.saveIfBest(ghost(0, 3800), inputs());
        store.saveIfBest(ghost(0, 3600), inputs());
        Path dir = root.resolve("s3k");
        assertEquals(3600, GhostFileCodec.read(dir.resolve("0-0-sonic.ggfghost")).header().finalTimeFrames());
        assertEquals(3800, GhostFileCodec.read(dir.resolve("0-0-sonic-prev1.ggfghost")).header().finalTimeFrames());
        assertEquals(4000, GhostFileCodec.read(dir.resolve("0-0-sonic-prev2.ggfghost")).header().finalTimeFrames());
    }

    @Test
    void rejectsGhostWhoseHashDoesNotMatchInputs(@TempDir Path root) {
        GhostStore store = new GhostStore(root);
        GhostRecording mismatched = new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s3k", 0, 0, "sonic", "p",
                0, 3600, new int[0], new byte[32]), new byte[7]); // zero hash != inputs().sha256()
        assertThrows(IllegalArgumentException.class, () -> store.saveIfBest(mismatched, inputs()));
    }

    @Test
    void listsImportsSortedOrEmpty(@TempDir Path root) throws IOException {
        GhostStore store = new GhostStore(root);
        assertTrue(store.listImports("s3k").isEmpty());
        Path importDir = root.resolve("s3k").resolve("import");
        Files.createDirectories(importDir);
        GhostFileCodec.write(ghost(0, 100), importDir.resolve("b.ggfghost"));
        GhostFileCodec.write(ghost(0, 100), importDir.resolve("a.ggfghost"));
        Files.writeString(importDir.resolve("readme.txt"), "ignored");
        var imports = store.listImports("s3k");
        assertEquals(2, imports.size());
        assertTrue(imports.get(0).getFileName().toString().startsWith("a"));
    }
}
