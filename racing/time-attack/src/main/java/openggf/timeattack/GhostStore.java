package openggf.timeattack;

import openggf.timeattack.ghost.GhostFileCodec;
import openggf.timeattack.ghost.GhostHeader;
import openggf.timeattack.ghost.GhostRecording;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Best-run persistence. On a host directory, the atomic ghost file selects a verified input sidecar by
 * content hash and two previous bests are kept. A store {@linkplain #inStorage in the mod's own
 * storage} keeps one atomic ghost-and-inputs snapshot per record instead ({@link StoredGhosts}).
 */
public final class GhostStore {
    public static final int MAX_SCAN_ENTRIES=4096, MAX_SCAN_SIDECARS=512, MAX_SCAN_DEPTH=6;
    public enum SaveStatus { SAVED, NOT_BEST, REJECTED_PRIMARY, FAILED }
    public record SaveResult(SaveStatus status,String notice,String noticeId) {
        public SaveResult(SaveStatus status,String notice) { this(status,notice,""); }
        public boolean saved() { return status==SaveStatus.SAVED; }
        public String localizedNotice(com.openggf.mods.ModMessages messages) {
            if (noticeId == null || noticeId.isEmpty()) return notice;
            return messages == null ? notice : messages.text(noticeId);
        }
    }
    /**
     * One record: an act per game, zone, act and character, or a solo arena per arena, character, lap
     * total and items setting (design D19, Time Attack v2). A different lap total or items setting
     * is a different record. Acts ignore laps and monitors (solo acts always race normal monitors).
     */
    public record RecordKey(String gameId, com.openggf.mods.run.TrackKind kind, int zone, int act, String character,
                            int laps, com.openggf.game.arena.MonitorRule monitors) {
        public RecordKey {
            Objects.requireNonNull(gameId,"gameId");Objects.requireNonNull(kind,"kind");
            Objects.requireNonNull(character,"character");Objects.requireNonNull(monitors,"monitors");
            if(kind==com.openggf.mods.run.TrackKind.ARENA) {
                if(act!=0 || laps<com.openggf.game.arena.ArenaOptions.MIN_LAPS || laps>com.openggf.game.arena.ArenaOptions.MAX_LAPS
                        || monitors!=com.openggf.game.arena.MonitorRule.OFF && monitors!=com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS)
                    throw new IllegalArgumentException("Invalid arena record");
            } else if(laps!=0 || monitors!=com.openggf.game.arena.MonitorRule.NORMAL) throw new IllegalArgumentException("Acts have no arena rules");
        }
        public static RecordKey act(String gameId,int zone,int act,String character) {
            return new RecordKey(gameId,com.openggf.mods.run.TrackKind.ACT,zone,act,character,0,com.openggf.game.arena.MonitorRule.NORMAL);
        }
        public static RecordKey arena(String gameId,int arenaIndex,String character,int laps,com.openggf.game.arena.MonitorRule monitors) {
            return new RecordKey(gameId,com.openggf.mods.run.TrackKind.ARENA,arenaIndex,0,character,laps,monitors);
        }
        /** The record a ghost belongs to: an arena ghost's lap total is its lap count. */
        public static RecordKey of(GhostHeader h) {
            return h.trackKind()==com.openggf.mods.run.TrackKind.ARENA
                    ? arena(h.gameId(),h.zone(),h.character(),h.lapFrames().length,h.monitors())
                    : act(h.gameId(),h.zone(),h.act(),h.character());
        }
        /** True when {@code h} is a ghost of this record. */
        public boolean matches(GhostHeader h) {
            try { return equals(of(h)); }
            catch(IllegalArgumentException invalid) { return false; }
        }
        public boolean arena() { return kind==com.openggf.mods.run.TrackKind.ARENA; }
    }
    @FunctionalInterface interface Publisher { void move(Path from,Path to) throws IOException; }
    private final Path root;
    private final Publisher publisher;
    /** Non-null for a store in the mod's own storage, which never touches a host path. */
    private final StoredGhosts stored;
    public GhostStore(Path root) { this(root,(from,to)->Files.move(from,to,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)); }
    GhostStore(Path root,Publisher publisher) { this.root=Objects.requireNonNull(root).toAbsolutePath().normalize();this.publisher=Objects.requireNonNull(publisher);this.stored=null; }
    private GhostStore(StoredGhosts stored) { this.root=null;this.publisher=null;this.stored=stored; }

    /**
     * Bests kept in {@code storage} (the scene's or module's own {@link com.openggf.mods.ModStorage}),
     * for sessions with no host directory: one best per record with its inputs, no history and no
     * imports, within a fixed share of the save area.
     */
    public static GhostStore inStorage(com.openggf.mods.ModStorage storage) { return new GhostStore(new StoredGhosts(storage)); }

    public Optional<GhostRecording> loadBest(String gameId,int zone,int act,String character) throws IOException {
        return loadBest(RecordKey.act(gameId,zone,act,character));
    }

    public Optional<GhostRecording> loadBest(RecordKey key) throws IOException {
        if(stored!=null) {
            GhostFileCodec.validateRoute(key.gameId(),key.zone(),key.act(),key.character());
            synchronized(this) { return stored.load(key); }
        }
        Path best=bestPath(key);
        IOException rejected=null;
        for(Path path:List.of(best,stemSuffix(best,"-prev1"),stemSuffix(best,"-prev2"))) {
            if(!Files.exists(path))continue;
            try {
                var recording=readMatching(path,key);
                if(comparable(recording))return Optional.of(recording);
            }
            catch(IOException invalid) { if(rejected==null)rejected=invalid; }
        }
        if(rejected!=null)throw rejected;
        return Optional.empty();
    }

    /** A rejected record can be superseded only after it has been archived. */
    public SaveResult saveBest(GhostRecording candidate,AttemptInputRecording inputs) {
        try { return saveChecked(candidate,inputs); }
        catch(RejectedPrimary rejected) { return new SaveResult(SaveStatus.REJECTED_PRIMARY,"EXISTING RECORD PRESERVED","hud.save.existing_preserved"); }
        catch(StoredGhosts.StorageFull full) { return new SaveResult(SaveStatus.FAILED,"GHOST STORAGE FULL","hud.save.storage_full"); }
        catch(IOException | IllegalArgumentException | UncheckedIOException failed) { return new SaveResult(SaveStatus.FAILED,"SAVE NOT CONFIRMED","hud.save.not_confirmed"); }
    }
    /** Compatibility path: invalid input binding remains an argument error and IO rejection stays checked. */
    public boolean saveIfBest(GhostRecording candidate,AttemptInputRecording inputs) throws IOException {
        return saveChecked(candidate,inputs).saved();
    }

    private synchronized SaveResult saveChecked(GhostRecording candidate,AttemptInputRecording inputs) throws IOException {
        Objects.requireNonNull(candidate,"candidate");Objects.requireNonNull(inputs,"inputs");
        GhostHeader h=candidate.header();
        if (h.mode() == CompetitionRoomSettings.Mode.COMPETITION)
            throw new IllegalArgumentException("Competition runs do not publish solo bests");
        RecordKey key;
        try { key=RecordKey.of(h); }
        catch(IllegalArgumentException invalid) { throw new IllegalArgumentException("ghost names no solo record",invalid); }
        // Validates the route for both stores; a store in mod storage has no host path.
        Path best=stored==null ? bestPath(key) : null;
        if(stored!=null)GhostFileCodec.validateRoute(key.gameId(),key.zone(),key.act(),key.character());
        if(inputs.frameCount()>AttemptInputRecording.MAX_FRAMES)throw new IOException("Attempt recording exceeds frame limit");
        byte[] encoded=inputs.encode();
        AttemptInputRecording checked=AttemptInputRecording.decodeChecked(encoded);
        if(!Arrays.equals(h.inputRecordingHash(),checked.sha256()))throw new IllegalArgumentException("ghost header inputRecordingHash does not match the supplied input recording");
        if(!sameRoute(h,checked.start()))
            throw new IllegalArgumentException("ghost and input recording routes differ");
        if(stored!=null)return stored.save(key,candidate,encoded);
        Path prev1=stemSuffix(best,"-prev1"),prev2=stemSuffix(best,"-prev2");
        Slot primary=inspect(best,key), previous=inspect(prev1,key), oldest=inspect(prev2,key);
        // Use the same fallback order as playback. Rejected bytes carry no time to beat.
        for(Slot slot:List.of(primary,previous,oldest)) {
            if(slot.recording()==null || !comparable(slot.recording()))continue;
            if(slot.recording().header().finalTimeFrames()<=h.finalTimeFrames())return new SaveResult(SaveStatus.NOT_BEST,"");
            break;
        }
        Files.createDirectories(best.getParent());
        Path staged=Files.createTempFile(best.getParent(),".ghost-",".tmp");
        boolean published=false;
        try {
            // Complete codec validation and round-trip happen before any primary/history mutation.
            GhostFileCodec.write(candidate,staged);
            GhostRecording verified=GhostFileCodec.read(staged);
            if(!h.equals(verified.header()) || !Arrays.equals(candidate.frameData(),verified.frameData()))
                throw new IOException("Ghost staging verification failed");
            putInputs(best,h,encoded);
            // Archive before replacing anything. A 0.7 input recording predates the current
            // decoder, so preserve it verbatim and keep it out of the upload/rotation path.
            if(primary.current()) {
                if(previous.current()) {
                    archiveIfNeeded(best,oldest);
                    rotate(prev1,prev2);
                } else archiveIfNeeded(best,previous);
                rotate(best,prev1);
            } else archiveIfNeeded(best,primary);
            // One atomic publication authority selects the already-verified immutable hash sidecar.
            // The legacy filename alias can lag publication; it is not the pair's authority.
            publisher.move(staged,best);
            published=true;
            String notice="";
            String noticeId="";
            try { atomicBytes(encoded,sibling(best,".ggfinputs")); }
            catch(IOException aliasFailed) { notice="RECORD SAVED - COPY PENDING"; noticeId="hud.save.copy_pending"; }
            return new SaveResult(SaveStatus.SAVED,notice,noticeId);
        } finally {
            try { Files.deleteIfExists(staged); }
            catch(IOException cleanup) { if(!published)throw cleanup; }
            if(published)pruneInputs(best);
        }
    }

    private static boolean comparable(GhostRecording recording) {
        GhostHeader h=recording.header();
        // 0.7 started every act at first input. A delayed press omits time on release-clock acts.
        return h.formatVersion()!=1 || h.firstInputFrame()==0
                || !TimeAttackTrackCatalog.clockStartsAtRelease(h.gameId(),h.zone(),h.act());
    }

    private record Slot(Path path, GhostRecording recording) {
        boolean current() {
            return recording!=null && recording.header().formatVersion()==GhostFileCodec.FORMAT_VERSION;
        }
    }

    private Slot inspect(Path file, RecordKey key) throws IOException {
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return new Slot(file,null);
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))
            throw new RejectedPrimary(new IOException("Not a regular ghost file"));
        try { return new Slot(file,readMatching(file,key)); }
        catch(GhostFileCodec.InvalidGhost rejected) { return new Slot(file,null); }
    }

    private void archiveIfNeeded(Path best, Slot slot) throws IOException {
        Path ghost=slot.path();
        if(slot.current() || Files.notExists(ghost,LinkOption.NOFOLLOW_LINKS))return;
        try {
            Path archive=Files.createTempDirectory(best.getParent(),"archive-");
            archiveFile(ghost,archive);
            Path alias=sibling(ghost,".ggfinputs");
            if(!Files.notExists(alias,LinkOption.NOFOLLOW_LINKS))archiveFile(alias,archive);
            if(slot.recording()!=null) {
                Path selected=inputPath(best,slot.recording().header());
                if(!Files.notExists(selected,LinkOption.NOFOLLOW_LINKS))archiveFile(selected,archive);
            }
        } catch(IOException failure) { throw new RejectedPrimary(failure); }
    }

    private static void archiveFile(Path file, Path archive) throws IOException {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unsafe archive source");
        Files.copy(file,archive.resolve(file.getFileName()),LinkOption.NOFOLLOW_LINKS);
    }

    private void rotate(Path source,Path target) throws IOException {
        Optional<byte[]> inputs=preserveInputs(source);
        copyIfExists(source,target);
        if(inputs.isPresent())atomicBytes(inputs.orElseThrow(),sibling(target,".ggfinputs"));
    }

    public List<Path> listImports(String gameId) throws IOException {
        GhostFileCodec.validateRoute(gameId,0,0,"sonic");
        if(stored!=null)return List.of(); // Imports are files a player drops beside a host store.
        Path dir=root.resolve(gameId).resolve("import");
        if(!Files.isDirectory(dir))return List.of();
        try(Stream<Path> files=Files.list(dir)) {
            var imports=new ArrayList<Path>();var iterator=files.iterator();int entries=0;
            while(iterator.hasNext()) {
                if(++entries>MAX_SCAN_ENTRIES)throw new IOException("Import scan entry limit exceeded");
                Path path=iterator.next();
                if(path.getFileName().toString().endsWith(".ggfghost") && Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))imports.add(path);
            }
            imports.sort(Comparator.naturalOrder());return List.copyOf(imports);
        } catch(UncheckedIOException failure) { throw failure.getCause(); }
    }

    /** Lazy bounded lookup includes legacy aliases and retained hash-addressed sidecars. */
    public Optional<byte[]> findInputRecording(String hashHex) throws IOException {
        if(hashHex==null || !hashHex.matches("[a-fA-F0-9]{64}"))return Optional.empty();
        if(stored!=null) { synchronized(this) { return stored.findInputs(hashHex); } }
        if(!Files.isDirectory(root))return Optional.empty();
        try(Stream<Path> files=Files.walk(root,MAX_SCAN_DEPTH)) {
            var iterator=files.iterator();int entries=0,sidecars=0;
            boolean legacyLimit=false,hashFileRead=false;
            while(iterator.hasNext()) {
                if(++entries>MAX_SCAN_ENTRIES)throw new IOException("Recording scan entry limit exceeded");
                Path file=iterator.next();
                if(!file.getFileName().toString().endsWith(".ggfinputs") || !Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))continue;
                String name=file.getFileName().toString();
                if(name.matches("[a-fA-F0-9]{64}\\.ggfinputs")) {
                    if(!name.equalsIgnoreCase(hashHex+".ggfinputs") || hashFileRead)continue;
                    hashFileRead=true;
                } else if(++sidecars>MAX_SCAN_SIDECARS) {
                    // Reserve hash-directed lookup even when the bounded legacy decode budget is exhausted.
                    legacyLimit=true;continue;
                }
                try {
                    byte[] encoded=readInputs(file);
                    if(hex(AttemptInputRecording.decodeChecked(encoded).sha256()).equalsIgnoreCase(hashHex))return Optional.of(encoded);
                } catch(IOException | IllegalArgumentException invalid) { /* A rejected file remains untouched; keep looking. */ }
            }
            if(legacyLimit)throw new IOException("Recording sidecar scan limit exceeded");
            return Optional.empty();
        } catch(UncheckedIOException failure) { throw failure.getCause(); }
    }

    /** Where {@code key}'s best is saved; a store in mod storage has no host path. */
    public Path pathFor(RecordKey key) throws IOException {
        if(stored!=null)throw new IOException("Ghosts in mod storage have no host path");
        return bestPath(key);
    }

    private Path bestPath(RecordKey key) throws IOException {
        GhostFileCodec.validateRoute(key.gameId(),key.zone(),key.act(),key.character());
        // Built-in filenames remain compatible; canonical mod identities need filename escaping.
        String safe=java.net.URLEncoder.encode(key.character(),java.nio.charset.StandardCharsets.UTF_8);
        // An arena's menu index shares the zone field with acts: arena records get their own names,
        // one per lap total and items setting.
        return root.resolve(key.gameId()).resolve(key.arena()
                ? "arena-"+key.zone()+"-"+key.laps()+"laps-"
                        +(key.monitors()==com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS ? "items" : "noitems")
                        +"-"+safe+".ggfghost"
                : key.zone()+"-"+key.act()+"-"+safe+".ggfghost");
    }
    private GhostRecording readMatching(Path file,RecordKey key) throws IOException {
        GhostRecording recording=GhostFileCodec.read(file);
        if(!key.matches(recording.header()) || recording.header().mode()!=CompetitionRoomSettings.Mode.TIME_ATTACK)
            throw new GhostFileCodec.InvalidGhost("Ghost route does not match its saved identity");
        return recording;
    }
    /** The ghost and its input recording describe the same start: route, track kind and arena rules. */
    static boolean sameRoute(GhostHeader h,AttemptStartDescriptor start) {
        return h.gameId().equals(start.gameId()) && h.zone()==start.zone() && h.act()==start.act()
                && h.character().equals(start.character()) && h.trackKind()==start.trackKind()
                && h.monitors()==start.monitors() && h.mode()==start.mode()
                && (h.trackKind()!=com.openggf.mods.run.TrackKind.ARENA || h.lapFrames().length==start.arenaOptions().laps());
    }
    private Path inputDirectory(Path best) { return best.resolveSibling(stem(best)+".recordings"); }
    private Path inputPath(Path best,GhostHeader h) { return inputDirectory(best).resolve(hex(h.inputRecordingHash())+".ggfinputs"); }
    private void putInputs(Path best,GhostHeader h,byte[] encoded) throws IOException {
        Path target=inputPath(best,h);
        if(Files.exists(target)) {
            if(!Arrays.equals(readInputs(target),encoded))throw new IOException("Existing hash sidecar is rejected; preserved");
        } else atomicBytes(encoded,target);
    }
    private Optional<byte[]> preserveInputs(Path ghost) throws IOException {
        if(!Files.exists(ghost))return Optional.empty();
        GhostHeader h=GhostFileCodec.read(ghost).header();
        String name=stem(ghost).replaceFirst("-prev[12]$","");
        Path primary=ghost.resolveSibling(name+".ggfghost");
        Path committed=inputPath(primary,h);
        // A legacy alias may lag publication; prefer the immutable sidecar selected by the ghost hash.
        Path alias=Files.exists(committed) ? committed : sibling(ghost,".ggfinputs");
        if(!Files.exists(alias))return Optional.empty();
        byte[] encoded=readInputs(alias);
        if(!Arrays.equals(AttemptInputRecording.decodeChecked(encoded).sha256(),h.inputRecordingHash()))throw new IOException("Existing input sidecar does not match ghost; preserved");
        // All three retained ghosts share the route's hash directory, even before history moves.
        putInputs(primary,h,encoded);
        return Optional.of(encoded);
    }
    private void pruneInputs(Path best) {
        // Bounded housekeeping cannot turn an already published record into a failed save.
        try {
            Set<String> retained=new HashSet<>();
            for(Path ghost:List.of(best,stemSuffix(best,"-prev1"),stemSuffix(best,"-prev2")))
                if(Files.exists(ghost))retained.add(hex(GhostFileCodec.read(ghost).header().inputRecordingHash())+".ggfinputs");
            try(Stream<Path> files=Files.list(inputDirectory(best))) {
                var iterator=files.iterator();int count=0;
                while(iterator.hasNext() && ++count<=MAX_SCAN_ENTRIES) {
                    Path file=iterator.next();String name=file.getFileName().toString();
                    if(name.matches("[a-f0-9]{64}\\.ggfinputs") && !retained.contains(name))Files.deleteIfExists(file);
                }
            }
        } catch(IOException | UncheckedIOException ignored) { /* Retry housekeeping on the next successful publication. */ }
    }
    private static byte[] readInputs(Path file) throws IOException {
        if(Files.size(file)>AttemptInputRecording.MAX_ENCODED_BYTES)throw new IOException("Recording sidecar exceeds byte limit");
        try(var input=Files.newInputStream(file)) {
            byte[] encoded=input.readNBytes(AttemptInputRecording.MAX_ENCODED_BYTES+1);
            if(encoded.length>AttemptInputRecording.MAX_ENCODED_BYTES)throw new IOException("Recording sidecar exceeds byte limit");
            AttemptInputRecording.decodeChecked(encoded);return encoded;
        }
    }
    private void atomicBytes(byte[] encoded,Path target) throws IOException {
        Files.createDirectories(target.getParent());Path staged=Files.createTempFile(target.getParent(),".inputs-",".tmp");
        try { Files.write(staged,encoded);publisher.move(staged,target); }
        finally { Files.deleteIfExists(staged); }
    }
    private void copyIfExists(Path from,Path to) throws IOException {
        if(!Files.exists(from))return;
        Path staged=Files.createTempFile(to.getParent(),".history-",".tmp");
        try { Files.copy(from,staged,StandardCopyOption.REPLACE_EXISTING);publisher.move(staged,to); }
        finally { Files.deleteIfExists(staged); }
    }
    private static String stem(Path file) { String name=file.getFileName().toString();return name.substring(0,name.length()-".ggfghost".length()); }
    private static Path stemSuffix(Path file,String suffix) { return file.resolveSibling(stem(file)+suffix+".ggfghost"); }
    private static Path sibling(Path file,String extension) { return file.resolveSibling(stem(file)+extension); }
    /** Lower-case hex, as the hash-addressed sidecars are named (java.util.HexFormat is not on every runtime). */
    static String hex(byte[] bytes) {
        char[] text=new char[bytes.length*2];
        for(int i=0;i<bytes.length;i++) { text[2*i]=Character.forDigit((bytes[i]>>4)&15,16);text[2*i+1]=Character.forDigit(bytes[i]&15,16); }
        return new String(text);
    }
    static final class RejectedPrimary extends IOException { RejectedPrimary(IOException cause) { super("Existing ghost primary rejected and preserved",cause); } }
}
